package com.adrien.assistant.ui.screens

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.adrien.assistant.data.business.MemoryEntryEntity
import com.adrien.assistant.data.business.MemoryEntryKind
import com.adrien.assistant.data.experience.HapticActionKey
import com.adrien.assistant.data.experience.HapticPattern
import com.adrien.assistant.data.experience.HapticSegment
import com.adrien.assistant.data.experience.HapticSettings
import com.adrien.assistant.data.experience.HumanReactivitySettings
import com.adrien.assistant.domain.HapticPlayResult
import com.adrien.assistant.domain.HumanReply
import com.adrien.assistant.domain.SearchFilterCategory
import com.adrien.assistant.domain.UnifiedSearchHit
import com.adrien.assistant.ui.theme.LocalAdrienVisualTokens
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LaboTab(val label: String) {
    HAPTIC("Haptique"),
    HUMAN("Présence"),
    SANDBOX("Bac à sable"),
    MEMORY("Mémoire"),
}

private data class SandboxLogLine(
    val time: String,
    val level: String,
    val message: String,
)

private val DEFAULT_SANDBOX_HTML = """
<!doctype html>
<html lang="fr">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <style>
    body { margin: 0; font-family: system-ui, sans-serif; background: #0f172a; color: #e2e8f0; display: grid; place-items: center; min-height: 100vh; }
    .card { padding: 18px 22px; border-radius: 16px; border: 1px solid rgba(56,189,248,.35); background: rgba(30,41,59,.85); text-align: center; }
    button { margin-top: 10px; padding: 8px 14px; border: 0; border-radius: 10px; background: #06b6d4; color: #082f49; font-weight: 600; }
  </style>
</head>
<body>
  <div class="card">
    <h3 style="margin:0 0 6px">Aperçu Adrien hors ligne</h3>
    <div id="clock">--:--:--</div>
    <button onclick="tick()">Tester console.log</button>
  </div>
  <script>
    function tick() {
      const now = new Date().toLocaleTimeString('fr-FR');
      document.getElementById('clock').textContent = now;
      console.log('Tic local : ' + now);
    }
    tick();
  </script>
</body>
</html>
""".trimIndent()

private val ERROR_TEST_SANDBOX_HTML = """
<!doctype html>
<html lang="fr">
<head>
  <meta charset="utf-8" />
  <style>body{font-family:system-ui,sans-serif;background:#111827;color:#f8fafc;padding:18px;}button{padding:8px 12px;margin:4px;border-radius:8px;border:0;background:#d946ef;color:#fff;}</style>
</head>
<body>
  <h3>Test capture console JS</h3>
  <button onclick="console.log('Log OK')">Log</button>
  <button onclick="console.warn('Avertissement test')">Warn</button>
  <button onclick="nonExistentFn()">Erreur JS</button>
</body>
</html>
""".trimIndent()

@Composable
fun LaboScreen(
    hapticSettings: HapticSettings,
    humanSettings: HumanReactivitySettings,
    hasVibrator: Boolean,
    hasAmplitudeControl: Boolean,
    isQuietHoursActive: Boolean,
    lastHapticResult: HapticPlayResult?,
    humanReply: HumanReply?,
    isHumanBusy: Boolean,
    searchQuery: String,
    searchFilter: SearchFilterCategory,
    searchResults: List<UnifiedSearchHit>,
    onUpdateHapticSettings: ((HapticSettings) -> HapticSettings) -> Unit,
    onTestHapticPattern: (HapticPattern) -> Unit,
    onStopHaptic: () -> Unit,
    onSaveCustomHapticPattern: (String, List<HapticSegment>) -> Unit,
    onDeleteCustomHapticPattern: (String) -> Unit,
    onBindHapticAction: (HapticActionKey, String) -> Unit,
    onUpdateHumanSettings: ((HumanReactivitySettings) -> HumanReactivitySettings) -> Unit,
    onSendHumanTest: (String) -> Unit,
    onInterruptHuman: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchFilterChange: (SearchFilterCategory) -> Unit,
    onSaveMemoryEntry: (MemoryEntryKind, String, String, String, String) -> Unit,
    onToggleMemoryResolved: (MemoryEntryEntity) -> Unit,
    onDeleteMemoryEntry: (Long) -> Unit,
    onRecordHtmlExport: (String) -> Unit,
) {
    var activeTab by remember { mutableStateOf(LaboTab.HAPTIC) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Labo Adrien v1.2",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LaboTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) },
                )
            }
        }

        when (activeTab) {
            LaboTab.HAPTIC -> HapticStudioSection(
                settings = hapticSettings,
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
                isQuietHoursActive = isQuietHoursActive,
                lastResult = lastHapticResult,
                onUpdateSettings = onUpdateHapticSettings,
                onTestPattern = onTestHapticPattern,
                onStop = onStopHaptic,
                onSaveCustomPattern = onSaveCustomHapticPattern,
                onDeleteCustomPattern = onDeleteCustomHapticPattern,
                onBindAction = onBindHapticAction,
            )
            LaboTab.HUMAN -> HumanPresenceSection(
                settings = humanSettings,
                lastReply = humanReply,
                isBusy = isHumanBusy,
                onUpdateSettings = onUpdateHumanSettings,
                onSendTest = onSendHumanTest,
                onInterrupt = onInterruptHuman,
            )
            LaboTab.SANDBOX -> OfflineSandboxSection(
                hasVibrator = hasVibrator,
                onRecordHtmlExport = onRecordHtmlExport,
            )
            LaboTab.MEMORY -> StructuredMemorySection(
                query = searchQuery,
                filter = searchFilter,
                results = searchResults,
                onQueryChange = onSearchQueryChange,
                onFilterChange = onSearchFilterChange,
                onSaveEntry = onSaveMemoryEntry,
                onToggleResolved = onToggleMemoryResolved,
                onDeleteEntry = onDeleteMemoryEntry,
            )
        }
    }
}

@Composable
private fun HapticStudioSection(
    settings: HapticSettings,
    hasVibrator: Boolean,
    hasAmplitudeControl: Boolean,
    isQuietHoursActive: Boolean,
    lastResult: HapticPlayResult?,
    onUpdateSettings: ((HapticSettings) -> HapticSettings) -> Unit,
    onTestPattern: (HapticPattern) -> Unit,
    onStop: () -> Unit,
    onSaveCustomPattern: (String, List<HapticSegment>) -> Unit,
    onDeleteCustomPattern: (String) -> Unit,
    onBindAction: (HapticActionKey, String) -> Unit,
) {
    val tokens = LocalAdrienVisualTokens.current
    var draftName by remember { mutableStateOf("Mon motif") }
    var draftSegments by remember {
        mutableStateOf(
            listOf(
                HapticSegment(pauseBeforeMs = 0L, durationMs = 30L, amplitude = 140),
                HapticSegment(pauseBeforeMs = 60L, durationMs = 45L, amplitude = 220),
            )
        )
    }
    var selectedSegmentIdx by remember { mutableIntStateOf(0) }
    val safeIdx = selectedSegmentIdx.coerceIn(0, (draftSegments.size - 1).coerceAtLeast(0))
    val currentSeg = draftSegments.getOrElse(safeIdx) { HapticSegment() }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Haptique native (VibrationEffect)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = buildString {
                            append(if (hasVibrator) "Moteur détecté" else "Aucun moteur détecté")
                            append(" · ")
                            append(if (hasAmplitudeControl) "Amplitude réglable" else "Amplitude fixe (repli)")
                            if (isQuietHoursActive && settings.strictQuietMute) {
                                append(" · Mode nuit : muet actif")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Activer les vibrations")
                        Switch(
                            checked = settings.enabled,
                            onCheckedChange = { enabled -> onUpdateSettings { it.copy(enabled = enabled) } },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Silence strict nuit / heures calmes")
                        Switch(
                            checked = settings.strictQuietMute,
                            onCheckedChange = { mute -> onUpdateSettings { it.copy(strictQuietMute = mute) } },
                        )
                    }
                    Text("Intensité globale : ${(settings.globalIntensityScale * 100).toInt()}%")
                    Slider(
                        value = settings.globalIntensityScale,
                        onValueChange = { v -> onUpdateSettings { it.copy(globalIntensityScale = v) } },
                        valueRange = 0.2f..1.0f,
                    )
                    lastResult?.let { res ->
                        Text(
                            text = res.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (res.played) tokens.wavePrimary else MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Éditeur de courbe", style = MaterialTheme.typography.titleMedium)

                    HapticCurveCanvas(
                        segments = draftSegments,
                        selectedIndex = safeIdx,
                        primaryColor = tokens.wavePrimary,
                        secondaryColor = tokens.waveSecondary,
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        draftSegments.forEachIndexed { idx, _ ->
                            FilterChip(
                                selected = idx == safeIdx,
                                onClick = { selectedSegmentIdx = idx },
                                label = { Text("Seg ${idx + 1}") },
                            )
                        }
                        if (draftSegments.size < 8) {
                            OutlinedButton(
                                onClick = {
                                    draftSegments = draftSegments + HapticSegment(pauseBeforeMs = 50L, durationMs = 35L, amplitude = 175)
                                    selectedSegmentIdx = draftSegments.lastIndex
                                }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Ajouter segment", modifier = Modifier.size(16.dp))
                            }
                        }
                        if (draftSegments.size > 1) {
                            TextButton(
                                onClick = {
                                    draftSegments = draftSegments.toMutableList().also { it.removeAt(safeIdx) }
                                    selectedSegmentIdx = (safeIdx - 1).coerceAtLeast(0)
                                }
                            ) {
                                Text("Retirer")
                            }
                        }
                    }

                    Text("Pause avant : ${currentSeg.pauseBeforeMs} ms")
                    Slider(
                        value = currentSeg.pauseBeforeMs.toFloat(),
                        onValueChange = { v ->
                            draftSegments = draftSegments.toMutableList().also {
                                it[safeIdx] = currentSeg.copy(pauseBeforeMs = v.toLong())
                            }
                        },
                        valueRange = 0f..400f,
                    )

                    Text("Durée : ${currentSeg.durationMs} ms")
                    Slider(
                        value = currentSeg.durationMs.toFloat(),
                        onValueChange = { v ->
                            draftSegments = draftSegments.toMutableList().also {
                                it[safeIdx] = currentSeg.copy(durationMs = v.toLong())
                            }
                        },
                        valueRange = 10f..400f,
                    )

                    Text("Intensité : ${currentSeg.amplitude} / 255")
                    Slider(
                        value = currentSeg.amplitude.toFloat(),
                        onValueChange = { v ->
                            draftSegments = draftSegments.toMutableList().also {
                                it[safeIdx] = currentSeg.copy(amplitude = v.toInt())
                            }
                        },
                        valueRange = 0f..255f,
                    )

                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it.take(36) },
                        label = { Text("Nom du motif") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onTestPattern(
                                    HapticPattern(id = "preview", name = draftName, segments = draftSegments)
                                )
                            }
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tester")
                        }
                        OutlinedButton(onClick = onStop) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop")
                        }
                        OutlinedButton(
                            onClick = { onSaveCustomPattern(draftName, draftSegments) }
                        ) {
                            Text("Sauver")
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Bibliothèque & associations", style = MaterialTheme.typography.titleMedium)
                    settings.allPatterns.forEach { pattern ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pattern.name, fontWeight = FontWeight.Medium)
                                Text(
                                    "${pattern.segments.size} segment(s)" + if (pattern.isBuiltIn) " · intégré" else " · perso",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { onTestPattern(pattern) }) { Text("Tester") }
                            TextButton(onClick = {
                                draftName = pattern.name
                                draftSegments = pattern.segments
                                selectedSegmentIdx = 0
                            }) { Text("Éditer") }
                            if (!pattern.isBuiltIn) {
                                IconButton(onClick = { onDeleteCustomPattern(pattern.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Supprimer motif")
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Association par action clé", style = MaterialTheme.typography.titleSmall)
                    HapticActionKey.entries.forEach { action ->
                        val boundId = settings.actionBindings[action] ?: action.defaultPatternId
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(action.label, style = MaterialTheme.typography.bodyMedium)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                settings.allPatterns.forEach { pattern ->
                                    FilterChip(
                                        selected = pattern.id == boundId,
                                        onClick = { onBindAction(action, pattern.id) },
                                        label = { Text(pattern.name) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HapticCurveCanvas(
    segments: List<HapticSegment>,
    selectedIndex: Int,
    primaryColor: Color,
    secondaryColor: Color,
) {
    val totalMs = segments.sumOf { (it.pauseBeforeMs + it.durationMs).coerceAtLeast(1L) }.coerceAtLeast(1L)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(12.dp))
            .padding(8.dp),
    ) {
        val baseline = size.height - 6f
        val maxHeight = size.height - 14f
        var cursorMs = 0L
        val path = Path().apply { moveTo(0f, baseline) }

        segments.forEachIndexed { idx, seg ->
            val pauseEndX = ((cursorMs + seg.pauseBeforeMs).toFloat() / totalMs.toFloat()) * size.width
            if (seg.pauseBeforeMs > 0L) {
                path.lineTo(pauseEndX, baseline)
                drawLine(
                    color = Color.Gray.copy(alpha = 0.35f),
                    start = Offset(((cursorMs.toFloat()) / totalMs) * size.width, baseline - 2f),
                    end = Offset(pauseEndX, baseline - 2f),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round,
                )
            }
            cursorMs += seg.pauseBeforeMs

            val startX = (cursorMs.toFloat() / totalMs.toFloat()) * size.width
            val endX = ((cursorMs + seg.durationMs).toFloat() / totalMs.toFloat()) * size.width
            val barH = (seg.amplitude / 255f) * maxHeight
            val topY = baseline - barH
            val barColor = if (idx == selectedIndex) secondaryColor else primaryColor

            drawRoundRect(
                color = barColor.copy(alpha = if (idx == selectedIndex) 0.42f else 0.25f),
                topLeft = Offset(startX, topY),
                size = Size((endX - startX).coerceAtLeast(4f), barH.coerceAtLeast(2f)),
                cornerRadius = CornerRadius(6f, 6f),
            )
            path.lineTo(startX, topY)
            path.lineTo(endX, topY)
            path.lineTo(endX, baseline)
            cursorMs += seg.durationMs
        }

        drawPath(
            path = path,
            color = primaryColor,
            style = Stroke(width = 3.5f, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun HumanPresenceSection(
    settings: HumanReactivitySettings,
    lastReply: HumanReply?,
    isBusy: Boolean,
    onUpdateSettings: ((HumanReactivitySettings) -> HumanReactivitySettings) -> Unit,
    onSendTest: (String) -> Unit,
    onInterrupt: () -> Unit,
) {
    var testInput by remember { mutableStateOf("") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Niveau d’humain : ${settings.profileLabel} (${(settings.humanityLevel * 100).toInt()}%)",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Slider(
                        value = settings.humanityLevel,
                        onValueChange = { v -> onUpdateSettings { it.copy(humanityLevel = v) } },
                        valueRange = 0f..1f,
                    )
                    ToggleRow("Tolérer bégaiements et hésitations", settings.tolerateStutterAndHesitations) { v ->
                        onUpdateSettings { it.copy(tolerateStutterAndHesitations = v) }
                    }
                    ToggleRow("Réponses courtes si fatigue / soupir", settings.fatigueShortReplies) { v ->
                        onUpdateSettings { it.copy(fatigueShortReplies = v) }
                    }
                    ToggleRow("Interruption immédiate autorisée", settings.allowImmediateInterrupt) { v ->
                        onUpdateSettings { it.copy(allowImmediateInterrupt = v) }
                    }
                    ToggleRow("Garde-fous locaux stricts", settings.strictLocalGuardrails) { v ->
                        onUpdateSettings { it.copy(strictLocalGuardrails = v) }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Tester la réactivité locale", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = testInput,
                        onValueChange = { testInput = it.take(400) },
                        label = { Text("Message (ex. hésitant, fatigué, bug)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedButton(onClick = { testInput = "Euh... j-je veux hmm un rappel vite" }) {
                            Text("Bégaiement")
                        }
                        OutlinedButton(onClick = { testInput = "Pfff soupir je suis crevé trop de stress..." }) {
                            Text("Fatigue")
                        }
                        OutlinedButton(onClick = { testInput = "Ben j'ai vu une erreur dans le bac à sable" }) {
                            Text("Erreur")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSendTest(testInput) },
                            enabled = testInput.isNotBlank(),
                        ) {
                            Text(if (isBusy) "Réponse…" else "Tester")
                        }
                        OutlinedButton(onClick = onInterrupt) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Interrompre")
                        }
                    }

                    lastReply?.let { reply ->
                        HorizontalDivider()
                        Text(reply.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            "Entrée normalisée : ${reply.analysis.cleanedInput}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (reply.analysis.guardrailsApplied.isNotEmpty()) {
                            Text(
                                "Garde-fous : ${reply.analysis.guardrailsApplied.joinToString(" · ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OfflineSandboxSection(
    hasVibrator: Boolean,
    onRecordHtmlExport: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var htmlCode by remember { mutableStateOf(DEFAULT_SANDBOX_HTML) }
    var runToken by remember { mutableIntStateOf(1) }
    val consoleLogs = remember { mutableStateListOf<SandboxLogLine>() }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.FRANCE) }

    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }

    fun addLog(level: String, msg: String) {
        val entry = SandboxLogLine(time = timeFmt.format(Date()), level = level, message = msg.take(300))
        mainHandler.post {
            if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
            consoleLogs.add(entry)
        }
    }

    val exportHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(htmlCode.toByteArray(Charsets.UTF_8))
                    }
                }.onSuccess {
                    onRecordHtmlExport("sandbox-${System.currentTimeMillis() % 10000}.html")
                    addLog("INFO", "Export .html réussi.")
                }.onFailure { err ->
                    addLog("ERROR", "Export .html échoué : ${err.message}")
                }
            }
        }
    }

    val wrappedHtml = remember(htmlCode, runToken) {
        val errorHook = """
            <script>
            window.onerror = function(msg, src, line) { console.error('[onerror] ' + msg + ' (L' + line + ')'); return false; };
            window.addEventListener('unhandledrejection', function(e) { console.error('[rejection] ' + e.reason); });
            </script>
        """.trimIndent()
        if (htmlCode.contains("<head>", ignoreCase = true)) {
            htmlCode.replaceFirst(Regex("<head>", RegexOption.IGNORE_CASE), "<head>$errorHook")
        } else {
            errorHook + htmlCode
        }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Runner WebView hors ligne strict", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Réseau bloqué (zéro permission INTERNET, URLs externes interceptées). Console JS capturée en direct.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { htmlCode = DEFAULT_SANDBOX_HTML; runToken++ }) {
                            Text("Horloge")
                        }
                        OutlinedButton(onClick = { htmlCode = ERROR_TEST_SANDBOX_HTML; runToken++ }) {
                            Text("Test erreurs")
                        }
                        OutlinedButton(onClick = { exportHtmlLauncher.launch("adrien-sandbox.html") }) {
                            Text("Export .html")
                        }
                    }
                    OutlinedTextField(
                        value = htmlCode,
                        onValueChange = { htmlCode = it.take(12_000) },
                        label = { Text("Code HTML / JS autonome") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            consoleLogs.clear()
                            runToken++
                            addLog("INFO", "Exécution locale lancée.")
                        }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Lancer")
                        }
                        OutlinedButton(onClick = {
                            consoleLogs.clear()
                            htmlCode = DEFAULT_SANDBOX_HTML
                            runToken++
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Réinitialiser")
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .background(Color(0xFF0F172A), RoundedCornerShape(12.dp)),
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = false
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.blockNetworkLoads = true
                                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): Boolean {
                                            val scheme = request?.url?.scheme ?: ""
                                            if (scheme != "about" && scheme != "data") {
                                                addLog("WARN", "Navigation externe bloquée : ${request?.url}")
                                                return true
                                            }
                                            return false
                                        }

                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): WebResourceResponse? {
                                            val scheme = request?.url?.scheme ?: ""
                                            if (scheme == "http" || scheme == "https") {
                                                addLog("WARN", "Requête réseau bloquée : ${request?.url?.host}")
                                                return WebResourceResponse(
                                                    "text/plain",
                                                    "utf-8",
                                                    403,
                                                    "Offline",
                                                    emptyMap(),
                                                    ByteArrayInputStream(ByteArray(0)),
                                                )
                                            }
                                            return null
                                        }
                                    }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                            if (consoleMessage != null) {
                                                val lvl = when (consoleMessage.messageLevel()) {
                                                    ConsoleMessage.MessageLevel.ERROR -> "ERROR"
                                                    ConsoleMessage.MessageLevel.WARNING -> "WARN"
                                                    else -> "LOG"
                                                }
                                                addLog(lvl, "${consoleMessage.message()} (L${consoleMessage.lineNumber()})")
                                            }
                                            return true
                                        }
                                    }
                                }
                            },
                            update = { webView ->
                                val tag = runToken
                                if (webView.tag != tag) {
                                    webView.tag = tag
                                    webView.loadDataWithBaseURL("about:blank", wrappedHtml, "text/html", "utf-8", null)
                                }
                            },
                            onRelease = { webView ->
                                webView.stopLoading()
                                webView.loadUrl("about:blank")
                                webView.destroy()
                            },
                        )
                    }

                    Text("Console (${consoleLogs.size})", style = MaterialTheme.typography.titleSmall)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (consoleLogs.isEmpty()) {
                            Text(
                                "Aucun message. Touche « Lancer » ou « Test erreurs ».",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            consoleLogs.takeLast(12).forEach { log ->
                                val color = when (log.level) {
                                    "ERROR" -> MaterialTheme.colorScheme.error
                                    "WARN" -> Color(0xFFF59E0B)
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                                Text(
                                    text = "[${log.time}] ${log.level} · ${log.message}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = color,
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Fiche capacités honnête", style = MaterialTheme.typography.titleMedium)
                    CapabilityRow("Local hors ligne", "Tâches, rappels, journal, mémoire, Room v2, sauvegardes JSON/texte.")
                    CapabilityRow("Local hors ligne", "ThemeProfile, extraction image, animation Bonjour, nuage manga.")
                    CapabilityRow("Local hors ligne", "Moteur réactivité humaine & runner HTML/JS sans réseau.")
                    CapabilityRow(
                        "Test natif requis",
                        "VibrationEffect réel (${if (hasVibrator) "moteur présent" else "absent ici"}), heures calmes système et silence.",
                    )
                    CapabilityRow("Test natif requis", "Notifications locales AlarmManager, permissions Android 13+, rendu WebView réel.")
                    CapabilityRow("Blocage navigateur", "Android Studio requis pour compiler Kotlin/Compose et générer l’APK ; le WebView natif ne s’exécute pas dans un navigateur bureau.")
                }
            }
        }
    }
}

@Composable
private fun CapabilityRow(scope: String, detail: String) {
    val isWarning = scope.startsWith("Blocage")
    val color = when {
        isWarning -> MaterialTheme.colorScheme.error
        scope.startsWith("Test natif") -> Color(0xFFF59E0B)
        else -> MaterialTheme.colorScheme.primary
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(scope, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StructuredMemorySection(
    query: String,
    filter: SearchFilterCategory,
    results: List<UnifiedSearchHit>,
    onQueryChange: (String) -> Unit,
    onFilterChange: (SearchFilterCategory) -> Unit,
    onSaveEntry: (MemoryEntryKind, String, String, String, String) -> Unit,
    onToggleResolved: (MemoryEntryEntity) -> Unit,
    onDeleteEntry: (Long) -> Unit,
) {
    var selectedKind by remember { mutableStateOf(MemoryEntryKind.NOTE) }
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var resolution by remember { mutableStateOf("") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Recherche élargie multi-critères", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        placeholder = { Text("Rechercher notes, bugs, décisions, presets, sauvegardes…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SearchFilterCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = filter == cat,
                                onClick = { onFilterChange(cat) },
                                label = { Text(cat.label) },
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Mémoire structurée (Room v2)", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MemoryEntryKind.entries.forEach { kind ->
                            FilterChip(
                                selected = selectedKind == kind,
                                onClick = { selectedKind = kind },
                                label = { Text(kind.label) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(160) },
                        label = { Text("Titre") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it.take(600) },
                        label = { Text("Contexte / symptôme") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = tags,
                            onValueChange = { tags = it.take(120) },
                            label = { Text("Tags") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = resolution,
                            onValueChange = { resolution = it.take(300) },
                            label = { Text("Décision / fix") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Button(
                        onClick = {
                            onSaveEntry(selectedKind, title, content, tags, resolution)
                            title = ""
                            content = ""
                            tags = ""
                            resolution = ""
                        },
                        enabled = title.isNotBlank(),
                    ) {
                        Text("Enregistrer en mémoire")
                    }
                }
            }
        }

        if (results.isEmpty()) {
            item {
                Text(
                    "Aucun résultat pour cette recherche.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        } else {
            items(results, key = { it.key }) { hit ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    hit.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    hit.category.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(hit.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            if (hit.subtitle.isNotBlank()) {
                                Text(
                                    hit.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        val mem = hit.memoryEntry
                        if (mem != null) {
                            IconButton(onClick = { onToggleResolved(mem) }) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Basculer résolu",
                                    tint = if (mem.isResolved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onDeleteEntry(mem.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Supprimer entrée")
                            }
                        }
                    }
                }
            }
        }
    }
}
