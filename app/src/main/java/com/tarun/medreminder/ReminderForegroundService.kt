package com.tarun.medreminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.Locale

class ReminderForegroundService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val CHANNEL_ID = "med_reminder_alarm_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.tarun.medreminder.ACTION_START"
        const val ACTION_STOP = "com.tarun.medreminder.ACTION_STOP"
        const val ACTION_SNOOZE = "com.tarun.medreminder.ACTION_SNOOZE"
        private const val REPEAT_INTERVAL_MS = 12_000L
    }

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private var currentItem: ReminderItem? = null

    private val repeatRunnable = object : Runnable {
        override fun run() {
            speakCurrentReminder()
            handler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAlertAndSelf()
                return START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                currentItem?.let { AlarmScheduler.scheduleSnooze(this, it) }
                    ?: run {
                        extractItem(intent)?.let { AlarmScheduler.scheduleSnooze(this, it) }
                    }
                stopAlertAndSelf()
                return START_NOT_STICKY
            }
            else -> {
                val item = extractItem(intent) ?: ReminderItem(
                    id = 0,
                    title = "Medicine Reminder",
                    message = "Please take your medicine now",
                    hour = 8,
                    minute = 0,
                    language = "en",
                    enabled = true
                )
                currentItem = item
                acquireWakeLock()
                createNotificationChannel()

                val notification = buildNotification(item)
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)

                launchAlertActivity(item)
                initAndSpeak()
            }
        }
        return START_NOT_STICKY
    }

    private fun extractItem(intent: Intent?): ReminderItem? {
        intent ?: return null
        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: return null
        return ReminderItem(
            id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0),
            title = title,
            message = intent.getStringExtra(AlarmScheduler.EXTRA_MESSAGE) ?: "",
            hour = intent.getIntExtra(AlarmScheduler.EXTRA_HOUR, 0),
            minute = intent.getIntExtra(AlarmScheduler.EXTRA_MINUTE, 0),
            language = intent.getStringExtra(AlarmScheduler.EXTRA_LANGUAGE) ?: "en",
            enabled = true
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Medicine Alarms",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "High priority medicine reminder alerts"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(item: ReminderItem): Notification {
        val alertIntent = Intent(this, AlarmAlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AlarmScheduler.EXTRA_ID, item.id)
            putExtra(AlarmScheduler.EXTRA_TITLE, item.title)
            putExtra(AlarmScheduler.EXTRA_MESSAGE, item.message)
            putExtra(AlarmScheduler.EXTRA_HOUR, item.hour)
            putExtra(AlarmScheduler.EXTRA_MINUTE, item.minute)
            putExtra(AlarmScheduler.EXTRA_LANGUAGE, item.language)
        }
        val fullScreenPi = PendingIntent.getActivity(
            this,
            item.id + 5000,
            alertIntent,
            AlarmScheduler.pendingIntentFlags()
        )

        val stopIntent = Intent(this, ReminderForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            1,
            stopIntent,
            AlarmScheduler.pendingIntentFlags()
        )

        val snoozeIntent = Intent(this, ReminderForegroundService::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(AlarmScheduler.EXTRA_ID, item.id)
            putExtra(AlarmScheduler.EXTRA_TITLE, item.title)
            putExtra(AlarmScheduler.EXTRA_MESSAGE, item.message)
            putExtra(AlarmScheduler.EXTRA_HOUR, item.hour)
            putExtra(AlarmScheduler.EXTRA_MINUTE, item.minute)
            putExtra(AlarmScheduler.EXTRA_LANGUAGE, item.language)
        }
        val snoozePi = PendingIntent.getService(
            this,
            2,
            snoozeIntent,
            AlarmScheduler.pendingIntentFlags()
        )

        val contentText = item.message.ifBlank { item.title }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(item.title)
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(0, "STOP", stopPi)
            .addAction(0, "SNOOZE 10m", snoozePi)
            .build()
    }

    private fun launchAlertActivity(item: ReminderItem) {
        val alertIntent = Intent(this, AlarmAlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AlarmScheduler.EXTRA_ID, item.id)
            putExtra(AlarmScheduler.EXTRA_TITLE, item.title)
            putExtra(AlarmScheduler.EXTRA_MESSAGE, item.message)
            putExtra(AlarmScheduler.EXTRA_HOUR, item.hour)
            putExtra(AlarmScheduler.EXTRA_MINUTE, item.minute)
            putExtra(AlarmScheduler.EXTRA_LANGUAGE, item.language)
        }
        try {
            startActivity(alertIntent)
        } catch (_: Exception) {
        }
    }

    private fun initAndSpeak() {
        handler.removeCallbacks(repeatRunnable)
        if (tts == null) {
            tts = TextToSpeech(this, this)
        } else if (ttsReady) {
            repeatRunnable.run()
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.let { engine ->
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                engine.setAudioAttributes(attrs)
                configureLocale(engine, currentItem?.language ?: "en")
            }
            handler.removeCallbacks(repeatRunnable)
            repeatRunnable.run()
        }
    }

    private fun configureLocale(engine: TextToSpeech, language: String) {
        val target = if (language == "hi") Locale("hi", "IN") else Locale("en", "IN")
        val result = engine.setLanguage(target)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale("en", "IN"))
        }
    }

    private fun speakCurrentReminder() {
        val engine = tts ?: return
        if (!ttsReady) return
        val item = currentItem ?: return
        configureLocale(engine, item.language)
        val spokenText = if (item.message.isNotBlank()) {
            "${item.title}. ${item.message}"
        } else {
            item.title
        }
        engine.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, "med_alarm_${System.currentTimeMillis()}")
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "medreminder:alarm_wakelock"
        ).apply {
            acquire(10 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun stopAlertAndSelf() {
        handler.removeCallbacks(repeatRunnable)
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(repeatRunnable)
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        releaseWakeLock()
        super.onDestroy()
    }
}
