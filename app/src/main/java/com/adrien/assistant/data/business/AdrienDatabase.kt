package com.adrien.assistant.data.business

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TaskEntity::class,
        ReminderEntity::class,
        JournalEntryEntity::class,
        ActiveContextEntity::class,
        MemoryEntryEntity::class,
        BackupMetadataEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AdrienDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun reminderDao(): ReminderDao
    abstract fun journalDao(): JournalDao
    abstract fun activeContextDao(): ActiveContextDao
    abstract fun memoryDao(): MemoryDao
    abstract fun backupMetadataDao(): BackupMetadataDao

    companion object {
        private const val DB_NAME = "adrien_business_v12.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `memory_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `tags` TEXT NOT NULL,
                        `resolution` TEXT NOT NULL,
                        `isResolved` INTEGER NOT NULL,
                        `occurrences` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `backup_metadata` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var instance: AdrienDatabase? = null

        fun getInstance(context: Context): AdrienDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AdrienDatabase::class.java,
                    DB_NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}
