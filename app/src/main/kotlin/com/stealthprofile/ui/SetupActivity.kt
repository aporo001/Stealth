package com.stealthprofile.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.stealthprofile.R
import com.stealthprofile.databinding.ActivitySetupBinding
import com.stealthprofile.profile.WorkProfileManager
import com.stealthprofile.security.PasswordManager

/**
 * ตั้งค่า PIN ครั้งแรก:
 * 1. PIN สำหรับ Unlock (เปิด workspace)
 * 2. PIN สำหรับ Wipe (self-destruct)
 * 3. ขอ Device Admin ใน personal profile → ใช้ lockNow() เมื่อออกจาก workspace
 */
class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding
    private lateinit var passwordManager: PasswordManager
    private lateinit var workProfileManager: WorkProfileManager

    private val deviceAdminLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // ไม่ว่าผู้ใช้จะ grant หรือปฏิเสธ → ไปต่อได้เลย
        // ถ้าไม่ grant → auto-lock จะไม่ทำงาน แต่ฟีเจอร์อื่นยังปกติ
        proceedToWorkspace()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        binding = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        passwordManager = PasswordManager(this)
        workProfileManager = WorkProfileManager(this)

        binding.btnSaveSetup.setOnClickListener { attemptSetup() }
    }

    private fun attemptSetup() {
        val unlockPin = binding.etUnlockPin.text.toString().trim()
        val unlockConfirm = binding.etUnlockConfirm.text.toString().trim()
        val wipePin = binding.etWipePin.text.toString().trim()
        val wipeConfirm = binding.etWipeConfirm.text.toString().trim()

        if (unlockPin.length < 4) { showError(getString(R.string.setup_pin_too_short)); return }
        if (unlockPin != unlockConfirm) { showError(getString(R.string.setup_unlock_mismatch)); return }
        if (wipePin.length < 4) { showError(getString(R.string.setup_pin_too_short)); return }
        if (wipePin != wipeConfirm) { showError(getString(R.string.setup_wipe_mismatch)); return }
        if (unlockPin == wipePin) { showError(getString(R.string.setup_pins_same)); return }

        try {
            passwordManager.setupPins(unlockPin, wipePin)
            clearAllFields()
            Toast.makeText(this, getString(R.string.setup_complete), Toast.LENGTH_SHORT).show()

            // ขอ Device Admin ใน personal profile เพื่อให้ lockNow() ใช้ได้
            // (ถ้า active แล้วก็ข้ามไป workspace เลย)
            if (workProfileManager.isDeviceAdminActive()) {
                proceedToWorkspace()
            } else {
                deviceAdminLauncher.launch(workProfileManager.buildDeviceAdminIntent())
            }
        } catch (e: Exception) {
            showError(e.message ?: getString(R.string.setup_error))
        }
    }

    private fun proceedToWorkspace() {
        startActivity(Intent(this, WorkspaceActivity::class.java))
        finish()
    }

    private fun showError(message: String) {
        binding.tvSetupError.apply {
            text = message
            visibility = android.view.View.VISIBLE
        }
    }

    private fun clearAllFields() {
        binding.etUnlockPin.text?.clear()
        binding.etUnlockConfirm.text?.clear()
        binding.etWipePin.text?.clear()
        binding.etWipeConfirm.text?.clear()
    }

    override fun onBackPressed() {
        if (!passwordManager.isSetup()) finishAffinity()
        else super.onBackPressed()
    }
}
