package com.stealthprofile.security

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.stealthprofile.receiver.DeviceAdminReceiver
import java.io.File
import java.security.SecureRandom

/**
 * Self-destruct: ลบข้อมูลทั้งหมดใน secure workspace
 * — ลบ Keystore keys (ทำให้ decrypt ไม่ได้)
 * — Zero-fill + delete ไฟล์ทั้งหมดก่อนลบ (anti-forensics)
 * — ล้าง SharedPreferences + databases + cache
 * — wipeData() managed profile ถ้ามี Device Admin rights
 */
class ProfileWipeManager(private val context: Context) {

    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val adminComponent = ComponentName(context, DeviceAdminReceiver::class.java)

    /**
     * ลบข้อมูลทั้งหมดอย่างถาวร — เรียกไม่ได้ย้อนกลับ
     */
    fun wipeAll() {
        // 1. ทำลาย Keystore key ก่อน → ข้อมูลที่เข้ารหัสไว้ถอดรหัสไม่ได้อีก
        CryptoHelper.destroyKey()

        // 2. ล้าง PIN credentials
        PasswordManager(context).clearCredentials()

        // 3. Zero-fill และลบ databases
        context.databaseList().forEach { dbName ->
            if (dbName.startsWith("sp_")) {
                secureDeleteDatabase(dbName)
            }
        }

        // 4. Zero-fill และลบ files ทั้งหมด
        secureWipeDirectory(context.filesDir)
        secureWipeDirectory(context.cacheDir)
        context.externalCacheDirs.filterNotNull().forEach { secureWipeDirectory(it) }

        // 5. ล้าง SharedPreferences ทุกไฟล์
        wipeSharedPreferences()

        // 6. wipeData() managed profile (ถ้าเป็น Profile Owner)
        wipeDeviceProfile()
    }

    private fun secureDeleteDatabase(dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        if (dbFile.exists()) {
            zeroFillFile(dbFile)
            context.deleteDatabase(dbName)
        }
        // ลบ WAL และ SHM files ด้วย
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
            File(dbFile.path + suffix).let { if (it.exists()) { zeroFillFile(it); it.delete() } }
        }
    }

    private fun secureWipeDirectory(dir: File) {
        if (!dir.exists()) return
        dir.walkBottomUp().forEach { file ->
            if (file.isFile) {
                zeroFillFile(file)
                file.delete()
            }
        }
    }

    private fun wipeSharedPreferences() {
        val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
        if (prefsDir.exists()) {
            prefsDir.listFiles()?.forEach { file ->
                zeroFillFile(file)
                file.delete()
            }
        }
    }

    private fun wipeDeviceProfile() {
        // ✅ GUARD: wipeData() ต้องเรียกจาก Work Profile context (Profile Owner) เท่านั้น
        // ถ้าเรียกจาก personal profile ในฐานะ Device Admin ธรรมดา → จะ wipe ทั้งเครื่อง!
        //
        // เงื่อนไขที่ปลอดภัย:
        // - isProfileOwnerApp() = true → แอปเป็น Profile Owner ของ work profile
        //   → wipeData() จะลบเฉพาะ managed profile ไม่กระทบ personal profile ✓
        // - isProfileOwnerApp() = false → ข้ามขั้นตอนนี้ (ข้อมูลถูก zero-fill ไปแล้ว)
        val isProfileOwner = try {
            dpm.isProfileOwnerApp(context.packageName)
        } catch (_: Exception) { false }

        if (!isProfileOwner) return // ไม่ wipe ถ้าไม่ได้เป็น Profile Owner

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm.wipeData(DevicePolicyManager.WIPE_SILENTLY)
            } else {
                dpm.wipeData(0)
            }
        } catch (_: SecurityException) {
            // ไม่มีสิทธิ์ — ข้อมูลถูก zero-fill ไปแล้วในขั้นตอนก่อนหน้า
        }
    }

    /**
     * เขียน random bytes ทับไฟล์ก่อนลบ เพื่อป้องกัน data recovery
     */
    private fun zeroFillFile(file: File) {
        if (!file.exists() || !file.isFile) return
        try {
            val size = file.length()
            if (size == 0L) return
            val random = SecureRandom()
            file.outputStream().use { out ->
                val buffer = ByteArray(minOf(size, 8192L).toInt())
                var remaining = size
                while (remaining > 0) {
                    random.nextBytes(buffer)
                    val toWrite = minOf(remaining, buffer.size.toLong()).toInt()
                    out.write(buffer, 0, toWrite)
                    remaining -= toWrite
                }
                out.flush()
            }
        } catch (_: Exception) {
            // Best-effort: ถ้า overwrite ไม่ได้ ก็ยังลบไฟล์ได้
        }
    }
}
