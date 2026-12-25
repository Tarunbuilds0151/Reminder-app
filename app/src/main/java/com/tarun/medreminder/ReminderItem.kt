package com.tarun.medreminder

import java.util.Locale

data class ReminderItem(
    val id: Int,
    val title: String,
    val message: String,
    val hour: Int,
    val minute: Int,
    val language: String = "en",
    val enabled: Boolean = true
) {
    fun formattedTime(): String {
        val h12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val amPm = if (hour < 12) "AM" else "PM"
        return String.format(Locale.US, "%02d:%02d %s", h12, minute, amPm)
    }
}
