package com.stealthprofile.profile

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import com.stealthprofile.receiver.DeviceAdminReceiver

/**
 * จัดการ Work Profile:
 * - ตรวจสอบว่ามี Work Profile อยู่แล้วหรือไม่
 * - Provision (สร้าง) Work Profile ใหม่ถ้ายังไม่มี
 * - List และ Launch แอปใน Work Profile
 */
class WorkProfileManager(private val context: Context) {

    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
    private val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
    private val adminComponent = ComponentName(context, DeviceAdminReceiver::class.java)

    /**
     * ตรวจสอบว่ามี Work Profile ที่สร้างโดยแอปนี้อยู่แล้วหรือไม่
     */
    fun hasWorkProfile(): Boolean {
        return getWorkProfileHandle() != null
    }

    /**
     * สร้าง Work Profile ใหม่ — ต้องเรียกจาก Activity เพราะต้องแสดง UI provisioning
     * @return Intent สำหรับ startActivityForResult()
     */
    fun buildProvisioningIntent(): Intent {
        return Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE).apply {
            putExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME,
                adminComponent
            )
            putExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_SKIP_ENCRYPTION,
                false
            )
            // ตั้งชื่อ profile
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                putExtra(
                    DevicePolicyManager.EXTRA_PROVISIONING_ALLOWED_PROVISIONING_MODES,
                    intArrayOf(DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE)
                )
            }
        }
    }

    /**
     * ดึงรายการแอปทั้งหมดใน Work Profile
     * @return List ของ LauncherActivityInfo — null ถ้าไม่มี Work Profile
     */
    fun getWorkProfileApps(): List<WorkProfileApp>? {
        val profile = getWorkProfileHandle() ?: return null
        return launcherApps.getActivityList(null, profile).map { info ->
            WorkProfileApp(
                packageName = info.applicationInfo.packageName,
                label = info.label.toString(),
                icon = launcherApps.getActivityIcon(
                    info.componentName,
                    profile,
                    context.resources.displayMetrics
                ),
                componentName = info.componentName,
                userHandle = profile
            )
        }.sortedBy { it.label }
    }

    /**
     * เปิดแอปใน Work Profile
     */
    fun launchApp(app: WorkProfileApp) {
        launcherApps.startMainActivity(
            app.componentName,
            app.userHandle,
            null,
            null
        )
    }

    /**
     * ล็อค Work Profile (ต้องเป็น Profile Owner)
     */
    fun lockWorkProfile() {
        if (dpm.isAdminActive(adminComponent)) {
            dpm.lockNow()
        }
    }

    /**
     * ดึง UserHandle ของ Work Profile ที่เป็น managed profile
     * ใช้ LauncherApps.getProfiles() — ไม่ต้องการ permission พิเศษ (API 21+)
     */
    fun getWorkProfileHandle(): UserHandle? {
        val myHandle = android.os.Process.myUserHandle()
        // getProfiles() คืน personal + managed profiles ทั้งหมดที่ accessible
        return launcherApps.profiles.firstOrNull { it != myHandle }
    }

    fun isProfileOwner(): Boolean = dpm.isAdminActive(adminComponent)

    /** ตรวจว่า Device Admin active ใน profile ปัจจุบัน */
    fun isDeviceAdminActive(): Boolean = dpm.isAdminActive(adminComponent)

    /**
     * ล็อคทั้งเครื่องทันที — ต้องมี Device Admin active ใน personal profile
     * Work profile จะล็อคไปพร้อมกัน
     */
    fun lockDeviceNow(): Boolean {
        if (!dpm.isAdminActive(adminComponent)) return false
        return try {
            dpm.lockNow()
            true
        } catch (_: SecurityException) { false }
    }

    /**
     * Intent สำหรับขอ Device Admin activation ใน personal profile
     * ต้องเรียก startActivityForResult() ด้วย intent นี้
     */
    fun buildDeviceAdminIntent(): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Required to lock the device when you leave the secure workspace"
            )
        }

    // ─── App Management ───────────────────────────────────────────────────────

    /**
     * ดึงรายการแอปทั้งหมดจาก Personal Profile พร้อมสถานะว่า enable ใน Work Profile แล้วหรือยัง
     *
     * เรียกได้จาก 2 context:
     * - Work Profile (Profile Owner): ใช้ getProfileParent() เพื่อหา personal handle
     * - Personal Profile: ใช้ myUserHandle() โดยตรง
     */
    fun getPersonalAppsWithStatus(): List<PersonalApp> {
        val pm = context.packageManager
        val myHandle = Process.myUserHandle()

        // หา personal profile handle
        // ถ้ารันใน work profile → getProfileParent คืน personal handle (API 28+)
        // ถ้ารันใน personal profile → myHandle ก็คือ personal handle
        val personalHandle: UserHandle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            userManager.getProfileParent(myHandle) ?: myHandle
        } else {
            myHandle
        }

        // แอปทั้งหมดใน personal profile
        val personalApps = launcherApps
            .getActivityList(null, personalHandle)
            .filter { it.applicationInfo.packageName != context.packageName }
            .map { it.applicationInfo.packageName }
            .toSet()

        // แอปที่ enable อยู่ใน work profile — ใช้ myHandle (work profile) ถ้าเป็น Profile Owner
        val workHandle = if (isProfileOwner()) myHandle else getWorkProfileHandle()
        val workPackages = if (workHandle != null) {
            try {
                launcherApps.getActivityList(null, workHandle)
                    .map { it.applicationInfo.packageName }
                    .toSet()
            } catch (_: Exception) { emptySet() }
        } else emptySet()

        return personalApps.mapNotNull { pkg ->
            try {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                val label = pm.getApplicationLabel(appInfo).toString()
                val icon = pm.getApplicationIcon(pkg)
                val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                PersonalApp(
                    packageName = pkg,
                    label = label,
                    icon = icon,
                    isEnabledInWork = pkg in workPackages,
                    isSystemApp = isSystem
                )
            } catch (_: PackageManager.NameNotFoundException) { null }
        }.sortedWith(compareBy({ !it.isEnabledInWork }, { it.label }))
    }

    /**
     * เปิดใช้งานแอปใน Work Profile
     * — ลอง installExistingPackage ก่อน (API 28+, ใช้ได้กับ Play Store apps)
     * — fallback ไป enableSystemApp (ใช้ได้กับ system apps)
     * @return true ถ้าสำเร็จ
     */
    fun enableAppInWorkProfile(packageName: String): Boolean {
        if (!isProfileOwner()) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm.installExistingPackage(adminComponent, packageName)
            } else {
                dpm.enableSystemApp(adminComponent, packageName)
                true
            }
        } catch (_: Exception) {
            try {
                // fallback: ลองแบบ system app
                dpm.enableSystemApp(adminComponent, packageName)
                true
            } catch (_: Exception) { false }
        }
    }

    /**
     * ซ่อนแอปจาก Work Profile (ไม่ได้ลบออก — แค่ไม่แสดงใน launcher)
     * @return true ถ้าสำเร็จ
     */
    fun disableAppInWorkProfile(packageName: String): Boolean {
        if (!isProfileOwner()) return false
        return try {
            dpm.setApplicationHidden(adminComponent, packageName, true)
        } catch (_: Exception) { false }
    }

    /**
     * เปิด Play Store ใน Work Profile context
     * ถ้าไม่มี Play Store ใน work profile จะ enable ให้ก่อน
     */
    fun openPlayStoreInWorkProfile(): Boolean {
        val workHandle = getWorkProfileHandle() ?: return false
        val playStorePackage = "com.android.vending"

        // ลอง enable Play Store ใน work profile ก่อน (กรณียังไม่มี)
        enableAppInWorkProfile(playStorePackage)

        return try {
            val activities = launcherApps.getActivityList(playStorePackage, workHandle)
            if (activities.isNotEmpty()) {
                launcherApps.startMainActivity(
                    activities.first().componentName,
                    workHandle,
                    null,
                    null
                )
                true
            } else false
        } catch (_: Exception) { false }
    }
}

data class WorkProfileApp(
    val packageName: String,
    val label: String,
    val icon: android.graphics.drawable.Drawable?,
    val componentName: ComponentName,
    val userHandle: UserHandle
)

data class PersonalApp(
    val packageName: String,
    val label: String,
    val icon: android.graphics.drawable.Drawable,
    val isEnabledInWork: Boolean,
    val isSystemApp: Boolean
)
