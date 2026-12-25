package com.tarun.medreminder

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object ReminderStorage {
    private const val PREFS_NAME = "med_reminder_prefs"
    private const val KEY_REMINDERS = "reminders_json"
    private const val KEY_LANGUAGE = "app_language"

    fun getAll(context: Context): MutableList<ReminderItem> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_REMINDERS, "[]") ?: "[]"
        val list = mutableListOf<ReminderItem>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    ReminderItem(
                        id = obj.getInt("id"),
                        title = obj.optString("title", "Medicine"),
                        message = obj.optString("message", ""),
                        hour = obj.getInt("hour"),
                        minute = obj.getInt("minute"),
                        language = obj.optString("language", "en"),
                        enabled = obj.optBoolean("enabled", true)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id })).toMutableList()
    }

    fun saveAll(context: Context, items: List<ReminderItem>) {
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("message", item.message)
                put("hour", item.hour)
                put("minute", item.minute)
                put("language", item.language)
                put("enabled", item.enabled)
            }
            array.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REMINDERS, array.toString())
            .apply()
    }

    fun upsert(context: Context, item: ReminderItem) {
        val items = getAll(context)
        val idx = items.indexOfFirst { it.id == item.id }
        if (idx >= 0) {
            items[idx] = item
        } else {
            items.add(item)
        }
        saveAll(context, items)
    }

    fun delete(context: Context, id: Int) {
        val items = getAll(context).filterNot { it.id == id }
        saveAll(context, items)
    }

    fun nextId(context: Context): Int {
        val max = getAll(context).maxOfOrNull { it.id } ?: 0
        return max + 1
    }

    fun getLanguage(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, "en") ?: "en"
    }

    fun setLanguage(context: Context, lang: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, lang)
            .apply()
    }
}
