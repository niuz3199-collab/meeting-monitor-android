package com.meetingmonitor.app.model

import java.io.File

/**
 * 文件管理器中的文件条目
 */
data class FileItem(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long = 0,
    val lastModified: Long = 0,
    val childCount: Int = 0,
    val isProtected: Boolean = false,
    var isSelected: Boolean = false  // 多选模式下的选中状态
) {
    val sizeText: String
        get() = when {
            isDirectory -> if (childCount > 0) "$childCount 个项目" else "空"
            size < 1024 -> "$size B"
            size < 1024 * 1024 -> "${size / 1024} KB"
            else -> "${"%.1f".format(size / 1024.0 / 1024.0)} MB"
        }

    val iconText: String
        get() = when {
            isDirectory -> "📁"
            name.endsWith(".wav") -> "🎵"
            name.endsWith(".txt") -> "📝"
            else -> "📄"
        }

    val file: File get() = File(path)
}
