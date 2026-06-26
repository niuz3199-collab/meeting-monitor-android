package com.meetingmonitor.app.util

import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * WAV文件写入工具
 * 对应Python版audio_recorder.py的录音保存逻辑
 */
class WavWriter(private val sampleRate: Int = 16000) {

    companion object {
        private const val TAG = "WavWriter"
        private const val CHANNELS = 1
        private const val BITS_PER_SAMPLE = 16
    }

    /**
     * 将PCM数据写入WAV文件（一次写入，适合紧急片段）
     */
    fun writeWav(file: File, pcmData: ByteArray): Boolean {
        return try {
            FileOutputStream(file).use { fos ->
                val header = createWavHeader(pcmData.size)
                fos.write(header)
                fos.write(pcmData)
            }
            Log.d(TAG, "WAV写入: ${file.name}, ${pcmData.size} bytes")
            true
        } catch (e: Exception) {
            Log.e(TAG, "WAV写入失败: ${e.message}")
            false
        }
    }

    /**
     * 创建流式WAV写入器（适合完整录音，分段追加）
     */
    fun createStreamingWriter(file: File): StreamingWavWriter {
        return StreamingWavWriter(file, sampleRate)
    }

    /**
     * 创建WAV文件头（44字节）
     */
    private fun createWavHeader(dataSize: Int): ByteArray {
        val byteRate = sampleRate * CHANNELS * BITS_PER_SAMPLE / 8
        val blockAlign = CHANNELS * BITS_PER_SAMPLE / 8
        val totalSize = 36 + dataSize

        val buffer = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        // RIFF头
        buffer.put("RIFF".toByteArray())
        buffer.putInt(totalSize)
        buffer.put("WAVE".toByteArray())
        // fmt子块
        buffer.put("fmt ".toByteArray())
        buffer.putInt(16)                   // 子块大小
        buffer.putShort(1)                  // PCM格式
        buffer.putShort(CHANNELS.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(byteRate)
        buffer.putShort(blockAlign.toShort())
        buffer.putShort(BITS_PER_SAMPLE.toShort())
        // data子块
        buffer.put("data".toByteArray())
        buffer.putInt(dataSize)

        return buffer.array()
    }

    /**
     * 流式WAV写入器 - 先写占位头，追加数据，最后修正头部
     */
    class StreamingWavWriter(private val file: File, private val sampleRate: Int) {
        private var outputStream: FileOutputStream? = null
        private var totalBytes = 0
        private var isOpen = false

        fun open(): Boolean {
            return try {
                outputStream = FileOutputStream(file)
                // 先写44字节占位头
                outputStream?.write(ByteArray(44))
                isOpen = true
                true
            } catch (e: Exception) {
                Log.e(TAG, "打开WAV失败: ${e.message}")
                false
            }
        }

        fun writeChunk(pcmData: ByteArray) {
            if (!isOpen) return
            try {
                outputStream?.write(pcmData)
                totalBytes += pcmData.size
            } catch (e: Exception) {
                Log.e(TAG, "写入音频失败: ${e.message}")
            }
        }

        fun close() {
            if (!isOpen) return
            try {
                outputStream?.flush()
                outputStream?.close()

                // 回去修正WAV头部
                RandomAccessFile(file, "rw").use { raf ->
                    raf.seek(0)
                    val header = createHeader(totalBytes)
                    raf.write(header)
                }
                isOpen = false
                Log.d(TAG, "WAV完成: ${file.name}, $totalBytes bytes")
            } catch (e: Exception) {
                Log.e(TAG, "关闭WAV失败: ${e.message}")
            }
        }

        private fun createHeader(dataSize: Int): ByteArray {
            val byteRate = sampleRate * 1 * 16 / 8
            val totalSize = 36 + dataSize
            val buffer = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            buffer.put("RIFF".toByteArray())
            buffer.putInt(totalSize)
            buffer.put("WAVE".toByteArray())
            buffer.put("fmt ".toByteArray())
            buffer.putInt(16)
            buffer.putShort(1)
            buffer.putShort(1)
            buffer.putInt(sampleRate)
            buffer.putInt(byteRate)
            buffer.putShort(2)
            buffer.putShort(16)
            buffer.put("data".toByteArray())
            buffer.putInt(dataSize)
            return buffer.array()
        }
    }
}
