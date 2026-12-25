package com.tarun.medreminder

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvHeader: TextView
    private lateinit var tvEmpty: TextView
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

        tvHeader = findViewById(R.id.tvHeader)
        tvEmpty = findViewById(R.id.tvEmpty)
        btnLangToggle = findViewById(R.id.btnLangToggle)
        btnTestNow = findViewById(R.id.btnTestNow)
        btnAddReminder = findViewById(R.id.btnAddReminder)
        containerReminders = findViewById(R.id.containerReminders)

        currentLang = ReminderStorage.getLanguage(this)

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
            }
        }

        btnAddReminder.setOnClickListener {
            showAddReminderDialog()
        }

        applyLanguageUi()
        renderReminders()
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
                    "Please allow exact alarms so medicine reminders ring on time."
                }
                AlertDialog.Builder(this)
                    .setTitle(if (currentLang == "hi") "अलार्म अनुमति" else "Alarm Permission")
                    .setMessage(msg)
                    .setPositiveButton(if (currentLang == "hi") "सेटिंग खोलें" else "Open Settings") { _, _ ->
                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.parse("package:$packageName")
                        }
                        startActivity(intent)
                    }
                    .setNegativeButton(if (currentLang == "hi") "बाद में" else "Later", null)
                    .show()
            }
        }
    }

    private fun applyLanguageUi() {
        if (currentLang == "hi") {
            tvHeader.text = "दवा रिमाइंडर"
            btnLangToggle.text = "हिंदी / English"
            btnTestNow.text = "टेस्ट (5 सेकंड)"
            btnAddReminder.text = "+ दवा जोड़ें"
            tvEmpty.text = "अभी कोई रिमाइंडर नहीं है।\nनीचे '+ दवा जोड़ें' दबाएं।"
        } else {
            tvHeader.text = "Medicine Reminder"
            btnLangToggle.text = "English / हिंदी"
            btnTestNow.text = "Test Now (5s)"
            btnAddReminder.text = "+ Add Reminder"
            tvEmpty.text = "No reminders yet.\nTap + Add Reminder below."
        }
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
        tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE

        val inflater = LayoutInflater.from(this)
        for (item in items) {
            val card = inflater.inflate(R.layout.item_reminder, containerReminders, false)
            val tvTime = card.findViewById<TextView>(R.id.tvTime)
            val tvTitle = card.findViewById<TextView>(R.id.tvTitle)
            val tvMessage = card.findViewById<TextView>(R.id.tvMessage)
            val switchEnabled = card.findViewById<SwitchCompat>(R.id.switchEnabled)
            val btnDelete = card.findViewById<MaterialButton>(R.id.btnDelete)

            tvTime.text = item.formattedTime()
            tvTitle.text = item.title
            tvMessage.text = item.message
            btnDelete.text = if (currentLang == "hi") "हटाएं" else "Delete"

            switchEnabled.setOnCheckedChangeListener(null)
            switchEnabled.isChecked = item.enabled
            switchEnabled.setOnCheckedChangeListener { _, isChecked ->
                val updated = item.copy(enabled = isChecked)
                ReminderStorage.upsert(this, updated)
                if (isChecked) {
                    val result = AlarmScheduler.schedule(this, updated)
                    showScheduledToast(result)
                } else {
                    AlarmScheduler.cancel(this, updated.id)
                }
            }

            btnDelete.setOnClickListener {
                AlarmScheduler.cancel(this, item.id)
                ReminderStorage.delete(this, item.id)
                renderReminders()
            }

            containerReminders.addView(card)
        }
    }

    private fun showAddReminderDialog() {
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, 0)
        }

        val timePicker = TimePicker(this).apply {
            setIs24HourView(false)
        }
        root.addView(timePicker)

        val etMessage = EditText(this).apply {
            hint = if (currentLang == "hi") {
                "दवा का संदेश लिखें (जैसे: बीपी की गोली लें)"
            } else {
                "Message (e.g. Take BP tablet)"
            }
            textSize = 18f
            setPadding(0, (12 * density).toInt(), 0, (12 * density).toInt())
        }
        root.addView(etMessage)

        val chipGroup = ChipGroup(this).apply {
            isSingleLine = false
        }
        val presets = if (currentLang == "hi") {
            listOf(
                "सुबह की दवा" to "कृपया सुबह की दवा लें।",
                "दोपहर की दवा" to "कृपया खाने के बाद दवा लें।",
                "रात की दवा" to "कृपया रात की दवा लें।",
                "बीपी की गोली" to "कृपया ब्लड प्रेशर की गोली लें।",
                "शुगर की गोली" to "कृपया शुगर की गोली लें।"
            )
        } else {
            listOf(
                "Morning" to "Please take your morning medicine.",
                "Afternoon" to "Please take your afternoon medicine after food.",
                "Night" to "Please take your night medicine.",
                "BP Tablet" to "Please take your blood pressure tablet.",
                "Sugar Tablet" to "Please take your sugar tablet."
            )
        }

        for ((label, presetMsg) in presets) {
            val chip = Chip(this).apply {
                text = label
                textSize = 15f
                isCheckable = false
                setOnClickListener {
                    etMessage.setText(presetMsg)
                }
            }
            chipGroup.addView(chip)
        }
        root.addView(chipGroup)

        AlertDialog.Builder(this)
            .setTitle(if (currentLang == "hi") "नया रिमाइंडर जोड़ें" else "Add Medicine Reminder")
            .setView(root)
            .setPositiveButton(if (currentLang == "hi") "सेव करें" else "Save") { _, _ ->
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
                val defaultTitle = if (currentLang == "hi") "दवा का समय" else "Medicine Time"
                val msg = etMessage.text.toString().trim().ifEmpty {
                    if (currentLang == "hi") "कृपया अपनी दवा लें।" else "Please take your medicine."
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
            }
            .setNegativeButton(if (currentLang == "hi") "रद्द करें" else "Cancel", null)
            .show()
    }
}
