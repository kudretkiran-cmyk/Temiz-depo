package com.temizdepo.app

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class DuplicatePhotoAdapter(
    private var items: List<DuplicatePhotoItem>,
    private val isDarkMode: () -> Boolean,
    private val onSelectionChanged: () -> Unit,
    private val onItemClick: (DuplicatePhotoItem) -> Unit
) : RecyclerView.Adapter<DuplicatePhotoAdapter.PhotoViewHolder>() {

    class PhotoViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivThumb: ImageView = view.findViewById(R.id.ivPhotoThumb)
        val tvName: TextView = view.findViewById(R.id.tvPhotoName)
        val tvPath: TextView = view.findViewById(R.id.tvPhotoPath)
        val tvOriginal: TextView = view.findViewById(R.id.tvOriginalKeep)
        val tvSize: TextView = view.findViewById(R.id.tvPhotoSize)
        val cbSelect: CheckBox = view.findViewById(R.id.cbSelectPhoto)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PhotoViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_duplicate_photo, parent, false)
        return PhotoViewHolder(view)
    }

    override fun onBindViewHolder(holder: PhotoViewHolder, position: Int) {
        val item = items[position]
        val dark = isDarkMode()

        holder.itemView.setBackgroundColor(
            if (dark) Color.parseColor("#111C2E") else Color.parseColor("#FFFFFF")
        )
        holder.tvName.setTextColor(
            if (dark) Color.parseColor("#F1F5F9") else Color.parseColor("#0F172A")
        )

        holder.ivThumb.setImageURI(item.uri)
        holder.tvName.text = item.displayName
        holder.tvPath.text = item.relativePath
        holder.tvOriginal.text = "✓ Orijinal: ${item.originalName}"
        holder.tvSize.text = formatSize(item.sizeBytes)

        holder.cbSelect.setOnCheckedChangeListener(null)
        holder.cbSelect.isChecked = item.selected
        holder.cbSelect.setOnCheckedChangeListener { _, checked ->
            item.selected = checked
            onSelectionChanged()
        }

        holder.itemView.setOnClickListener {
            onItemClick(item)
        }
    }

    override fun getItemCount(): Int = items.size

    fun updateItems(newItems: List<DuplicatePhotoItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    private fun formatSize(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format("%.2f GB", mb / 1024.0)
        } else {
            String.format("%.1f MB", mb)
        }
    }
}
