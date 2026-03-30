package com.stealthprofile.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SecureNoteDao {

    @Query("SELECT * FROM secure_notes ORDER BY updatedAt DESC")
    fun getAllNotes(): Flow<List<SecureNote>>

    @Query("SELECT * FROM secure_notes WHERE id = :id")
    suspend fun getNoteById(id: Long): SecureNote?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: SecureNote): Long

    @Update
    suspend fun update(note: SecureNote)

    @Delete
    suspend fun delete(note: SecureNote)

    @Query("DELETE FROM secure_notes")
    suspend fun deleteAll()
}
