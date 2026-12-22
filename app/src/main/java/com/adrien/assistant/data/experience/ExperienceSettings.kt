package com.adrien.assistant.data.experience

import org.json.JSONArray
import org.json.JSONObject

/**
 * Un segment d'un motif VibrationEffect :
 * - pauseBeforeMs : silence avant la vibration (ms)
 * - durationMs : durée de vibration (ms)
 * - amplitude : intensité 0..255 (0 = pause muette)
 */
data class HapticSegment(
    val pauseBeforeMs: Long = 0L,
    val durationMs: Long = 35L,
    val amplitude: Int = 180,
) {
    fun normalized(): HapticSegment = copy(
        pauseBeforeMs = pauseBeforeMs.coerceIn(0L, 600L),
        durationMs = durationMs.coerceIn(10L, 800L),
        amplitude = amplitude.coerceIn(0, 255),
    )
}

data class HapticPattern(
    val id: String,
    val name: String,
    val segments: List<HapticSegment>,
    val isBuiltIn: Boolean = false,
) {
    fun normalized(): HapticPattern = copy(
        id = id.trim().ifEmpty { "custom" }.take(48),
        name = name.trim().ifEmpty { "Motif" }.take(36),
        segments = segments.take(8).map { it.normalized() }.ifEmpty {
            listOf(HapticSegment(pauseBeforeMs = 0L, durationMs = 30L, amplitude = 150))
        },
    )

    fun toTimingsAndAmplitudes(): Pair<LongArray, IntArray> {
        val timings = mutableListOf<Long>()
        val amplitudes = mutableListOf<Int>()
        segments.forEach { seg ->
            val n = seg.normalized()
            if (n.pauseBeforeMs > 0L) {
                timings.add(n.pauseBeforeMs)
                amplitudes.add(0)
            }
            timings.add(n.durationMs)
            amplitudes.add(n.amplitude)
        }
        return timings.toLongArray() to amplitudes.toIntArray()
    }
}

enum class HapticActionKey(val label: String, val defaultPatternId: String) {
    TASK_ADDED("Tâche ajoutée", "haptic_soft_tap"),
    REMINDER_SET("Rappel programmé", "haptic_double_tick"),
    JOURNAL_SAVED("Journal enregistré", "haptic_calm_rise"),
    AVATAR_CLOUD("Nuage manga / écoute", "haptic_soft_tap"),
    INTERRUPTED("Interruption immédiate", "haptic_firm_stop"),
    ERROR_ALERT("Erreur ou blocage", "haptic_alert_pulse"),
}

object BuiltInHapticPatterns {
    val ALL: List<HapticPattern> = listOf(
        HapticPattern(
            id = "haptic_soft_tap",
            name = "Impulsion douce",
            isBuiltIn = true,
            segments = listOf(
                HapticSegment(pauseBeforeMs = 0L, durationMs = 24L, amplitude = 120),
            ),
        ),
        HapticPattern(
            id = "haptic_double_tick",
            name = "Double tic",
            isBuiltIn = true,
            segments = listOf(
                HapticSegment(pauseBeforeMs = 0L, durationMs = 22L, amplitude = 145),
                HapticSegment(pauseBeforeMs = 55L, durationMs = 30L, amplitude = 195),
            ),
        ),
        HapticPattern(
            id = "haptic_calm_rise",
            name = "Montée calme",
            isBuiltIn = true,
            segments = listOf(
                HapticSegment(pauseBeforeMs = 0L, durationMs = 35L, amplitude = 90),
                HapticSegment(pauseBeforeMs = 35L, durationMs = 45L, amplitude = 150),
                HapticSegment(pauseBeforeMs = 35L, durationMs = 55L, amplitude = 215),
            ),
        ),
        HapticPattern(
            id = "haptic_firm_stop",
            name = "Arrêt net",
            isBuiltIn = true,
            segments = listOf(
                HapticSegment(pauseBeforeMs = 0L, durationMs = 60L, amplitude = 235),
            ),
        ),
        HapticPattern(
            id = "haptic_alert_pulse",
            name = "Double alerte",
            isBuiltIn = true,
            segments = listOf(
                HapticSegment(pauseBeforeMs = 0L, durationMs = 50L, amplitude = 220),
                HapticSegment(pauseBeforeMs = 80L, durationMs = 50L, amplitude = 240),
                HapticSegment(pauseBeforeMs = 80L, durationMs = 35L, amplitude = 140),
            ),
        ),
    )

    val DEFAULT_BINDINGS: Map<HapticActionKey, String> =
        HapticActionKey.entries.associateWith { it.defaultPatternId }
}

/**
 * Réglages haptiques isolés du ThemeProfile visuel (DataStore dédié).
 */
data class HapticSettings(
    val enabled: Boolean = true,
    val strictQuietMute: Boolean = true,
    val globalIntensityScale: Float = 0.85f, // 0.2f..1.0f
    val customPatterns: List<HapticPattern> = emptyList(),
    val actionBindings: Map<HapticActionKey, String> = BuiltInHapticPatterns.DEFAULT_BINDINGS,
) {
    val allPatterns: List<HapticPattern>
        get() = BuiltInHapticPatterns.ALL + customPatterns

    fun patternForAction(action: HapticActionKey): HapticPattern {
        val targetId = actionBindings[action] ?: action.defaultPatternId
        return allPatterns.firstOrNull { it.id == targetId } ?: BuiltInHapticPatterns.ALL.first()
    }

    fun normalized(): HapticSettings = copy(
        globalIntensityScale = globalIntensityScale.coerceIn(0.2f, 1.0f),
        customPatterns = customPatterns.take(12).map { it.normalized() },
        actionBindings = HapticActionKey.entries.associateWith { key ->
            actionBindings[key] ?: key.defaultPatternId
        },
    )
}

/**
 * Réglages de réactivité humaine locale (défaut : Équilibré 0.55).
 */
data class HumanReactivitySettings(
    val humanityLevel: Float = 0.55f, // 0 = très sobre, 0.55 = équilibré, 1 = chaleureux
    val tolerateStutterAndHesitations: Boolean = true,
    val fatigueShortReplies: Boolean = true,
    val allowImmediateInterrupt: Boolean = true,
    val strictLocalGuardrails: Boolean = true,
) {
    val profileLabel: String
        get() = when {
            humanityLevel < 0.35f -> "Sobre & direct"
            humanityLevel <= 0.7f -> "Équilibré"
            else -> "Chaleureux"
        }

    fun normalized(): HumanReactivitySettings = copy(
        humanityLevel = humanityLevel.coerceIn(0f, 1f),
    )
}

data class ExperienceSnapshot(
    val haptic: HapticSettings = HapticSettings(),
    val human: HumanReactivitySettings = HumanReactivitySettings(),
)

object ExperienceCodec {
    fun patternsToJson(patterns: List<HapticPattern>): String = JSONArray().apply {
        patterns.filterNot { it.isBuiltIn }.take(12).forEach { pattern ->
            put(JSONObject().apply {
                put("id", pattern.id)
                put("name", pattern.name)
                put("segments", JSONArray().apply {
                    pattern.segments.take(8).forEach { seg ->
                        put(JSONObject().apply {
                            put("pauseBeforeMs", seg.pauseBeforeMs)
                            put("durationMs", seg.durationMs)
                            put("amplitude", seg.amplitude)
                        })
                    }
                })
            })
        }
    }.toString()

    fun patternsFromJson(raw: String): List<HapticPattern> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until minOf(arr.length(), 12)) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val name = o.optString("name").trim()
                    val segArr = o.optJSONArray("segments") ?: continue
                    val segs = buildList {
                        for (j in 0 until minOf(segArr.length(), 8)) {
                            val s = segArr.optJSONObject(j) ?: continue
                            add(
                                HapticSegment(
                                    pauseBeforeMs = s.optLong("pauseBeforeMs", 0L),
                                    durationMs = s.optLong("durationMs", 35L),
                                    amplitude = s.optInt("amplitude", 180),
                                ).normalized()
                            )
                        }
                    }
                    if (id.isNotEmpty() && name.isNotEmpty() && segs.isNotEmpty()) {
                        add(HapticPattern(id = id, name = name, segments = segs).normalized())
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun bindingsToJson(bindings: Map<HapticActionKey, String>): String = JSONObject().apply {
        HapticActionKey.entries.forEach { key ->
            put(key.name, bindings[key] ?: key.defaultPatternId)
        }
    }.toString()

    fun bindingsFromJson(raw: String): Map<HapticActionKey, String> {
        if (raw.isBlank()) return BuiltInHapticPatterns.DEFAULT_BINDINGS
        return runCatching {
            val obj = JSONObject(raw)
            HapticActionKey.entries.associateWith { key ->
                obj.optString(key.name).ifBlank { key.defaultPatternId }
            }
        }.getOrDefault(BuiltInHapticPatterns.DEFAULT_BINDINGS)
    }
}
