package com.example.kidoautoplay

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
        }

        status = TextView(this).apply {
            textSize = 17f
            text = "اول سرویس دسترس‌پذیری را فعال کن."
        }
        layout.addView(status, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val enableButton = Button(this).apply {
            text = "۱) باز کردن تنظیمات Accessibility"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        layout.addView(enableButton)

        val startButton = Button(this).apply {
            text = "۲) شروع Auto-play"
            setOnClickListener {
                if (!isServiceEnabled()) {
                    Toast.makeText(this@MainActivity, "ابتدا سرویس را در تنظیمات فعال کن.", Toast.LENGTH_LONG).show()
                } else {
                    getSharedPreferences(BotPrefs.PREFS, MODE_PRIVATE)
                        .edit().putBoolean(BotPrefs.RUNNING, true).apply()
                    status.text = "Auto-play روشن است. بازی را در Telegram باز کن."
                }
            }
        }
        layout.addView(startButton)

        val stopButton = Button(this).apply {
            text = "توقف Auto-play"
            setOnClickListener {
                getSharedPreferences(BotPrefs.PREFS, MODE_PRIVATE)
                    .edit().putBoolean(BotPrefs.RUNNING, false).apply()
                status.text = "Auto-play متوقف شد."
            }
        }
        layout.addView(stopButton)

        val note = TextView(this).apply {
            textSize = 14f
            text = "این نسخه آزمایشی است. تشخیص شاخه‌ها به تصویر و اندازه صفحه بازی وابسته است؛ تا زمان کالیبره‌کردن، از آن برای رکورد یا جایزه استفاده نکن."
            setPadding(0, 24, 0, 0)
        }
        layout.addView(note)

        setContentView(layout)
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) refreshStatus()
    }

    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val component = ComponentName(this, KidoAccessibilityService::class.java)
        val fullName = component.flattenToString()
        val shortName = component.flattenToShortString()
        return enabled.split(':').any {
            it.equals(fullName, ignoreCase = true) || it.equals(shortName, ignoreCase = true)
        }
    }

    private fun refreshStatus() {
        val running = getSharedPreferences(BotPrefs.PREFS, MODE_PRIVATE)
            .getBoolean(BotPrefs.RUNNING, false)
        status.text = when {
            !isServiceEnabled() -> "سرویس Accessibility هنوز فعال نشده است."
            running -> "Auto-play روشن است. برای توقف از دکمه پایین استفاده کن."
            else -> "سرویس فعال است؛ برای شروع بازی دکمه Start را بزن."
        }
    }
}
