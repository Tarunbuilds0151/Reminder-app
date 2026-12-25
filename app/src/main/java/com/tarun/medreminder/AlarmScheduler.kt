package com.tarun.medreminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.util.Calendar

object AlarmScheduler {
    const val ACTION_ALARM_TRIGGER = "com.tarun.medreminder.ACTION_ALARM_TRIGGER"

    const val EXTRA_ID = "extra_id"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_MESSAGE = "extra_message"
    const val EXTRA_HOUR = "extra_hour"
    const val EXTRA_MINUTE = "extra_minute"
    const val EXTRA_LANGUAGE = "extra_language"
    const val EXTRA_IS_SNOOZE = "extra_is_snooze"
    const val EXTRA_IS_TEST = "extra_is_test"

    private const val SNOOZE_REQUEST_OFFSET = 100000
    private const val TEST_REQUEST_CODE = 200000

    data class ScheduleResult(val triggerAtMillis: Long, val exact: Boolean)

    fun pendingIntentFlags(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
    }

    fun schedule(
        context: Context,
        item: ReminderItem,
        forceNextDay: Boolean = false
    ): ScheduleResult {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, item.hour)
            set(Calendar.MINUTE, item.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (forceNextDay || timeInMillis <= now) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return scheduleAt(
            context = context,
            triggerAtMillis = cal.timeInMillis,
            item = item,
            requestCode = item.id,
            isSnooze = false,
            isTest = false
        )
    }

    fun scheduleSnooze(context: Context, item: ReminderItem): ScheduleResult {
        val triggerAt = System.currentTimeMillis() + 10L * 60L * 1000L
        return scheduleAt(
            context = context,
            triggerAtMillis = triggerAt,
            item = item,
            requestCode = SNOOZE_REQUEST_OFFSET + item.id,
            isSnooze = true,
            isTest = false
        )
    }

    fun scheduleTest(context: Context, language: String, delaySeconds: Int = 5): ScheduleResult {
        val triggerAt = System.currentTimeMillis() + delaySeconds * 1000L
        val cal = Calendar.getInstance().apply { timeInMillis = triggerAt }
        val item = ReminderItem(
            id = -1,
            title = if (language == "hi") "टेस्ट दवा अलार्म" else "Test Medicine Alarm",
            message = if (language == "hi") {
                "यह एक टेस्ट रिमाइंडर है। कृपया अपनी दवा समय पर लें।"
            } else {
                "This is a test reminder. Please take your medicine on time."
            },
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE),
            language = language,
            enabled = true
        )
        return scheduleAt(
            context = context,
            triggerAtMillis = triggerAt,
            item = item,
            requestCode = TEST_REQUEST_CODE,
            isSnooze = false,
            isTest = true
        )
    }

    private fun scheduleAt(
        context: Context,
        triggerAtMillis: Long,
        item: ReminderItem,
        requestCode: Int,
        isSnooze: Boolean,
        isTest: Boolean
    ): ScheduleResult {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val alarmPi = buildReceiverPendingIntent(context, item, requestCode, isSnooze, isTest)
        val showPi = buildShowPendingIntent(context, requestCode)

        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        if (canExact) {
            try {
                val clockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showPi)
                alarmManager.setAlarmClock(clockInfo, alarmPi)
                return ScheduleResult(triggerAtMillis, exact = true)
            } catch (_: SecurityException) {
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, alarmPi)
        } else {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, alarmPi)
        }
        return ScheduleResult(triggerAtMillis, exact = false)
    }

    fun cancel(context: Context, id: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_NO_CREATE
        }

        listOf(id, SNOOZE_REQUEST_OFFSET + id).forEach { reqCode ->
            val intent = Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_ALARM_TRIGGER
                data = Uri.parse("medreminder://alarm/$reqCode")
            }
            PendingIntent.getBroadcast(context, reqCode, intent, flags)?.let {
                alarmManager.cancel(it)
                it.cancel()
            }
        }
    }

    private fun buildReceiverPendingIntent(
        context: Context,
        item: ReminderItem,
        requestCode: Int,
        isSnooze: Boolean,
        isTest: Boolean
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGER
            data = Uri.parse("medreminder://alarm/$requestCode")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra(EXTRA_ID, item.id)
            putExtra(EXTRA_TITLE, item.title)
            putExtra(EXTRA_MESSAGE, item.message)
            putExtra(EXTRA_HOUR, item.hour)
            putExtra(EXTRA_MINUTE, item.minute)
            putExtra(EXTRA_LANGUAGE, item.language)
            putExtra(EXTRA_IS_SNOOZE, isSnooze)
            putExtra(EXTRA_IS_TEST, isTest)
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
