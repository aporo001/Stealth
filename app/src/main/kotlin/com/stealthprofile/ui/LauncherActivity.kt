package com.stealthprofile.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import android.view.animation.AnimationUtils
import androidx.appcompat.app.AppCompatActivity
import com.stealthprofile.R
import com.stealthprofile.databinding.ActivityLauncherBinding
import com.stealthprofile.security.PasswordManager
import com.stealthprofile.security.ProfileWipeManager

/**
 * Activity หลัก — แสดงหน้าจอ PIN input
 * FLAG_SECURE: ป้องกัน screenshot และ screen recording ทุกกรณี
 */
class LauncherActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLauncherBinding
    private lateinit var passwordManager: PasswordManager
    private lateinit var wipeManager: ProfileWipeManager

    // Panic trigger: volume down กด 3 ครั้งใน 2 วินาที
    private var volumeDownCount = 0
    private val volumeResetHandler = Handler(Looper.getMainLooper())
    private val volumeResetRunnable = Runnable { volumeDownCount = 0 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // ป้องกัน screenshot / screen recording ตลอดเวลา
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        binding = ActivityLauncherBinding.inflate(layoutInflater)
        setContentView(binding.root)

        passwordManager = PasswordManager(this)
        wipeManager = ProfileWipeManager(this)

        if (!passwordManager.isSetup()) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }

        setupPinInput()
    }

    private fun setupPinInput() {
        binding.btnConfirm.setOnClickListener {
            val pin = binding.etPin.text.toString()
            if (pin.isEmpty()) return@setOnClickListener
            handleAuthResult(pin)
        }

        binding.etPin.setOnEditorActionListener { _, _, _ ->
            val pin = binding.etPin.text.toString()
            if (pin.isNotEmpty()) handleAuthResult(pin)
            true
        }
    }

    private fun handleAuthResult(pin: String) {
        when (passwordManager.authenticate(pin)) {
            PasswordManager.AuthResult.UNLOCK -> {
                binding.etPin.text?.clear()
                startActivity(Intent(this, WorkspaceActivity::class.java))
                // ไม่ finish() เพื่อให้กลับมาได้ด้วย back หรือ panic trigger
            }

            PasswordManager.AuthResult.WIPE -> {
                binding.etPin.text?.clear()
                // ลบข้อมูลทั้งหมดทันที ไม่แสดง UI ใดๆ
                wipeManager.wipeAll()
                // ปิดแอป
                finishAffinity()
            }

            PasswordManager.AuthResult.DENIED -> {
                binding.etPin.text?.clear()
                showWrongPinAnimation()
            }
        }
    }

    private fun showWrongPinAnimation() {
        val shake = AnimationUtils.loadAnimation(this, R.anim.shake)
        binding.etPin.startAnimation(shake)
        binding.tvError.apply {
            text = getString(R.string.wrong_pin)
            visibility = android.view.View.VISIBLE
        }
        Handler(Looper.getMainLooper()).postDelayed({
            binding.tvError.visibility = android.view.View.GONE
        }, 2000)
    }

    // Panic trigger — กด Volume Down 3 ครั้งใน 2 วินาที → ออกทันที
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            volumeDownCount++
            volumeResetHandler.removeCallbacks(volumeResetRunnable)
            volumeResetHandler.postDelayed(volumeResetRunnable, 2000)

            if (volumeDownCount >= 3) {
                volumeDownCount = 0
                // กลับ home ทันทีโดยไม่แสดงร่องรอย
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
