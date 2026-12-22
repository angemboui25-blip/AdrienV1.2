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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adrien.assistant.data.business.ReminderEntity
import com.adrien.assistant.data.preferences.ThemeProfile
import com.adrien.assistant.domain.DailyRemindersScheduler
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun RemindersScreen(
    reminders: List<ReminderEntity>,
    themeProfile: ThemeProfile,
    onAddReminder: (String, Long) -> Unit,
    onSnooze: (ReminderEntity, Long) -> Unit,
    onToggleDone: (ReminderEntity) -> Unit,
    onToggleQuietHours: (Boolean) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    val formatter = remember { DateTimeFormatter.ofPattern("dd/MM HH:mm") }
    val zone = remember { ZoneId.systemDefault() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Rappels locaux",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("Nouveau rappel…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        onAddReminder(title, 60L)
                        title = ""
                    },
                    enabled = title.isNotBlank(),
                ) {
                    Text("+1 h")
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Silence automatique",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${themeProfile.quietStartHour}h00 – ${themeProfile.quietEndHour}h30",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = themeProfile.quietHoursEnabled,
                        onCheckedChange = onToggleQuietHours,
                    )
                }
            }
        }

        items(reminders, key = { it.id }) { reminder ->
            val formattedTime = Instant.ofEpochMilli(reminder.triggerAtEpochMs)
                .atZone(zone)
                .format(formatter)

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = reminder.isDone,
                            onCheckedChange = { onToggleDone(reminder) },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = reminder.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = formattedTime,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (!reminder.isDone) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 12.dp, top = 4.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onSnooze(reminder, DailyRemindersScheduler.SNOOZE_15_MIN_MS)
                                }
                            ) { Text("+15 min") }
                            OutlinedButton(
                                onClick = {
                                    onSnooze(reminder, DailyRemindersScheduler.SNOOZE_1_HOUR_MS)
                                }
                            ) { Text("+1 h") }
                        }
                    }
                }
            }
        }
    }
}
