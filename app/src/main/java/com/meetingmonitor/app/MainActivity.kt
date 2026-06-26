package com.meetingmonitor.app

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.widget.Button
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.meetingmonitor.app.service.MonitorService
import com.meetingmonitor.app.ui.MainViewModel
import com.meetingmonitor.app.ui.SettingsActivity
import com.meetingmonitor.app.ui.TranscriptAdapter

/**
 * 主界面 - 对应Python版的alert_window + main.py的GUI部分
 *
 * 布局结构：
 * - 顶部状态栏（绿色=正常，红色=紧急）
 * - 实时转写内容区域
 * - 紧急原因显示
 * - 报警日志区域
 * - 控制按钮
 */
class MainActivity : AppCompatActivity() {

    private lateinit var viewModel: MainViewModel
    private lateinit var transcriptAdapter: TranscriptAdapter

    // UI元素
    private lateinit var statusBanner: TextView
    private lateinit var statusLabel: TextView
    private lateinit var transcriptRecycler: RecyclerView
    private lateinit var urgentReasonText: TextView
    private lateinit var alertLogText: TextView
    private lateinit var startButton: Button
    private lateinit var stopButton: Button
    private lateinit var settingsButton: Button
    private lateinit var fileManagerButton: Button
    private lateinit var stopProgressBar: ProgressBar

    // 服务绑定
    private var monitorService: MonitorService? = null
    private var serviceBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as MonitorService.LocalBinder
            monitorService = localBinder.getService()
            serviceBound = true
            observeService()
            // 立即同步当前状态
            monitorService?.let { svc ->
                svc.isRunning.value?.let { updateRunningState(it) }
                svc.statusText.value?.let { statusLabel.text = it }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            monitorService = null
            serviceBound = false
        }
    }

    // 权限请求
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val audioGranted = permissions[Manifest.permission.RECORD_AUDIO] == true
        if (audioGranted) {
            startMonitorService()
        } else {
            statusLabel.text = "需要麦克风权限才能运行"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        initViews()
        setupRecyclerView()
        setupButtons()
        observeViewModel()
    }

    private fun initViews() {
        statusBanner = findViewById(R.id.statusBanner)
        statusLabel = findViewById(R.id.statusLabel)
        transcriptRecycler = findViewById(R.id.transcriptRecycler)
        urgentReasonText = findViewById(R.id.urgentReasonText)
        alertLogText = findViewById(R.id.alertLogText)
        startButton = findViewById(R.id.startButton)
        stopButton = findViewById(R.id.stopButton)
        settingsButton = findViewById(R.id.settingsButton)
        fileManagerButton = findViewById(R.id.fileManagerButton)
        stopProgressBar = findViewById(R.id.stopProgressBar)
    }

    private fun setupRecyclerView() {
        transcriptAdapter = TranscriptAdapter(showTimestamps = true)
        transcriptRecycler.apply {
            layoutManager = LinearLayoutManager(this@MainActivity).apply {
                stackFromEnd = true  // 从底部开始堆叠，新内容在下方
            }
            adapter = transcriptAdapter
        }
    }

    private fun setupButtons() {
        startButton.setOnClickListener {
            // 检查是否已配置ASR API Key
            val prefsManager = com.meetingmonitor.app.util.PrefsManager(this)
            val config = prefsManager.loadConfig()
            if (config.asrApiKey.isBlank()) {
                AlertDialog.Builder(this)
                    .setTitle("未配置API Key")
                    .setMessage("请先到「设置」页面填写 ASR API Key 和 LLM API Key，否则无法使用转写和分析功能。")
                    .setPositiveButton("去设置") { _, _ ->
                        startActivity(Intent(this, SettingsActivity::class.java))
                    }
                    .setNegativeButton("取消", null)
                    .show()
                return@setOnClickListener
            }
            checkPermissionsAndStart()
        }

        stopButton.setOnClickListener {
            monitorService?.stopMonitoring()
            // 显示停止中状态
            stopButton.isEnabled = false
            stopButton.text = "停止中..."
            stopProgressBar.visibility = android.view.View.VISIBLE
        }

        settingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        fileManagerButton.setOnClickListener {
            startActivity(Intent(this, com.meetingmonitor.app.ui.FileManagerActivity::class.java))
        }
    }

    /**
     * 检查权限并启动
     */
    private fun checkPermissionsAndStart() {
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)

        // Android 13+ 需要通知权限
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val allGranted = permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }

        if (allGranted) {
            startMonitorService()
        } else {
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }

    /**
     * 启动监控服务
     */
    private fun startMonitorService() {
        val intent = Intent(this, MonitorService::class.java).apply {
            action = MonitorService.ACTION_START
        }
        startForegroundService(intent)

        // 绑定服务以获取LiveData
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    /**
     * 观察服务的LiveData
     */
    private fun observeService() {
        val service = monitorService ?: return

        service.isRunning.observe(this) { running ->
            updateRunningState(running)
        }

        service.statusText.observe(this) { text ->
            statusLabel.text = text
        }

        service.transcriptHistory.observe(this) { entries ->
            transcriptAdapter.submitList(entries)
            // 自动滚动到底部
            if (entries.isNotEmpty()) {
                transcriptRecycler.smoothScrollToPosition(entries.size - 1)
            }
        }

        service.isUrgent.observe(this) { urgent ->
            updateUrgentStyle(urgent)
        }

        service.urgentReason.observe(this) { reason ->
            urgentReasonText.text = if (reason.isNotEmpty()) "原因: $reason" else ""
        }

        service.alertLog.observe(this) { logs ->
            alertLogText.text = logs.joinToString("\n")
            // 滚动到底部
            alertLogText.post {
                val scrollView = alertLogText.parent as? ScrollView
                scrollView?.fullScroll(ScrollView.FOCUS_DOWN)
            }
        }
    }

    /**
     * 观察ViewModel（配置变化等）
     */
    private fun observeViewModel() {
        viewModel.isRunning.observe(this) { running ->
            updateRunningState(running)
        }
    }

    /**
     * 更新运行状态UI
     */
    private fun updateRunningState(running: Boolean) {
        startButton.isEnabled = !running
        stopButton.isEnabled = running
        settingsButton.isEnabled = !running
        fileManagerButton.isEnabled = !running

        if (running) {
            statusBanner.setBackgroundColor(0xFF4CAF50.toInt())
            statusBanner.text = "✓ 正常监控中"
            stopButton.text = "■ 停止"
            stopProgressBar.visibility = android.view.View.GONE
        } else {
            stopButton.text = "■ 停止"
            stopProgressBar.visibility = android.view.View.GONE
            statusBanner.setBackgroundColor(0xFF4CAF50.toInt())
            statusBanner.text = "✓ 未运行"
            statusLabel.text = "点击「开始监控」启动"
        }
    }

    /**
     * 更新紧急状态样式
     */
    private fun updateUrgentStyle(urgent: Boolean) {
        if (urgent) {
            statusBanner.setBackgroundColor(0xFFD32F2F.toInt())
            statusBanner.text = "⚠ 紧急情况！请立即处理！"
            window.decorView.setBackgroundColor(0xFFFF0000.toInt())
        } else {
            statusBanner.setBackgroundColor(0xFF4CAF50.toInt())
            statusBanner.text = "✓ 正常监控中"
            window.decorView.setBackgroundColor(0xFFFFFFFF.toInt())
        }
    }

    override fun onResume() {
        super.onResume()
        // 从设置页返回时重新加载配置
        viewModel.reloadConfig()

        // 如果服务已在运行，重新绑定
        if (!serviceBound) {
            val intent = Intent(this, MonitorService::class.java)
            bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (serviceBound) {
            unbindService(serviceConnection)
            serviceBound = false
        }
    }
}
