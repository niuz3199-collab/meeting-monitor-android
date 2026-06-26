package com.meetingmonitor.app.util

import android.content.Context
import android.content.SharedPreferences
import com.meetingmonitor.app.model.AppConfig

/**
 * 配置管理 - 使用SharedPreferences持久化，对应Python版的config.json
 */
class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("meeting_monitor_config", Context.MODE_PRIVATE)

    companion object {
        // ASR
        private const val KEY_ASR_API_KEY = "asr_api_key"
        private const val KEY_ASR_BASE_URL = "asr_base_url"
        private const val KEY_ASR_MODEL = "asr_model"
        private const val KEY_ASR_LANGUAGE = "asr_language"

        // LLM
        private const val KEY_LLM_API_KEY = "llm_api_key"
        private const val KEY_LLM_BASE_URL = "llm_base_url"
        private const val KEY_LLM_MODEL = "llm_model"

        // Analysis
        private const val KEY_ANALYSIS_INTERVAL = "analysis_interval"
        private const val KEY_ENABLE_PREFILTER = "enable_keyword_prefilter"
        private const val KEY_URGENT_KEYWORDS = "urgent_keywords"

        // Email
        private const val KEY_EMAIL_ENABLED = "email_enabled"
        private const val KEY_SMTP_SERVER = "smtp_server"
        private const val KEY_SMTP_PORT = "smtp_port"
        private const val KEY_SMTP_SSL = "smtp_ssl"
        private const val KEY_SENDER_EMAIL = "sender_email"
        private const val KEY_SENDER_PASSWORD = "sender_password"
        private const val KEY_RECIPIENT_EMAILS = "recipient_emails"

        // Transcript
        private const val KEY_ADD_TIMESTAMPS = "add_timestamps"

        // Alert
        private const val KEY_VIBRATE_ON_URGENT = "vibrate_on_urgent"
    }

    fun loadConfig(): AppConfig {
        return AppConfig(
            asrApiKey = prefs.getString(KEY_ASR_API_KEY, "") ?: "",
            asrBaseUrl = prefs.getString(KEY_ASR_BASE_URL, "https://api.stepfun.com")
                ?: "https://api.stepfun.com",
            asrModel = prefs.getString(KEY_ASR_MODEL, "stepaudio-2.5-asr")
                ?: "stepaudio-2.5-asr",
            asrLanguage = prefs.getString(KEY_ASR_LANGUAGE, "zh") ?: "zh",

            llmApiKey = prefs.getString(KEY_LLM_API_KEY, "") ?: "",
            llmBaseUrl = prefs.getString(KEY_LLM_BASE_URL, "https://api.deepseek.com")
                ?: "https://api.deepseek.com",
            llmModel = prefs.getString(KEY_LLM_MODEL, "deepseek-v4-flash")
                ?: "deepseek-v4-flash",

            analysisIntervalSeconds = prefs.getInt(KEY_ANALYSIS_INTERVAL, 10),
            enableKeywordPrefilter = prefs.getBoolean(KEY_ENABLE_PREFILTER, false),
            urgentKeywords = parseKeywords(
                prefs.getString(KEY_URGENT_KEYWORDS, "") ?: ""
            ),

            emailEnabled = prefs.getBoolean(KEY_EMAIL_ENABLED, false),
            smtpServer = prefs.getString(KEY_SMTP_SERVER, "smtp.qq.com") ?: "smtp.qq.com",
            smtpPort = prefs.getInt(KEY_SMTP_PORT, 465),
            smtpSsl = prefs.getBoolean(KEY_SMTP_SSL, true),
            senderEmail = prefs.getString(KEY_SENDER_EMAIL, "") ?: "",
            senderPassword = prefs.getString(KEY_SENDER_PASSWORD, "") ?: "",
            recipientEmails = parseEmails(
                prefs.getString(KEY_RECIPIENT_EMAILS, "") ?: ""
            ),

            addTimestamps = prefs.getBoolean(KEY_ADD_TIMESTAMPS, true),
            vibrateOnUrgent = prefs.getBoolean(KEY_VIBRATE_ON_URGENT, true),
        )
    }

    fun saveConfig(config: AppConfig) {
        prefs.edit().apply {
            putString(KEY_ASR_API_KEY, config.asrApiKey)
            putString(KEY_ASR_BASE_URL, config.asrBaseUrl)
            putString(KEY_ASR_MODEL, config.asrModel)
            putString(KEY_ASR_LANGUAGE, config.asrLanguage)

            putString(KEY_LLM_API_KEY, config.llmApiKey)
            putString(KEY_LLM_BASE_URL, config.llmBaseUrl)
            putString(KEY_LLM_MODEL, config.llmModel)

            putInt(KEY_ANALYSIS_INTERVAL, config.analysisIntervalSeconds)
            putBoolean(KEY_ENABLE_PREFILTER, config.enableKeywordPrefilter)
            putString(KEY_URGENT_KEYWORDS, config.urgentKeywords.joinToString(","))

            putBoolean(KEY_EMAIL_ENABLED, config.emailEnabled)
            putString(KEY_SMTP_SERVER, config.smtpServer)
            putInt(KEY_SMTP_PORT, config.smtpPort)
            putBoolean(KEY_SMTP_SSL, config.smtpSsl)
            putString(KEY_SENDER_EMAIL, config.senderEmail)
            putString(KEY_SENDER_PASSWORD, config.senderPassword)
            putString(KEY_RECIPIENT_EMAILS, config.recipientEmails.joinToString(";"))

            putBoolean(KEY_ADD_TIMESTAMPS, config.addTimestamps)
            putBoolean(KEY_VIBRATE_ON_URGENT, config.vibrateOnUrgent)

            apply()
        }
    }

    private fun parseKeywords(raw: String): List<String> {
        if (raw.isBlank()) return AppConfig().urgentKeywords
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun parseEmails(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(";").map { it.trim() }.filter { it.isNotEmpty() }
    }
}
