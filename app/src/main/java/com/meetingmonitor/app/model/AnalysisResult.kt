package com.meetingmonitor.app.model

/**
 * LLM分析结果 - 对应Python版Analyzer的返回格式
 */
data class AnalysisResult(
    val urgent: Boolean = false,
    val reason: String = "",
    val summary: String = ""
) {
    companion object {
        fun notUrgent(summary: String = ""): AnalysisResult {
            return AnalysisResult(urgent = false, reason = "", summary = summary)
        }

        fun urgent(reason: String, summary: String = ""): AnalysisResult {
            return AnalysisResult(urgent = true, reason = reason, summary = summary)
        }
    }
}

/**
 * 转写记录条目
 */
data class TranscriptEntry(
    val index: Int,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)
