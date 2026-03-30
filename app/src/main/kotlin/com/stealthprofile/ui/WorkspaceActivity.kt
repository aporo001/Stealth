package com.stealthprofile.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.CrossProfileApps
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.stealthprofile.R
import com.stealthprofile.databinding.ActivityWorkspaceBinding
import com.stealthprofile.profile.WorkProfileApp
import com.stealthprofile.profile.WorkProfileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Secure Workspace Activity:
 * - แสดงรายการแอปใน Work Profile
 * - ถ้าไม่มี Work Profile → Provision ใหม่อัตโนมัติ
 * - Panic trigger: Volume Down x3 → ออกทันที
 * - ออกจากแอป → กลับ Personal Profile ทันที
 */
class WorkspaceActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWorkspaceBinding
    private lateinit var workProfileManager: WorkProfileManager
    private lateinit var appAdapter: WorkProfileAppAdapter

    private var volumeDownCount = 0
    private val volumeResetHandler = Handler(Looper.getMainLooper())
    private val volumeResetRunnable = Runnable { volumeDownCount = 0 }

    private val provisioningLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            // Provisioning สำเร็จ — โหลดแอปใน work profile
            loadWorkProfileApps()
        } else {
            Toast.makeText(this, getString(R.string.workspace_provision_failed), Toast.LENGTH_LONG).show()
            showProvisioningPrompt()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        binding = ActivityWorkspaceBinding.inflate(layoutInflater)
        setContentView(binding.root)

        workProfileManager = WorkProfileManager(this)
        setupRecyclerView()
        setupButtons()
        checkAndLoadWorkProfile()
    }

    private fun setupRecyclerView() {
        appAdapter = WorkProfileAppAdapter { app -> launchApp(app) }
        binding.rvApps.apply {
            layoutManager = GridLayoutManager(this@WorkspaceActivity, 4)
            adapter = appAdapter
        }
    }

    private fun setupButtons() {
        binding.btnLock.setOnClickListener {
            workProfileManager.lockWorkProfile()
            finish()
        }

        binding.btnRefresh.setOnClickListener {
            loadWorkProfileApps()
        }

        binding.btnManageApps.setOnClickListener {
            launchAppManagerInWorkProfile()
        }
    }

    private fun checkAndLoadWorkProfile() {
        if (workProfileManager.hasWorkProfile()) {
            loadWorkProfileApps()
        } else {
            showProvisioningPrompt()
        }
    }

    private fun showProvisioningPrompt() {
        binding.layoutProvision.visibility = View.VISIBLE
        binding.rvApps.visibility = View.GONE
        binding.tvWorkspaceTitle.text = getString(R.string.workspace_no_profile)

        binding.btnProvision.setOnClickListener {
            startProvisioning()
        }
    }

    private fun startProvisioning() {
        val intent = workProfileManager.buildProvisioningIntent()
        try {
            provisioningLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                getString(R.string.workspace_provision_not_supported),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun loadWorkProfileApps() {
        binding.layoutProvision.visibility = View.GONE
        binding.progressBar.visibility = View.VISIBLE
        binding.tvWorkspaceTitle.text = getString(R.string.workspace_title)

        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                workProfileManager.getWorkProfileApps()
            }

            binding.progressBar.visibility = View.GONE

            if (apps == null) {
                showProvisioningPrompt()
                return@launch
            }

            if (apps.isEmpty()) {
                binding.tvEmptyState.visibility = View.VISIBLE
                binding.rvApps.visibility = View.GONE
            } else {
                binding.tvEmptyState.visibility = View.GONE
                binding.rvApps.visibility = View.VISIBLE
                appAdapter.submitList(apps)
            }
        }
    }

    private fun launchApp(app: WorkProfileApp) {
        try {
            workProfileManager.launchApp(app)
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.workspace_launch_failed), Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Launch AppManagerActivity ใน Work Profile context โดยใช้ CrossProfileApps
     * เพื่อให้ DPM operations (installExistingPackage, setApplicationHidden) ทำงานได้
     * เพราะแอปเป็น Profile Owner ใน work profile ไม่ใช่ personal profile
     */
    private fun launchAppManagerInWorkProfile() {
        val workHandle = workProfileManager.getWorkProfileHandle()
        if (workHandle == null) {
            Toast.makeText(this, getString(R.string.workspace_no_profile), Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val crossProfileApps = getSystemService(CrossProfileApps::class.java)
            val componentName = ComponentName(this, AppManagerActivity::class.java)
            crossProfileApps.startMainActivity(componentName, workHandle)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                getString(R.string.app_manager_cross_profile_error),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Reload เมื่อกลับจาก AppManagerActivity เพื่อให้ app list อัปเดต
    override fun onResume() {
        super.onResume()
        if (workProfileManager.hasWorkProfile()) loadWorkProfileApps()
    }

    /**
     * onStop() ยิงเมื่อ activity ไม่ visible แล้ว (กด Home, Switch app, ปิดแอป)
     * ใช้ onStop() แทน onPause() เพราะ onPause() ยิงตอน dialog/overlay ด้วย
     * → ล็อคทั้งเครื่องทันที (work profile ล็อคไปพร้อมกัน)
     */
    override fun onStop() {
        super.onStop()
        workProfileManager.lockDeviceNow()
    }

    // Panic trigger — Volume Down x3 ใน 2 วินาที
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            volumeDownCount++
            volumeResetHandler.removeCallbacks(volumeResetRunnable)
            volumeResetHandler.postDelayed(volumeResetRunnable, 2000)

            if (volumeDownCount >= 3) {
                volumeDownCount = 0
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                startActivity(homeIntent)
                finishAffinity()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        super.onDestroy()
        volumeResetHandler.removeCallbacksAndMessages(null)
    }
}
