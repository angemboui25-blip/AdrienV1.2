package com.adrien.assistant.domain

import com.adrien.assistant.data.business.BackupMetadataEntity
import com.adrien.assistant.data.business.JournalEntryEntity
import com.adrien.assistant.data.business.MemoryEntryEntity
import com.adrien.assistant.data.business.MemoryEntryKind
import com.adrien.assistant.data.business.ReminderEntity
import com.adrien.assistant.data.business.TaskEntity
import com.adrien.assistant.data.preferences.ThemePreset

enum class SearchFilterCategory(val label: String) {
    ALL("Tout"),
    NOTES("Notes"),
    BUGS("Bugs"),
    DECISIONS("Décisions"),
    ERRORS_SEEN("Erreurs vues"),
    TASKS("Tâches"),
    REMINDERS("Rappels"),
    JOURNAL("Journal"),
    PRESETS("Presets"),
    BACKUPS("Sauvegardes"),
}

data class UnifiedSearchHit(
    val key: String,
    val category: SearchFilterCategory,
    val title: String,
    val subtitle: String,
    val badge: String,
    val timestampMs: Long,
    val memoryEntry: MemoryEntryEntity? = null,
)

/**
 * Agrégateur de recherche locale multi-critères :
 * notes, bugs, décisions, erreurs déjà vues, tâches, rappels, journal, presets et sauvegardes.
 */
object UnifiedSearchEngine {

    fun search(
        query: String,
        category: SearchFilterCategory,
        memoryEntries: List<MemoryEntryEntity>,
        tasks: List<TaskEntity>,
        reminders: List<ReminderEntity>,
        journal: List<JournalEntryEntity>,
        presets: List<ThemePreset>,
        backups: List<BackupMetadataEntity>,
    ): List<UnifiedSearchHit> {
        val needle = query.trim().lowercase()
        val tokens = needle.split(Regex("\\s+")).filter { it.isNotBlank() }

        fun matches(vararg fields: String): Boolean {
            if (tokens.isEmpty()) return true
            val haystack = fields.joinToString(" ").lowercase()
            return tokens.all { haystack.contains(it) }
        }

        val hits = mutableListOf<UnifiedSearchHit>()

        memoryEntries.forEach { entry ->
            val mappedCategory = when (entry.kind) {
                MemoryEntryKind.NOTE.name -> SearchFilterCategory.NOTES
                MemoryEntryKind.BUG.name -> SearchFilterCategory.BUGS
                MemoryEntryKind.DECISION.name -> SearchFilterCategory.DECISIONS
                MemoryEntryKind.ERROR_SEEN.name -> SearchFilterCategory.ERRORS_SEEN
                else -> SearchFilterCategory.NOTES
            }
            if (category == SearchFilterCategory.ALL || category == mappedCategory) {
                if (matches(entry.title, entry.content, entry.tags, entry.resolution)) {
                    val statusBadge = when {
                        entry.kind == MemoryEntryKind.ERROR_SEEN.name && entry.occurrences > 1 ->
                            "Vu ${entry.occurrences}×"
                        entry.isResolved -> "Résolu"
                        else -> mappedCategory.label
                    }
                    val subtitle = buildString {
                        if (entry.content.isNotBlank()) append(entry.content.take(90))
                        if (entry.resolution.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append("Fix : ").append(entry.resolution.take(70))
                        }
                    }.ifBlank { entry.tags.ifBlank { "Entrée mémoire locale" } }

                    hits.add(
                        UnifiedSearchHit(
                            key = "mem_${entry.id}",
                            category = mappedCategory,
                            title = entry.title,
                            subtitle = subtitle,
                            badge = statusBadge,
                            timestampMs = entry.updatedAtEpochMs,
                            memoryEntry = entry,
                        )
                    )
                }
            }
        }

        if (category == SearchFilterCategory.ALL || category == SearchFilterCategory.TASKS) {
            tasks.forEach { task ->
                if (matches(task.title, task.dueDateIso)) {
                    hits.add(
                        UnifiedSearchHit(
                            key = "task_${task.id}",
                            category = SearchFilterCategory.TASKS,
                            title = task.title,
                            subtitle = "Échéance : ${task.dueDateIso}",
                            badge = if (task.isDone) "Fait" else "Tâche",
                            timestampMs = task.updatedAtEpochMs,
                        )
                    )
                }
            }
        }

        if (category == SearchFilterCategory.ALL || category == SearchFilterCategory.REMINDERS) {
            reminders.forEach { reminder ->
                if (matches(reminder.title)) {
                    hits.add(
                        UnifiedSearchHit(
                            key = "rem_${reminder.id}",
                            category = SearchFilterCategory.REMINDERS,
                            title = reminder.title,
                            subtitle = "Reports : ${reminder.snoozedCount}",
                            badge = if (reminder.isDone) "Terminé" else "Rappel",
                            timestampMs = reminder.triggerAtEpochMs,
                        )
                    )
                }
            }
        }

        if (category == SearchFilterCategory.ALL || category == SearchFilterCategory.JOURNAL) {
            journal.forEach { entry ->
                if (matches(entry.dateIso, entry.summary, entry.carryOverNote)) {
                    hits.add(
                        UnifiedSearchHit(
                            key = "jrn_${entry.dateIso}",
                            category = SearchFilterCategory.JOURNAL,
                            title = "Journal ${entry.dateIso}",
                            subtitle = entry.summary.ifBlank { entry.carryOverNote }.take(90),
                            badge = "Énergie ${entry.energyLevel}/5",
                            timestampMs = entry.updatedAtEpochMs,
                        )
                    )
                }
            }
        }

        if (category == SearchFilterCategory.ALL || category == SearchFilterCategory.PRESETS) {
            presets.forEach { preset ->
                if (matches(preset.name, preset.profile.accent.label, preset.profile.mode.name)) {
                    hits.add(
                        UnifiedSearchHit(
                            key = "preset_${preset.id}",
                            category = SearchFilterCategory.PRESETS,
                            title = preset.name,
                            subtitle = "${preset.profile.mode.name} · ${preset.profile.typographyStyle.label}",
                            badge = if (preset.isBuiltIn) "Intégré" else "Preset",
                            timestampMs = 0L,
                        )
                    )
                }
            }
        }

        if (category == SearchFilterCategory.ALL || category == SearchFilterCategory.BACKUPS) {
            backups.forEach { record ->
                if (matches(record.kind, record.label, record.summary)) {
                    hits.add(
                        UnifiedSearchHit(
                            key = "bkp_${record.id}",
                            category = SearchFilterCategory.BACKUPS,
                            title = record.label,
                            subtitle = record.summary,
                            badge = record.kind,
                            timestampMs = record.createdAtEpochMs,
                        )
                    )
                }
            }
        }

        return hits.sortedByDescending { it.timestampMs }
    }
}
