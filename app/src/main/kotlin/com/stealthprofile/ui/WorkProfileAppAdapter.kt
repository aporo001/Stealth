package com.stealthprofile.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.stealthprofile.databinding.ItemAppBinding
import com.stealthprofile.profile.WorkProfileApp

class WorkProfileAppAdapter(
    private val onAppClick: (WorkProfileApp) -> Unit
) : ListAdapter<WorkProfileApp, WorkProfileAppAdapter.AppViewHolder>(AppDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val binding = ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AppViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AppViewHolder(private val binding: ItemAppBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(app: WorkProfileApp) {
            binding.tvAppLabel.text = app.label
            binding.ivAppIcon.setImageDrawable(app.icon)
            binding.root.setOnClickListener { onAppClick(app) }
        }
    }

    class AppDiffCallback : DiffUtil.ItemCallback<WorkProfileApp>() {
        override fun areItemsTheSame(old: WorkProfileApp, new: WorkProfileApp) =
            old.packageName == new.packageName
        override fun areContentsTheSame(old: WorkProfileApp, new: WorkProfileApp) =
            old.label == new.label
    }
}
