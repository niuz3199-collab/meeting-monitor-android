package com.meetingmonitor.app.model

/**
 * 应用配置 - 对应Python版的config.json
 */
data class AppConfig(
    // ASR配置
    val asrApiKey: String = "",
    val asrBaseUrl: String = "https://api.stepfun.com",
    val asrModel: String = "stepaudio-2.5-asr",
    val asrLanguage: String = "zh",

    // LLM配置
    val llmApiKey: String = "",
    val llmBaseUrl: String = "https://api.deepseek.com",
    val llmModel: String = "deepseek-v4-flash",

    // 分析配置
    val analysisIntervalSeconds: Int = 10,
    val enableKeywordPrefilter: Boolean = false,
    val urgentKeywords: List<String> = listOf(
        "点名", "签到", "签个到", "打卡", "签到确认",
        "小测", "小测验", "随堂测验", "当堂测试",
        "作业", "当堂交", "现在交", "马上交", "立即交",
        "回答问题", "抽问", "提问", "请回答",
        "举手", "有没有人", "谁来",
        "考试", "随堂考", "随堂考试",
        "交作业", "提交", "截止",
        "点到", "报到", "到了吗"
    ),

    // 邮件配置
    val emailEnabled: Boolean = false,
    val smtpServer: String = "smtp.qq.com",
    val smtpPort: Int = 465,
    val smtpSsl: Boolean = true,
    val senderEmail: String = "",
    val senderPassword: String = "",
    val recipientEmails: List<String> = emptyList(),

    // 转写配置
    val addTimestamps: Boolean = true,
    val noiseChars: List<String> = listOf("嗯", "啊", "呃", "哦", "噢", "额", "唔", "哼", "哈"),

    // 警报配置
    val flashOnUrgent: Boolean = true,
    val vibrateOnUrgent: Boolean = true,
)
