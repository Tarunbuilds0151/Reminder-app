package com.tarun.medreminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var rootMain: LinearLayout
    private lateinit var tvSubtitle: TextView
    private lateinit var tvTopTag: TextView
    private lateinit var tvHeader: TextView
    private lateinit var tvSectionReminders: TextView
    private lateinit var tvSectionHint: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var tvStatActive: TextView
    private lateinit var tvStatActiveLabel: TextView
    private lateinit var tvStatTotal: TextView
    private lateinit var tvStatTotalLabel: TextView
    private lateinit var tvStatNext: TextView
    private lateinit var tvStatNextLabel: TextView
    private lateinit var tvCreditLink: TextView
    private lateinit var btnLangToggle: MaterialButton
    private lateinit var btnTestNow: MaterialButton
    private lateinit var btnAddReminder: MaterialButton
    private lateinit var containerReminders: LinearLayout

    private var currentLang: String = "en"

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        checkExactAlarmPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rootMain = findViewById(R.id.rootMain)
        tvSubtitle = findViewById(R.id.tvSubtitle)
        tvTopTag = findViewById(R.id.tvTopTag)
        tvHeader = findViewById(R.id.tvHeader)
        tvSectionReminders = findViewById(R.id.tvSectionReminders)
        tvSectionHint = findViewById(R.id.tvSectionHint)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvStatActive = findViewById(R.id.tvStatActive)
        tvStatActiveLabel = findViewById(R.id.tvStatActiveLabel)
        tvStatTotal = findViewById(R.id.tvStatTotal)
        tvStatTotalLabel = findViewById(R.id.tvStatTotalLabel)
        tvStatNext = findViewById(R.id.tvStatNext)
        tvStatNextLabel = findViewById(R.id.tvStatNextLabel)
        tvCreditLink = findViewById(R.id.tvCreditLink)
        btnLangToggle = findViewById(R.id.btnLangToggle)
        btnTestNow = findViewById(R.id.btnTestNow)
        btnAddReminder = findViewById(R.id.btnAddReminder)
        containerReminders = findViewById(R.id.containerReminders)

        currentLang = ReminderStorage.getLanguage(this)

        attachPressBounce(btnLangToggle)
        attachPressBounce(btnAddReminder)
        attachPressBounce(btnTestNow)

        btnLangToggle.setOnClickListener {
            currentLang = if (currentLang == "en") "hi" else "en"
            ReminderStorage.setLanguage(this, currentLang)
            applyLanguageUi()
            renderReminders()
        }

        btnTestNow.setOnClickListener {
            val result = AlarmScheduler.scheduleTest(this, currentLang, delaySeconds = 5)
            showScheduledToast(result, isTest = true)
            if (!result.exact) {
                checkExactAlarmPermission()
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (!nm.canUseFullScreenIntent()) {
                    checkFullScreenIntentPermission()
                }
            }
        }

        btnAddReminder.setOnClickListener {
            showAddReminderDialog()
        }

        tvCreditLink.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Tarunbuilds0151")))
            } catch (_: Exception) {
            }
        }

        applyLanguageUi()
        renderReminders()
        rootMain.startAnimation(AnimationUtils.loadAnimation(this, R.anim.screen_enter))
        requestRequiredPermissions()
    }

    override fun onResume() {
        super.onResume()
        renderReminders()
    }

    private fun requestRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        checkExactAlarmPermission()
    }

    private fun checkExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                val msg = if (currentLang == "hi") {
                    "कृपया सटीक समय पर अलार्म बजने के लिए अनुमति दें।"
                } else {
                    "Please allow exact alarms so task reminders ring on time."
                }
                AlertDialog.Builder(this, R.style.Theme_MedReminder_Dialog)
                    .setTitle(if (currentLang == "hi") "अलार्म अनुमति" else "Alarm Permission")
                    .setMessage(msg)
                    .setPositiveButton(if (currentLang == "hi") "सेटिंग खोलें" else "Open Settings") { _, _ ->
                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.parse("package:$packageName")
                        }
                        try {
                            startActivity(intent)
                        } catch (_: Exception) {
                        }
                    }
                    .setNegativeButton(if (currentLang == "hi") "बाद में" else "Later") { _, _ ->
                        checkFullScreenIntentPermission()
                    }
                    .show()
                return
            }
        }
        checkFullScreenIntentPermission()
    }

    private fun checkFullScreenIntentPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!nm.canUseFullScreenIntent()) {
                val msg = if (currentLang == "hi") {
                    "स्क्रीन बंद होने पर अलार्म पॉप-अप दिखाने के लिए कृपया 'Full screen notifications' अनुमति चालू करें।"
                } else {
                    "Allow 'Full screen notifications' so the task alarm wakes the screen and pops up when locked or off."
                }
                AlertDialog.Builder(this, R.style.Theme_MedReminder_Dialog)
                    .setTitle(if (currentLang == "hi") "लॉक स्क्रीन पॉप-अप" else "Screen-Off Alert Permission")
                    .setMessage(msg)
                    .setPositiveButton(if (currentLang == "hi") "सेटिंग खोलें" else "Open Settings") { _, _ ->
                        try {
                            startActivity(
                                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                    data = Uri.parse("package:$packageName")
                                }
                            )
                        } catch (_: Exception) {
                            try {
                                startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                                    }
                                )
                            } catch (_: Exception) {
                            }
                        }
                    }
                    .setNegativeButton(if (currentLang == "hi") "बाद में" else "Later") { _, _ ->
                        checkBatteryOptimization()
                    }
                    .show()
                return
            }
        }
        checkBatteryOptimization()
    }

    @SuppressLint("BatteryLife")
    private fun checkBatteryOptimization() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (pm.isIgnoringBatteryOptimizations(packageName)) return
            val prefs = getSharedPreferences("med_reminder_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("battery_opt_prompted", false)) return
            prefs.edit().putBoolean("battery_opt_prompted", true).apply()

            val msg = if (currentLang == "hi") {
                "स्क्रीन बंद रहने पर अलार्म समय पर बजे, इसके लिए बैटरी ऑप्टिमाइज़ेशन 'Unrestricted / No restrictions' करें।"
            } else {
                "Allow unrestricted background battery so alarms still fire when the screen is off."
            }
            AlertDialog.Builder(this, R.style.Theme_MedReminder_Dialog)
                .setTitle(if (currentLang == "hi") "बैटरी सेटिंग" else "Keep Alarms Active")
                .setMessage(msg)
                .setPositiveButton(if (currentLang == "hi") "अनुमति दें" else "Allow") { _, _ ->
                    try {
                        startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                data = Uri.parse("package:$packageName")
                            }
                        )
                    } catch (_: Exception) {
                        try {
                            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        } catch (_: Exception) {
                        }
                    }
                }
                .setNegativeButton(if (currentLang == "hi") "बाद में" else "Later", null)
                .show()
        }
    }

    private fun applyLanguageUi() {
        if (currentLang == "hi") {
            tvSubtitle.text = "दैनिक कार्य"
            tvTopTag.text = "टास्क रिमाइंडर ऐप"
            tvHeader.text = "टास्क\nरिमाइंडर"
            btnLangToggle.text = "हिंदी / EN"
            btnTestNow.text = "टेस्ट (5s)"
            btnAddReminder.text = "+ टास्क जोड़ें"
            tvStatActiveLabel.text = "चालू"
            tvStatTotalLabel.text = "कुल"
            tvStatNextLabel.text = "अगला"
            tvSectionReminders.text = "आपके टास्क"
            tvSectionHint.text = "रोज़ाना"
            tvEmpty.text = "अभी कोई रिमाइंडर नहीं है।\nऊपर '+ टास्क जोड़ें' दबाएं।"
        } else {
            tvSubtitle.text = "Daily Tasks"
            tvTopTag.text = "Task Reminder App"
            tvHeader.text = "Task\nReminder"
            btnLangToggle.text = "EN / हिंदी"
            btnTestNow.text = "Test (5s)"
            btnAddReminder.text = "+ Add Reminder"
            tvStatActiveLabel.text = "Active"
            tvStatTotalLabel.text = "Total"
            tvStatNextLabel.text = "Next Time"
            tvSectionReminders.text = "Active Reminders"
            tvSectionHint.text = "Daily"
            tvEmpty.text = "No reminders yet.\nTap + Add Reminder above."
        }
    }

    private fun updateStats(items: List<ReminderItem>) {
        val activeItems = items.filter { it.enabled }
        tvStatActive.text = activeItems.size.toString()
        tvStatTotal.text = items.size.toString()

        if (activeItems.isEmpty()) {
            tvStatNext.text = "--"
            return
        }
        val cal = Calendar.getInstance()
        val nowMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val nextItem = activeItems.firstOrNull { (it.hour * 60 + it.minute) > nowMinutes }
            ?: activeItems.first()
        tvStatNext.text = nextItem.formattedTime()
    }

    private fun showScheduledToast(result: AlarmScheduler.ScheduleResult, isTest: Boolean = false) {
        val pattern = if (isTest) "hh:mm:ss a" else "EEE, dd MMM yyyy 'at' hh:mm a"
        val formatted = SimpleDateFormat(pattern, Locale.US).format(Date(result.triggerAtMillis))
        val text = when {
            isTest && currentLang == "hi" -> "टेस्ट अलार्म: $formatted (5 सेकंड में)"
            isTest -> "Test alarm set for $formatted (in 5s)"
            currentLang == "hi" -> {
                if (result.exact) "अलार्म सेट: $formatted"
                else "अलार्म सेट (अनुमानित): $formatted"
            }
            else -> {
                if (result.exact) "Alarm set: $formatted"
                else "Alarm set (approx — allow exact alarms): $formatted"
            }
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private fun renderReminders() {
        containerReminders.removeAllViews()
        val items = ReminderStorage.getAll(this)
        updateStats(items)
        tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE

        val inflater = LayoutInflater.from(this)
        val density = resources.displayMetrics.density
        val slideOffset = 18f * density

        items.forEachIndexed { index, item ->
            val card = inflater.inflate(R.layout.item_reminder, containerReminders, false)
            val viewIndicator = card.findViewById<View>(R.id.viewIndicator)
            val tvTime = card.findViewById<TextView>(R.id.tvTime)
            val tvTitle = card.findViewById<TextView>(R.id.tvTitle)
            val tvMessage = card.findViewById<TextView>(R.id.tvMessage)
            val switchEnabled = card.findViewById<SwitchCompat>(R.id.switchEnabled)
            val btnDelete = card.findViewById<ImageButton>(R.id.btnDelete)

            tvTime.text = item.formattedTime()
            tvTitle.text = item.title
            tvMessage.text = item.message
            btnDelete.contentDescription = if (currentLang == "hi") "हटाएं" else "Delete"
            applyCardStateColors(item.enabled, viewIndicator, tvTime, tvTitle)

            switchEnabled.setOnCheckedChangeListener(null)
            switchEnabled.isChecked = item.enabled
            switchEnabled.setOnCheckedChangeListener { _, isChecked ->
                val updated = item.copy(enabled = isChecked)
                ReminderStorage.upsert(this, updated)
                applyCardStateColors(isChecked, viewIndicator, tvTime, tvTitle)
                updateStats(ReminderStorage.getAll(this))
                if (isChecked) {
                    val result = AlarmScheduler.schedule(this, updated)
                    showScheduledToast(result)
                } else {
                    AlarmScheduler.cancel(this, updated.id)
                }
            }

            attachPressBounce(btnDelete)
            btnDelete.setOnClickListener {
                AlarmScheduler.cancel(this, item.id)
                ReminderStorage.delete(this, item.id)
                renderReminders()
            }

            containerReminders.addView(card)

            // Staggered soft pop-in animation (API 21+)
            card.alpha = 0f
            card.translationY = slideOffset
            card.scaleX = 0.96f
            card.scaleY = 0.96f
            card.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay((index * 55L).coerceAtMost(330L))
                .setDuration(260L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun applyCardStateColors(
        enabled: Boolean,
        indicator: View,
        tvTime: TextView,
        tvTitle: TextView
    ) {
        val indicatorColor = ContextCompat.getColor(
            this,
            if (enabled) R.color.accent_primary else R.color.switch_off_track
        )
        ViewCompat.setBackgroundTintList(indicator, ColorStateList.valueOf(indicatorColor))
        tvTime.setTextColor(
            ContextCompat.getColor(this, if (enabled) R.color.text_primary else R.color.text_secondary)
        )
        tvTitle.setTextColor(
            ContextCompat.getColor(this, if (enabled) R.color.text_accent else R.color.text_secondary)
        )
    }

    private fun showAddReminderDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_reminder, null)
        val tvDialogTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val tvDialogSubtitle = dialogView.findViewById<TextView>(R.id.tvDialogSubtitle)
        val timePicker = dialogView.findViewById<TimePicker>(R.id.timePicker)
        val etMessage = dialogView.findViewById<EditText>(R.id.etMessage)
        val chipGroup = dialogView.findViewById<ChipGroup>(R.id.chipGroupPresets)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnDialogCancel)
        val btnSave = dialogView.findViewById<MaterialButton>(R.id.btnDialogSave)

        timePicker.setIs24HourView(false)

        if (currentLang == "hi") {
            tvDialogTitle.text = "नया टास्क रिमाइंडर जोड़ें"
            tvDialogSubtitle.text = "समय चुनें और अपना टास्क संदेश लिखें"
            etMessage.hint = "टास्क संदेश (जैसे: रिपोर्ट भेजें, कॉल करें)"
            btnCancel.text = "रद्द करें"
            btnSave.text = "सेव करें"
        } else {
            tvDialogTitle.text = "Add Task Reminder"
            tvDialogSubtitle.text = "Pick a time and enter your task message"
            etMessage.hint = "Message (e.g. Call client, Submit report)"
            btnCancel.text = "Cancel"
            btnSave.text = "Save"
        }

        val presets = if (currentLang == "hi") {
            listOf(
                "सुबह का काम" to "कृपया अपना सुबह का कार्य पूरा करें।",
                "दोपहर का काम" to "कृपया अपना दोपहर का कार्य पूरा करें।",
                "रात का काम" to "कृपया अपना रात का कार्य पूरा करें।",
                "मीटिंग" to "आपकी एक महत्वपूर्ण मीटिंग है।",
                "कॉल" to "जरूरी कॉल करने का समय हो गया है।"
            )
        } else {
            listOf(
                "Morning" to "Please complete your morning task.",
                "Afternoon" to "Please complete your afternoon task.",
                "Evening" to "Please complete your evening task.",
                "Meeting" to "You have a meeting coming up.",
                "Call" to "Remember to make your important call."
            )
        }

        val density = resources.displayMetrics.density
        val chipBg = ContextCompat.getColorStateList(this, R.color.chip_bg_color)
        val chipText = ContextCompat.getColorStateList(this, R.color.chip_text_color)
        val chipStroke = ContextCompat.getColorStateList(this, R.color.chip_stroke_color)

        for ((label, presetMsg) in presets) {
            val chip = Chip(this).apply {
                text = label
                textSize = 14f
                isCheckable = true
                isCheckedIconVisible = false
                chipBackgroundColor = chipBg
                setTextColor(chipText)
                chipStrokeColor = chipStroke
                chipStrokeWidth = 1f * density
                chipCornerRadius = 20f * density
                setOnClickListener {
                    etMessage.setText(presetMsg)
                }
            }
            chipGroup.addView(chip)
        }

        val dialog = AlertDialog.Builder(this, R.style.Theme_MedReminder_Dialog)
            .setView(dialogView)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        attachPressBounce(btnCancel)
        attachPressBounce(btnSave)

        btnCancel.setOnClickListener { dialog.dismiss() }

        btnSave.setOnClickListener {
            val hour = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                timePicker.hour
            } else {
                @Suppress("DEPRECATION")
                timePicker.currentHour
            }
            val minute = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                timePicker.minute
            } else {
                @Suppress("DEPRECATION")
                timePicker.currentMinute
            }
            val defaultTitle = ReminderStorage.defaultTaskTitle(currentLang)
            val msg = etMessage.text.toString().trim().ifEmpty {
                if (currentLang == "hi") "आपका निर्धारित कार्य पूरा करने का समय है।" else "You have a scheduled task."
            }
            val item = ReminderItem(
                id = ReminderStorage.nextId(this),
                title = defaultTitle,
                message = msg,
                hour = hour,
                minute = minute,
                language = currentLang,
                enabled = true
            )
            ReminderStorage.upsert(this, item)
            val result = AlarmScheduler.schedule(this, item)
            renderReminders()
            showScheduledToast(result)
            if (!result.exact) {
                checkExactAlarmPermission()
            }
            dialog.dismiss()
        }

        dialog.show()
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
}
