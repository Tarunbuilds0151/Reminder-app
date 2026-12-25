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
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.Locale

class ReminderForegroundService : Service(), TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "ReminderFGService"
        private const val LEGACY_CHANNEL_ID = "med_reminder_alarm_channel"
        private const val LEGACY_CHANNEL_ID_V2 = "med_reminder_alarm_channel_v2"
        const val CHANNEL_ID = "task_reminder_alarm_channel_v3"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.tarun.medreminder.ACTION_START"
        const val ACTION_STOP = "com.tarun.medreminder.ACTION_STOP"
        const val ACTION_SNOOZE = "com.tarun.medreminder.ACTION_SNOOZE"
        private const val REPEAT_INTERVAL_MS = 12_000L
        private const val TTS_INIT_TIMEOUT_MS = 4_000L
        private val VIBRATION_PATTERN = longArrayOf(0, 500, 300, 500, 300, 500)

        private fun alarmAudioAttributes(contentType: Int): AudioAttributes {
            return AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(contentType)
                .build()
        }

        private fun notificationSoundUri(): Uri? {
            return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        }

        private fun alarmRingtoneUri(): Uri? {
            return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        }

        fun createNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                try {
                    manager.deleteNotificationChannel(LEGACY_CHANNEL_ID)
                    manager.deleteNotificationChannel(LEGACY_CHANNEL_ID_V2)
                } catch (_: Exception) {
                }
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Task Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "High priority task reminder alerts"
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    enableVibration(true)
                    vibrationPattern = VIBRATION_PATTERN
                    setBypassDnd(true)
                    setSound(
                        notificationSoundUri(),
                        alarmAudioAttributes(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    )
                }
                manager.createNotificationChannel(channel)
            }
        }

        fun buildNotification(context: Context, item: ReminderItem): Notification {
            val alertIntent = Intent(context, AlarmAlertActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
                data = Uri.parse("medreminder://alert/${item.id}")
                putExtra(AlarmScheduler.EXTRA_ID, item.id)
                putExtra(AlarmScheduler.EXTRA_TITLE, item.title)
                putExtra(AlarmScheduler.EXTRA_MESSAGE, item.message)
                putExtra(AlarmScheduler.EXTRA_HOUR, item.hour)
                putExtra(AlarmScheduler.EXTRA_MINUTE, item.minute)
                putExtra(AlarmScheduler.EXTRA_LANGUAGE, item.language)
            }
            val fullScreenPi = PendingIntent.getActivity(
                context,
                item.id + 5000,
                alertIntent,
                AlarmScheduler.pendingIntentFlags()
            )

            val stopIntent = Intent(context, ReminderForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            val stopPi = PendingIntent.getService(
                context,
                1,
                stopIntent,
                AlarmScheduler.pendingIntentFlags()
            )

            val snoozeIntent = Intent(context, ReminderForegroundService::class.java).apply {
                action = ACTION_SNOOZE
                putExtra(AlarmScheduler.EXTRA_ID, item.id)
                putExtra(AlarmScheduler.EXTRA_TITLE, item.title)
                putExtra(AlarmScheduler.EXTRA_MESSAGE, item.message)
                putExtra(AlarmScheduler.EXTRA_HOUR, item.hour)
                putExtra(AlarmScheduler.EXTRA_MINUTE, item.minute)
                putExtra(AlarmScheduler.EXTRA_LANGUAGE, item.language)
            }
            val snoozePi = PendingIntent.getService(
                context,
                2,
                snoozeIntent,
                AlarmScheduler.pendingIntentFlags()
            )

            val displayTitle = ReminderStorage.normalizeTitle(item.title, item.language)
            val contentText = item.message.ifBlank { displayTitle }
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle(displayTitle)
                .setContentText(contentText)
                .setContentIntent(fullScreenPi)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setFullScreenIntent(fullScreenPi, true)
                .addAction(0, "STOP", stopPi)
                .addAction(0, "SNOOZE 10m", snoozePi)

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                builder.setVibrate(VIBRATION_PATTERN)
                @Suppress("DEPRECATION")
                notificationSoundUri()?.let { builder.setSound(it, AudioManager.STREAM_ALARM) }
            }
            return builder.build()
        }
    }

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var fallbackRingtone: Ringtone? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var screenWakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    private var currentItem: ReminderItem? = null

    private val repeatRunnable = object : Runnable {
        override fun run() {
            speakCurrentReminder()
            handler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    private val ttsTimeoutRunnable = Runnable {
        if (!ttsReady && currentItem != null) {
            Log.w(TAG, "TTS init timed out; starting fallback alarm tone")
            playFallbackTone()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AlarmReceiver.releaseHandoffWakeLock()
                stopAlertAndSelf()
                return START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                AlarmReceiver.releaseHandoffWakeLock()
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
                    title = "Task Reminder",
                    message = "You have a scheduled task.",
                    hour = 8,
                    minute = 0,
                    language = "en",
                    enabled = true
                )
                currentItem = item
                stopFallbackTone()
                acquireWakeLock()
                wakeScreenIfOff()
                AlarmReceiver.releaseHandoffWakeLock()
                createNotificationChannel(this)

                val notification = buildNotification(this, item)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                try {
                    nm.cancel(NOTIFICATION_ID)
                } catch (_: Exception) {
                }
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                try {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                } catch (e: Exception) {
                    Log.e(TAG, "startForeground failed", e)
                    try {
                        nm.notify(NOTIFICATION_ID, notification)
                    } catch (_: SecurityException) {
                    }
                }

                requestAlarmAudioFocus()
                launchAlertActivity(item)
                initAndSpeak()
            }
        }
        return START_NOT_STICKY
    }

    private fun extractItem(intent: Intent?): ReminderItem? {
        intent ?: return null
        val language = intent.getStringExtra(AlarmScheduler.EXTRA_LANGUAGE) ?: "en"
        val rawTitle = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE)
        val rawMessage = intent.getStringExtra(AlarmScheduler.EXTRA_MESSAGE)
        if (rawTitle == null && rawMessage == null) return null
        return ReminderItem(
            id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0),
            title = ReminderStorage.normalizeTitle(rawTitle, language),
            message = rawMessage.orEmpty(),
            hour = intent.getIntExtra(AlarmScheduler.EXTRA_HOUR, 0),
            minute = intent.getIntExtra(AlarmScheduler.EXTRA_MINUTE, 0),
            language = language,
            enabled = true
        )
    }

    private fun launchAlertActivity(item: ReminderItem) {
        val alertIntent = Intent(this, AlarmAlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(AlarmScheduler.EXTRA_ID, item.id)
            putExtra(AlarmScheduler.EXTRA_TITLE, item.title)
            putExtra(AlarmScheduler.EXTRA_MESSAGE, item.message)
            putExtra(AlarmScheduler.EXTRA_HOUR, item.hour)
            putExtra(AlarmScheduler.EXTRA_MINUTE, item.minute)
            putExtra(AlarmScheduler.EXTRA_LANGUAGE, item.language)
        }
        try {
            startActivity(alertIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Direct AlertActivity launch blocked; relying on fullScreenIntent", e)
        }
    }

    private fun initAndSpeak() {
        handler.removeCallbacks(repeatRunnable)
        handler.removeCallbacks(ttsTimeoutRunnable)
        if (tts == null) {
            try {
                tts = TextToSpeech(this, this)
                handler.postDelayed(ttsTimeoutRunnable, TTS_INIT_TIMEOUT_MS)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create TextToSpeech", e)
                playFallbackTone()
            }
        } else if (ttsReady) {
            repeatRunnable.run()
        } else {
            handler.postDelayed(ttsTimeoutRunnable, TTS_INIT_TIMEOUT_MS)
        }
    }

    override fun onInit(status: Int) {
        handler.removeCallbacks(ttsTimeoutRunnable)
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            stopFallbackTone()
            tts?.let { engine ->
                try {
                    engine.setAudioAttributes(
                        alarmAudioAttributes(AudioAttributes.CONTENT_TYPE_SPEECH)
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "setAudioAttributes failed", e)
                }
                configureLocale(engine, currentItem?.language ?: "en")
            }
            handler.removeCallbacks(repeatRunnable)
            repeatRunnable.run()
        } else {
            Log.e(TAG, "TTS init failed with status=$status; playing fallback alarm tone")
            ttsReady = false
            playFallbackTone()
        }
    }

    private fun configureLocale(engine: TextToSpeech, language: String) {
        val candidates = if (language == "hi") {
            listOf(Locale("hi", "IN"), Locale("en", "IN"), Locale.US, Locale.ENGLISH, Locale.getDefault())
        } else {
            listOf(Locale("en", "IN"), Locale.US, Locale.ENGLISH, Locale.getDefault())
        }
        for (locale in candidates) {
            val result = engine.setLanguage(locale)
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                return
            }
        }
    }

    private fun speakCurrentReminder() {
        val engine = tts ?: run {
            playFallbackTone()
            return
        }
        if (!ttsReady) return
        val item = currentItem ?: return
        configureLocale(engine, item.language)
        val spokenTitle = ReminderStorage.normalizeTitle(item.title, item.language)
        val spokenText = if (item.message.isNotBlank()) {
            "$spokenTitle. ${item.message}"
        } else {
            spokenTitle
        }
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_ALARM)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val result = engine.speak(
            spokenText,
            TextToSpeech.QUEUE_FLUSH,
            params,
            "task_alarm_${System.currentTimeMillis()}"
        )
        if (result == TextToSpeech.ERROR) {
            Log.e(TAG, "TTS speak returned ERROR; playing fallback alarm tone")
            playFallbackTone()
        } else {
            stopFallbackTone()
        }
    }

    private fun playFallbackTone() {
        try {
            if (fallbackRingtone?.isPlaying == true) return
            val uri = alarmRingtoneUri() ?: return
            val ringtone = RingtoneManager.getRingtone(this, uri) ?: return
            ringtone.audioAttributes = alarmAudioAttributes(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone.isLooping = true
            }
            ringtone.play()
            fallbackRingtone = ringtone
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play fallback alarm tone", e)
        }
    }

    private fun stopFallbackTone() {
        try {
            fallbackRingtone?.stop()
        } catch (_: Exception) {
        }
        fallbackRingtone = null
    }

    private fun requestAlarmAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(alarmAudioAttributes(AudioAttributes.CONTENT_TYPE_SPEECH))
                .build()
            audioFocusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                null,
                AudioManager.STREAM_ALARM,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
        }
    }

    private fun abandonAlarmAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(null)
        }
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

    @Suppress("DEPRECATION")
    private fun wakeScreenIfOff() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (pm.isInteractive) return
            if (screenWakeLock?.isHeld == true) return
            screenWakeLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "medreminder:screen_wake"
            ).apply {
                setReferenceCounted(false)
                acquire(30_000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to acquire screen wake lock", e)
        }
    }

    private fun releaseScreenWakeLock() {
        try {
            if (screenWakeLock?.isHeld == true) {
                screenWakeLock?.release()
            }
        } catch (_: Exception) {
        }
        screenWakeLock = null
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
        handler.removeCallbacks(ttsTimeoutRunnable)
        stopFallbackTone()
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        abandonAlarmAudioFocus()
        releaseScreenWakeLock()
        releaseWakeLock()
        AlarmReceiver.releaseHandoffWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(repeatRunnable)
        handler.removeCallbacks(ttsTimeoutRunnable)
        stopFallbackTone()
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        abandonAlarmAudioFocus()
        releaseScreenWakeLock()
        releaseWakeLock()
        AlarmReceiver.releaseHandoffWakeLock()
        super.onDestroy()
    }
}
