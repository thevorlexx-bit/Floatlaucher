package com.example.floatlauncher

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class RobotSettingsActivity : Activity() {
    private lateinit var sp: SharedPreferences

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.WHITE)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun lpTop(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun chip(t: String, onClick: (TextView) -> Unit) = TextView(this).apply {
        text = t
        textSize = 14f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#26FFFFFF"))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }
        setOnClickListener { onClick(this) }
        pressFx()
    }

    private fun toggle(title: String, key: String, def: Boolean): TextView {
        fun txt() = title + ":  " + if (sp.getBoolean(key, def)) "AKTIF" else "MATI"
        return chip(txt()) { v ->
            sp.edit().putBoolean(key, !sp.getBoolean(key, def)).apply()
            v.text = txt()
        }
    }

    private fun field(hint: String, value: String, secret: Boolean) = EditText(this).apply {
        setHint(hint)
        setHintTextColor(Color.parseColor("#66FFFFFF"))
        setTextColor(Color.WHITE)
        textSize = 14f
        setText(value)
        setSingleLine(true)
        inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        else InputType.TYPE_CLASS_TEXT
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1AFFFFFF"))
            cornerRadius = dp(16).toFloat()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sp = getSharedPreferences("robot", MODE_PRIVATE)
        val frame = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#161E2B"), Color.parseColor("#0B0E12"))
            )
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(44), dp(20), dp(40))
        }
        col.addView(label("Pengaturan Robot", 26f, true))
        col.addView(label("Atur suara, otak AI, dan kebiasaan Robi.", 13f).apply { alpha = 0.7f })

        col.addView(label("Otak AI (Claude)", 18f, true), lpTop(24))
        col.addView(label(
            "Buat kunci API di console.anthropic.com lalu tempel di sini. Kunci hanya disimpan di HP-mu. " +
                "Tanpa kunci, Robi hanya bisa menjawab hal sederhana.", 12f
        ).apply { alpha = 0.65f }, lpTop(6))
        val key = field("Kunci API (sk-ant-...)", sp.getString("api_key", "") ?: "", true)
        col.addView(key, lpTop(10))
        val model = field("Model (kosongkan untuk bawaan)", sp.getString("model", "") ?: "", false)
        col.addView(model, lpTop(8))
        col.addView(chip("Simpan kunci & model") {
            sp.edit()
                .putString("api_key", key.text.toString().trim())
                .putString("model", model.text.toString().trim())
                .apply()
            Toast.makeText(this, "Tersimpan", Toast.LENGTH_SHORT).show()
        }, lpTop(10))

        col.addView(label("Suara & perilaku", 18f, true), lpTop(26))
        col.addView(toggle("Suara efek (bip, makan, minum)", "sound", true), lpTop(10))
        col.addView(toggle("Suara bicara (TTS)", "voice", true), lpTop(8))
        col.addView(toggle("Boleh melihat judul yang kutonton", "watch", true), lpTop(8))
        col.addView(label(
            "Jika aktif dan kunci API terisi, judul video atau lagu yang sedang diputar dikirim ke Anthropic " +
                "agar Robi bisa berkomentar.", 12f
        ).apply { alpha = 0.6f }, lpTop(6))
        col.addView(toggle("Mode cepat (uji lapar/haus dalam menit)", "fast", false), lpTop(8))

        col.addView(label("Izin", 18f, true), lpTop(26))
        col.addView(chip("Izin mikrofon (untuk bicara ke Robi)") {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 5)
        }, lpTop(10))
        col.addView(chip("Izin notifikasi (untuk melihat tontonan & balas chat)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }, lpTop(8))

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(col)
        }
        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(frame)
    }
}
