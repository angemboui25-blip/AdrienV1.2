package com.adrien.assistant.data.preferences

import org.json.JSONArray
import org.json.JSONObject

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class AccentPreset(val label: String, val primaryHex: Long, val secondaryHex: Long, val accentHex: Long) {
    NEON_WAVE("Nuit Néon", 0xFF06B6D4, 0xFFD946EF, 0xFF6366F1),
    COBALT("Cobalt", 0xFF2563EB, 0xFF0EA5E9, 0xFF4F46E5),
    EMERALD("Émeraude", 0xFF059669, 0xFF14B8A6, 0xFF0284C7),
    INDIGO("Indigo", 0xFF4F46E5, 0xFFA855F7, 0xFF06B6D4),
    SLATE("Ardoise", 0xFF475569, 0xFF64748B, 0xFF0EA5E9),
}

enum class TypographyStyle(val label: String) {
    SANS("Sans"),
    ROUNDED("Arrondie"),
    SERIF("Serif"),
}

enum class LayoutDensity(val label: String, val spacingMultiplier: Float) {
    COMPACT("Compact", 0.8f),
    BALANCED("Équilibré", 1.0f),
    AIRY("Aéré", 1.2f),
}

/**
 * États visuels de la sphère d'ondes lumineuses (non persistés en base métier).
 */
enum class AvatarVisualState(val label: String) {
    IDLE("Repos"),
    LISTENING("Écoute"),
    THINKING("Réflexion"),
    RESPONDING("Réponse"),
}

enum class AvatarBubbleStyle(val label: String) {
    NORMAL_BAR("Barre Normale"),
    MANGA_LIQUID_GLASS("Nuage Manga (Liquide Glace) ✦"),
}

/**
 * Préférences visuelles purement locales (Jetpack DataStore).
 * Totalement indépendantes de la base métier Room et de BackupManager.
 */
data class ThemeProfile(
    val mode: ThemeMode = ThemeMode.DARK,
    val useDynamicColor: Boolean = true,
    val accent: AccentPreset = AccentPreset.NEON_WAVE,
    val primaryHex: Long = AccentPreset.NEON_WAVE.primaryHex,
    val secondaryHex: Long = AccentPreset.NEON_WAVE.secondaryHex,
    val accentHex: Long = AccentPreset.NEON_WAVE.accentHex,
    val highContrast: Boolean = false,
    val glassIntensity: Float = 0.55f, // 0f..1f
    val typographyStyle: TypographyStyle = TypographyStyle.SANS,
    val fontScale: Float = 1.0f, // 0.9f..1.25f
    val layoutDensity: LayoutDensity = LayoutDensity.BALANCED,
    val cornerScale: Float = 1.0f, // 0.7f..1.4f
    val hasSeenGreeting: Boolean = false,
    val greetingSpeed: Float = 1.0f, // 0.5f..2.0f
    val avatarBubbleStyle: AvatarBubbleStyle = AvatarBubbleStyle.MANGA_LIQUID_GLASS,
    val bubbleEnabled: Boolean = false, // Masquée/repliée par défaut au 1er lancement
    val quietHoursEnabled: Boolean = true,
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 7,
) {
    fun normalized(): ThemeProfile = copy(
        glassIntensity = glassIntensity.coerceIn(0f, 1f),
        fontScale = fontScale.coerceIn(0.9f, 1.25f),
        cornerScale = cornerScale.coerceIn(0.7f, 1.4f),
        greetingSpeed = greetingSpeed.coerceIn(0.5f, 2.0f),
        quietStartHour = quietStartHour.coerceIn(0, 23),
        quietEndHour = quietEndHour.coerceIn(0, 23),
        primaryHex = primaryHex or 0xFF000000,
        secondaryHex = secondaryHex or 0xFF000000,
        accentHex = accentHex or 0xFF000000,
    )
}

data class ThemePreset(
    val id: String,
    val name: String,
    val profile: ThemeProfile,
    val isBuiltIn: Boolean = false,
)

object BuiltInThemePresets {
    val ALL: List<ThemePreset> = listOf(
        ThemePreset(
            id = "preset_neon_night",
            name = "Nuit Néon",
            isBuiltIn = true,
            profile = ThemeProfile(
                mode = ThemeMode.DARK,
                useDynamicColor = false,
                accent = AccentPreset.NEON_WAVE,
                primaryHex = 0xFF06B6D4,
                secondaryHex = 0xFFD946EF,
                accentHex = 0xFF6366F1,
                glassIntensity = 0.65f,
                typographyStyle = TypographyStyle.ROUNDED,
                layoutDensity = LayoutDensity.BALANCED,
                cornerScale = 1.15f,
            ),
        ),
        ThemePreset(
            id = "preset_dawn_calm",
            name = "Aube Calme",
            isBuiltIn = true,
            profile = ThemeProfile(
                mode = ThemeMode.LIGHT,
                useDynamicColor = false,
                accent = AccentPreset.COBALT,
                primaryHex = 0xFF2563EB,
                secondaryHex = 0xFF0EA5E9,
                accentHex = 0xFF4F46E5,
                glassIntensity = 0.45f,
                typographyStyle = TypographyStyle.SANS,
                layoutDensity = LayoutDensity.AIRY,
                cornerScale = 1.0f,
            ),
        ),
        ThemePreset(
            id = "preset_high_contrast",
            name = "Contraste Net",
            isBuiltIn = true,
            profile = ThemeProfile(
                mode = ThemeMode.DARK,
                useDynamicColor = false,
                accent = AccentPreset.EMERALD,
                primaryHex = 0xFF2DD4BF,
                secondaryHex = 0xFF38BDF8,
                accentHex = 0xFF818CF8,
                highContrast = true,
                glassIntensity = 0.15f,
                typographyStyle = TypographyStyle.SANS,
                fontScale = 1.08f,
                layoutDensity = LayoutDensity.BALANCED,
                cornerScale = 0.85f,
            ),
        ),
    )
}

/**
 * Sérialisation JSON versionnée strictement dédiée aux préférences visuelles.
 * Ne contient JAMAIS de tâches, rappels ni journal métier.
 */
object ThemeProfileCodec {
    const val SCHEMA_VERSION = 1
    private const val MAX_JSON_BYTES = 250_000

    fun profileToJson(profile: ThemeProfile): JSONObject {
        val p = profile.normalized()
        return JSONObject().apply {
            put("mode", p.mode.name)
            put("useDynamicColor", p.useDynamicColor)
            put("accent", p.accent.name)
            put("primaryHex", p.primaryHex)
            put("secondaryHex", p.secondaryHex)
            put("accentHex", p.accentHex)
            put("highContrast", p.highContrast)
            put("glassIntensity", p.glassIntensity.toDouble())
            put("typographyStyle", p.typographyStyle.name)
            put("fontScale", p.fontScale.toDouble())
            put("layoutDensity", p.layoutDensity.name)
            put("cornerScale", p.cornerScale.toDouble())
            put("hasSeenGreeting", p.hasSeenGreeting)
            put("greetingSpeed", p.greetingSpeed.toDouble())
            put("avatarBubbleStyle", p.avatarBubbleStyle.name)
            put("bubbleEnabled", p.bubbleEnabled)
            put("quietHoursEnabled", p.quietHoursEnabled)
            put("quietStartHour", p.quietStartHour)
            put("quietEndHour", p.quietEndHour)
        }
    }

    fun profileFromJson(obj: JSONObject): ThemeProfile {
        val mode = runCatching { ThemeMode.valueOf(obj.optString("mode")) }
            .getOrDefault(ThemeMode.DARK)
        val accent = runCatching { AccentPreset.valueOf(obj.optString("accent")) }
            .getOrDefault(AccentPreset.NEON_WAVE)
        val typo = runCatching { TypographyStyle.valueOf(obj.optString("typographyStyle")) }
            .getOrDefault(TypographyStyle.SANS)
        val density = runCatching { LayoutDensity.valueOf(obj.optString("layoutDensity")) }
            .getOrDefault(LayoutDensity.BALANCED)
        val bubbleStyle = runCatching { AvatarBubbleStyle.valueOf(obj.optString("avatarBubbleStyle")) }
            .getOrDefault(AvatarBubbleStyle.MANGA_LIQUID_GLASS)

        return ThemeProfile(
            mode = mode,
            useDynamicColor = obj.optBoolean("useDynamicColor", true),
            accent = accent,
            primaryHex = obj.optLong("primaryHex", accent.primaryHex),
            secondaryHex = obj.optLong("secondaryHex", accent.secondaryHex),
            accentHex = obj.optLong("accentHex", accent.accentHex),
            highContrast = obj.optBoolean("highContrast", false),
            glassIntensity = obj.optDouble("glassIntensity", 0.55).toFloat(),
            typographyStyle = typo,
            fontScale = obj.optDouble("fontScale", 1.0).toFloat(),
            layoutDensity = density,
            cornerScale = obj.optDouble("cornerScale", 1.0).toFloat(),
            hasSeenGreeting = obj.optBoolean("hasSeenGreeting", true),
            greetingSpeed = obj.optDouble("greetingSpeed", 1.0).toFloat(),
            avatarBubbleStyle = bubbleStyle,
            bubbleEnabled = obj.optBoolean("bubbleEnabled", false),
            quietHoursEnabled = obj.optBoolean("quietHoursEnabled", true),
            quietStartHour = obj.optInt("quietStartHour", 22),
            quietEndHour = obj.optInt("quietEndHour", 7),
        ).normalized()
    }

    fun presetsToJsonString(presets: List<ThemePreset>): String =
        JSONArray().apply {
            presets.filterNot { it.isBuiltIn }.take(20).forEach { preset ->
                put(JSONObject().apply {
                    put("id", preset.id)
                    put("name", preset.name.take(40))
                    put("profile", profileToJson(preset.profile))
                })
            }
        }.toString()

    fun presetsFromJsonString(raw: String): List<ThemePreset> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until minOf(arr.length(), 20)) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim().take(64)
                    val name = o.optString("name").trim().take(40)
                    val pObj = o.optJSONObject("profile") ?: continue
                    if (id.isNotEmpty() && name.isNotEmpty()) {
                        add(ThemePreset(id = id, name = name, profile = profileFromJson(pObj)))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun exportBundleJson(activeProfile: ThemeProfile, customPresets: List<ThemePreset>): String =
        JSONObject().apply {
            put("app", "adrien-v1.2-theme")
            put("schemaVersion", SCHEMA_VERSION)
            put("exportedAtEpochMs", System.currentTimeMillis())
            put("activeProfile", profileToJson(activeProfile))
            put("customPresets", JSONArray(presetsToJsonString(customPresets)))
        }.toString(2)

    fun importBundleJson(rawJson: String): Result<Pair<ThemeProfile, List<ThemePreset>>> = runCatching {
        require(rawJson.isNotBlank()) { "Fichier thème vide." }
        require(rawJson.toByteArray(Charsets.UTF_8).size <= MAX_JSON_BYTES) {
            "Fichier thème trop volumineux (max 250 Ko)."
        }
        val root = JSONObject(rawJson)
        val version = root.optInt("schemaVersion", -1)
        require(version == SCHEMA_VERSION) {
            "Version ThemeProfile incompatible ($version)."
        }
        val activeObj = root.optJSONObject("activeProfile")
            ?: throw IllegalArgumentException("Champ activeProfile manquant.")
        val activeProfile = profileFromJson(activeObj)
        val presetsArr = root.optJSONArray("customPresets") ?: JSONArray()
        val importedPresets = presetsFromJsonString(presetsArr.toString())
        activeProfile to importedPresets
    }
}
