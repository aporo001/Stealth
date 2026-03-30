package com.stealthprofile.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Secure Note entity — เนื้อหาถูกเข้ารหัสด้วย AES-256-GCM ก่อนเก็บ
 * ดู CryptoHelper.encrypt() / decrypt() สำหรับรายละเอียด
 */
@Entity(tableName = "secure_notes")
data class SecureNote(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** ชื่อโน้ต (encrypted) */
    val titleEncrypted: String,

    /** เนื้อหาโน้ต (encrypted) */
    val contentEncrypted: String,

    /** เวลาที่สร้าง (Unix timestamp) */
    val createdAt: Long = System.currentTimeMillis(),

    /** เวลาที่แก้ไขล่าสุด */
    val updatedAt: Long = System.currentTimeMillis()
)
