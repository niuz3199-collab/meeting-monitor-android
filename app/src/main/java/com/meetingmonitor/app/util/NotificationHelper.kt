package com.meetingmonitor.app.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import com.meetingmonitor.app.MainActivity
import com.meetingmonitor.app.R

/**
 * 通知管理工具 - 创建和管理所有通知渠道
 */
class NotificationHelper(private val context: Context) {

    companion object {
        // 监控状态通知（常驻，低优先级）
        const val CHANNEL_SERVICE = "monitor_service"
        const val NOTIFICATION_ID_SERVICE = 1001

        // 紧急警报通知（高优先级，声音+振动）
        const val CHANNEL_ALERT = "urgent_alert"
        const val NOTIFICATION_ID_ALERT = 2001
    }

    init {
        createChannels()
    }

    private fun createChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // 监控服务通道（低优先级，不发声）
        val serviceChannel = NotificationChannel(
            CHANNEL_SERVICE,
            "监控服务状态",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "显示监控服务运行状态"
            setShowBadge(false)
        }
        manager.createNotificationChannel(serviceChannel)

        // 紧急警报通道（高优先级，声音+振动+横幅）
        val alertChannel = NotificationChannel(
            CHANNEL_ALERT,
            "紧急警报",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "课堂紧急情况警报"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 500)
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(alertChannel)
    }

    /**
     * 创建前台服务的常驻通知
     */
    fun buildServiceNotification(
        title: String = "课堂监控运行中",
        text: String = "正在监听课堂音频..."
    ): Notification {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    /**
     * 更新前台服务通知的文本
     */
    fun updateServiceNotification(text: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = buildServiceNotification(text = text)
        manager.notify(NOTIFICATION_ID_SERVICE, notification)
    }

    /**
     * 发送紧急警报通知
     */
    fun sendAlertNotification(reason: String, transcriptText: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setContentTitle("⚠ 紧急警报！")
            .setContentText(reason)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("原因：$reason\n\n转写内容：$transcriptText")
            )
            .setSmallIcon(R.drawable.ic_alert)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setFullScreenIntent(pendingIntent, true)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID_ALERT, notification)

        // 振动
        vibrate()
    }

    /**
     * 触发振动
     */
    private fun vibrate() {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        vibrator?.let {
            val pattern = longArrayOf(0, 500, 200, 500, 200, 500)
            it.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }
}
