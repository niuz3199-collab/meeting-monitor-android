package com.meetingmonitor.app.util

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlin.math.abs
import kotlin.math.max

/**
 * 音频录制工具 - 使用AudioRecord API捕获麦克风音频
 * 对应Python版的audio_capture.py，但改为麦克风输入（非系统音频）
 */
class AudioRecorder {

    companion object {
        private const val TAG = "AudioRecorder"
        const val SAMPLE_RATE = 16000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    }

    private var audioRecord: AudioRecord? = null
    private var isRecording = false
    private val bufferLock = Object()

    /**
     * 初始化并开始录音
     * @return true=成功，false=失败
     */
    fun start(): Boolean {
        if (isRecording) {
            Log.w(TAG, "已在录音中")
            return true
        }

        try {
            val bufferSize = max(
                AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT),
                SAMPLE_RATE * 2  // 至少1秒的缓冲
            )

            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord初始化失败")
                audioRecord?.release()
                audioRecord = null
                return false
            }

            audioRecord?.startRecording()
            isRecording = true
            Log.i(TAG, "开始录音: ${SAMPLE_RATE}Hz, mono, 16-bit")
            return true

        } catch (e: SecurityException) {
            Log.e(TAG, "缺少录音权限: ${e.message}")
            return false
        } catch (e: Exception) {
            Log.e(TAG, "启动录音失败: ${e.message}")
            return false
        }
    }

    /**
     * 读取指定秒数的音频数据（阻塞调用）
     * @param seconds 要读取的秒数
     * @return PCM 16-bit mono 音频数据，失败返回null
     */
    fun readChunk(seconds: Int): ByteArray? {
        val recorder = audioRecord ?: return null
        if (!isRecording) return null

        // 每个采样2字节(16-bit)，单声道
        val totalSamples = SAMPLE_RATE * seconds
        val totalBytes = totalSamples * 2
        val audioData = ByteArray(totalBytes)
        var bytesRead = 0

        synchronized(bufferLock) {
            while (bytesRead < totalBytes && isRecording) {
                val remaining = totalBytes - bytesRead
                val read = recorder.read(audioData, bytesRead, remaining)
                if (read > 0) {
                    bytesRead += read
                } else if (read < 0) {
                    Log.e(TAG, "AudioRecord.read返回错误: $read")
                    return null
                }
            }
        }

        if (!isRecording) return null

        // 计算峰值（用于调试）
        val peak = calculatePeak(audioData, bytesRead)
        Log.d(TAG, "读取 ${seconds}s: $bytesRead bytes, peak=$peak")

        return if (bytesRead == totalBytes) audioData else audioData.copyOf(bytesRead)
    }

    /**
     * 计算音频峰值
     */
    private fun calculatePeak(data: ByteArray, length: Int): Int {
        var peak = 0
        var i = 0
        while (i < length - 1) {
            val sample = (data[i].toInt() and 0xFF) or (data[i + 1].toInt() shl 8)
            peak = max(peak, abs((sample.toShort()).toInt()))
            i += 2
        }
        return peak
    }

    /**
     * 停止录音 - 立即中断阻塞的read
     */
    fun stop() {
        isRecording = false

        // 先停止AudioRecord，这会中断阻塞中的read()调用
        audioRecord?.let {
            try {
                it.stop()
            } catch (e: Exception) {
                Log.e(TAG, "停止AudioRecord异常: ${e.message}")
            }
        }

        synchronized(bufferLock) {
            audioRecord?.let {
                try {
                    it.release()
                } catch (e: Exception) {
                    Log.e(TAG, "释放AudioRecord异常: ${e.message}")
                }
            }
            audioRecord = null
        }
        Log.i(TAG, "录音已停止")
    }

    /**
     * 是否正在录音
     */
    fun isActive(): Boolean = isRecording
}
