package com.adrien.assistant.data.business

import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class BackupSummary(
    val taskCount: Int,
    val reminderCount: Int,
    val journalCount: Int,
    val memoryCount: Int = 0,
)

/**
 * Export / import manuel JSON ou texte lisible.
 * Ne mélange JAMAIS ThemeProfile avec les données métier.
 */
class BackupManager(private val database: AdrienDatabase) {

    companion object {
        private const val SCHEMA_VERSION = 2
        private const val MAX_IMPORT_BYTES = 1_500_000
    }

    suspend fun exportToJson(): String {
        val tasks = database.taskDao().getAllTasks()
        val reminders = database.reminderDao().getAllReminders()
        val journal = database.journalDao().getAllEntries()
        val memory = database.memoryDao().getAll()
        val context = database.activeContextDao().getContext()

        val root = JSONObject().apply {
            put("app", "adrien-v1.2")
            put("schemaVersion", SCHEMA_VERSION)
            put("exportedAtEpochMs", System.currentTimeMillis())
            put("tasks", JSONArray().apply {
                tasks.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("title", t.title)
                        put("dueDateIso", t.dueDateIso)
                        put("isDone", t.isDone)
                        put("deferredCount", t.deferredCount)
                        put("updatedAtEpochMs", t.updatedAtEpochMs)
                    })
                }
            })
            put("reminders", JSONArray().apply {
                reminders.forEach { r ->
                    put(JSONObject().apply {
                        put("id", r.id)
                        put("title", r.title)
                        put("triggerAtEpochMs", r.triggerAtEpochMs)
                        put("isDone", r.isDone)
                        put("snoozedCount", r.snoozedCount)
                        put("createdAtEpochMs", r.createdAtEpochMs)
                    })
                }
            })
            put("journal", JSONArray().apply {
                journal.forEach { j ->
                    put(JSONObject().apply {
                        put("dateIso", j.dateIso)
                        put("summary", j.summary)
                        put("energyLevel", j.energyLevel)
                        put("carryOverNote", j.carryOverNote)
                        put("updatedAtEpochMs", j.updatedAtEpochMs)
                    })
                }
            })
            put("memoryEntries", JSONArray().apply {
                memory.forEach { m ->
                    put(JSONObject().apply {
                        put("kind", m.kind)
                        put("title", m.title)
                        put("content", m.content)
                        put("tags", m.tags)
                        put("resolution", m.resolution)
                        put("isResolved", m.isResolved)
                        put("occurrences", m.occurrences)
                        put("updatedAtEpochMs", m.updatedAtEpochMs)
                    })
                }
            })
            if (context != null) {
                put("activeContext", JSONObject().apply {
                    put("kind", context.kind)
                    put("label", context.label)
                    put("detail", context.detail)
                    put("targetId", context.targetId)
                    put("updatedAtEpochMs", context.updatedAtEpochMs)
                })
            }
        }
        database.backupMetadataDao().insert(
            BackupMetadataEntity(
                kind = "EXPORT_JSON",
                label = "Sauvegarde JSON (${LocalDate.now()})",
                summary = "${tasks.size} tâches · ${reminders.size} rappels · ${journal.size} journaux · ${memory.size} mémoires",
            )
        )
        return root.toString(2)
    }

    suspend fun exportToPlainText(): String {
        val formatter = DateTimeFormatter.ofPattern("dd/MM HH:mm")
        val zone = ZoneId.systemDefault()
        val tasks = database.taskDao().getAllTasks()
        val reminders = database.reminderDao().getAllReminders()
        val journal = database.journalDao().getAllEntries()

        return buildString {
            appendLine("=== Sauvegarde Adrien v1.2 (${LocalDate.now()}) ===")
            appendLine()
            appendLine("Tâches (${tasks.size}) :")
            tasks.forEach {
                val mark = if (it.isDone) "[x]" else "[ ]"
                appendLine("- $mark ${it.title} (${it.dueDateIso})")
            }
            appendLine()
            appendLine("Rappels (${reminders.size}) :")
            reminders.forEach {
                val mark = if (it.isDone) "[x]" else "[ ]"
                val time = Instant.ofEpochMilli(it.triggerAtEpochMs).atZone(zone).format(formatter)
                appendLine("- $mark ${it.title} — $time")
            }
            appendLine()
            appendLine("Journal (${journal.size} entrées) :")
            journal.take(7).forEach {
                appendLine("- ${it.dateIso} (énergie ${it.energyLevel}/5) : ${it.summary}")
                if (it.carryOverNote.isNotBlank()) {
                    appendLine("  → Demain : ${it.carryOverNote}")
                }
            }
        }.trimEnd()
    }

    suspend fun importFromJson(rawJson: String): Result<BackupSummary> = runCatching {
        require(rawJson.isNotBlank()) { "Le fichier de sauvegarde est vide." }
        require(rawJson.toByteArray(Charsets.UTF_8).size <= MAX_IMPORT_BYTES) {
            "Sauvegarde trop volumineuse (max 1,5 Mo)."
        }

        val root = JSONObject(rawJson)
        val version = root.optInt("schemaVersion", -1)
        require(version == 1 || version == SCHEMA_VERSION) {
            "Version de sauvegarde incompatible ($version)."
        }

        val parsedTasks = buildList {
            val arr = root.optJSONArray("tasks") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val title = o.optString("title").trim().take(180)
                if (title.isEmpty()) continue
                add(
                    TaskEntity(
                        id = 0, // Nouvelle clé locale propre sans collision
                        title = title,
                        dueDateIso = o.optString("dueDateIso", LocalDate.now().toString()).take(10),
                        isDone = o.optBoolean("isDone", false),
                        deferredCount = o.optInt("deferredCount", 0).coerceAtLeast(0),
                        updatedAtEpochMs = o.optLong("updatedAtEpochMs", System.currentTimeMillis()),
                    )
                )
            }
        }

        val parsedReminders = buildList {
            val arr = root.optJSONArray("reminders") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val title = o.optString("title").trim().take(180)
                if (title.isEmpty()) continue
                add(
                    ReminderEntity(
                        id = 0,
                        title = title,
                        triggerAtEpochMs = o.optLong("triggerAtEpochMs", System.currentTimeMillis()),
                        isDone = o.optBoolean("isDone", false),
                        snoozedCount = o.optInt("snoozedCount", 0).coerceAtLeast(0),
                        createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis()),
                    )
                )
            }
        }

        val parsedJournal = buildList {
            val arr = root.optJSONArray("journal") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val dateIso = o.optString("dateIso").trim().take(10)
                if (dateIso.isEmpty()) continue
                add(
                    JournalEntryEntity(
                        dateIso = dateIso,
                        summary = o.optString("summary").trim().take(500),
                        energyLevel = o.optInt("energyLevel", 3).coerceIn(1, 5),
                        carryOverNote = o.optString("carryOverNote").trim().take(240),
                        updatedAtEpochMs = o.optLong("updatedAtEpochMs", System.currentTimeMillis()),
                    )
                )
            }
        }

        val parsedContext = root.optJSONObject("activeContext")?.let { o ->
            val label = o.optString("label").trim().take(120)
            if (label.isNotEmpty()) {
                ActiveContextEntity(
                    id = ActiveContextEntity.SINGLETON_ID,
                    kind = o.optString("kind", "task").take(24),
                    label = label,
                    detail = o.optString("detail").take(200),
                    targetId = o.optString("targetId").take(64),
                    updatedAtEpochMs = o.optLong("updatedAtEpochMs", System.currentTimeMillis()),
                )
            } else {
                null
            }
        }

        val parsedMemory = buildList {
            val arr = root.optJSONArray("memoryEntries") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val title = o.optString("title").trim().take(160)
                if (title.isEmpty()) continue
                add(
                    MemoryEntryEntity(
                        id = 0,
                        kind = o.optString("kind", MemoryEntryKind.NOTE.name).take(24),
                        title = title,
                        content = o.optString("content").trim().take(800),
                        tags = o.optString("tags").trim().take(120),
                        resolution = o.optString("resolution").trim().take(400),
                        isResolved = o.optBoolean("isResolved", false),
                        occurrences = o.optInt("occurrences", 1).coerceAtLeast(1),
                        updatedAtEpochMs = o.optLong("updatedAtEpochMs", System.currentTimeMillis()),
                    )
                )
            }
        }

        database.withTransaction {
            database.taskDao().clearAll()
            database.reminderDao().clearAll()
            database.journalDao().clearAll()
            database.activeContextDao().clearAll()
            if (version >= 2) {
                database.memoryDao().clearAll()
            }

            parsedTasks.forEach { database.taskDao().upsertTask(it) }
            parsedReminders.forEach { database.reminderDao().upsertReminder(it) }
            parsedJournal.forEach { database.journalDao().upsertEntry(it) }
            parsedMemory.forEach { database.memoryDao().upsert(it) }
            if (parsedContext != null) {
                database.activeContextDao().saveContext(parsedContext)
            }
            database.backupMetadataDao().insert(
                BackupMetadataEntity(
                    kind = "IMPORT_JSON",
                    label = "Restauration v$version (${LocalDate.now()})",
                    summary = "${parsedTasks.size} tâches · ${parsedReminders.size} rappels · ${parsedJournal.size} journaux · ${parsedMemory.size} mémoires",
                )
            )
        }

        BackupSummary(
            taskCount = parsedTasks.size,
            reminderCount = parsedReminders.size,
            journalCount = parsedJournal.size,
            memoryCount = parsedMemory.size,
        )
    }
}
