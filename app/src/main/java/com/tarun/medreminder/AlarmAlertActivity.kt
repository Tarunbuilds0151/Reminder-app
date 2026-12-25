package com.tarun.medreminder

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

class AlarmAlertActivity : AppCompatActivity() {

    private var currentItem: ReminderItem? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyLockScreenFlags()
        setContentView(R.layout.activity_alarm_alert)

        val tvTime = findViewById<TextView>(R.id.tvAlertTime)
        val tvTitle = findViewById<TextView>(R.id.tvAlertTitle)
        val tvMessage = findViewById<TextView>(R.id.tvAlertMessage)
        val btnDone = findViewById<MaterialButton>(R.id.btnDone)
        val btnSnooze = findViewById<MaterialButton>(R.id.btnSnooze)

        val item = ReminderItem(
            id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0),
            title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Medicine Time",
            message = intent.getStringExtra(AlarmScheduler.EXTRA_MESSAGE) ?: "Please take your medicine now",
            hour = intent.getIntExtra(AlarmScheduler.EXTRA_HOUR, 0),
            minute = intent.getIntExtra(AlarmScheduler.EXTRA_MINUTE, 0),
            language = intent.getStringExtra(AlarmScheduler.EXTRA_LANGUAGE) ?: "en",
            enabled = true
        )
        currentItem = item

        tvTime.text = item.formattedTime()
        tvTitle.text = item.title
        tvMessage.text = item.message

        btnDone.setOnClickListener {
            val stopIntent = Intent(this, ReminderForegroundService::class.java).apply {
                action = ReminderForegroundService.ACTION_STOP
            }
            startService(stopIntent)
            finish()
        }

        btnSnooze.setOnClickListener {
            val snoozeIntent = Intent(this, ReminderForegroundService::class.java).apply {
                action = ReminderForegroundService.ACTION_SNOOZE
                currentItem?.let {
                    putExtra(AlarmScheduler.EXTRA_ID, it.id)
                    putExtra(AlarmScheduler.EXTRA_TITLE, it.title)
                    putExtra(AlarmScheduler.EXTRA_MESSAGE, it.message)
                    putExtra(AlarmScheduler.EXTRA_HOUR, it.hour)
                    putExtra(AlarmScheduler.EXTRA_MINUTE, it.minute)
                    putExtra(AlarmScheduler.EXTRA_LANGUAGE, it.language)
                }
            }
            startService(snoozeIntent)
            finish()
        }
    }

    private fun applyLockScreenFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }
}
