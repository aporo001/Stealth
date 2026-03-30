package com.stealthprofile.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.util.Base64

/**
 * AES-256-GCM encryption/decryption ผ่าน Android Keystore
 * Key ถูกสร้างและเก็บใน hardware-backed Keystore — ไม่สามารถ export ออกมาได้
 */
object CryptoHelper {

    private const val KEY_ALIAS = "sp_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH = 128 // bits
    private const val IV_SIZE = 12 // bytes

    /**
     * เข้ารหัสข้อความด้วย AES-256-GCM
     * @return Base64(IV + ciphertext) สำหรับเก็บใน DB
     */
    fun encrypt(plaintext: String): String {
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv // Random IV ที่ Android สร้างให้
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        // รวม IV + ciphertext เพื่อเก็บด้วยกัน
        val combined = iv + ciphertext
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    /**
     * ถอดรหัสข้อความ
     * @param encoded Base64(IV + ciphertext) จาก encrypt()
     */
    fun decrypt(encoded: String): String {
        val key = getOrCreateKey()
        val combined = Base64.decode(encoded, Base64.NO_WRAP)

        val iv = combined.sliceArray(0 until IV_SIZE)
        val ciphertext = combined.sliceArray(IV_SIZE until combined.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        val plaintext = cipher.doFinal(ciphertext)
        return String(plaintext, Charsets.UTF_8)
    }

    /** ลบ encryption key ออกจาก Keystore — ทำให้ decrypt ไม่ได้อีก */
    fun destroyKey() {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) {
            keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return (keyStore.getEntry(KEY_ALIAS, null) as KeyStore.SecretKeyEntry).secretKey
        }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        keyGen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true) // บังคับใช้ random IV ทุกครั้ง
            .build()
        )
        return keyGen.generateKey()
    }
}
