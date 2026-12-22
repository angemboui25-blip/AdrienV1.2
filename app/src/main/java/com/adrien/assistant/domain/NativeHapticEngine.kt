package com.adrien.assistant.domain

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.adrien.assistant.data.experience.HapticActionKey
import com.adrien.assistant.data.experience.HapticPattern
import com.adrien.assistant.data.experience.HapticSettings
import com.adrien.assistant.data.preferences.ThemeProfile

data class HapticPlayResult(
    val played: Boolean,
    val reason: String,
    val usedAmplitudeFallback: Boolean = false,
)

/**
 * Moteur haptique natif Android basé sur VibrationEffect (API 26+).
 * Respecte strictement : mode nuit / heures calmes, mode silencieux système,
 * et absence éventuelle de contrôle d'amplitude matériel.
 */
class NativeHapticEngine(context: Context) {

    private val appContext = context.applicationContext

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    val hasVibrator: Boolean
        get() = vibrator?.hasVibrator() == true

    val hasAmplitudeControl: Boolean
        get() = vibrator?.hasAmplitudeControl() == true

    fun cancel() {
        runCatching { vibrator?.cancel() }
    }

    fun playForAction(
        action: HapticActionKey,
        settings: HapticSettings,
        themeProfile: ThemeProfile,
        isNightUi: Boolean,
    ): HapticPlayResult {
        val pattern = settings.patternForAction(action)
        return playPattern(
            pattern = pattern,
            settings = settings,
            themeProfile = themeProfile,
            isNightUi = isNightUi,
        )
    }

    fun playPattern(
        pattern: HapticPattern,
        settings: HapticSettings,
        themeProfile: ThemeProfile,
        isNightUi: Boolean,
    ): HapticPlayResult {
        if (!settings.enabled) {
            return HapticPlayResult(played = false, reason = "Haptique désactivée.")
        }
        val quietNow = QuietHoursPolicy.isWithinQuietHours(System.currentTimeMillis(), themeProfile)
        if (settings.strictQuietMute && (quietNow || isNightUi && quietNow)) {
            cancel()
            return HapticPlayResult(played = false, reason = "Bloquée (heures calmes / nuit).")
        }
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (settings.strictQuietMute && audioManager?.ringerMode == AudioManager.RINGER_MODE_SILENT) {
            cancel()
            return HapticPlayResult(played = false, reason = "Bloquée (téléphone en silence).")
        }
        val vib = vibrator
        if (vib == null || !vib.hasVibrator()) {
            return HapticPlayResult(played = false, reason = "Aucun moteur haptique détecté.")
        }

        val (rawTimings, rawAmplitudes) = pattern.toTimingsAndAmplitudes()
        if (rawTimings.isEmpty()) {
            return HapticPlayResult(played = false, reason = "Motif vide.")
        }

        val scale = settings.globalIntensityScale.coerceIn(0.2f, 1.0f)
        val scaledAmplitudes = IntArray(rawAmplitudes.size) { i ->
            val amp = rawAmplitudes[i]
            if (amp <= 0) 0 else (amp * scale).toInt().coerceIn(1, 255)
        }

        val amplitudeFallback = !vib.hasAmplitudeControl()
        val effect = if (!amplitudeFallback) {
            VibrationEffect.createWaveform(rawTimings, scaledAmplitudes, -1)
        } else {
            // Repli sûr : construit une alternance stricte [pause, vibration, pause, vibration...]
            val alt = mutableListOf<Long>()
            var expectingOn = false
            rawTimings.forEachIndexed { idx, dur ->
                if (dur <= 0L) return@forEachIndexed
                val isOn = rawAmplitudes[idx] > 0
                if (alt.isEmpty()) {
                    if (isOn) alt.add(0L)
                    alt.add(dur)
                    expectingOn = !isOn
                } else if (isOn == !expectingOn) {
                    // Même état que le segment précédent : fusionne la durée
                    alt[alt.lastIndex] = alt.last() + dur
                } else {
                    alt.add(dur)
                    expectingOn = !isOn
                }
            }
            VibrationEffect.createWaveform(alt.toLongArray(), -1)
        }

        return runCatching {
            vib.cancel()
            vib.vibrate(effect)
            HapticPlayResult(
                played = true,
                reason = if (amplitudeFallback) {
                    "Motif « ${pattern.name} » lancé (amplitude fixe matériel)."
                } else {
                    "Motif « ${pattern.name} » lancé."
                },
                usedAmplitudeFallback = amplitudeFallback,
            )
        }.getOrElse { err ->
            HapticPlayResult(
                played = false,
                reason = "Erreur vibration : ${err.message ?: "indisponible"}",
            )
        }
    }
}
