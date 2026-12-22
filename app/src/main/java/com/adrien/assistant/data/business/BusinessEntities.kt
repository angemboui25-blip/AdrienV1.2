package com.adrien.assistant.data.business

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueDateIso: String, // yyyy-MM-dd
    val isDone: Boolean = false,
    val deferredCount: Int = 0,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val triggerAtEpochMs: Long,
    val isDone: Boolean = false,
    val snoozedCount: Int = 0,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "journal_entries")
data class JournalEntryEntity(
    @PrimaryKey val dateIso: String, // yyyy-MM-dd (1 entrée rapide par jour)
    val summary: String,
    val energyLevel: Int = 3, // 1..5
    val carryOverNote: String = "",
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

/**
 * Dernier contexte actif pour le bloc « À reprendre » sur l'accueil.
 * Strictement métier (aucune préférence de thème ici).
 */
@Entity(tableName = "active_context")
data class ActiveContextEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val kind: String, // "task" | "reminder" | "journal"
    val label: String,
    val detail: String,
    val targetId: String = "",
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

enum class MemoryEntryKind(val label: String) {
    NOTE("Note"),
    BUG("Bug"),
    DECISION("Décision"),
    ERROR_SEEN("Erreur vue"),
}

/**
 * Mémoire structurée locale (notes, bugs, décisions, erreurs déjà rencontrées).
 * Strictement métier (stockée en Room, séparée de ThemeProfile).
 */
@Entity(tableName = "memory_entries")
data class MemoryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, // MemoryEntryKind.name
    val title: String,
    val content: String = "",
    val tags: String = "",
    val resolution: String = "",
    val isResolved: Boolean = false,
    val occurrences: Int = 1,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

/**
 * Journal minimal des exports / imports de sauvegardes pour la recherche élargie.
 */
@Entity(tableName = "backup_metadata")
data class BackupMetadataEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, // "EXPORT_JSON" | "EXPORT_TXT" | "IMPORT_JSON" | "EXPORT_HTML"
    val label: String,
    val summary: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)
