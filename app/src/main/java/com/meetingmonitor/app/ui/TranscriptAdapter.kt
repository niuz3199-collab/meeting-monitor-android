package com.meetingmonitor.app.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.meetingmonitor.app.model.TranscriptEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 转写记录RecyclerView适配器
 */
class TranscriptAdapter(
    private val showTimestamps: Boolean = true
) : ListAdapter<TranscriptEntry, TranscriptAdapter.ViewHolder>(DiffCallback()) {

    class ViewHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)

    class DiffCallback : DiffUtil.ItemCallback<TranscriptEntry>() {
        override fun areItemsTheSame(old: TranscriptEntry, new: TranscriptEntry): Boolean {
            return old.index == new.index
        }

        override fun areContentsTheSame(old: TranscriptEntry, new: TranscriptEntry): Boolean {
            return old == new
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val textView = TextView(parent.context).apply {
            textSize = 14f
            setPadding(8, 4, 8, 4)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        return ViewHolder(textView)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val entry = getItem(position)
        holder.textView.text = if (showTimestamps) {
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                .format(Date(entry.timestamp))
            "[${entry.index}] [$time] ${entry.text}"
        } else {
            "[${entry.index}] ${entry.text}"
        }
    }
}
