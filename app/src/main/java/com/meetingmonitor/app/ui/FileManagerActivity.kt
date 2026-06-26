package com.meetingmonitor.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.meetingmonitor.app.R
import com.meetingmonitor.app.model.FileItem
import java.io.File
import java.util.Stack

/**
 * 文件管理页面 - 浏览、分享、删除、重命名，支持多选批量删除
 */
class FileManagerActivity : AppCompatActivity() {

    private lateinit var fileList: RecyclerView
    private lateinit var emptyText: TextView
    private lateinit var pathLabel: TextView
    private lateinit var backButton: ImageButton
    private lateinit var multiSelectBar: LinearLayout
    private lateinit var selectCountLabel: TextView
    private lateinit var adapter: FileListAdapter

    private val navStack = Stack<File>()
    private var currentDir: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_file_manager)

        fileList = findViewById(R.id.fileList)
        emptyText = findViewById(R.id.emptyText)
        pathLabel = findViewById(R.id.pathLabel)
        backButton = findViewById(R.id.backButton)
        multiSelectBar = findViewById(R.id.multiSelectBar)
        selectCountLabel = findViewById(R.id.selectCountLabel)

        adapter = FileListAdapter(
            onItemClick = { item -> navigateInto(item) },
            onShare = { item -> shareFile(item) },
            onDelete = { item -> deleteFile(item) },
            onRename = { item -> renameFile(item) },
            onSelectionChanged = { count -> updateSelectionUI(count) }
        )
        fileList.layoutManager = LinearLayoutManager(this)
        fileList.adapter = adapter

        backButton.setOnClickListener {
            if (adapter.isMultiSelectMode) {
                adapter.exitMultiSelect()
            } else {
                navigateBack()
            }
        }

        // 多选操作按钮
        findViewById<Button>(R.id.selectAllButton).setOnClickListener {
            adapter.selectAll()
        }
        findViewById<Button>(R.id.deleteSelectedButton).setOnClickListener {
            deleteSelected()
        }
        findViewById<Button>(R.id.cancelSelectButton).setOnClickListener {
            adapter.exitMultiSelect()
        }

        // 从根目录开始
        val rootDir = getExternalFilesDir(null)
        if (rootDir != null) {
            navStack.push(rootDir)
            showDirectory(rootDir)
        }
    }

    /**
     * 更新多选模式UI
     */
    private fun updateSelectionUI(count: Int) {
        if (adapter.isMultiSelectMode) {
            multiSelectBar.visibility = View.VISIBLE
            selectCountLabel.text = "已选 $count 项"
        } else {
            multiSelectBar.visibility = View.GONE
        }
    }

    /**
     * 显示目录内容
     */
    private fun showDirectory(dir: File) {
        currentDir = dir
        val basePath = getExternalFilesDir(null)?.absolutePath ?: ""
        val relativePath = dir.absolutePath.removePrefix(basePath).ifEmpty { "/" }
        pathLabel.text = relativePath

        val isRoot = navStack.size <= 1
        val files = dir.listFiles()?.toList() ?: emptyList()
        val items = files.sortedByDescending { it.lastModified() }.map { file ->
            if (file.isDirectory) {
                val childCount = file.listFiles()?.size ?: 0
                FileItem(
                    name = file.name,
                    path = file.absolutePath,
                    isDirectory = true,
                    lastModified = file.lastModified(),
                    childCount = childCount,
                    isProtected = isRoot
                )
            } else {
                FileItem(
                    name = file.name,
                    path = file.absolutePath,
                    isDirectory = false,
                    size = file.length(),
                    lastModified = file.lastModified()
                )
            }
        }

        adapter.submitList(items)

        if (items.isEmpty()) {
            fileList.visibility = View.GONE
            emptyText.visibility = View.VISIBLE
        } else {
            fileList.visibility = View.VISIBLE
            emptyText.visibility = View.GONE
        }
    }

    private fun navigateInto(item: FileItem) {
        if (!item.isDirectory) return
        navStack.push(File(item.path))
        showDirectory(File(item.path))
    }

    private fun navigateBack() {
        if (navStack.size <= 1) {
            finish()
            return
        }
        navStack.pop()
        showDirectory(navStack.peek())
    }

    override fun onBackPressed() {
        if (adapter.isMultiSelectMode) {
            adapter.exitMultiSelect()
        } else {
            navigateBack()
        }
    }

    /**
     * 分享文件
     */
    private fun shareFile(item: FileItem) {
        try {
            val file = File(item.path)
            if (!file.exists()) {
                Toast.makeText(this, "文件不存在", Toast.LENGTH_SHORT).show()
                return
            }

            val uri: Uri = FileProvider.getUriForFile(
                this, "${packageName}.fileprovider", file
            )

            val mimeType = when {
                item.name.endsWith(".wav") -> "audio/wav"
                item.name.endsWith(".txt") -> "text/plain"
                else -> "*/*"
            }

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, item.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "分享文件"))
        } catch (e: Exception) {
            Toast.makeText(this, "分享失败: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * 删除单个文件
     */
    private fun deleteFile(item: FileItem) {
        AlertDialog.Builder(this)
            .setTitle("确认删除")
            .setMessage("确定要删除「${item.name}」吗？${if (item.isDirectory) "会删除目录下所有文件！" else ""}")
            .setPositiveButton("删除") { _, _ ->
                val file = File(item.path)
                val success = if (item.isDirectory) file.deleteRecursively() else file.delete()
                if (success) {
                    Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show()
                    currentDir?.let { showDirectory(it) }
                } else {
                    Toast.makeText(this, "删除失败", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 批量删除选中文件
     */
    private fun deleteSelected() {
        val paths = adapter.getSelectedPaths()
        if (paths.isEmpty()) {
            Toast.makeText(this, "请先选择文件", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("确认删除")
            .setMessage("确定要删除选中的 ${paths.size} 个项目吗？")
            .setPositiveButton("删除") { _, _ ->
                var successCount = 0
                for (path in paths) {
                    val file = File(path)
                    if (file.exists()) {
                        val success = if (file.isDirectory) file.deleteRecursively() else file.delete()
                        if (success) successCount++
                    }
                }
                Toast.makeText(this, "已删除 $successCount 个项目", Toast.LENGTH_SHORT).show()
                adapter.exitMultiSelect()
                currentDir?.let { showDirectory(it) }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 重命名文件
     */
    private fun renameFile(item: FileItem) {
        val editText = EditText(this).apply {
            setText(item.name)
            setSelection(0, item.name.length)
            setPadding(48, 32, 48, 32)
        }

        AlertDialog.Builder(this)
            .setTitle("重命名")
            .setView(editText)
            .setPositiveButton("确定") { _, _ ->
                val newName = editText.text.toString().trim()
                if (newName.isEmpty() || newName == item.name) return@setPositiveButton

                val oldFile = File(item.path)
                val newFile = File(oldFile.parent, newName)

                if (newFile.exists()) {
                    Toast.makeText(this, "同名文件已存在", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                if (oldFile.renameTo(newFile)) {
                    Toast.makeText(this, "已重命名", Toast.LENGTH_SHORT).show()
                    currentDir?.let { showDirectory(it) }
                } else {
                    Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
