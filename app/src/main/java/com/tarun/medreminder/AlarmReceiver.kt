package com.tarun.medreminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "medreminder:receiver_handoff"
        )
        wakeLock.acquire(15_000L)

        try {
            val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
            val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Medicine Reminder"
            val message = intent.getStringExtra(AlarmScheduler.EXTRA_MESSAGE) ?: "Time to take your medicine"
            val hour = intent.getIntExtra(AlarmScheduler.EXTRA_HOUR, 0)
            val minute = intent.getIntExtra(AlarmScheduler.EXTRA_MINUTE, 0)
            val language = intent.getStringExtra(AlarmScheduler.EXTRA_LANGUAGE) ?: "en"
            val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE, false)
            val isTest = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false)

            val item = ReminderItem(
                id = id,
                title = title,
                message = message,
                hour = hour,
                minute = minute,
                language = language,
                enabled = true
            )

            val serviceIntent = Intent(context, ReminderForegroundService::class.java).apply {
                action = ReminderForegroundService.ACTION_START
                putExtra(AlarmScheduler.EXTRA_ID, item.id)
                putExtra(AlarmScheduler.EXTRA_TITLE, item.title)
                putExtra(AlarmScheduler.EXTRA_MESSAGE, item.message)
                putExtra(AlarmScheduler.EXTRA_HOUR, item.hour)
                putExtra(AlarmScheduler.EXTRA_MINUTE, item.minute)
                putExtra(AlarmScheduler.EXTRA_LANGUAGE, item.language)
            }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } catch (e: Exception) {
                Log.e("AlarmReceiver", "Failed to start foreground service", e)
                ReminderForegroundService.createNotificationChannel(context)
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                try {
                    nm.notify(
                        ReminderForegroundService.NOTIFICATION_ID,
                        ReminderForegroundService.buildNotification(context, item)
                    )
                } catch (_: SecurityException) {
                }
            }

            if (!isSnooze && !isTest && id > 0) {
                val saved = ReminderStorage.getAll(context).firstOrNull { it.id == id }
                if (saved != null && saved.enabled) {
                    AlarmScheduler.schedule(context, saved, forceNextDay = true)
                }
            }
        } finally {
            try {
                if (wakeLock.isHeld) wakeLock.release()
            } catch (_: Exception) {
            }
        }
    }
}
