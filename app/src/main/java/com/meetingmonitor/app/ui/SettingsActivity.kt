package com.meetingmonitor.app.ui

import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.meetingmonitor.app.R
import com.meetingmonitor.app.model.AppConfig
import com.meetingmonitor.app.util.PrefsManager

/**
 * 设置页面 - 配置ASR、LLM、邮件等参数
 * 对应Python版的launcher.py GUI配置部分
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var prefsManager: PrefsManager

    // ASR配置
    private lateinit var asrApiKey: EditText
    private lateinit var asrBaseUrl: EditText
    private lateinit var asrModel: EditText

    // LLM配置
    private lateinit var llmApiKey: EditText
    private lateinit var llmBaseUrl: EditText
    private lateinit var llmModel: EditText

    // 分析配置
    private lateinit var analysisInterval: EditText
    private lateinit var keywordPrefilter: CheckBox
    private lateinit var keywordsList: EditText

    // 邮件配置
    private lateinit var emailEnabled: CheckBox
    private lateinit var smtpServer: EditText
    private lateinit var smtpPort: EditText
    private lateinit var smtpSsl: CheckBox
    private lateinit var senderEmail: EditText
    private lateinit var senderPassword: EditText
    private lateinit var recipientEmails: EditText

    // 其他
    private lateinit var addTimestamps: CheckBox
    private lateinit var vibrateOnUrgent: CheckBox

    // 按钮
    private lateinit var saveButton: Button
    private lateinit var resetButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        prefsManager = PrefsManager(this)

        initViews()
        loadCurrentConfig()

        saveButton.setOnClickListener { saveConfig() }
        resetButton.setOnClickListener { resetConfig() }

        // 返回按钮
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "设置"
    }

    private fun initViews() {
        // ASR
        asrApiKey = findViewById(R.id.asrApiKey)
        asrBaseUrl = findViewById(R.id.asrBaseUrl)
        asrModel = findViewById(R.id.asrModel)

        // LLM
        llmApiKey = findViewById(R.id.llmApiKey)
        llmBaseUrl = findViewById(R.id.llmBaseUrl)
        llmModel = findViewById(R.id.llmModel)

        // Analysis
        analysisInterval = findViewById(R.id.analysisInterval)
        keywordPrefilter = findViewById(R.id.keywordPrefilter)
        keywordsList = findViewById(R.id.keywordsList)

        // Email
        emailEnabled = findViewById(R.id.emailEnabled)
        smtpServer = findViewById(R.id.smtpServer)
        smtpPort = findViewById(R.id.smtpPort)
        smtpSsl = findViewById(R.id.smtpSsl)
        senderEmail = findViewById(R.id.senderEmail)
        senderPassword = findViewById(R.id.senderPassword)
        recipientEmails = findViewById(R.id.recipientEmails)

        // Other
        addTimestamps = findViewById(R.id.addTimestamps)
        vibrateOnUrgent = findViewById(R.id.vibrateOnUrgent)

        // Buttons
        saveButton = findViewById(R.id.saveButton)
        resetButton = findViewById(R.id.resetButton)
    }

    private fun loadCurrentConfig() {
        val config = prefsManager.loadConfig()

        // ASR
        asrApiKey.setText(config.asrApiKey)
        asrBaseUrl.setText(config.asrBaseUrl)
        asrModel.setText(config.asrModel)

        // LLM
        llmApiKey.setText(config.llmApiKey)
        llmBaseUrl.setText(config.llmBaseUrl)
        llmModel.setText(config.llmModel)

        // Analysis
        analysisInterval.setText(config.analysisIntervalSeconds.toString())
        keywordPrefilter.isChecked = config.enableKeywordPrefilter
        keywordsList.setText(config.urgentKeywords.joinToString(","))

        // Email
        emailEnabled.isChecked = config.emailEnabled
        smtpServer.setText(config.smtpServer)
        smtpPort.setText(config.smtpPort.toString())
        smtpSsl.isChecked = config.smtpSsl
        senderEmail.setText(config.senderEmail)
        senderPassword.setText(config.senderPassword)
        recipientEmails.setText(config.recipientEmails.joinToString(";"))

        // Other
        addTimestamps.isChecked = config.addTimestamps
        vibrateOnUrgent.isChecked = config.vibrateOnUrgent
    }

    private fun saveConfig() {
        // 解析收件邮箱
        val recipients = recipientEmails.text.toString()
            .split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        // 解析关键词
        val keywords = keywordsList.text.toString()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        // 解析间隔
        val interval = analysisInterval.text.toString().toIntOrNull() ?: 10

        val config = AppConfig(
            asrApiKey = asrApiKey.text.toString().trim(),
            asrBaseUrl = asrBaseUrl.text.toString().trim(),
            asrModel = asrModel.text.toString().trim(),

            llmApiKey = llmApiKey.text.toString().trim(),
            llmBaseUrl = llmBaseUrl.text.toString().trim(),
            llmModel = llmModel.text.toString().trim(),

            analysisIntervalSeconds = interval,
            enableKeywordPrefilter = keywordPrefilter.isChecked,
            urgentKeywords = keywords,

            emailEnabled = emailEnabled.isChecked,
            smtpServer = smtpServer.text.toString().trim(),
            smtpPort = smtpPort.text.toString().toIntOrNull() ?: 465,
            smtpSsl = smtpSsl.isChecked,
            senderEmail = senderEmail.text.toString().trim(),
            senderPassword = senderPassword.text.toString().trim(),
            recipientEmails = recipients,

            addTimestamps = addTimestamps.isChecked,
            vibrateOnUrgent = vibrateOnUrgent.isChecked,
        )

        prefsManager.saveConfig(config)
        Toast.makeText(this, "配置已保存", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun resetConfig() {
        val defaultConfig = AppConfig()
        prefsManager.saveConfig(defaultConfig)
        loadCurrentConfig()
        Toast.makeText(this, "已恢复默认配置", Toast.LENGTH_SHORT).show()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
