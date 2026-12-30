package com.tvshield.launcher.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.tvshield.launcher.R
import com.tvshield.launcher.databinding.ItemAppCardBinding

class AppCardAdapter(
    private val onAppClick: (AppInfo) -> Unit,
    private val onAppFocused: (AppInfo) -> Unit
) : RecyclerView.Adapter<AppCardAdapter.AppViewHolder>() {

    private val items = mutableListOf<AppInfo>()

    fun submitList(newItems: List<AppInfo>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val binding = ItemAppCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AppViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val item = items.getOrNull(position) ?: return
        holder.bind(item)
    }

    override fun getItemCount(): Int = items.size

    inner class AppViewHolder(
        private val binding: ItemAppCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(app: AppInfo) {
            binding.tvAppLabel.text = app.label.ifBlank { app.packageName }
            if (app.icon != null) {
                binding.ivAppIcon.setImageDrawable(app.icon)
            } else {
                binding.ivAppIcon.setImageResource(R.drawable.ic_browser)
            }

            binding.cardRoot.setOnClickListener {
                onAppClick(app)
            }

            binding.cardRoot.setOnFocusChangeListener { view, hasFocus ->
                val scale = if (hasFocus) 1.09f else 1.0f
                val elevation = if (hasFocus) 16f else 0f
                view.animate()
                    .scaleX(scale)
                    .scaleY(scale)
                    .translationZ(elevation)
                    .setDuration(140L)
                    .start()
                if (hasFocus) {
                    onAppFocused(app)
                }
            }
        }
    }
}
