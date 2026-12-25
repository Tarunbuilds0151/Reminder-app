package com.tarun.medreminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

object AlarmScheduler {
    const val EXTRA_ID = "extra_id"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_MESSAGE = "extra_message"
    const val EXTRA_HOUR = "extra_hour"
    const val EXTRA_MINUTE = "extra_minute"
    const val EXTRA_LANGUAGE = "extra_language"
    const val EXTRA_IS_SNOOZE = "extra_is_snooze"

    private const val SNOOZE_REQUEST_OFFSET = 100000

    fun pendingIntentFlags(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
    }

    fun schedule(context: Context, item: ReminderItem, forceNextDay: Boolean = false) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            return
        }

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, item.hour)
            set(Calendar.MINUTE, item.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (forceNextDay || timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        val alarmPi = buildReceiverPendingIntent(context, item, item.id, isSnooze = false)
        val showPi = buildShowPendingIntent(context, item.id)
        val clockInfo = AlarmManager.AlarmClockInfo(cal.timeInMillis, showPi)
        alarmManager.setAlarmClock(clockInfo, alarmPi)
    }

    fun scheduleSnooze(context: Context, item: ReminderItem) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            return
        }

        val triggerAt = System.currentTimeMillis() + 10L * 60L * 1000L
        val requestCode = SNOOZE_REQUEST_OFFSET + item.id
        val alarmPi = buildReceiverPendingIntent(context, item, requestCode, isSnooze = true)
        val showPi = buildShowPendingIntent(context, requestCode)
        val clockInfo = AlarmManager.AlarmClockInfo(triggerAt, showPi)
        alarmManager.setAlarmClock(clockInfo, alarmPi)
    }

    fun cancel(context: Context, id: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_NO_CREATE
        }

        val intent = Intent(context, AlarmReceiver::class.java)
        PendingIntent.getBroadcast(context, id, intent, flags)?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
        PendingIntent.getBroadcast(context, SNOOZE_REQUEST_OFFSET + id, intent, flags)?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
    }

    private fun buildReceiverPendingIntent(
        context: Context,
        item: ReminderItem,
        requestCode: Int,
        isSnooze: Boolean
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_ID, item.id)
            putExtra(EXTRA_TITLE, item.title)
            putExtra(EXTRA_MESSAGE, item.message)
            putExtra(EXTRA_HOUR, item.hour)
            putExtra(EXTRA_MINUTE, item.minute)
            putExtra(EXTRA_LANGUAGE, item.language)
            putExtra(EXTRA_IS_SNOOZE, isSnooze)
        }
        return PendingIntent.getBroadcast(context, requestCode, intent, pendingIntentFlags())
    }

    private fun buildShowPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(context, requestCode, intent, pendingIntentFlags())
    }
}
