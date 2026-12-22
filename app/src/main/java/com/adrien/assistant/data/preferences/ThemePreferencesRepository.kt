package com.adrien.assistant.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.themeDataStore by preferencesDataStore(name = "adrien_theme_profile")

data class ThemePreferencesSnapshot(
    val activeProfile: ThemeProfile = ThemeProfile(),
    val customPresets: List<ThemePreset> = emptyList(),
) {
    val allPresets: List<ThemePreset>
        get() = BuiltInThemePresets.ALL + customPresets
}

class ThemePreferencesRepository(private val context: Context) {

    private object Keys {
        val MODE = stringPreferencesKey("theme_mode")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val ACCENT = stringPreferencesKey("accent_preset")
        val PRIMARY_HEX = longPreferencesKey("primary_hex")
        val SECONDARY_HEX = longPreferencesKey("secondary_hex")
        val ACCENT_HEX = longPreferencesKey("accent_hex")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val GLASS_INTENSITY = floatPreferencesKey("glass_intensity")
        val TYPO_STYLE = stringPreferencesKey("typography_style")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val LAYOUT_DENSITY = stringPreferencesKey("layout_density")
        val CORNER_SCALE = floatPreferencesKey("corner_scale")
        val HAS_SEEN_GREETING = booleanPreferencesKey("has_seen_greeting")
        val GREETING_SPEED = floatPreferencesKey("greeting_speed")
        val AVATAR_BUBBLE_STYLE = stringPreferencesKey("avatar_bubble_style")
        val BUBBLE_ENABLED = booleanPreferencesKey("bubble_enabled")
        val QUIET_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_START_HOUR = intPreferencesKey("quiet_start_hour")
        val QUIET_END_HOUR = intPreferencesKey("quiet_end_hour")
        val CUSTOM_PRESETS_JSON = stringPreferencesKey("custom_presets_json")
    }

    val snapshotFlow: Flow<ThemePreferencesSnapshot> = context.themeDataStore.data.map { prefs ->
        val mode = prefs[Keys.MODE]?.let { raw ->
            runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.DARK)
        } ?: ThemeMode.DARK

        val accent = prefs[Keys.ACCENT]?.let { raw ->
            runCatching { AccentPreset.valueOf(raw) }.getOrDefault(AccentPreset.NEON_WAVE)
        } ?: AccentPreset.NEON_WAVE

        val typo = prefs[Keys.TYPO_STYLE]?.let { raw ->
            runCatching { TypographyStyle.valueOf(raw) }.getOrDefault(TypographyStyle.SANS)
        } ?: TypographyStyle.SANS

        val density = prefs[Keys.LAYOUT_DENSITY]?.let { raw ->
            runCatching { LayoutDensity.valueOf(raw) }.getOrDefault(LayoutDensity.BALANCED)
        } ?: LayoutDensity.BALANCED

        val bubbleStyle = prefs[Keys.AVATAR_BUBBLE_STYLE]?.let { raw ->
            runCatching { AvatarBubbleStyle.valueOf(raw) }.getOrDefault(AvatarBubbleStyle.MANGA_LIQUID_GLASS)
        } ?: AvatarBubbleStyle.MANGA_LIQUID_GLASS

        val active = ThemeProfile(
            mode = mode,
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: true,
            accent = accent,
            primaryHex = prefs[Keys.PRIMARY_HEX] ?: accent.primaryHex,
            secondaryHex = prefs[Keys.SECONDARY_HEX] ?: accent.secondaryHex,
            accentHex = prefs[Keys.ACCENT_HEX] ?: accent.accentHex,
            highContrast = prefs[Keys.HIGH_CONTRAST] ?: false,
            glassIntensity = prefs[Keys.GLASS_INTENSITY] ?: 0.55f,
            typographyStyle = typo,
            fontScale = prefs[Keys.FONT_SCALE] ?: 1.0f,
            layoutDensity = density,
            cornerScale = prefs[Keys.CORNER_SCALE] ?: 1.0f,
            hasSeenGreeting = prefs[Keys.HAS_SEEN_GREETING] ?: false,
            greetingSpeed = prefs[Keys.GREETING_SPEED] ?: 1.0f,
            avatarBubbleStyle = bubbleStyle,
            bubbleEnabled = prefs[Keys.BUBBLE_ENABLED] ?: false,
            quietHoursEnabled = prefs[Keys.QUIET_ENABLED] ?: true,
            quietStartHour = prefs[Keys.QUIET_START_HOUR] ?: 22,
            quietEndHour = prefs[Keys.QUIET_END_HOUR] ?: 7,
        ).normalized()

        val customPresets = ThemeProfileCodec.presetsFromJsonString(
            prefs[Keys.CUSTOM_PRESETS_JSON] ?: ""
        )

        ThemePreferencesSnapshot(
            activeProfile = active,
            customPresets = customPresets,
        )
    }

    val themeProfileFlow: Flow<ThemeProfile> = snapshotFlow.map { it.activeProfile }

    private fun androidx.datastore.preferences.core.MutablePreferences.writeProfile(p: ThemeProfile) {
        val norm = p.normalized()
        this[Keys.MODE] = norm.mode.name
        this[Keys.USE_DYNAMIC_COLOR] = norm.useDynamicColor
        this[Keys.ACCENT] = norm.accent.name
        this[Keys.PRIMARY_HEX] = norm.primaryHex
        this[Keys.SECONDARY_HEX] = norm.secondaryHex
        this[Keys.ACCENT_HEX] = norm.accentHex
        this[Keys.HIGH_CONTRAST] = norm.highContrast
        this[Keys.GLASS_INTENSITY] = norm.glassIntensity
        this[Keys.TYPO_STYLE] = norm.typographyStyle.name
        this[Keys.FONT_SCALE] = norm.fontScale
        this[Keys.LAYOUT_DENSITY] = norm.layoutDensity.name
        this[Keys.CORNER_SCALE] = norm.cornerScale
        this[Keys.HAS_SEEN_GREETING] = norm.hasSeenGreeting
        this[Keys.GREETING_SPEED] = norm.greetingSpeed
        this[Keys.AVATAR_BUBBLE_STYLE] = norm.avatarBubbleStyle.name
        this[Keys.BUBBLE_ENABLED] = norm.bubbleEnabled
        this[Keys.QUIET_ENABLED] = norm.quietHoursEnabled
        this[Keys.QUIET_START_HOUR] = norm.quietStartHour
        this[Keys.QUIET_END_HOUR] = norm.quietEndHour
    }

    suspend fun saveProfile(profile: ThemeProfile) {
        context.themeDataStore.edit { it.writeProfile(profile) }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.themeDataStore.edit { it[Keys.MODE] = mode.name }
    }

    suspend fun setAccent(accent: AccentPreset) {
        context.themeDataStore.edit {
            it[Keys.ACCENT] = accent.name
            it[Keys.USE_DYNAMIC_COLOR] = false
            it[Keys.PRIMARY_HEX] = accent.primaryHex
            it[Keys.SECONDARY_HEX] = accent.secondaryHex
            it[Keys.ACCENT_HEX] = accent.accentHex
        }
    }

    suspend fun setCustomPalette(primaryHex: Long, secondaryHex: Long, accentHex: Long) {
        context.themeDataStore.edit {
            it[Keys.USE_DYNAMIC_COLOR] = false
            it[Keys.PRIMARY_HEX] = primaryHex or 0xFF000000
            it[Keys.SECONDARY_HEX] = secondaryHex or 0xFF000000
            it[Keys.ACCENT_HEX] = accentHex or 0xFF000000
        }
    }

    suspend fun setQuietHoursEnabled(enabled: Boolean) {
        context.themeDataStore.edit { it[Keys.QUIET_ENABLED] = enabled }
    }

    suspend fun markGreetingSeen() {
        context.themeDataStore.edit { it[Keys.HAS_SEEN_GREETING] = true }
    }

    suspend fun setGreetingSpeed(speed: Float) {
        context.themeDataStore.edit { it[Keys.GREETING_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setAvatarBubbleStyle(style: AvatarBubbleStyle) {
        context.themeDataStore.edit { it[Keys.AVATAR_BUBBLE_STYLE] = style.name }
    }

    suspend fun setBubbleEnabled(enabled: Boolean) {
        context.themeDataStore.edit { it[Keys.BUBBLE_ENABLED] = enabled }
    }

    suspend fun saveCustomPreset(name: String, profile: ThemeProfile) {
        val cleanName = name.trim().take(40)
        if (cleanName.isEmpty()) return
        context.themeDataStore.edit { prefs ->
            val current = ThemeProfileCodec.presetsFromJsonString(
                prefs[Keys.CUSTOM_PRESETS_JSON] ?: ""
            ).toMutableList()
            val preset = ThemePreset(
                id = "custom_${UUID.randomUUID()}",
                name = cleanName,
                profile = profile.copy(hasSeenGreeting = true).normalized(),
            )
            current.add(0, preset)
            prefs[Keys.CUSTOM_PRESETS_JSON] = ThemeProfileCodec.presetsToJsonString(current)
        }
    }

    suspend fun deleteCustomPreset(presetId: String) {
        context.themeDataStore.edit { prefs ->
            val filtered = ThemeProfileCodec.presetsFromJsonString(
                prefs[Keys.CUSTOM_PRESETS_JSON] ?: ""
            ).filterNot { it.id == presetId }
            prefs[Keys.CUSTOM_PRESETS_JSON] = ThemeProfileCodec.presetsToJsonString(filtered)
        }
    }

    suspend fun importBundle(profile: ThemeProfile, presets: List<ThemePreset>) {
        context.themeDataStore.edit { prefs ->
            // Préserve hasSeenGreeting afin de ne pas bloquer l'utilisateur à l'import
            val keepGreetingSeen = prefs[Keys.HAS_SEEN_GREETING] ?: true
            prefs.writeProfile(profile.copy(hasSeenGreeting = keepGreetingSeen))
            if (presets.isNotEmpty()) {
                prefs[Keys.CUSTOM_PRESETS_JSON] = ThemeProfileCodec.presetsToJsonString(presets)
            }
        }
    }
}
