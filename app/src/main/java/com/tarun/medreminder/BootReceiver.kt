package com.tarun.medreminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val reminders = ReminderStorage.getAll(context)
            for (item in reminders) {
                if (item.enabled) {
                    AlarmScheduler.schedule(context, item)
                }
            }
        }
    }
}
