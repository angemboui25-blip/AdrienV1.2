package com.adrien.assistant.data.business

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE dueDateIso = :dateIso ORDER BY isDone ASC, updatedAtEpochMs DESC")
    fun observeTasksForDate(dateIso: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY dueDateIso DESC, updatedAtEpochMs DESC")
    fun observeAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY dueDateIso DESC, updatedAtEpochMs DESC")
    suspend fun getAllTasks(): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity): Long

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)

    @Query("DELETE FROM tasks")
    suspend fun clearAll()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY isDone ASC, triggerAtEpochMs ASC")
    fun observeAllReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY triggerAtEpochMs ASC")
    suspend fun getAllReminders(): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminder(reminder: ReminderEntity): Long

    @Query("UPDATE reminders SET triggerAtEpochMs = :nextTriggerMs, snoozedCount = snoozedCount + 1 WHERE id = :id")
    suspend fun snoozeReminder(id: Long, nextTriggerMs: Long)

    @Query("UPDATE reminders SET isDone = :done WHERE id = :id")
    suspend fun setReminderDone(id: Long, done: Boolean)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminder(id: Long)

    @Query("DELETE FROM reminders")
    suspend fun clearAll()
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal_entries ORDER BY dateIso DESC LIMIT 7")
    fun observeLastSevenDays(): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal_entries ORDER BY dateIso DESC")
    suspend fun getAllEntries(): List<JournalEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntry(entry: JournalEntryEntity)

    @Query("DELETE FROM journal_entries")
    suspend fun clearAll()
}

@Dao
interface ActiveContextDao {
    @Query("SELECT * FROM active_context WHERE id = 1 LIMIT 1")
    fun observeContext(): Flow<ActiveContextEntity?>

    @Query("SELECT * FROM active_context WHERE id = 1 LIMIT 1")
    suspend fun getContext(): ActiveContextEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveContext(context: ActiveContextEntity)

    @Query("DELETE FROM active_context")
    suspend fun clearAll()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_entries ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<MemoryEntryEntity>>

    @Query("SELECT * FROM memory_entries ORDER BY updatedAtEpochMs DESC")
    suspend fun getAll(): List<MemoryEntryEntity>

    @Query("SELECT * FROM memory_entries WHERE kind = :kind AND LOWER(title) = LOWER(:title) LIMIT 1")
    suspend fun findByKindAndTitle(kind: String, title: String): MemoryEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: MemoryEntryEntity): Long

    @Update
    suspend fun update(entry: MemoryEntryEntity)

    @Query("DELETE FROM memory_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM memory_entries")
    suspend fun clearAll()
}

@Dao
interface BackupMetadataDao {
    @Query("SELECT * FROM backup_metadata ORDER BY createdAtEpochMs DESC LIMIT 30")
    fun observeRecent(): Flow<List<BackupMetadataEntity>>

    @Query("SELECT * FROM backup_metadata ORDER BY createdAtEpochMs DESC")
    suspend fun getAll(): List<BackupMetadataEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: BackupMetadataEntity): Long

    @Query("DELETE FROM backup_metadata")
    suspend fun clearAll()
}
