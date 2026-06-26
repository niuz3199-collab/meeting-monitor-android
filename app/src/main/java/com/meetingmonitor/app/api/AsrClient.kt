package com.meetingmonitor.app.api

import android.util.Base64
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * 云端ASR客户端 - 对应Python版的asr_cloud.py
 * 调用StepAudio 2.5 ASR API（SSE流式响应）
 */
class AsrClient(
    private val apiKey: String,
    private val baseUrl: String = "https://api.stepfun.com",
    private val model: String = "stepaudio-2.5-asr",
    private val language: String = "zh"
) {
    companion object {
        private const val TAG = "AsrClient"
        private const val TIMEOUT_SECONDS = 120L
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    /**
     * 转写PCM音频数据
     * @param audioData PCM 16-bit mono 音频字节
     * @param sampleRate 采样率
     * @return 转写文本，失败返回空字符串
     */
    suspend fun transcribe(audioData: ByteArray, sampleRate: Int = 16000): String {
        return withContext(Dispatchers.IO) {
            try {
                val audioBase64 = Base64.encodeToString(audioData, Base64.NO_WRAP)
                Log.d(TAG, "音频大小: ${audioData.size} bytes, base64: ${audioBase64.length} chars")

                val requestBody = buildRequestBody(audioBase64, sampleRate)
                val url = buildApiUrl()
                Log.d(TAG, "请求: POST $url")

                val request = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .addHeader("Accept", "text/event-stream")
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .build()

                callApi(request)

            } catch (e: Exception) {
                Log.e(TAG, "转写异常: ${e.javaClass.simpleName}: ${e.message}")
                ""
            }
        }
    }

    private fun buildRequestBody(audioBase64: String, sampleRate: Int): String {
        val body = JsonObject().apply {
            val audio = JsonObject().apply {
                addProperty("data", audioBase64)

                val input = JsonObject().apply {
                    val transcription = JsonObject().apply {
                        addProperty("model", model)
                        addProperty("language", language)
                        addProperty("enable_itn", true)
                    }
                    add("transcription", transcription)

                    val format = JsonObject().apply {
                        addProperty("type", "pcm")
                        addProperty("codec", "pcm_s16le")
                        addProperty("rate", sampleRate)
                        addProperty("bits", 16)
                        addProperty("channel", 1)
                    }
                    add("format", format)
                }
                add("input", input)
            }
            add("audio", audio)
        }
        return gson.toJson(body)
    }

    private fun buildApiUrl(): String {
        var base = baseUrl.trimEnd('/')
        // 防御性处理：移除可能多余的路径后缀
        for (suffix in listOf("/v1/audio/asr/sse", "/v1/audio/asr")) {
            if (base.endsWith(suffix)) {
                base = base.removeSuffix(suffix)
            }
        }
        return "$base/v1/audio/asr/sse"
    }

    /**
     * 调用API并解析SSE流
     */
    private fun callApi(request: Request): String {
        val call = client.newCall(request)
        val response = call.execute()

        if (!response.isSuccessful) {
            val errorBody = response.body?.string() ?: ""
            Log.e(TAG, "HTTP错误: ${response.code}, 响应: ${errorBody.take(500)}")
            response.close()
            return ""
        }

        var fullText = ""
        try {
            val reader = BufferedReader(InputStreamReader(response.body!!.byteStream()))
            var buffer = ""
            var line: String?

            while (reader.readLine().also { line = it } != null) {
                if (line.isNullOrEmpty()) continue
                if (line!!.startsWith(":")) continue  // SSE注释
                if (!line!!.startsWith("data:")) continue

                val dataStr = line!!.removePrefix("data:").trim()
                if (dataStr.isEmpty()) continue

                try {
                    val event = gson.fromJson(dataStr, JsonObject::class.java)
                    val eventType = event.get("type")?.asString ?: ""

                    when (eventType) {
                        "transcript.text.delta" -> {
                            val delta = event.get("delta")?.asString ?: ""
                            fullText += delta
                        }
                        "transcript.text.done" -> {
                            val text = event.get("text")?.asString ?: ""
                            if (text.isNotEmpty()) {
                                fullText = text
                            }
                            val usage = event.getAsJsonObject("usage")
                            if (usage != null) {
                                Log.d(TAG, "tokens: ${usage.get("total_tokens")}")
                            }
                            break
                        }
                        "error" -> {
                            val msg = event.get("message")?.asString ?: "未知错误"
                            Log.e(TAG, "API错误: $msg")
                            return ""
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "JSON解析失败: ${dataStr.take(100)}")
                }
            }
            reader.close()
        } finally {
            response.close()
        }

        if (fullText.isNotEmpty()) {
            Log.d(TAG, "转写完成: ${fullText.take(50)}")
        } else {
            Log.w(TAG, "未收到转写结果")
        }
        return fullText.trim()
    }
}
