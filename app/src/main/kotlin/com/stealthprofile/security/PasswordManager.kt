package com.stealthprofile.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import android.util.Base64

/**
 * จัดการ PIN authentication ด้วย HMAC-SHA256 + hardware-backed Keystore
 * ไม่เก็บ PIN ใน plaintext เด็ดขาด
 */
class PasswordManager(context: Context) {

    companion object {
        private const val KEYSTORE_ALIAS = "sp_hmac_key"
        private const val PREFS_FILE = "sp_auth"
        private const val KEY_UNLOCK_HASH = "uh"
        private const val KEY_WIPE_HASH = "wh"
        private const val KEY_SALT = "s"
        private const val SALT_SIZE = 32
    }

    enum class AuthResult { UNLOCK, WIPE, DENIED }

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        PREFS_FILE,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun isSetup(): Boolean = prefs.contains(KEY_UNLOCK_HASH)

    /**
     * ตั้ง PIN ครั้งแรก — เก็บเฉพาะ HMAC hash ไม่เก็บ plaintext
     * @throws IllegalArgumentException ถ้า PIN ซ้ำกันหรือสั้นเกินไป
     */
    fun setupPins(unlockPin: String, wipePin: String) {
        require(unlockPin.length >= 4) { "Unlock PIN must be at least 4 digits" }
        require(wipePin.length >= 4) { "Wipe PIN must be at least 4 digits" }
        require(unlockPin != wipePin) { "Unlock and wipe PINs must be different" }

        val salt = generateSalt()
        val unlockHash = computeHmac(unlockPin, salt)
        val wipeHash = computeHmac(wipePin, salt)

        prefs.edit()
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_UNLOCK_HASH, unlockHash)
            .putString(KEY_WIPE_HASH, wipeHash)
            .apply()
    }

    /**
     * ตรวจสอบ PIN — ใช้ constant-time comparison ป้องกัน timing attack
     */
    fun authenticate(input: String): AuthResult {
        val saltB64 = prefs.getString(KEY_SALT, null) ?: return AuthResult.DENIED
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val inputHash = computeHmac(input, salt)

        val storedUnlock = prefs.getString(KEY_UNLOCK_HASH, null) ?: return AuthResult.DENIED
        val storedWipe = prefs.getString(KEY_WIPE_HASH, null) ?: return AuthResult.DENIED

        // ตรวจสอบทั้งคู่ก่อนเสมอ เพื่อป้องกัน timing side-channel
        val isUnlock = constantTimeEquals(inputHash, storedUnlock)
        val isWipe = constantTimeEquals(inputHash, storedWipe)

        return when {
            isUnlock -> AuthResult.UNLOCK
            isWipe -> AuthResult.WIPE
            else -> AuthResult.DENIED
        }
    }

    /**
     * ลบ credentials ทั้งหมดออกจาก storage
     */
    fun clearCredentials() {
        prefs.edit().clear().apply()
    }

    private fun computeHmac(data: String, salt: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(getOrCreateHmacKey())
        mac.update(salt)
        val hash = mac.doFinal(data.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    private fun generateSalt(): ByteArray {
        val salt = ByteArray(SALT_SIZE)
        SecureRandom().nextBytes(salt)
        return salt
    }

    /** Constant-time string comparison — ใช้เวลาเท่ากันโดยไม่ขึ้นกับ content */
    private fun constantTimeEquals(a: String, b: String): Boolean {
        val aBytes = a.toByteArray(Charsets.UTF_8)
        val bBytes = b.toByteArray(Charsets.UTF_8)
        if (aBytes.size != bBytes.size) {
            // ยังคง iterate เพื่อไม่ให้ timing ต่างกัน
            var dummy = 0
            for (i in aBytes.indices) dummy = dummy or aBytes[i].toInt()
            return false
        }
        var diff = 0
        for (i in aBytes.indices) {
            diff = diff or (aBytes[i].toInt() xor bBytes[i].toInt())
        }
        return diff == 0
    }

    /** สร้างหรือโหลด HMAC key จาก Android Keystore (hardware-backed) */
    private fun getOrCreateHmacKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(KEYSTORE_ALIAS)) {
            return (keyStore.getEntry(KEYSTORE_ALIAS, null) as KeyStore.SecretKeyEntry).secretKey
        }
        val keyGen = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
            "AndroidKeyStore"
        )
        keyGen.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            ).build()
        )
        return keyGen.generateKey()
    }
}
