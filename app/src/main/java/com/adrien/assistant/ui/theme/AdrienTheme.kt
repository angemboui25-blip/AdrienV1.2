package com.adrien.assistant.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adrien.assistant.data.preferences.ThemeMode
import com.adrien.assistant.data.preferences.ThemeProfile
import com.adrien.assistant.data.preferences.TypographyStyle

data class AdrienVisualTokens(
    val glassIntensity: Float = 0.55f,
    val densityMultiplier: Float = 1.0f,
    val cardCornerRadius: Dp = 18.dp,
    val wavePrimary: Color = Color(0xFF06B6D4),
    val waveSecondary: Color = Color(0xFFD946EF),
    val waveAccent: Color = Color(0xFF6366F1),
    val isDark: Boolean = true,
)

val LocalAdrienVisualTokens = staticCompositionLocalOf { AdrienVisualTokens() }

@Composable
fun AdrienTheme(
    profile: ThemeProfile,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val useDark = when (profile.mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val pColor = Color(profile.primaryHex)
    val sColor = Color(profile.secondaryHex)
    val aColor = Color(profile.accentHex)

    val dynamicEligible = profile.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val baseColors = when {
        dynamicEligible && useDark -> dynamicDarkColorScheme(context)
        dynamicEligible && !useDark -> dynamicLightColorScheme(context)
        useDark -> darkColorScheme(
            primary = pColor,
            secondary = sColor,
            tertiary = aColor,
            background = if (profile.highContrast) Color(0xFF000000) else Color(0xFF0B0F1A),
            surface = if (profile.highContrast) Color(0xFF0C0F14) else Color(0xFF141926),
            surfaceVariant = if (profile.highContrast) Color(0xFF1B2230) else Color(0xFF1E2638),
            onBackground = Color.White,
            onSurface = Color.White,
        )
        else -> lightColorScheme(
            primary = pColor,
            secondary = sColor,
            tertiary = aColor,
            background = if (profile.highContrast) Color.White else Color(0xFFF5F7FB),
            surface = Color.White,
            surfaceVariant = if (profile.highContrast) Color(0xFFE2E8F0) else Color(0xFFEDF1F7),
            onBackground = if (profile.highContrast) Color.Black else Color(0xFF0F172A),
            onSurface = if (profile.highContrast) Color.Black else Color(0xFF0F172A),
        )
    }

    val fontFamily = when (profile.typographyStyle) {
        TypographyStyle.SANS -> FontFamily.SansSerif
        TypographyStyle.ROUNDED -> FontFamily.SansSerif
        TypographyStyle.SERIF -> FontFamily.Serif
    }
    val fScale = profile.fontScale.coerceIn(0.9f, 1.25f)
    val defaultTypo = Typography()
    val customTypo = Typography(
        displayLarge = defaultTypo.displayLarge.copy(fontFamily = fontFamily),
        headlineMedium = defaultTypo.headlineMedium.copy(
            fontFamily = fontFamily,
            fontSize = (26f * fScale).sp,
        ),
        headlineSmall = defaultTypo.headlineSmall.copy(
            fontFamily = fontFamily,
            fontSize = (22f * fScale).sp,
        ),
        titleMedium = defaultTypo.titleMedium.copy(
            fontFamily = fontFamily,
            fontSize = (16f * fScale).sp,
        ),
        titleSmall = defaultTypo.titleSmall.copy(
            fontFamily = fontFamily,
            fontSize = (14f * fScale).sp,
        ),
        bodyLarge = defaultTypo.bodyLarge.copy(
            fontFamily = fontFamily,
            fontSize = (16f * fScale).sp,
        ),
        bodyMedium = defaultTypo.bodyMedium.copy(
            fontFamily = fontFamily,
            fontSize = (14f * fScale).sp,
        ),
        bodySmall = defaultTypo.bodySmall.copy(
            fontFamily = fontFamily,
            fontSize = (12f * fScale).sp,
        ),
        labelLarge = defaultTypo.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = defaultTypo.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = defaultTypo.labelSmall.copy(fontFamily = fontFamily),
    )

    val cScale = profile.cornerScale.coerceIn(0.7f, 1.4f)
    val customShapes = Shapes(
        small = RoundedCornerShape((8f * cScale).dp),
        medium = RoundedCornerShape((14f * cScale).dp),
        large = RoundedCornerShape((20f * cScale).dp),
        extraLarge = RoundedCornerShape((26f * cScale).dp),
    )

    val tokens = AdrienVisualTokens(
        glassIntensity = profile.glassIntensity,
        densityMultiplier = profile.layoutDensity.spacingMultiplier,
        cardCornerRadius = (18f * cScale).dp,
        wavePrimary = if (dynamicEligible) baseColors.primary else pColor,
        waveSecondary = if (dynamicEligible) baseColors.secondary else sColor,
        waveAccent = if (dynamicEligible) baseColors.tertiary else aColor,
        isDark = useDark,
    )

    CompositionLocalProvider(LocalAdrienVisualTokens provides tokens) {
        MaterialTheme(
            colorScheme = baseColors,
            typography = customTypo,
            shapes = customShapes,
            content = content,
        )
    }
}
