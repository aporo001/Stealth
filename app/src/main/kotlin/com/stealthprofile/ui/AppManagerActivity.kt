package com.stealthprofile.ui

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.stealthprofile.R
import com.stealthprofile.databinding.ActivityAppManagerBinding
import com.stealthprofile.profile.PersonalApp
import com.stealthprofile.profile.WorkProfileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App Manager — รันใน Work Profile context (Profile Owner)
 * เปิดโดย WorkspaceActivity ผ่าน CrossProfileApps.startMainActivity()
 *
 * ทำงานใน work profile เพราะ:
 * - DPM.installExistingPackage() ต้องการ Profile Owner context
 * - DPM.setApplicationHidden() ต้องการ Profile Owner context
 */
class AppManagerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppManagerBinding
    private lateinit var workProfileManager: WorkProfileManager
    private lateinit var adapter: AppManagerAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        binding = ActivityAppManagerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        workProfileManager = WorkProfileManager(this)

        // Guard: ถ้าไม่ได้รันใน work profile ในฐานะ Profile Owner → แจ้งเตือน
        if (!workProfileManager.isProfileOwner()) {
            showNotProfileOwnerError()
            return
        }

        setupToolbar()
        setupRecyclerView()
        setupPlayStoreButton()
        loadApps()
    }

    private fun showNotProfileOwnerError() {
        binding.tvEmpty.text = getString(R.string.app_manager_not_profile_owner)
        binding.tvEmpty.visibility = View.VISIBLE
        binding.progressBar.visibility = View.GONE
        binding.btnOpenPlayStore.isEnabled = false
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            title = getString(R.string.app_manager_title)
            setDisplayHomeAsUpEnabled(true)
        }
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        adapter = AppManagerAdapter { app, enable -> toggleApp(app, enable) }
        binding.rvPersonalApps.apply {
            layoutManager = LinearLayoutManager(this@AppManagerActivity)
            adapter = this@AppManagerActivity.adapter
        }
    }

    private fun setupPlayStoreButton() {
        binding.btnOpenPlayStore.setOnClickListener {
            val opened = workProfileManager.openPlayStoreInWorkProfile()
            if (!opened) {
                Toast.makeText(
                    this,
                    getString(R.string.app_manager_playstore_unavailable),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun loadApps() {
        binding.progressBar.visibility = View.VISIBLE
        binding.rvPersonalApps.visibility = View.GONE
        binding.tvEmpty.visibility = View.GONE

        lifecycleScope.launch {
            // ดึงแอปจาก personal profile (เรียกจาก work profile ผ่าน getProfileParent)
            val apps = withContext(Dispatchers.IO) {
                workProfileManager.getPersonalAppsWithStatus()
            }

            binding.progressBar.visibility = View.GONE

            if (apps.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
            } else {
                binding.rvPersonalApps.visibility = View.VISIBLE
                adapter.submitList(apps)
            }

            val enabledCount = apps.count { it.isEnabledInWork }
            binding.tvAppCount.text = getString(
                R.string.app_manager_count, enabledCount, apps.size
            )
        }
    }

    private fun toggleApp(app: PersonalApp, enable: Boolean) {
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) {
                if (enable) workProfileManager.enableAppInWorkProfile(app.packageName)
                else workProfileManager.disableAppInWorkProfile(app.packageName)
            }

            if (success) {
                val msg = if (enable)
                    getString(R.string.app_manager_enabled, app.label)
                else
                    getString(R.string.app_manager_disabled, app.label)
                Toast.makeText(this@AppManagerActivity, msg, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    this@AppManagerActivity,
                    getString(R.string.app_manager_failed, app.label),
                    Toast.LENGTH_LONG
                ).show()
            }
            loadApps()
        }
    }
}
