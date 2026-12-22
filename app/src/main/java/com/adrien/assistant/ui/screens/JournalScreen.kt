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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adrien.assistant.data.business.JournalEntryEntity
import kotlin.math.roundToInt

/**
 * Journal du soir ultra-rapide (30 s max), report à demain et historique 7 jours.
 */
@Composable
fun JournalScreen(
    todayIso: String,
    history7Days: List<JournalEntryEntity>,
    onSaveEntry: (summary: String, energyLevel: Int, carryOverNote: String) -> Unit,
    onDeferToTomorrow: (String) -> Unit,
) {
    val todayEntry = history7Days.firstOrNull { it.dateIso == todayIso }
    var summary by remember(todayEntry?.dateIso) { mutableStateOf(todayEntry?.summary ?: "") }
    var carryOver by remember(todayEntry?.dateIso) { mutableStateOf(todayEntry?.carryOverNote ?: "") }
    var energy by remember(todayEntry?.dateIso) {
        mutableFloatStateOf((todayEntry?.energyLevel ?: 3).toFloat())
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Journal du soir (30 s)",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Une phrase sur ta journée + ce qui attend demain.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = summary,
                        onValueChange = { summary = it },
                        label = { Text("Ce qui a compté aujourd’hui") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = carryOver,
                        onValueChange = { carryOver = it },
                        label = { Text("À garder pour demain") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Column {
                        Text(
                            text = "Énergie : ${energy.roundToInt()}/5",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Slider(
                            value = energy,
                            onValueChange = { energy = it },
                            valueRange = 1f..5f,
                            steps = 3,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onSaveEntry(summary, energy.roundToInt(), carryOver) },
                            enabled = summary.isNotBlank() || carryOver.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Enregistrer")
                        }
                        OutlinedButton(
                            onClick = {
                                onDeferToTomorrow(carryOver.ifBlank { summary })
                            },
                            enabled = carryOver.isNotBlank() || summary.isNotBlank(),
                        ) {
                            Text("Reporter à demain")
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Historique (7 derniers jours)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }

        items(history7Days, key = { it.dateIso }) { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = entry.dateIso,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${entry.energyLevel}/5",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (entry.summary.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = entry.summary, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (entry.carryOverNote.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "→ Demain : ${entry.carryOverNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
