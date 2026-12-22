package com.adrien.assistant.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adrien.assistant.data.preferences.AccentPreset
import com.adrien.assistant.data.preferences.AvatarBubbleStyle
import com.adrien.assistant.data.preferences.AvatarVisualState
import com.adrien.assistant.data.preferences.LayoutDensity
import com.adrien.assistant.data.preferences.ThemeMode
import com.adrien.assistant.data.preferences.ThemePreset
import com.adrien.assistant.data.preferences.ThemeProfile
import com.adrien.assistant.data.preferences.TypographyStyle
import com.adrien.assistant.ui.VisualPreviewMode
import com.adrien.assistant.ui.components.WaveSphereZone
import com.adrien.assistant.ui.theme.LocalAdrienVisualTokens
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Écran séparant strictement :
 * 1. Sauvegarde manuelle des DONNÉES MÉTIER (Room — inchangé)
 * 2. Studio avancé THEMEPROFILE (DataStore — extraction auto image + Material You,
 *    réglages manuels, contraste, glassmorphism, typo, mise en page, Bonjour, presets JSON)
 */
@Composable
fun BackupSettingsScreen(
    themeProfile: ThemeProfile,
    allPresets: List<ThemePreset>,
    visualPreviewMode: VisualPreviewMode,
    avatarState: AvatarVisualState,
    thoughtCloudText: String?,
    isThoughtCloudRequestedByUser: Boolean,
    isExplicitListeningActive: Boolean = false,
    onSelectVisualPreviewMode: (VisualPreviewMode) -> Unit,
    onTapAvatarSphere: () -> Unit,
    onLongPressAvatarSphere: () -> Unit,
    onDismissThoughtCloud: () -> Unit,
    onUpdateThemeProfile: ((ThemeProfile) -> ThemeProfile) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAccentPreset: (AccentPreset) -> Unit,
    onSelectBubbleStyle: (AvatarBubbleStyle) -> Unit,
    onToggleBubbleEnabled: (Boolean) -> Unit,
    onExtractColorsFromImage: (Uri) -> Unit,
    onReplayGreeting: () -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (ThemePreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onExportThemeJson: () -> String,
    onImportThemeJson: (String) -> Unit,
    onExportJson: suspend () -> String,
    onExportText: suspend () -> String,
    onImportJson: (String) -> Unit,
) {
    val context = LocalContext.current
    val tokens = LocalAdrienVisualTokens.current
    val scope = rememberCoroutineScope()
    var presetName by remember { mutableStateOf("") }

    fun readBoundedUtf8(uri: Uri, maxBytes: Int): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(maxBytes + 1)
            var total = 0
            while (total < buffer.size) {
                val read = stream.read(buffer, total, buffer.size - total)
                if (read == -1) break
                total += read
            }
            buffer.copyOf(total).toString(Charsets.UTF_8)
        }
    }.getOrNull()

    // --- Launchers MÉTIER (Room) ---
    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = onExportJson()
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    val exportTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = onExportText()
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = readBoundedUtf8(uri, 1_500_000) ?: return@rememberLauncherForActivityResult
        onImportJson(raw)
    }

    // --- Launchers VISUELS (ThemeProfile uniquement) ---
    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onExtractColorsFromImage(uri)
    }

    val exportThemeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val content = onExportThemeJson()
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
            }
        }
    }

    val importThemeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = readBoundedUtf8(uri, 250_000) ?: return@rememberLauncherForActivityResult
        onImportThemeJson(raw)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "Sauvegarde & Studio",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }

        // BLOC 1 : DONNÉES MÉTIER (Room — inchangé)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Sauvegarde manuelle (données métier)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Exporte ou restaure tes tâches, rappels et journaux sans cloud ni CI externe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { exportJsonLauncher.launch("adrien-v12-backup.json") },
                            modifier = Modifier.weight(1f),
                        ) { Text("Exporter JSON") }
                        OutlinedButton(
                            onClick = { exportTextLauncher.launch("adrien-v12-notes.txt") },
                            modifier = Modifier.weight(1f),
                        ) { Text("Exporter texte") }
                    }
                    OutlinedButton(
                        onClick = { importJsonLauncher.launch(arrayOf("application/json", "text/plain")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Importer une sauvegarde JSON") }
                }
            }
        }

        // BLOC 1B : STYLE D'AVATAR & BULLE (ThemeProfile — bascule instantanée)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Style d’avatar & bulle",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AvatarBubbleStyle.entries.forEach { style ->
                            FilterChip(
                                selected = themeProfile.avatarBubbleStyle == style,
                                onClick = { onSelectBubbleStyle(style) },
                                label = { Text(style.label) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Autoriser la bulle", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Toujours repliée au démarrage (zéro micro auto).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = themeProfile.bubbleEnabled,
                            onCheckedChange = onToggleBubbleEnabled,
                        )
                    }

                    Text(
                        text = "Aperçu visuel (simulation sans micro)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VisualPreviewMode.entries.forEach { mode ->
                            FilterChip(
                                selected = visualPreviewMode == mode,
                                onClick = { onSelectVisualPreviewMode(mode) },
                                label = { Text(mode.label) },
                            )
                        }
                    }

                    WaveSphereZone(
                        avatarState = avatarState,
                        bubbleStyle = themeProfile.avatarBubbleStyle,
                        bubbleEnabled = themeProfile.bubbleEnabled,
                        thoughtText = thoughtCloudText,
                        isCloudRequestedByUser = isThoughtCloudRequestedByUser,
                        isPreviewActive = visualPreviewMode != VisualPreviewMode.HIDDEN,
                        isExplicitListeningActive = isExplicitListeningActive,
                        isDark = tokens.isDark,
                        showControls = false,
                        primaryColor = tokens.wavePrimary,
                        secondaryColor = tokens.waveSecondary,
                        accentColor = tokens.waveAccent,
                        glassIntensity = tokens.glassIntensity,
                        onDismissThought = onDismissThoughtCloud,
                        onTapSphere = onTapAvatarSphere,
                        onLongPressSphere = onLongPressAvatarSphere,
                    )
                }
            }
        }

        // BLOC 2 : STUDIO THEMEPROFILE — COULEURS & EXTRACTION AUTO
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Studio ThemeProfile · Couleurs",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )

                    // Aperçu de la triade active
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf(
                            themeProfile.primaryHex,
                            themeProfile.secondaryHex,
                            themeProfile.accentHex,
                        ).forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                            )
                        }
                        Text(
                            text = if (themeProfile.useDynamicColor) "Palette Android dynamique" else "Palette personnalisée",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Material You (Android 12+)", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = themeProfile.useDynamicColor,
                            onCheckedChange = { enabled ->
                                onUpdateThemeProfile { it.copy(useDynamicColor = enabled) }
                            },
                        )
                    }

                    OutlinedButton(
                        onClick = { pickImageLauncher.launch(arrayOf("image/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Extraire les couleurs d’une image")
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val label = when (mode) {
                                ThemeMode.SYSTEM -> "Système"
                                ThemeMode.LIGHT -> "Clair"
                                ThemeMode.DARK -> "Sombre"
                            }
                            FilterChip(
                                selected = themeProfile.mode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(label) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AccentPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = !themeProfile.useDynamicColor && themeProfile.accent == preset,
                                onClick = { onSetAccentPreset(preset) },
                                label = { Text(preset.label) },
                            )
                        }
                    }
                }
            }
        }

        // BLOC 3 : CONTRASTE, GLASSMORPHISM, TYPO, MISE EN PAGE & BONJOUR
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Contraste, verre, typo & Bonjour",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Contraste élevé", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = themeProfile.highContrast,
                            onCheckedChange = { enabled ->
                                onUpdateThemeProfile { it.copy(highContrast = enabled) }
                            },
                        )
                    }

                    Column {
                        Text(
                            text = "Glassmorphism : ${(themeProfile.glassIntensity * 100).roundToInt()} %",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Slider(
                            value = themeProfile.glassIntensity,
                            onValueChange = { v -> onUpdateThemeProfile { it.copy(glassIntensity = v) } },
                            valueRange = 0f..1f,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TypographyStyle.entries.forEach { typo ->
                            FilterChip(
                                selected = themeProfile.typographyStyle == typo,
                                onClick = { onUpdateThemeProfile { it.copy(typographyStyle = typo) } },
                                label = { Text(typo.label) },
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "Échelle texte : ${(themeProfile.fontScale * 100).roundToInt()} %",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Slider(
                            value = themeProfile.fontScale,
                            onValueChange = { v -> onUpdateThemeProfile { it.copy(fontScale = v) } },
                            valueRange = 0.9f..1.25f,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LayoutDensity.entries.forEach { density ->
                            FilterChip(
                                selected = themeProfile.layoutDensity == density,
                                onClick = { onUpdateThemeProfile { it.copy(layoutDensity = density) } },
                                label = { Text(density.label) },
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "Arrondis : ${(themeProfile.cornerScale * 100).roundToInt()} %",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Slider(
                            value = themeProfile.cornerScale,
                            onValueChange = { v -> onUpdateThemeProfile { it.copy(cornerScale = v) } },
                            valueRange = 0.7f..1.4f,
                        )
                    }

                    Column {
                        Text(
                            text = "Vitesse « Bonjour » : ${String.format("%.1f", themeProfile.greetingSpeed)}×",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Slider(
                            value = themeProfile.greetingSpeed,
                            onValueChange = { v -> onUpdateThemeProfile { it.copy(greetingSpeed = v) } },
                            valueRange = 0.5f..2.0f,
                        )
                    }

                    OutlinedButton(
                        onClick = onReplayGreeting,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Rejouer l’animation « Bonjour »")
                    }
                }
            }
        }

        // BLOC 4 : PRESETS & EXPORT/IMPORT THEMEPROFILE JSON
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Profils visuels (presets)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = presetName,
                            onValueChange = { presetName = it },
                            placeholder = { Text("Nom du profil…") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                onSavePreset(presetName)
                                presetName = ""
                            },
                            enabled = presetName.isNotBlank(),
                        ) { Text("Sauver") }
                    }

                    allPresets.forEach { preset ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            OutlinedButton(
                                onClick = { onApplyPreset(preset) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(preset.name)
                            }
                            if (!preset.isBuiltIn) {
                                IconButton(onClick = { onDeletePreset(preset.id) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Supprimer ${preset.name}")
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { exportThemeLauncher.launch("adrien-v12-theme-profile.json") },
                            modifier = Modifier.weight(1f),
                        ) { Text("Exporter thème") }
                        OutlinedButton(
                            onClick = { importThemeLauncher.launch(arrayOf("application/json", "text/plain")) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Importer thème") }
                    }
                }
            }
        }
    }
}
