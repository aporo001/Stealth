package com.stealthprofile.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.stealthprofile.databinding.ItemAppToggleBinding
import com.stealthprofile.profile.PersonalApp

class AppManagerAdapter(
    private val onToggle: (PersonalApp, Boolean) -> Unit
) : ListAdapter<PersonalApp, AppManagerAdapter.AppToggleViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppToggleViewHolder {
        val binding = ItemAppToggleBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return AppToggleViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AppToggleViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AppToggleViewHolder(
        private val binding: ItemAppToggleBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(app: PersonalApp) {
            binding.ivAppIcon.setImageDrawable(app.icon)
            binding.tvAppLabel.text = app.label
            binding.tvPackageName.text = app.packageName

            // แสดง badge "System" สำหรับ system apps
            binding.tvSystemBadge.visibility = if (app.isSystemApp)
                android.view.View.VISIBLE else android.view.View.GONE

            // ตั้ง toggle โดยไม่ trigger listener (ป้องกัน infinite loop)
            binding.switchEnable.setOnCheckedChangeListener(null)
            binding.switchEnable.isChecked = app.isEnabledInWork

            binding.switchEnable.setOnCheckedChangeListener { _, isChecked ->
                onToggle(app, isChecked)
            }

            // กด row ก็ toggle ได้เลย
            binding.root.setOnClickListener {
                binding.switchEnable.isChecked = !binding.switchEnable.isChecked
            }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<PersonalApp>() {
        override fun areItemsTheSame(old: PersonalApp, new: PersonalApp) =
            old.packageName == new.packageName
        override fun areContentsTheSame(old: PersonalApp, new: PersonalApp) =
            old.isEnabledInWork == new.isEnabledInWork
    }
}
