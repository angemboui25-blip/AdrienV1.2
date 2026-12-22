package com.adrien.assistant.domain

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.adrien.assistant.data.preferences.ThemePreferencesRepository
import com.adrien.assistant.data.preferences.ThemeProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

object QuietHoursPolicy {
    fun isWithinQuietHours(epochMs: Long, profile: ThemeProfile): Boolean {
        if (!profile.quietHoursEnabled) return false
        val hour = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).hour
        val start = profile.quietStartHour
        val end = profile.quietEndHour
        return if (start > end) {
            hour >= start || hour < end
        } else {
            hour in start until end
        }
    }

    fun nextAllowedTimeEpochMs(requestedEpochMs: Long, profile: ThemeProfile): Long {
        if (!isWithinQuietHours(requestedEpochMs, profile)) return requestedEpochMs
        val zoned = Instant.ofEpochMilli(requestedEpochMs).atZone(ZoneId.systemDefault())
        val endToday = zoned.toLocalDate().atTime(profile.quietEndHour, 30)
            .atZone(ZoneId.systemDefault())
        val candidate: ZonedDateTime = if (zoned.hour >= profile.quietStartHour) {
            endToday.plusDays(1)
        } else {
            endToday
        }
        return candidate.toInstant().toEpochMilli()
    }
}

class DailyRemindersScheduler(private val context: Context) {

    fun scheduleLocalReminder(
        reminderId: Long,
        title: String,
        requestedTriggerEpochMs: Long,
        profile: ThemeProfile,
    ): Long {
        val effectiveTimeMs = QuietHoursPolicy.nextAllowedTimeEpochMs(requestedTriggerEpochMs, profile)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_REMINDER_TITLE, title)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // setAndAllowWhileIdle : fonctionne hors ligne sans exiger SCHEDULE_EXACT_ALARM
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            effectiveTimeMs,
            pendingIntent,
        )
        return effectiveTimeMs
    }

    fun cancelReminder(reminderId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderBroadcastReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
        }
    }

    companion object {
        const val CHANNEL_ID = "adrien_local_reminders"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_REMINDER_TITLE = "reminder_title"
        const val SNOOZE_15_MIN_MS = 15 * 60 * 1000L
        const val SNOOZE_1_HOUR_MS = 60 * 60 * 1000L
    }
}

class ReminderBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(DailyRemindersScheduler.EXTRA_REMINDER_ID, 0L)
        val title = intent.getStringExtra(DailyRemindersScheduler.EXTRA_REMINDER_TITLE)
            ?: "Rappel Adrien"

        val profile = runBlocking {
            ThemePreferencesRepository(context).themeProfileFlow.first()
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            DailyRemindersScheduler.CHANNEL_ID,
            "Rappels locaux",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(channel)

        val silent = QuietHoursPolicy.isWithinQuietHours(System.currentTimeMillis(), profile)
        val notification = NotificationCompat.Builder(context, DailyRemindersScheduler.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Adrien")
            .setContentText(title)
            .setSilent(silent)
            .setAutoCancel(true)
            .build()

        manager.notify(reminderId.toInt().coerceAtLeast(1), notification)
    }
}
