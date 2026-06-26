package com.meetingmonitor.app.service

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.meetingmonitor.app.api.AsrClient
import com.meetingmonitor.app.api.LlmClient
import com.meetingmonitor.app.model.AnalysisResult
import com.meetingmonitor.app.model.AppConfig
import com.meetingmonitor.app.model.TranscriptEntry
import com.meetingmonitor.app.util.AudioRecorder
import com.meetingmonitor.app.util.NotificationHelper
import com.meetingmonitor.app.util.PrefsManager
import com.meetingmonitor.app.util.WavWriter
import kotlinx.coroutines.*
import java.io.File
import java.io.OutputStreamWriter
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 监控前台服务 - 核心服务，管理录音→转写→分析的完整循环
 * 三级存储：转写记录 + 完整录音 + 紧急音频片段
 */
class MonitorService : Service() {

    companion object {
        private const val TAG = "MonitorService"
        const val ACTION_START = "com.meetingmonitor.START"
        const val ACTION_STOP = "com.meetingmonitor.STOP"
    }

    inner class LocalBinder : Binder() {
        fun getService(): MonitorService = this@MonitorService
    }

    private val binder = LocalBinder()

    // 组件
    private lateinit var audioRecorder: AudioRecorder
    private lateinit var notificationHelper: NotificationHelper
    private lateinit var emailSender: EmailSender
    private lateinit var wavWriter: WavWriter
    private var asrClient: AsrClient? = null
    private var llmClient: LlmClient? = null
    private var config: AppConfig = AppConfig()

    // 协程
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null

    // WakeLock
    private var wakeLock: PowerManager.WakeLock? = null

    // 状态
    private var isMonitoring = false
    private var startTime: Date? = null
    private var transcriptFile: File? = null

    // 录音文件
    private var sessionWavWriter: WavWriter.StreamingWavWriter? = null
    private var urgentDir: File? = null
    private var urgentClipCount = 0

    // LiveData
    private val _isRunning = MutableLiveData(false)
    val isRunning: LiveData<Boolean> = _isRunning

    private val _statusText = MutableLiveData("未运行")
    val statusText: LiveData<String> = _statusText

    private val _transcriptHistory = MutableLiveData<List<TranscriptEntry>>(emptyList())
    val transcriptHistory: LiveData<List<TranscriptEntry>> = _transcriptHistory

    private val _latestTranscript = MutableLiveData("")
    val latestTranscript: LiveData<String> = _latestTranscript

    private val _alertLog = MutableLiveData<List<String>>(emptyList())
    val alertLog: LiveData<List<String>> = _alertLog

    private val _isUrgent = MutableLiveData(false)
    val isUrgent: LiveData<Boolean> = _isUrgent

    private val _urgentReason = MutableLiveData("")
    val urgentReason: LiveData<String> = _urgentReason

    // 内部数据
    private val transcriptEntries = mutableListOf<TranscriptEntry>()
    private val alertMessages = mutableListOf<String>()
    private var entryIndex = 0

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        audioRecorder = AudioRecorder()
        notificationHelper = NotificationHelper(this)
        wavWriter = WavWriter(AudioRecorder.SAMPLE_RATE)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startMonitoring()
            ACTION_STOP -> stopMonitoring()
        }
        return START_STICKY
    }

    fun startMonitoring() {
        if (isMonitoring) {
            Log.w(TAG, "已在监控中")
            return
        }

        val prefsManager = PrefsManager(this)
        config = prefsManager.loadConfig()

        if (config.asrApiKey.isBlank()) {
            postStatus("错误: 未配置ASR API Key")
            return
        }

        asrClient = AsrClient(
            apiKey = config.asrApiKey,
            baseUrl = config.asrBaseUrl,
            model = config.asrModel,
            language = config.asrLanguage
        )

        if (config.llmApiKey.isNotBlank()) {
            llmClient = LlmClient(
                apiKey = config.llmApiKey,
                baseUrl = config.llmBaseUrl,
                model = config.llmModel
            )
        }

        emailSender = EmailSender(config)

        val notification = notificationHelper.buildServiceNotification()
        startForeground(NotificationHelper.NOTIFICATION_ID_SERVICE, notification)

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeetingMonitor::Monitor")
        wakeLock?.acquire(4 * 60 * 60 * 1000L)

        if (!audioRecorder.start()) {
            postStatus("错误: 录音启动失败，请检查麦克风权限")
            stopSelf()
            return
        }

        // 创建时间戳和目录
        startTime = Date()
        val timeStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(startTime!!)
        val baseDir = getExternalFilesDir(null)

        // 1. 创建转写记录文件
        createTranscriptFile(timeStr, baseDir)

        // 2. 创建完整录音WAV文件（流式写入）
        val sessionDir = File(baseDir, "录音/$timeStr")
        sessionDir.mkdirs()
        val sessionFile = File(sessionDir, "session.wav")
        sessionWavWriter = wavWriter.createStreamingWriter(sessionFile)
        sessionWavWriter?.open()
        Log.i(TAG, "完整录音: ${sessionFile.absolutePath}")

        // 3. 创建紧急录音目录
        urgentDir = File(baseDir, "紧急录音/$timeStr")
        urgentDir?.mkdirs()
        urgentClipCount = 0

        isMonitoring = true
        _isRunning.postValue(true)
        postStatus("监控中 - 每${config.analysisIntervalSeconds}秒分析一次")
        Log.i(TAG, "监控已启动")

        monitorJob = serviceScope.launch { monitorLoop() }
    }

    fun stopMonitoring() {
        if (!isMonitoring) return

        isMonitoring = false
        _isRunning.postValue(false)
        monitorJob?.cancel()

        audioRecorder.stop()

        // 关闭完整录音文件
        sessionWavWriter?.close()
        sessionWavWriter = null

        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null

        finalizeTranscriptFile()
        postStatus("已停止")
        Log.i(TAG, "监控已停止 - 录音${urgentClipCount}个紧急片段")

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * 核心监控循环
     */
    private suspend fun monitorLoop() {
        val noiseChars = config.noiseChars

        while (isMonitoring) {
            try {
                // 1. 录音N秒
                postStatus("正在录音 ${config.analysisIntervalSeconds}秒...")
                val audioData = audioRecorder.readChunk(config.analysisIntervalSeconds)
                if (audioData == null || audioData.isEmpty()) {
                    Log.w(TAG, "未获取到音频数据")
                    continue
                }

                // 2. 写入完整录音
                sessionWavWriter?.writeChunk(audioData)

                // 3. ASR转写
                postStatus("正在转写...")
                val rawText = asrClient?.transcribe(audioData, AudioRecorder.SAMPLE_RATE) ?: ""
                val text = cleanAsrText(rawText, noiseChars)

                if (text.isEmpty()) {
                    Log.d(TAG, "转写内容为空或为噪声，跳过")
                    continue
                }

                Log.i(TAG, "转写结果: $text")

                // 4. 更新UI
                entryIndex++
                val entry = TranscriptEntry(entryIndex, text)
                synchronized(transcriptEntries) {
                    transcriptEntries.add(entry)
                    _transcriptHistory.postValue(transcriptEntries.toList())
                }
                _latestTranscript.postValue(text)

                // 5. 追加写入转写文件
                appendTranscript(entry)

                // 6. 分析是否紧急
                postStatus("正在分析...")
                val textForAnalysis = getRecentText(2)

                val result = if (config.enableKeywordPrefilter) {
                    val matchedKeyword = llmClient?.checkKeywords(text, config.urgentKeywords) ?: ""
                    if (matchedKeyword.isNotEmpty()) {
                        AnalysisResult.urgent("检测到紧急关键词: $matchedKeyword", text.take(20))
                    } else {
                        llmClient?.analyze(textForAnalysis) ?: AnalysisResult.notUrgent(text.take(20))
                    }
                } else {
                    llmClient?.analyze(textForAnalysis) ?: AnalysisResult.notUrgent(text.take(20))
                }

                // 7. 处理结果
                if (result.urgent) {
                    handleUrgent(result, textForAnalysis, audioData)
                } else {
                    _isUrgent.postValue(false)
                    postStatus("监控中 - 正常: ${result.summary}")
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "监控循环异常: ${e.message}")
                postStatus("出错: ${e.message}")
                delay(2000)
            }
        }
    }

    /**
     * 处理紧急情况 - 保存紧急音频片段 + 发送邮件（带附件）
     */
    private suspend fun handleUrgent(
        result: AnalysisResult,
        transcriptText: String,
        audioData: ByteArray
    ) {
        val reason = result.reason
        Log.w(TAG, "!! 紧急: $reason")

        _isUrgent.postValue(true)
        _urgentReason.postValue(reason)
        postStatus("⚠ 紧急: $reason")

        // 记录报警日志
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        synchronized(alertMessages) {
            alertMessages.add("[$timeStr] 紧急: $reason")
            _alertLog.postValue(alertMessages.toList())
        }

        // 保存紧急音频片段到独立WAV文件
        val clipPath = saveUrgentClip(audioData, reason)
        Log.i(TAG, "紧急片段: $clipPath")

        // 发送系统通知
        notificationHelper.sendAlertNotification(reason, transcriptText)

        // 发送邮件（带紧急音频附件）
        emailSender.sendUrgent(reason, transcriptText, clipPath)
    }

    /**
     * 保存紧急音频片段 - 对应Python版audio_recorder.save_urgent_clip
     */
    private fun saveUrgentClip(audioData: ByteArray, reason: String): String? {
        val dir = urgentDir ?: return null
        try {
            urgentClipCount++

            // 清理文件名（只保留中文、字母、数字、下划线）
            val safeReason = reason.replace(Regex("[^\\u4e00-\\u9fa5a-zA-Z0-9_]"), "_")
                .take(30).trim('_')
                .ifEmpty { "urgent" }

            val timestamp = SimpleDateFormat("HHmmss", Locale.getDefault()).format(Date())
            val filename = "urgent_${urgentClipCount.toString().padStart(3, '0')}_${timestamp}_$safeReason.wav"
            val clipFile = File(dir, filename)

            wavWriter.writeWav(clipFile, audioData)
            Log.i(TAG, "紧急片段已保存: ${clipFile.absolutePath}")
            return clipFile.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "保存紧急片段失败: ${e.message}")
            return null
        }
    }

    // ========== 文本处理 ==========

    private fun cleanAsrText(text: String, noiseChars: List<String>): String {
        if (text.isBlank()) return ""
        val trimmed = text.trim()
        val punctuation = setOf('。', ',', '，', '!', '！', '?', '？', '、', ';', '：',
            ':', '"', '"', '\'', '\'', '（', '）', '(', ')', '【', '】', '[', ']',
            '《', '》', '<', '>', '…', '—', '-', '·', ' ', '\t', '\n')
        val stripped = trimmed.filter { it !in punctuation }
        if (stripped.isEmpty()) return ""
        if (stripped.length == 1 && stripped in noiseChars) return ""
        return trimmed
    }

    private fun getRecentText(count: Int): String {
        synchronized(transcriptEntries) {
            return transcriptEntries.takeLast(count).joinToString("\n") { it.text }
        }
    }

    // ========== 转写文件操作 ==========

    private fun createTranscriptFile(timeStr: String, baseDir: File?) {
        try {
            val dir = File(baseDir, "转写记录")
            if (!dir.exists()) dir.mkdirs()
            transcriptFile = File(dir, "转写记录_$timeStr.txt")

            OutputStreamWriter(FileOutputStream(transcriptFile!!), Charsets.UTF_8).use { writer ->
                val startStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                    .format(startTime!!)
                writer.write("开始时间: $startStr\n")
                writer.write("=".repeat(50) + "\n\n")
            }
            Log.i(TAG, "转写记录: ${transcriptFile?.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "创建转写文件失败: ${e.message}")
        }
    }

    private fun appendTranscript(entry: TranscriptEntry) {
        val file = transcriptFile ?: return
        try {
            OutputStreamWriter(FileOutputStream(file, true), Charsets.UTF_8).use { writer ->
                val line = if (config.addTimestamps) {
                    val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                        .format(Date(entry.timestamp))
                    "[${entry.index}] [$ts] ${entry.text}\n\n"
                } else {
                    "[${entry.index}] ${entry.text}\n\n"
                }
                writer.write(line)
            }
        } catch (e: Exception) {
            Log.e(TAG, "写入转写记录失败: ${e.message}")
        }
    }

    private fun finalizeTranscriptFile() {
        val file = transcriptFile ?: return
        if (!file.exists()) return
        try {
            val content = file.readText(Charsets.UTF_8)
            val endStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val startStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                .format(startTime!!)
            val total = transcriptEntries.size

            OutputStreamWriter(FileOutputStream(file, false), Charsets.UTF_8).use { writer ->
                writer.write("开始时间: $startStr\n")
                writer.write("结束时间: $endStr\n")
                writer.write("共 $total 段\n")
                writer.write("=".repeat(50) + "\n\n")
                writer.write(content)
            }
            Log.i(TAG, "转写记录已保存: ${file.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "保存转写记录失败: ${e.message}")
        }
    }

    // ========== 工具方法 ==========

    private fun postStatus(text: String) {
        _statusText.postValue(text)
        notificationHelper.updateServiceNotification(text)
    }

    override fun onDestroy() {
        super.onDestroy()
        stopMonitoring()
        serviceScope.cancel()
        Log.i(TAG, "服务已销毁")
    }
}
