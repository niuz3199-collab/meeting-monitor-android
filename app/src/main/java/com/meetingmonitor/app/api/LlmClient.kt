package com.meetingmonitor.app.api

import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.meetingmonitor.app.model.AnalysisResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * LLM分析客户端 - 对应Python版的analyzer.py
 * 调用OpenAI兼容API（DeepSeek等）分析转写内容
 */
class LlmClient(
    private val apiKey: String,
    private val baseUrl: String = "https://api.deepseek.com",
    private val model: String = "deepseek-v4-flash"
) {
    companion object {
        private const val TAG = "LlmClient"
        private const val TIMEOUT_SECONDS = 30L

        // 分析prompt模板（与Python版一致）
        private const val ANALYSIS_PROMPT = """你是一个课堂/会议监控助手。分析以下转写内容，判断是否需要用户紧急处理。

紧急情况包括但不限于：
1. 点名、签到、签到确认、报到
2. 小测验、随堂测试、当堂作业
3. 需要立即回答的问题或提问
4. 重要通知、紧急事项
5. 提到用户名字或学号
6. 需要立即做出决定或行动
7. 交作业、提交、截止时间提醒

转写内容：
{text}

请严格按以下JSON格式返回（不要返回其他内容）：
{{"urgent": true或false, "reason": "紧急原因（如为true）", "summary": "内容摘要（20字内）"}}

注意：只有真正需要用户立即处理的情况才返回true，普通讲课内容返回false。"""
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    /**
     * 关键词预过滤（与Python版一致）
     */
    fun checkKeywords(text: String, keywords: List<String>): String {
        for (keyword in keywords) {
            if (text.contains(keyword)) {
                return keyword
            }
        }
        return ""
    }

    /**
     * 调用LLM分析转写内容
     * @param text 转写文本
     * @return 分析结果
     */
    suspend fun analyze(text: String): AnalysisResult {
        return withContext(Dispatchers.IO) {
            try {
                val prompt = ANALYSIS_PROMPT.replace("{text}", text)

                val requestBody = JsonObject().apply {
                    addProperty("model", model)
                    add("messages", gson.toJsonTree(arrayOf(
                        mapOf("role" to "system", "content" to "你是一个课堂/会议监控助手，负责判断转写内容是否需要紧急处理。"),
                        mapOf("role" to "user", "content" to prompt)
                    )))
                    addProperty("temperature", 0.1)
                    addProperty("max_tokens", 200)
                }.toString()

                // 构建URL
                var url = baseUrl.trimEnd('/')
                if (!url.endsWith("/v1/chat/completions")) {
                    url = "$url/v1/chat/completions"
                }

                Log.d(TAG, "调用LLM: $model ...")

                val request = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .build()

                val call = client.newCall(request)
                val response = call.execute()

                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: ""
                    Log.e(TAG, "LLM HTTP错误: ${response.code}, $errorBody")
                    response.close()
                    return@withContext AnalysisResult.notUrgent(text.take(20))
                }

                val responseBody = response.body?.string() ?: ""
                response.close()

                // 解析OpenAI格式的响应
                val responseJson = JsonParser.parseString(responseBody).asJsonObject
                val content = responseJson
                    .getAsJsonArray("choices")
                    .get(0).asJsonObject
                    .getAsJsonObject("message")
                    .get("content").asString.trim()

                Log.d(TAG, "LLM响应: ${content.take(100)}")
                parseResponse(content, text)

            } catch (e: Exception) {
                Log.e(TAG, "LLM调用失败: ${e.javaClass.simpleName}: ${e.message}")
                AnalysisResult.notUrgent(text.take(20))
            }
        }
    }

    /**
     * 解析LLM返回的JSON（带容错，与Python版一致）
     */
    private fun parseResponse(response: String, originalText: String): AnalysisResult {
        try {
            // 尝试去除markdown代码块
            var cleaned = response
            if (cleaned.contains("```json")) {
                cleaned = cleaned.split("```json")[1].split("```")[0]
            } else if (cleaned.contains("```")) {
                cleaned = cleaned.split("```")[1].split("```")[0]
            }

            val json = JsonParser.parseString(cleaned.trim()).asJsonObject
            return AnalysisResult(
                urgent = json.get("urgent")?.asBoolean ?: false,
                reason = json.get("reason")?.asString ?: "",
                summary = json.get("summary")?.asString ?: originalText.take(20)
            )
        } catch (e: Exception) {
            Log.w(TAG, "JSON解析失败: $e")

            // 容错：正则提取urgent字段
            val urgentPattern = Pattern.compile("\"urgent\"\\s*:\\s*(true|false)", Pattern.CASE_INSENSITIVE)
            val urgentMatch = urgentPattern.matcher(response)
            val urgent = if (urgentMatch.find()) {
                urgentMatch.group(1).equals("true", ignoreCase = true)
            } else {
                // 最终回退：检查关键词
                val lower = response.lowercase()
                lower.contains("true") || lower.contains("紧急") || lower.contains("需要")
            }

            var reason = ""
            if (urgent) {
                val reasonPattern = Pattern.compile("\"reason\"\\s*:\\s*\"([^\"]*)\"")
                val reasonMatch = reasonPattern.matcher(response)
                reason = if (reasonMatch.find()) reasonMatch.group(1) ?: "" else response.take(50)
            }

            return AnalysisResult(
                urgent = urgent,
                reason = reason,
                summary = originalText.take(20)
            )
        }
    }
}
