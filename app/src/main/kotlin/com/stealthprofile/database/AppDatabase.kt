package com.stealthprofile.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.sqlcipher.database.SupportFactory

/**
 * Room Database ที่เข้ารหัสทั้งหมดด้วย SQLCipher (AES-256)
 * Database key ถูก derive จาก Android Keystore — ไม่สามารถเปิดโดยไม่มี key
 */
@Database(
    entities = [SecureNote::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun secureNoteDao(): SecureNoteDao

    companion object {
        private const val DB_NAME = "sp_secure.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context, passphrase: ByteArray): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context, passphrase).also { INSTANCE = it }
            }
        }

        /**
         * ปิด instance ปัจจุบัน (เรียกตอน lock/wipe)
         */
        fun closeInstance() {
            INSTANCE?.close()
            INSTANCE = null
        }

        private fun buildDatabase(context: Context, passphrase: ByteArray): AppDatabase {
            val factory = SupportFactory(passphrase)
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME
            )
            .openHelperFactory(factory)
            .fallbackToDestructiveMigration()
            .build()
        }

        /**
         * สร้าง database key จาก Keystore-backed random bytes
         * เก็บ key ใน EncryptedSharedPreferences
         */
        fun getDatabasePassphrase(context: Context): ByteArray {
            val prefs = androidx.security.crypto.EncryptedSharedPreferences.create(
                context,
                "sp_db_key",
                androidx.security.crypto.MasterKey.Builder(context)
                    .setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM)
                    .build(),
                androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )

            val existingKey = prefs.getString("db_pass", null)
            if (existingKey != null) {
                return android.util.Base64.decode(existingKey, android.util.Base64.NO_WRAP)
            }

            // สร้าง key ใหม่ 32 bytes (256-bit)
            val newKey = ByteArray(32)
            java.security.SecureRandom().nextBytes(newKey)
            prefs.edit()
                .putString("db_pass", android.util.Base64.encodeToString(newKey, android.util.Base64.NO_WRAP))
                .apply()
            return newKey
        }
    }
}
