package com.tarun.medreminder

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AnimationUtils
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

class AlarmAlertActivity : AppCompatActivity() {

    private var currentItem: ReminderItem? = null
    private var pulseInnerAnimator: AnimatorSet? = null
    private var viewPulseOuter: View? = null
    private var viewPulseInner: View? = null
    private var tvTime: TextView? = null
    private var tvTitle: TextView? = null
    private var tvMessage: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyLockScreenFlags()
        setContentView(R.layout.activity_alarm_alert)

        val rootAlert = findViewById<View>(R.id.rootAlert)
        viewPulseOuter = findViewById(R.id.viewPulseOuter)
        viewPulseInner = findViewById(R.id.viewPulseInner)
        tvTime = findViewById(R.id.tvAlertTime)
        tvTitle = findViewById(R.id.tvAlertTitle)
        tvMessage = findViewById(R.id.tvAlertMessage)
        val btnDone = findViewById<MaterialButton>(R.id.btnDone)
        val btnSnooze = findViewById<MaterialButton>(R.id.btnSnooze)

        bindAlertIntent(intent)

        rootAlert.startAnimation(AnimationUtils.loadAnimation(this, R.anim.screen_enter))
        viewPulseOuter?.startAnimation(AnimationUtils.loadAnimation(this, R.anim.alarm_pulse))
        viewPulseInner?.let { startInnerPulse(it) }

        attachPressBounce(btnDone)
        attachPressBounce(btnSnooze)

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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyLockScreenFlags()
        bindAlertIntent(intent)
    }

    private fun bindAlertIntent(intent: Intent) {
        val language = intent.getStringExtra(AlarmScheduler.EXTRA_LANGUAGE) ?: "en"
        val defaultMsg = if (language == "hi") {
            "आपका निर्धारित कार्य पूरा करने का समय है।"
        } else {
            "You have a scheduled task."
        }
        val item = ReminderItem(
            id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0),
            title = ReminderStorage.normalizeTitle(intent.getStringExtra(AlarmScheduler.EXTRA_TITLE), language),
            message = intent.getStringExtra(AlarmScheduler.EXTRA_MESSAGE)?.takeIf { it.isNotBlank() } ?: defaultMsg,
            hour = intent.getIntExtra(AlarmScheduler.EXTRA_HOUR, 0),
            minute = intent.getIntExtra(AlarmScheduler.EXTRA_MINUTE, 0),
            language = language,
            enabled = true
        )
        currentItem = item
        tvTime?.text = item.formattedTime()
        tvTitle?.text = item.title
        tvMessage?.text = item.message
    }

    private fun startInnerPulse(target: View) {
        val sx = ObjectAnimator.ofFloat(target, View.SCALE_X, 0.94f, 1.08f).apply {
            duration = 950L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        val sy = ObjectAnimator.ofFloat(target, View.SCALE_Y, 0.94f, 1.08f).apply {
            duration = 950L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        val alpha = ObjectAnimator.ofFloat(target, View.ALPHA, 0.6f, 1.0f).apply {
            duration = 950L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        pulseInnerAnimator = AnimatorSet().apply {
            interpolator = AccelerateDecelerateInterpolator()
            startDelay = 220L
            playTogether(sx, sy, alpha)
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachPressBounce(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(0.96f)
                        .scaleY(0.96f)
                        .setDuration(60L)
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(120L)
                        .setInterpolator(OvershootInterpolator(1.6f))
                        .start()
                }
            }
            false
        }
    }

    override fun onDestroy() {
        viewPulseOuter?.clearAnimation()
        pulseInnerAnimator?.cancel()
        pulseInnerAnimator = null
        super.onDestroy()
    }

    private fun applyLockScreenFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            window.addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
            )
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
            )
        }
    }
}
