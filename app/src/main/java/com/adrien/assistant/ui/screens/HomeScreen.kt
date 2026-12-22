package com.adrien.assistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adrien.assistant.data.business.TaskEntity
import com.adrien.assistant.data.preferences.AvatarBubbleStyle
import com.adrien.assistant.data.preferences.AvatarVisualState
import com.adrien.assistant.domain.VisionState
import com.adrien.assistant.ui.AdrienDestination
import com.adrien.assistant.ui.BusinessUiState
import com.adrien.assistant.ui.components.WaveSphereZone
import com.adrien.assistant.ui.theme.LocalAdrienVisualTokens

/**
 * Écran d'accueil « zéro friction » :
 * - Sphère d'ondes lumineuses + nuage manga compact (auto-repli dès la réponse)
 * - 3 actions rapides maximum
 * - Bloc « À reprendre » avec le dernier contexte actif
 * - Indicateur simple de progression
 */
@Composable
fun HomeScreen(
    state: BusinessUiState,
    avatarState: AvatarVisualState,
    bubbleStyle: AvatarBubbleStyle,
    bubbleEnabled: Boolean,
    thoughtCloudText: String?,
    isThoughtCloudRequestedByUser: Boolean,
    isPreviewActive: Boolean = false,
    isExplicitListeningActive: Boolean = false,
    visionState: VisionState = VisionState.Idle,
    isScreenShareActive: Boolean = false,
    onTapAvatarSphere: () -> Unit,
    onLongPressAvatarSphere: () -> Unit,
    onDismissThoughtCloud: () -> Unit,
    onSelectBubbleStyle: (AvatarBubbleStyle) -> Unit,
    onToggleBubbleEnabled: (Boolean) -> Unit,
    onAnalyzeScreen: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickVideo: () -> Unit,
    onRefreshScreen: () -> Unit,
    onStopScreenShare: () -> Unit,
    onCancelVision: () -> Unit = {},
    onClearVisionResult: () -> Unit,
    onAddTask: (String) -> Unit,
    onToggleTask: (TaskEntity) -> Unit,
    onDeferTask: (TaskEntity) -> Unit,
    onAddQuickReminder: (String) -> Unit,
    onNavigate: (AdrienDestination) -> Unit,
) {
    val tokens = LocalAdrienVisualTokens.current
    val spacing = (14f * tokens.densityMultiplier).dp
    var showTaskDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        item {
            Text(
                text = "Adrien",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Mode hors ligne · ${state.todayIso}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Sphère d'ondes lumineuses + nuage manga borné (1 bulle max, repli auto)
        item {
            WaveSphereZone(
                avatarState = avatarState,
                bubbleStyle = bubbleStyle,
                bubbleEnabled = bubbleEnabled,
                thoughtText = thoughtCloudText,
                isCloudRequestedByUser = isThoughtCloudRequestedByUser,
                isPreviewActive = isPreviewActive,
                isExplicitListeningActive = isExplicitListeningActive,
                isAppInForeground = true,
                isDark = tokens.isDark,
                visionState = visionState,
                isScreenShareActive = isScreenShareActive,
                primaryColor = tokens.wavePrimary,
                secondaryColor = tokens.waveSecondary,
                accentColor = tokens.waveAccent,
                glassIntensity = tokens.glassIntensity,
                onDismissThought = onDismissThoughtCloud,
                onTapSphere = onTapAvatarSphere,
                onLongPressSphere = onLongPressAvatarSphere,
                onSelectStyle = onSelectBubbleStyle,
                onToggleBubbleEnabled = onToggleBubbleEnabled,
                onAnalyzeScreen = onAnalyzeScreen,
                onPickPhoto = onPickPhoto,
                onPickVideo = onPickVideo,
                onRefreshScreen = onRefreshScreen,
                onStopScreenShare = onStopScreenShare,
                onCancelVision = onCancelVision,
                onClearVisionResult = onClearVisionResult,
            )
        }

        // Bloc « À reprendre » (dernier contexte actif)
        state.activeContext?.let { ctx ->
            item {
                Card(
                    onClick = {
                        when (ctx.kind) {
                            "reminder" -> onNavigate(AdrienDestination.REMINDERS)
                            "journal" -> onNavigate(AdrienDestination.JOURNAL)
                            else -> Unit
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "À reprendre",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = ctx.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        if (ctx.detail.isNotBlank()) {
                            Text(
                                text = ctx.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Indicateur simple de progression
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Progression du jour",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${state.completedCount}/${state.totalCount}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { state.progressRatio },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Exactement 3 actions rapides maximum
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        draftText = ""
                        showTaskDialog = true
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.AddTask, contentDescription = null)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("Tâche", style = MaterialTheme.typography.labelMedium)
                    }
                }
                FilledTonalButton(
                    onClick = {
                        draftText = ""
                        showReminderDialog = true
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("Rappel", style = MaterialTheme.typography.labelMedium)
                    }
                }
                FilledTonalButton(
                    onClick = { onNavigate(AdrienDestination.JOURNAL) },
                    modifier = Modifier.weight(1f),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Book, contentDescription = null)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("Journal", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Tâches du jour (compactes)
        if (state.todayTasks.isNotEmpty()) {
            item {
                Text(
                    text = "Aujourd’hui",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            items(state.todayTasks, key = { it.id }) { task ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = task.isDone,
                            onCheckedChange = { onToggleTask(task) },
                        )
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (!task.isDone) {
                            TextButton(onClick = { onDeferTask(task) }) {
                                Text("Demain")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTaskDialog) {
        AlertDialog(
            onDismissRequest = { showTaskDialog = false },
            title = { Text("Nouvelle tâche") },
            text = {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text("Ex. Appeler le dentiste") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onAddTask(draftText)
                    showTaskDialog = false
                }) { Text("Ajouter") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showTaskDialog = false }) { Text("Annuler") }
            },
        )
    }

    if (showReminderDialog) {
        AlertDialog(
            onDismissRequest = { showReminderDialog = false },
            title = { Text("Nouveau rappel (+1 h)") },
            text = {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text("Ex. Sortir le linge") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onAddQuickReminder(draftText)
                    showReminderDialog = false
                }) { Text("Planifier") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showReminderDialog = false }) { Text("Annuler") }
            },
        )
    }
}
