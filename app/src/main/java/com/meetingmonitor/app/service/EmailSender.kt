package com.meetingmonitor.app.service

import android.util.Log
import com.meetingmonitor.app.model.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Properties
import javax.activation.DataHandler
import javax.activation.FileDataSource
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart

/**
 * 邮件发送模块 - 支持紧急音频片段附件
 * 对应Python版的email_notifier.py
 */
class EmailSender(private val config: AppConfig) {

    companion object {
        private const val TAG = "EmailSender"
    }

    /**
     * 发送紧急警报邮件（带音频附件）
     * @param reason 紧急原因
     * @param transcriptText 近期转写文本
     * @param audioClipPath 紧急音频片段路径（可选）
     */
    suspend fun sendUrgent(
        reason: String,
        transcriptText: String,
        audioClipPath: String? = null
    ) {
        if (!config.emailEnabled) return
        if (config.senderEmail.isBlank() || config.recipientEmails.isEmpty()) {
            Log.w(TAG, "邮件配置不完整，跳过发送")
            return
        }

        withContext(Dispatchers.IO) {
            try {
                val props = Properties().apply {
                    put("mail.smtp.host", config.smtpServer)
                    put("mail.smtp.port", config.smtpPort.toString())
                    put("mail.smtp.auth", "true")
                    if (config.smtpSsl) {
                        put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory")
                        put("mail.smtp.socketFactory.port", config.smtpPort.toString())
                        put("mail.smtp.socketFactory.fallback", "false")
                    }
                }

                val session = Session.getInstance(props, object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication {
                        return PasswordAuthentication(config.senderEmail, config.senderPassword)
                    }
                })

                val now = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                    .format(java.util.Date())

                for (recipient in config.recipientEmails) {
                    try {
                        val message = MimeMessage(session).apply {
                            setFrom(InternetAddress(config.senderEmail))
                            setRecipients(Message.RecipientType.TO, InternetAddress.parse(recipient))
                            subject = "[紧急警报] $reason ($now)"

                            // 构建带附件的邮件
                            val multipart = MimeMultipart()

                            // 邮件正文
                            val textPart = MimeBodyPart().apply {
                                setText(
                                    "紧急警报\n" +
                                    "时间: $now\n" +
                                    "原因: $reason\n" +
                                    "---\n" +
                                    "转写原文（近20秒）:\n" +
                                    transcriptText,
                                    "UTF-8"
                                )
                            }
                            multipart.addBodyPart(textPart)

                            // 音频附件（如果有）
                            if (audioClipPath != null) {
                                val clipFile = File(audioClipPath)
                                if (clipFile.exists()) {
                                    val attachmentPart = MimeBodyPart().apply {
                                        dataHandler = DataHandler(FileDataSource(clipFile))
                                        fileName = clipFile.name
                                    }
                                    multipart.addBodyPart(attachmentPart)
                                    Log.d(TAG, "附件: ${clipFile.name} (${clipFile.length()} bytes)")
                                }
                            }

                            setContent(multipart)
                        }

                        Transport.send(message)
                        Log.i(TAG, "发送成功: -> $recipient")
                    } catch (e: Exception) {
                        Log.e(TAG, "发送到 $recipient 失败: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "邮件发送失败: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }
}
