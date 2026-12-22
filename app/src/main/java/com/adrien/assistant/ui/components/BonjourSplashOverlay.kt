package com.adrien.assistant.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val BONJOUR_GREETINGS = listOf(
    "Bonjour",
    "Hello",
    "Hola",
    "Ciao",
    "Konnichiwa",
    "Mbote",
    "Hallo",
    "Olá",
)

/**
 * Séquence d'ouverture courte style nouvel iPhone.
 * - Vitesse réglable (0,5× à 2×)
 * - Bouton « Passer » visible dès la 1re seconde
 * - Respecte le mode nuit / heures calmes (teinte atténuée, zéro son ni vibration)
 */
@Composable
fun BonjourSplashOverlay(
    speedMultiplier: Float,
    isNightOrQuiet: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    onFinish: () -> Unit,
) {
    val safeSpeed = speedMultiplier.coerceIn(0.5f, 2.0f)
    val stepDurationMs = (620f / safeSpeed).toLong().coerceIn(260L, 1400L)
    var index by remember { mutableIntStateOf(0) }

    LaunchedEffect(safeSpeed) {
        for (i in BONJOUR_GREETINGS.indices) {
            index = i
            delay(stepDurationMs)
        }
        onFinish()
    }

    val backgroundBrush = if (isNightOrQuiet) {
        Brush.radialGradient(
            colors = listOf(
                Color(0xFF0A0F1D),
                Color(0xFF05070E),
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF0C1224),
                Color(0xFF151C36),
                Color(0xFF090D18),
            )
        )
    }

    val glowAlpha = if (isNightOrQuiet) 0.55f else 0.92f
    val textBrush = Brush.linearGradient(
        colors = listOf(
            primaryColor.copy(alpha = glowAlpha),
            secondaryColor.copy(alpha = glowAlpha),
            accentColor.copy(alpha = glowAlpha),
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .safeDrawingPadding()
            .padding(24.dp),
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AnimatedContent(
                targetState = BONJOUR_GREETINGS[index],
                transitionSpec = {
                    val fadeMs = (240f / safeSpeed).toInt().coerceIn(110, 480)
                    (fadeIn(animationSpec = tween(fadeMs)) +
                        scaleIn(initialScale = 0.94f, animationSpec = tween(fadeMs)))
                        .togetherWith(fadeOut(animationSpec = tween(fadeMs)))
                },
                label = "bonjour_greeting",
            ) { word ->
                Text(
                    text = word,
                    style = MaterialTheme.typography.displayLarge.copy(
                        brush = textBrush,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = FontStyle.Italic,
                        letterSpacing = (-1.0).sp,
                    ),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = if (isNightOrQuiet) "Adrien · Mode calme" else "Adrien · v1.2",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = if (isNightOrQuiet) 0.45f else 0.65f),
            )
        }

        // Bouton « Passer » visible dès la toute première milliseconde
        TextButton(
            onClick = onFinish,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .background(
                    color = Color.White.copy(alpha = if (isNightOrQuiet) 0.06f else 0.12f),
                    shape = RoundedCornerShape(20.dp),
                ),
        ) {
            Text(
                text = "Passer",
                color = Color.White.copy(alpha = if (isNightOrQuiet) 0.72f else 0.92f),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
