package com.meetingmonitor.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import com.meetingmonitor.app.model.AnalysisResult
import com.meetingmonitor.app.model.AppConfig
import com.meetingmonitor.app.model.TranscriptEntry
import com.meetingmonitor.app.util.PrefsManager

/**
 * 主界面ViewModel - 管理UI状态，与MonitorService解耦
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsManager = PrefsManager(application)

    // 配置
    private val _config = MutableLiveData(prefsManager.loadConfig())
    val config: LiveData<AppConfig> = _config

    // UI显示状态
    val isRunning = MutableLiveData(false)
    val statusText = MutableLiveData("未运行")
    val transcriptHistory = MutableLiveData<List<TranscriptEntry>>(emptyList())
    val latestTranscript = MutableLiveData("")
    val alertLog = MutableLiveData<List<String>>(emptyList())
    val isUrgent = MutableLiveData(false)
    val urgentReason = MutableLiveData("")

    /**
     * 重新加载配置（从设置页返回时调用）
     */
    fun reloadConfig() {
        _config.value = prefsManager.loadConfig()
    }

    /**
     * 保存配置
     */
    fun saveConfig(config: AppConfig) {
        prefsManager.saveConfig(config)
        _config.value = config
    }
}
