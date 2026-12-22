package com.adrien.assistant.data.experience

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Magasin DataStore dédié aux réglages haptiques et de réactivité humaine.
 * Totalement séparé de ThemeProfile (adrien_theme_profile) et de Room métier.
 */
private val Context.experienceDataStore by preferencesDataStore(name = "adrien_experience_settings")

class ExperiencePreferencesRepository(private val context: Context) {

    private object Keys {
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val HAPTIC_STRICT_QUIET = booleanPreferencesKey("haptic_strict_quiet")
        val HAPTIC_INTENSITY_SCALE = floatPreferencesKey("haptic_intensity_scale")
        val HAPTIC_CUSTOM_PATTERNS = stringPreferencesKey("haptic_custom_patterns_json")
        val HAPTIC_BINDINGS = stringPreferencesKey("haptic_action_bindings_json")

        val HUMAN_LEVEL = floatPreferencesKey("human_level")
        val HUMAN_STUTTER = booleanPreferencesKey("human_tolerate_stutter")
        val HUMAN_FATIGUE_SHORT = booleanPreferencesKey("human_fatigue_short")
        val HUMAN_INSTANT_INTERRUPT = booleanPreferencesKey("human_instant_interrupt")
        val HUMAN_LOCAL_GUARDRAILS = booleanPreferencesKey("human_local_guardrails")
    }

    val snapshotFlow: Flow<ExperienceSnapshot> = context.experienceDataStore.data.map { prefs ->
        val haptic = HapticSettings(
            enabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
            strictQuietMute = prefs[Keys.HAPTIC_STRICT_QUIET] ?: true,
            globalIntensityScale = prefs[Keys.HAPTIC_INTENSITY_SCALE] ?: 0.85f,
            customPatterns = ExperienceCodec.patternsFromJson(
                prefs[Keys.HAPTIC_CUSTOM_PATTERNS] ?: ""
            ),
            actionBindings = ExperienceCodec.bindingsFromJson(
                prefs[Keys.HAPTIC_BINDINGS] ?: ""
            ),
        ).normalized()

        val human = HumanReactivitySettings(
            humanityLevel = prefs[Keys.HUMAN_LEVEL] ?: 0.55f,
            tolerateStutterAndHesitations = prefs[Keys.HUMAN_STUTTER] ?: true,
            fatigueShortReplies = prefs[Keys.HUMAN_FATIGUE_SHORT] ?: true,
            allowImmediateInterrupt = prefs[Keys.HUMAN_INSTANT_INTERRUPT] ?: true,
            strictLocalGuardrails = prefs[Keys.HUMAN_LOCAL_GUARDRAILS] ?: true,
        ).normalized()

        ExperienceSnapshot(haptic = haptic, human = human)
    }

    suspend fun saveHapticSettings(settings: HapticSettings) {
        val norm = settings.normalized()
        context.experienceDataStore.edit { prefs ->
            prefs[Keys.HAPTIC_ENABLED] = norm.enabled
            prefs[Keys.HAPTIC_STRICT_QUIET] = norm.strictQuietMute
            prefs[Keys.HAPTIC_INTENSITY_SCALE] = norm.globalIntensityScale
            prefs[Keys.HAPTIC_CUSTOM_PATTERNS] = ExperienceCodec.patternsToJson(norm.customPatterns)
            prefs[Keys.HAPTIC_BINDINGS] = ExperienceCodec.bindingsToJson(norm.actionBindings)
        }
    }

    suspend fun saveCustomPattern(name: String, segments: List<HapticSegment>): HapticPattern {
        val cleanPattern = HapticPattern(
            id = "haptic_custom_${UUID.randomUUID().toString().take(8)}",
            name = name,
            segments = segments,
            isBuiltIn = false,
        ).normalized()
        context.experienceDataStore.edit { prefs ->
            val current = ExperienceCodec.patternsFromJson(
                prefs[Keys.HAPTIC_CUSTOM_PATTERNS] ?: ""
            ).toMutableList()
            current.add(0, cleanPattern)
            prefs[Keys.HAPTIC_CUSTOM_PATTERNS] = ExperienceCodec.patternsToJson(current)
        }
        return cleanPattern
    }

    suspend fun deleteCustomPattern(patternId: String) {
        context.experienceDataStore.edit { prefs ->
            val filtered = ExperienceCodec.patternsFromJson(
                prefs[Keys.HAPTIC_CUSTOM_PATTERNS] ?: ""
            ).filterNot { it.id == patternId }
            prefs[Keys.HAPTIC_CUSTOM_PATTERNS] = ExperienceCodec.patternsToJson(filtered)

            val bindings = ExperienceCodec.bindingsFromJson(
                prefs[Keys.HAPTIC_BINDINGS] ?: ""
            ).mapValues { (key, id) -> if (id == patternId) key.defaultPatternId else id }
            prefs[Keys.HAPTIC_BINDINGS] = ExperienceCodec.bindingsToJson(bindings)
        }
    }

    suspend fun bindAction(action: HapticActionKey, patternId: String) {
        context.experienceDataStore.edit { prefs ->
            val updated = ExperienceCodec.bindingsFromJson(
                prefs[Keys.HAPTIC_BINDINGS] ?: ""
            ).toMutableMap()
            updated[action] = patternId
            prefs[Keys.HAPTIC_BINDINGS] = ExperienceCodec.bindingsToJson(updated)
        }
    }

    suspend fun saveHumanSettings(settings: HumanReactivitySettings) {
        val norm = settings.normalized()
        context.experienceDataStore.edit { prefs ->
            prefs[Keys.HUMAN_LEVEL] = norm.humanityLevel
            prefs[Keys.HUMAN_STUTTER] = norm.tolerateStutterAndHesitations
            prefs[Keys.HUMAN_FATIGUE_SHORT] = norm.fatigueShortReplies
            prefs[Keys.HUMAN_INSTANT_INTERRUPT] = norm.allowImmediateInterrupt
            prefs[Keys.HUMAN_LOCAL_GUARDRAILS] = norm.strictLocalGuardrails
        }
    }
}
