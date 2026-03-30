package com.stealthprofile.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.stealthprofile.ui.AppManagerActivity

/**
 * Device Admin Receiver — รับ callbacks จาก Android Device Policy
 * onProfileProvisioningComplete ทำงานใน **Work Profile context**
 * → enable AppManagerActivity ใน work profile เพื่อให้ CrossProfileApps.startMainActivity() ทำงานได้
 */
class DeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {}

    override fun onDisabled(context: Context, intent: Intent) {}

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        // ตอนนี้รันอยู่ใน Work Profile — แอปเป็น Profile Owner แล้ว
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE)
                as android.app.admin.DevicePolicyManager
        val adminComponent = ComponentName(context, DeviceAdminReceiver::class.java)

        // 1. Enable AppManagerActivity ใน work profile นี้
        //    (ยังคง disabled ใน personal profile ตาม manifest)
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, AppManagerActivity::class.java),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )

        // 2. Grant INTERACT_ACROSS_PROFILES ให้แอปตัวเองข้าม profile
        //    → ทำให้ CrossProfileApps.startMainActivity() จาก personal profile ทำงานได้
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                dpm.setCrossProfilePackages(
                    adminComponent,
                    setOf(context.packageName)
                )
            } catch (_: Exception) {
                // API 30+ — ถ้า device ไม่รองรับก็ข้ามไป
            }
        }

        // 3. เปิด LauncherActivity เพื่อแจ้งผู้ใช้ว่า provisioning สำเร็จ
        context.packageManager
            .getLaunchIntentForPackage(context.packageName)
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            ?.let { context.startActivity(it) }
    }

    companion object {
        const val EXTRA_PROVISIONING_COMPLETE = "provisioning_complete"
    }
}
