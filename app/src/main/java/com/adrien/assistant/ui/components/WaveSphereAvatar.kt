package com.adrien.assistant.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.adrien.assistant.data.preferences.AvatarBubbleStyle
import com.adrien.assistant.data.preferences.AvatarVisualState
import com.adrien.assistant.domain.VisionAnalysisResult
import com.adrien.assistant.domain.VisionAnalyzer
import com.adrien.assistant.domain.VisionSource
import com.adrien.assistant.domain.VisionState
import com.adrien.assistant.domain.formatTimestampMs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class AmbientParticle(
    val angleRad: Float,
    val distanceFactor: Float,
    val radiusDp: Float,
    val speedFactor: Float,
)

private val PARTICLES = listOf(
    AmbientParticle(0.3f, 0.72f, 2.2f, 1.0f),
    AmbientParticle(1.4f, 0.84f, 1.8f, -0.8f),
    AmbientParticle(2.3f, 0.76f, 2.5f, 1.2f),
    AmbientParticle(3.2f, 0.88f, 1.6f, -1.1f),
    AmbientParticle(4.1f, 0.74f, 2.0f, 0.9f),
    AmbientParticle(5.0f, 0.82f, 2.3f, -0.7f),
    AmbientParticle(5.8f, 0.79f, 1.7f, 1.4f),
)

private fun phaseProgress(total: Float, start: Float, end: Float): Float =
    ((total - start) / (end - start)).coerceIn(0f, 1f)

/**
 * Zone avatar complète avec :
 * - Double style instantané : [ Barre Normale ] ou [ Nuage Manga (Liquide Glace) ✦ ]
 * - Apparition en cascade fluide depuis la sphère (3 bulles montantes puis nuage)
 * - Adaptation lumineuse thème clair / sombre (bordures dégradées & contraste verre)
 * - Appui court = ouvrir/replier la bulle ; Appui long = déclencheur explicite sûr micro
 * - Masquée par défaut au démarrage (0 bulle active, zéro micro auto).
 */
@Composable
fun WaveSphereZone(
    avatarState: AvatarVisualState,
    bubbleStyle: AvatarBubbleStyle,
    bubbleEnabled: Boolean,
    thoughtText: String?,
    isCloudRequestedByUser: Boolean = false,
    isPreviewActive: Boolean = false,
    isExplicitListeningActive: Boolean = false,
    isAppInForeground: Boolean = false,
    isDark: Boolean = true,
    showControls: Boolean = true,
    visionState: VisionState = VisionState.Idle,
    isScreenShareActive: Boolean = false,
    primaryColor: Color = Color(0xFF06B6D4),
    secondaryColor: Color = Color(0xFFD946EF),
    accentColor: Color = Color(0xFF6366F1),
    glassIntensity: Float = 0.6f,
    onDismissThought: () -> Unit,
    onTapSphere: () -> Unit,
    onLongPressSphere: () -> Unit = {},
    onSelectStyle: (AvatarBubbleStyle) -> Unit = {},
    onToggleBubbleEnabled: (Boolean) -> Unit = {},
    onAnalyzeScreen: () -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onPickVideo: () -> Unit = {},
    onRefreshScreen: () -> Unit = {},
    onStopScreenShare: () -> Unit = {},
    onCancelVision: () -> Unit = {},
    onClearVisionResult: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Règle stricte : 0 bulle au démarrage et JAMAIS de bulle dans l'écran d'accueil
    // au premier plan. Visible uniquement en aperçu Studio (isPreviewActive) ou hors app.
    val showBubble = !thoughtText.isNullOrBlank() &&
        avatarState != AvatarVisualState.RESPONDING &&
        (isPreviewActive || (!isAppInForeground && bubbleEnabled && (avatarState == AvatarVisualState.THINKING || isCloudRequestedByUser)))

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedContent(
            targetState = bubbleStyle,
            transitionSpec = {
                (fadeIn(tween(200)) + scaleIn(initialScale = 0.97f, animationSpec = tween(200))) togetherWith
                    fadeOut(tween(150))
            },
            label = "avatar_bubble_style_switch",
        ) { style ->
            when (style) {
                AvatarBubbleStyle.NORMAL_BAR -> NormalBarAvatarCard(
                    avatarState = avatarState,
                    bubbleEnabled = bubbleEnabled || isPreviewActive,
                    showBubble = showBubble,
                    thoughtText = thoughtText.orEmpty(),
                    primaryColor = primaryColor,
                    onTap = onTapSphere,
                    onLongPress = onLongPressSphere,
                    onDismiss = onDismissThought,
                )
                AvatarBubbleStyle.MANGA_LIQUID_GLASS -> MangaLiquidGlassAvatarCard(
                    avatarState = avatarState,
                    bubbleEnabled = bubbleEnabled || isPreviewActive,
                    showBubble = showBubble,
                    thoughtText = thoughtText.orEmpty(),
                    isExplicitListeningActive = isExplicitListeningActive,
                    isDark = isDark,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    accentColor = accentColor,
                    glassIntensity = glassIntensity,
                    onTapSphere = onTapSphere,
                    onLongPressSphere = onLongPressSphere,
                    onDismissThought = onDismissThought,
                )
            }
        }

        if (showControls) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AvatarBubbleStyle.entries.forEach { option ->
                    FilterChip(
                        selected = bubbleStyle == option,
                        onClick = { onSelectStyle(option) },
                        label = {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        },
                    )
                }
                TextButton(onClick = { onToggleBubbleEnabled(!bubbleEnabled) }) {
                    Icon(
                        imageVector = if (bubbleEnabled) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (bubbleEnabled) "Masquer la bulle" else "Activer la bulle",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            // Actions rapides Vision & Partage d'écran (uniquement sur action explicite)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onAnalyzeScreen,
                    enabled = visionState !is VisionState.AwaitingConsent &&
                        visionState !is VisionState.CapturingScreen,
                ) {
                    Icon(
                        imageVector = Icons.Default.ScreenShare,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Analyser l’écran",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
                OutlinedButton(onClick = onPickPhoto) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Photo",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
                OutlinedButton(onClick = onPickVideo) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Vidéo",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
                // "Stop partage" visible uniquement en capture active
                if (isScreenShareActive) {
                    OutlinedButton(onClick = onRefreshScreen) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Rafraîchir",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    }
                    FilledTonalButton(
                        onClick = onStopScreenShare,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Default.StopScreenShare,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Stop partage",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (visionState !is VisionState.Idle) {
            VisionStatusCard(
                visionState = visionState,
                isDark = isDark,
                primaryColor = primaryColor,
                accentColor = accentColor,
                onCancel = onCancelVision,
                onClear = onClearVisionResult,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NormalBarAvatarCard(
    avatarState: AvatarVisualState,
    bubbleEnabled: Boolean,
    showBubble: Boolean,
    thoughtText: String,
    primaryColor: Color,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp),
            )
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            !bubbleEnabled -> MaterialTheme.colorScheme.outline
                            avatarState == AvatarVisualState.THINKING || showBubble -> primaryColor
                            else -> primaryColor.copy(alpha = 0.55f)
                        }
                    )
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        showBubble -> thoughtText
                        !bubbleEnabled -> "Barre discrète · bulle masquée"
                        avatarState == AvatarVisualState.THINKING -> "Réflexion locale en cours…"
                        avatarState == AvatarVisualState.RESPONDING -> "Réponse en cours"
                        avatarState == AvatarVisualState.LISTENING -> "Micro demandé (hors permission)"
                        else -> "Adrien veille (micro inactif)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (showBubble) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!showBubble) {
                    Text(
                        text = if (bubbleEnabled) {
                            "Bulle active hors application · appui long : micro explicite."
                        } else {
                            "Touche « Activer la bulle » si besoin."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (showBubble) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Replier le message",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MangaLiquidGlassAvatarCard(
    avatarState: AvatarVisualState,
    bubbleEnabled: Boolean,
    showBubble: Boolean,
    thoughtText: String,
    isExplicitListeningActive: Boolean,
    isDark: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    glassIntensity: Float,
    onTapSphere: () -> Unit,
    onLongPressSphere: () -> Unit,
    onDismissThought: () -> Unit,
) {
    val cardShape = RoundedCornerShape(24.dp)

    // Adaptation lumineuse selon thème clair / sombre
    val bgBrush = if (isDark) {
        Brush.radialGradient(colors = listOf(Color(0xFF141B38), Color(0xFF070A16)))
    } else {
        Brush.radialGradient(colors = listOf(Color(0xFFF6F9FF), Color(0xFFE7EEF9)))
    }
    val rimAlphaBoost = if (isDark) 0.55f else 0.72f
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            primaryColor.copy(alpha = (rimAlphaBoost + glassIntensity * 0.24f).coerceIn(0.45f, 0.95f)),
            secondaryColor.copy(alpha = ((rimAlphaBoost - 0.12f) + glassIntensity * 0.22f).coerceIn(0.38f, 0.88f)),
            accentColor.copy(alpha = (rimAlphaBoost + glassIntensity * 0.22f).coerceIn(0.45f, 0.95f)),
        )
    )
    val blobAlpha = if (isDark) 0.22f + glassIntensity * 0.16f else 0.15f + glassIntensity * 0.12f
    val titleColor = if (isDark) Color.White else Color(0xFF0F172A)
    val bodyColor = if (isDark) Color.White.copy(alpha = 0.72f) else Color(0xFF334155)

    // Progression orchestrée en cascade (ouverture 360 ms, fermeture rapide 150 ms)
    val cascadeProgress by animateFloatAsState(
        targetValue = if (showBubble) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (showBubble) 360 else 150,
            easing = FastOutSlowInEasing,
        ),
        label = "liquid_glass_cascade",
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(bgBrush)
            .border(width = if (isDark) 1.dp else 1.2.dp, brush = rimBrush, shape = cardShape),
    ) {
        val maxCloudWidth = (maxWidth - 118.dp).coerceIn(130.dp, 232.dp)

        // Calque décoratif flouté derrière le verre (le texte reste toujours net)
        Box(
            modifier = Modifier
                .matchParentSize()
                .blur(radius = (18f * (0.4f + glassIntensity)).dp),
        ) {
            Box(
                modifier = Modifier
                    .size(130.dp)
                    .offset(x = (-18).dp, y = (-20).dp)
                    .clip(CircleShape)
                    .background(primaryColor.copy(alpha = blobAlpha))
            )
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 24.dp, y = 24.dp)
                    .clip(CircleShape)
                    .background(secondaryColor.copy(alpha = blobAlpha * 0.92f))
            )
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = (-36).dp, y = (-16).dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = blobAlpha))
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WaveSphereAvatar(
                state = avatarState,
                cyanColor = primaryColor,
                magentaColor = secondaryColor,
                indigoColor = accentColor,
                showStarMotif = true,
                isExplicitListeningActive = isExplicitListeningActive,
                glassIntensity = glassIntensity,
                isDark = isDark,
                size = 86.dp,
                onClick = onTapSphere,
                onLongClick = onLongPressSphere,
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(86.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (cascadeProgress > 0.01f) {
                    MangaLiquidGlassCloud(
                        text = thoughtText,
                        isDark = isDark,
                        cascadeProgress = cascadeProgress,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        accentColor = accentColor,
                        glassIntensity = glassIntensity,
                        maxWidth = maxCloudWidth,
                        onDismiss = onDismissThought,
                    )
                }

                if (cascadeProgress <= 0.08f) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.graphicsLayer { alpha = (1f - cascadeProgress * 12f).coerceIn(0f, 1f) },
                    ) {
                        Text(
                            text = when {
                                !bubbleEnabled -> "Bulle masquée"
                                avatarState == AvatarVisualState.IDLE -> "Adrien veille"
                                avatarState == AvatarVisualState.LISTENING -> "Micro en veille"
                                avatarState == AvatarVisualState.THINKING -> "Réflexion…"
                                else -> "Réponse en cours"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = titleColor,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = when {
                                !bubbleEnabled -> "Active la bulle ci-dessous pour l’afficher."
                                avatarState == AvatarVisualState.IDLE -> "Appui court : bulle · Appui long : micro."
                                avatarState == AvatarVisualState.LISTENING -> "Déclencheur sûr (aucune permission micro)."
                                avatarState == AvatarVisualState.THINKING -> "Nuage actif pendant la réflexion."
                                else -> "Nuage replié automatiquement."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = bodyColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaLiquidGlassCloud(
    text: String,
    isDark: Boolean,
    cascadeProgress: Float,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    glassIntensity: Float,
    maxWidth: Dp,
    onDismiss: () -> Unit,
) {
    val cloudShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomEnd = 20.dp,
        bottomStart = 8.dp,
    )

    // Bordures dégradées et contraste verre dépoli adaptés clair / sombre
    val glassBorder = if (isDark) {
        Brush.linearGradient(
            colors = listOf(
                primaryColor.copy(alpha = 0.85f),
                secondaryColor.copy(alpha = 0.65f),
                accentColor.copy(alpha = 0.85f),
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                primaryColor.copy(alpha = 0.92f),
                secondaryColor.copy(alpha = 0.78f),
                accentColor.copy(alpha = 0.92f),
            )
        )
    }
    val glassFill = if (isDark) {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF1A2542).copy(alpha = (0.58f + (1f - glassIntensity) * 0.28f).coerceIn(0.55f, 0.90f)),
                Color(0xFF11182E).copy(alpha = (0.64f + (1f - glassIntensity) * 0.24f).coerceIn(0.60f, 0.92f)),
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = (0.72f + (1f - glassIntensity) * 0.20f).coerceIn(0.70f, 0.95f)),
                Color(0xFFEEF4FF).copy(alpha = (0.76f + (1f - glassIntensity) * 0.18f).coerceIn(0.72f, 0.96f)),
            )
        )
    }
    val textColor = if (isDark) Color.White else Color(0xFF0F172A)

    // Cascade échelonnée : bulle 1 -> bulle 2 -> bulle 3 -> nuage
    val p1 = phaseProgress(cascadeProgress, 0.00f, 0.36f)
    val p2 = phaseProgress(cascadeProgress, 0.18f, 0.56f)
    val p3 = phaseProgress(cascadeProgress, 0.36f, 0.76f)
    val pCloud = phaseProgress(cascadeProgress, 0.48f, 1.00f)

    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .widthIn(max = maxWidth)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        // Bulle 1 (petite, proche sphère)
        Box(
            modifier = Modifier
                .size(6.dp)
                .offset(y = (-6).dp)
                .graphicsLayer {
                    alpha = p1
                    scaleX = 0.45f + 0.55f * p1
                    scaleY = 0.45f + 0.55f * p1
                    translationY = (1f - p1) * 8f
                }
                .clip(CircleShape)
                .background(primaryColor.copy(alpha = if (isDark) 0.55f else 0.70f))
                .border(0.7.dp, Color.White.copy(alpha = if (isDark) 0.65f else 0.90f), CircleShape)
        )
        // Bulle 2 (moyenne)
        Box(
            modifier = Modifier
                .size(10.dp)
                .offset(y = (-14).dp)
                .graphicsLayer {
                    alpha = p2
                    scaleX = 0.45f + 0.55f * p2
                    scaleY = 0.45f + 0.55f * p2
                    translationY = (1f - p2) * 10f
                }
                .clip(CircleShape)
                .background(if (isDark) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.78f))
                .border(0.8.dp, glassBorder, CircleShape)
        )
        // Bulle 3 (grande, juste avant le nuage)
        Box(
            modifier = Modifier
                .size(13.dp)
                .offset(y = (-24).dp)
                .graphicsLayer {
                    alpha = p3
                    scaleX = 0.45f + 0.55f * p3
                    scaleY = 0.45f + 0.55f * p3
                    translationY = (1f - p3) * 12f
                }
                .clip(CircleShape)
                .background(if (isDark) Color.White.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.85f))
                .border(1.dp, glassBorder, CircleShape)
        )

        // Nuage Liquide Glace (s'ouvre en dernier)
        Box(
            modifier = Modifier
                .widthIn(min = 96.dp, max = maxWidth - 44.dp)
                .graphicsLayer {
                    alpha = pCloud
                    scaleX = 0.82f + 0.18f * pCloud
                    scaleY = 0.82f + 0.18f * pCloud
                    translationX = (1f - pCloud) * -8f
                }
                .clip(cloudShape)
                .background(glassFill)
                .border(width = if (isDark) 1.2.dp else 1.4.dp, brush = glassBorder, shape = cloudShape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.16f else 0.55f),
                                Color.Transparent,
                            )
                        )
                    )
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WaveSphereAvatar(
    state: AvatarVisualState,
    cyanColor: Color = Color(0xFF06B6D4),
    magentaColor: Color = Color(0xFFD946EF),
    indigoColor: Color = Color(0xFF6366F1),
    showStarMotif: Boolean = true,
    isExplicitListeningActive: Boolean = false,
    glassIntensity: Float = 0.6f,
    isDark: Boolean = true,
    size: Dp = 88.dp,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
) {
    val activeListening = state == AvatarVisualState.LISTENING && isExplicitListeningActive

    val speedMs = when {
        activeListening -> 1850
        state == AvatarVisualState.THINKING -> 2600
        state == AvatarVisualState.RESPONDING -> 1600
        state == AvatarVisualState.LISTENING -> 2900
        else -> 4800
    }
    val waveAmp = when {
        activeListening -> 0.145f
        state == AvatarVisualState.THINKING -> 0.10f
        state == AvatarVisualState.RESPONDING -> 0.16f
        state == AvatarVisualState.LISTENING -> 0.08f
        else -> 0.045f
    }

    // Paramètres du halo de respiration adaptatif
    val breathDurationMs = when {
        activeListening -> 1350
        state == AvatarVisualState.THINKING -> 2400
        state == AvatarVisualState.LISTENING -> 3200
        else -> 5200
    }
    val haloMinScale = 0.94f
    val haloMaxScale = when {
        activeListening -> 1.16f
        state == AvatarVisualState.THINKING -> 1.10f
        state == AvatarVisualState.LISTENING -> 1.06f
        else -> 1.03f
    }
    val haloAlphaMax = when {
        activeListening -> if (isDark) 0.66f else 0.44f
        state == AvatarVisualState.THINKING -> if (isDark) 0.48f else 0.32f
        state == AvatarVisualState.LISTENING -> if (isDark) 0.34f else 0.24f
        else -> if (isDark) 0.24f else 0.16f
    }

    val infiniteTransition = rememberInfiniteTransition(label = "wave_sphere")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = speedMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sphere_phase",
    )
    val breath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = breathDurationMs, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sphere_breath",
    )
    val pulse = haloMinScale + (haloMaxScale - haloMinScale) * breath

    // Reflet interne lent sur l'étoile et les ondes en mode Liquide Glace
    val sheenProgress by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "liquid_glass_sheen",
    )

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = (this.size.minDimension * 0.33f) * (0.97f + 0.05f * breath)

            // Halo de respiration adaptatif (repos discret / réflexion / écoute après appui long explicite)
            val haloRadius = (this.size.minDimension * 0.46f) * pulse
            val haloCoreColor = when {
                activeListening -> cyanColor
                state == AvatarVisualState.THINKING -> indigoColor
                else -> indigoColor
            }
            val haloEdgeColor = when {
                activeListening -> magentaColor
                state == AvatarVisualState.THINKING -> magentaColor
                else -> cyanColor
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        haloCoreColor.copy(alpha = haloAlphaMax * (0.65f + 0.35f * breath)),
                        haloEdgeColor.copy(alpha = haloAlphaMax * 0.48f * (0.5f + 0.5f * breath)),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = haloRadius.coerceAtLeast(baseRadius),
                ),
                radius = haloRadius.coerceAtLeast(baseRadius),
                center = center,
            )

            // Anneau externe fin uniquement pendant une écoute explicite active (appui long)
            if (activeListening) {
                drawCircle(
                    color = cyanColor.copy(alpha = (0.55f - 0.30f * breath).coerceIn(0.18f, 0.55f)),
                    radius = baseRadius + 4.dp.toPx() + 6.dp.toPx() * breath,
                    center = center,
                    style = Stroke(width = 1.4.dp.toPx()),
                )
            }

            // Particules légères en orbite
            PARTICLES.forEach { p ->
                val a = p.angleRad + phase * p.speedFactor
                val dist = (this.size.minDimension * 0.5f) * p.distanceFactor
                val px = center.x + cos(a) * dist
                val py = center.y + sin(a) * dist
                val particleColor = when {
                    p.speedFactor > 1f -> cyanColor
                    p.speedFactor < 0f -> magentaColor
                    else -> indigoColor
                }
                drawCircle(
                    color = particleColor.copy(alpha = if (isDark) 0.7f else 0.85f),
                    radius = p.radiusDp.dp.toPx(),
                    center = Offset(px, py),
                )
            }

            // Corps de la sphère lumineuse
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(cyanColor, indigoColor, magentaColor, cyanColor),
                    center = center,
                ),
                radius = baseRadius,
                center = center,
                alpha = if (isDark) 0.85f else 0.92f,
            )

            // 3 anneaux d'ondes harmoniques (cyan / magenta / indigo)
            val ringColors = listOf(cyanColor, magentaColor, indigoColor)
            val ringFreqs = listOf(3, 4, 5)
            val path = Path()

            ringColors.forEachIndexed { ringIdx, ringColor ->
                path.reset()
                val steps = 48
                val freq = ringFreqs[ringIdx]
                val ringOffset = ringIdx * 1.1f
                for (i in 0..steps) {
                    val theta = (i.toFloat() / steps) * (2f * PI).toFloat()
                    val distortion = sin(theta * freq + phase + ringOffset) * baseRadius * waveAmp
                    val r = baseRadius + distortion + (ringIdx - 1) * 2.dp.toPx()
                    val x = center.x + cos(theta) * r
                    val y = center.y + sin(theta) * r
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(
                    path = path,
                    color = ringColor.copy(alpha = 0.9f),
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Noyau profond vitré
            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (isDark) {
                        listOf(
                            Color.White.copy(alpha = 0.35f),
                            indigoColor.copy(alpha = 0.2f),
                            Color(0xFF0A0F24).copy(alpha = 0.78f),
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.80f),
                            indigoColor.copy(alpha = 0.28f),
                            Color(0xFF1E293B).copy(alpha = 0.48f),
                        )
                    },
                    center = Offset(center.x - baseRadius * 0.22f, center.y - baseRadius * 0.22f),
                    radius = baseRadius * 0.9f,
                ),
                radius = baseRadius * 0.76f,
                center = center,
            )

            // Reflet interne lent diagonal sur les ondes et l'étoile (mode Liquide Glace uniquement)
            if (showStarMotif) {
                val sheenCenterX = center.x + sheenProgress * baseRadius * 0.65f
                val sheenCenterY = center.y - sheenProgress * baseRadius * 0.45f
                val sheenAlpha = (0.14f + glassIntensity * 0.20f) * if (isDark) 1f else 1.15f
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = sheenAlpha.coerceIn(0.10f, 0.42f)),
                            cyanColor.copy(alpha = (sheenAlpha * 0.55f).coerceIn(0.06f, 0.24f)),
                            Color.Transparent,
                        ),
                        start = Offset(sheenCenterX - baseRadius * 0.55f, sheenCenterY - baseRadius * 0.55f),
                        end = Offset(sheenCenterX + baseRadius * 0.55f, sheenCenterY + baseRadius * 0.55f),
                    ),
                    radius = baseRadius * 0.80f,
                    center = center,
                )

                // Motif d'étoile 4 branches douce (✦) avec reflet interne pulsé lentement
                val starOuter = baseRadius * (0.40f + 0.03f * breath)
                val starInner = baseRadius * 0.11f
                val starPath = Path().apply {
                    moveTo(center.x, center.y - starOuter)
                    quadraticTo(center.x, center.y, center.x + starInner, center.y)
                    lineTo(center.x + starOuter, center.y)
                    quadraticTo(center.x, center.y, center.x, center.y + starInner)
                    lineTo(center.x, center.y + starOuter)
                    quadraticTo(center.x, center.y, center.x - starInner, center.y)
                    lineTo(center.x - starOuter, center.y)
                    quadraticTo(center.x, center.y, center.x, center.y - starInner)
                    close()
                }
                val starShimmerAlpha = (0.78f + 0.20f * (1f - kotlin.math.abs(sheenProgress))).coerceIn(0.75f, 0.98f)
                drawPath(
                    path = starPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = starShimmerAlpha),
                            cyanColor.copy(alpha = 0.65f + 0.25f * breath),
                            Color.White.copy(alpha = starShimmerAlpha),
                        ),
                        start = Offset(sheenCenterX - starOuter * 0.6f, center.y - starOuter),
                        end = Offset(sheenCenterX + starOuter * 0.6f, center.y + starOuter),
                    ),
                )
            }
        }
    }
}

@Composable
private fun VisionStatusCard(
    visionState: VisionState,
    isDark: Boolean,
    primaryColor: Color,
    accentColor: Color,
    onCancel: () -> Unit,
    onClear: () -> Unit,
) {
    val cardShape = RoundedCornerShape(16.dp)
    val isError = visionState is VisionState.Error || visionState is VisionState.PermissionDenied
    val isSystemStopped = visionState is VisionState.StoppedBySystem
    val isProtected = (visionState as? VisionState.ResultReady)?.result?.isProtectedScreenLikely == true
    val bgColor = when {
        isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = if (isDark) 0.52f else 0.78f)
        isSystemStopped || isProtected -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = if (isDark) 0.48f else 0.75f)
        isDark -> Color(0xFF10182E).copy(alpha = 0.90f)
        else -> Color(0xFFF3F6FC)
    }
    val borderColor = when {
        isError -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
        isSystemStopped || isProtected -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
        else -> primaryColor.copy(alpha = 0.35f)
    }

    val budgetLabel = when (visionState) {
        is VisionState.SamplingVideo -> "${visionState.sampled} / ${visionState.budget} frames"
        is VisionState.Analyzing -> "${visionState.sampledFrames} / ${visionState.budgetFrames} frames"
        is VisionState.ResultReady -> "${visionState.result.sampledFrames} / ${visionState.result.budgetFrames} frames"
        VisionState.CapturingScreen -> "0 / 1 frame"
        else -> null
    }

    Surface(
        shape = cardShape,
        color = bgColor,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, cardShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (visionState) {
                VisionState.AwaitingConsent,
                VisionState.CapturingScreen,
                is VisionState.SamplingVideo,
                is VisionState.Analyzing -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.2.dp,
                        color = primaryColor,
                    )
                }
                is VisionState.ResultReady -> {
                    val thumb = visionState.result.thumbnail
                    if (thumb != null && !thumb.isRecycled) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Aperçu ${visionState.result.source.label}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 56.dp, height = 42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    0.8.dp,
                                    accentColor.copy(alpha = 0.45f),
                                    RoundedCornerShape(8.dp),
                                ),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(width = 56.dp, height = 42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(visionState.result.dominantHex)),
                        )
                    }
                }
                is VisionState.StoppedBySystem -> {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                is VisionState.Error,
                is VisionState.PermissionDenied -> {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp),
                    )
                }
                VisionState.Idle -> Unit
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val title = when (visionState) {
                        VisionState.AwaitingConsent -> "Consentement requis…"
                        VisionState.CapturingScreen -> "Capture d’écran…"
                        is VisionState.SamplingVideo -> "Échantillonnage vidéo…"
                        is VisionState.Analyzing -> "Analyse locale (${visionState.source.label})…"
                        is VisionState.ResultReady -> "Vision · ${visionState.result.source.label}"
                        is VisionState.Error -> "Erreur Vision"
                        is VisionState.PermissionDenied -> "Autorisation refusée"
                        is VisionState.StoppedBySystem -> "Partage interrompu"
                        VisionState.Idle -> ""
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (budgetLabel != null) {
                        Text(
                            text = "· $budgetLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isError) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                        )
                    }
                }

                when (visionState) {
                    is VisionState.ResultReady -> {
                        val res = visionState.result
                        Text(
                            text = res.summary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Color(res.dominantHex))
                                    .border(0.6.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                            )
                            Text(
                                text = res.details,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (res.keyframeTimestampsMs.isNotEmpty()) {
                            val labels = res.keyframeTimestampsMs.joinToString(" · ") { formatTimestampMs(it) }
                            Text(
                                text = "Repères : $labels",
                                style = MaterialTheme.typography.labelSmall,
                                color = primaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (res.isProtectedScreenLikely) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = VisionAnalyzer.PROTECTED_SCREEN_MESSAGE,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    VisionState.AwaitingConsent -> {
                        Text(
                            text = "Valide ou annule la fenêtre système (expiration auto 30 s).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = onCancel) {
                            Text("Annuler", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    is VisionState.SamplingVideo -> {
                        val ratio = if (visionState.budget > 0) {
                            (visionState.sampled.toFloat() / visionState.budget.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier.fillMaxWidth(),
                            color = primaryColor,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Plafond : ${visionState.budget} frames max",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onCancel) {
                                Text("Annuler", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    VisionState.CapturingScreen -> {
                        Text(
                            text = "Capture ponctuelle en cours…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is VisionState.Analyzing -> {
                        Text(
                            text = "Traitement hors ligne en cours sur l’appareil.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is VisionState.Error -> {
                        Text(
                            text = visionState.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    is VisionState.PermissionDenied -> {
                        Text(
                            text = visionState.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    is VisionState.StoppedBySystem -> {
                        Text(
                            text = visionState.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                    VisionState.Idle -> Unit
                }
            }

            IconButton(
                onClick = if (
                    visionState is VisionState.SamplingVideo ||
                    visionState is VisionState.AwaitingConsent ||
                    visionState is VisionState.Analyzing
                ) onCancel else onClear,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Fermer ou annuler l’aperçu Vision",
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private fun createFakePreviewThumbnail(): Bitmap {
    val bmp = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888)
    for (y in 0 until 60) {
        for (x in 0 until 80) {
            val color = when {
                x < 28 -> android.graphics.Color.rgb(6, 182, 212)   // cyan
                x < 54 -> android.graphics.Color.rgb(99, 102, 241)  // indigo
                else -> android.graphics.Color.rgb(217, 70, 239)    // magenta
            }
            bmp.setPixel(x, y, color)
        }
    }
    return bmp
}

@Preview(showBackground = true, name = "WaveSphere Vision — Repos")
@Composable
private fun WaveSphereVisionPreview_Idle() {
    MaterialTheme {
        WaveSphereZone(
            avatarState = AvatarVisualState.IDLE,
            bubbleStyle = AvatarBubbleStyle.MANGA_LIQUID_GLASS,
            bubbleEnabled = false,
            thoughtText = null,
            isDark = false,
            visionState = VisionState.Idle,
            isScreenShareActive = false,
            onDismissThought = {},
            onTapSphere = {},
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(showBackground = true, name = "WaveSphere Vision — Aperçu simulé")
@Composable
private fun WaveSphereVisionPreview_ResultReady() {
    val fakeThumb = remember { createFakePreviewThumbnail() }
    MaterialTheme {
        WaveSphereZone(
            avatarState = AvatarVisualState.THINKING,
            bubbleStyle = AvatarBubbleStyle.MANGA_LIQUID_GLASS,
            bubbleEnabled = true,
            thoughtText = "Aperçu simulé sans MediaProjection ni permission.",
            isCloudRequestedByUser = true,
            isPreviewActive = true,
            isDark = true,
            visionState = VisionState.ResultReady(
                VisionAnalysisResult(
                    source = VisionSource.VIDEO,
                    summary = "Vidéo 12.4s · mouvement modéré (4/6 frames).",
                    details = "Ambiance équilibrée · simulation @Preview isolée.",
                    dominantHex = android.graphics.Color.rgb(99, 102, 241),
                    sampledFrames = 4,
                    budgetFrames = VisionAnalyzer.MAX_VIDEO_FRAMES,
                    isProtectedScreenLikely = false,
                    keyframeTimestampsMs = listOf(0L, 4_100L, 8_200L, 12_400L),
                    thumbnail = fakeThumb,
                )
            ),
            isScreenShareActive = true,
            onDismissThought = {},
            onTapSphere = {},
            modifier = Modifier
                .background(Color(0xFF070A16))
                .padding(12.dp),
        )
    }
}

@Preview(showBackground = true, name = "WaveSphere Vision — Arrêt système")
@Composable
private fun WaveSphereVisionPreview_StoppedBySystem() {
    MaterialTheme {
        WaveSphereZone(
            avatarState = AvatarVisualState.IDLE,
            bubbleStyle = AvatarBubbleStyle.NORMAL_BAR,
            bubbleEnabled = true,
            thoughtText = null,
            isDark = false,
            visionState = VisionState.StoppedBySystem("Partage interrompu (écran verrouillé)."),
            isScreenShareActive = false,
            onDismissThought = {},
            onTapSphere = {},
            modifier = Modifier.padding(12.dp),
        )
    }
}
