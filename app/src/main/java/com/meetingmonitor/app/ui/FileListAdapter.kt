package com.meetingmonitor.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.meetingmonitor.app.R
import com.meetingmonitor.app.model.FileItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 文件列表适配器 - 支持多选模式
 */
class FileListAdapter(
    private val onItemClick: (FileItem) -> Unit,
    private val onShare: (FileItem) -> Unit,
    private val onDelete: (FileItem) -> Unit,
    private val onRename: (FileItem) -> Unit,
    private val onSelectionChanged: (Int) -> Unit  // 选中数量变化回调
) : ListAdapter<FileItem, FileListAdapter.ViewHolder>(DiffCallback()) {

    var isMultiSelectMode = false
        private set

    private val selectedItems = mutableSetOf<String>()  // 存储 path

    class DiffCallback : DiffUtil.ItemCallback<FileItem>() {
        override fun areItemsTheSame(old: FileItem, new: FileItem): Boolean =
            old.path == new.path
        override fun areContentsTheSame(old: FileItem, new: FileItem): Boolean =
            old == new
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val checkBox: CheckBox = view.findViewById(R.id.selectCheckBox)
        val icon: TextView = view.findViewById(R.id.fileIcon)
        val name: TextView = view.findViewById(R.id.fileName)
        val info: TextView = view.findViewById(R.id.fileInfo)
        val moreBtn: ImageButton = view.findViewById(R.id.moreButton)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.list_item_file, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)

        holder.icon.text = item.iconText
        holder.name.text = item.name

        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            .format(Date(item.lastModified))
        holder.info.text = "$dateStr  ${item.sizeText}"

        // 多选模式
        if (isMultiSelectMode) {
            holder.checkBox.visibility = View.VISIBLE
            holder.checkBox.isChecked = selectedItems.contains(item.path)
            holder.moreBtn.visibility = View.GONE

            // 点击切换选中
            holder.itemView.setOnClickListener {
                toggleSelection(item)
                notifyItemChanged(position)
            }
        } else {
            holder.checkBox.visibility = View.GONE

            // 受保护的目录隐藏更多按钮
            if (item.isProtected && item.isDirectory) {
                holder.moreBtn.visibility = View.GONE
            } else {
                holder.moreBtn.visibility = View.VISIBLE
            }

            // 点击：目录进入
            holder.itemView.setOnClickListener {
                if (item.isDirectory) onItemClick(item)
            }

            // 更多按钮菜单
            holder.moreBtn.setOnClickListener { anchor ->
                val popup = PopupMenu(anchor.context, anchor)
                if (!item.isDirectory) {
                    popup.menu.add(0, 1, 0, "📤 分享")
                }
                if (!item.isProtected) {
                    popup.menu.add(0, 2, 1, "✏️ 重命名")
                    popup.menu.add(0, 3, 2, "🗑️ 删除")
                }
                popup.setOnMenuItemClickListener { menuItem ->
                    when (menuItem.itemId) {
                        1 -> onShare(item)
                        2 -> onRename(item)
                        3 -> onDelete(item)
                    }
                    true
                }
                popup.show()
            }
        }

        // 长按：进入/退出多选模式
        holder.itemView.setOnLongClickListener {
            if (!isMultiSelectMode) {
                enterMultiSelect()
                toggleSelection(item)
                notifyDataSetChanged()
            }
            true
        }
    }

    /**
     * 进入多选模式
     */
    fun enterMultiSelect() {
        isMultiSelectMode = true
        selectedItems.clear()
        onSelectionChanged(0)
    }

    /**
     * 退出多选模式
     */
    fun exitMultiSelect() {
        isMultiSelectMode = false
        selectedItems.clear()
        onSelectionChanged(0)
        notifyDataSetChanged()
    }

    /**
     * 切换选中状态
     */
    private fun toggleSelection(item: FileItem) {
        if (selectedItems.contains(item.path)) {
            selectedItems.remove(item.path)
        } else {
            selectedItems.add(item.path)
        }
        onSelectionChanged(selectedItems.size)
    }

    /**
     * 全选
     */
    fun selectAll() {
        selectedItems.clear()
        for (i in 0 until itemCount) {
            selectedItems.add(getItem(i).path)
        }
        onSelectionChanged(selectedItems.size)
        notifyDataSetChanged()
    }

    /**
     * 获取选中的文件路径列表
     */
    fun getSelectedPaths(): List<String> = selectedItems.toList()

    /**
     * 获取选中数量
     */
    fun getSelectedCount(): Int = selectedItems.size
}
