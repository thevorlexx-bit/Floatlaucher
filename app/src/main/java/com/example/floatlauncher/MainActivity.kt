package com.example.floatlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val resetters = mutableListOf<() -> Unit>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.WHITE)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun lpTop(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun chip(t: String, onClick: () -> Unit) = TextView(this).apply {
        text = t
        textSize = 13f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#26FFFFFF"))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }
        setOnClickListener { onClick() }
        pressFx()
    }

    private fun featureCard(
        ic: Ic, pal: Pal, title: String, sub: String, c1: String, c2: String, onClick: () -> Unit
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
            ).apply {
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            setOnClickListener { onClick() }
            pressFx()
        }
        card.addView(IconView(this, ic, pal, 13).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#26FFFFFF"))
                setStroke(dp(1), Color.parseColor("#44FFFFFF"))
            }
        }, LinearLayout.LayoutParams(dp(60), dp(60)))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, 0, 0)
        }
        col.addView(label(title, 20f, true))
        col.addView(label(sub, 13f).apply { alpha = 0.75f })
        card.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(IconView(this, Ic.NEXT, pal, 8), LinearLayout.LayoutParams(dp(30), dp(30)))
        return card
    }

    private fun slider(title: String, key: String, minV: Int, maxV: Int, def: Int): LinearLayout {
        val sp = getSharedPreferences("island", MODE_PRIVATE)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val valueText = label("${sp.getInt(key, def)} dp", 12f).apply { alpha = 0.7f }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(label(title, 14f), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(valueText)
        val sb = SeekBar(this)
        sb.max = maxV - minV
        sb.progress = sp.getInt(key, def) - minV
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = p + minV
                valueText.text = "$v dp"
                if (fromUser) {
                    sp.edit().putInt(key, v).apply()
                    OverlayService.instance?.applyIslandSettings()
                }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        resetters.add {
            sp.edit().putInt(key, def).apply()
            sb.progress = def - minV
            valueText.text = "$def dp"
        }
        box.addView(head)
        box.addView(sb)
        return box
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val frame = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#161E2B"), Color.parseColor("#0B0E12"))
            )
        }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(48), dp(20), dp(40))
        }
        scroll.addView(col)
        col.addView(label("Float Launcher", 30f, true))
        col.addView(label("Musik, kamera, gelembung aplikasi, dan pulau dinamis.", 13f).apply { alpha = 0.7f })

        val cards = listOf(
            featureCard(Ic.MUSIC, Cine.VIOLET, "Musik", "Musik dunia online. Unduh untuk didengar offline.",
                "#3A2466", "#150F2A") {
                startActivity(Intent(this, MusicActivity::class.java))
            },
            featureCard(Ic.CAMERA, Cine.AMBER, "Kamera", "FloatCam: foto & video jernih, mode sinematik.",
                "#4A3212", "#1B1208") {
                startActivity(Intent(this, CameraActivity::class.java))
            }
        )
        cards.forEachIndexed { i, v ->
            col.addView(v, lpTop(if (i == 0) 22 else 12))
            v.alpha = 0f
            v.translationY = dp(24).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay(i * 90L).setDuration(420)
                .setInterpolator(DecelerateInterpolator(1.6f)).start()
        }

        // gelembung & pulau
        val panelHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        panelHead.addView(IconView(this, Ic.APPS, Cine.TEAL), LinearLayout.LayoutParams(dp(22), dp(22)))
        panelHead.addView(label("Gelembung & pulau dinamis", 18f, true).apply { setPadding(dp(8), 0, 0, 0) })
        col.addView(panelHead, lpTop(28))
        col.addView(label("Gelembung di tepi layar membuka aplikasi lain. Pulau di atas layar untuk lagu, kamera, dan notifikasi.", 13f)
            .apply { alpha = 0.7f }, lpTop(6))
        val pr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pr.addView(chip("Aktifkan") { startPanel() },
            LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, dp(8), 0) })
        pr.addView(chip("Matikan") {
            stopService(Intent(this@MainActivity, OverlayService::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, dp(8), 0) })
        pr.addView(chip("Izin notifikasi") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }, LinearLayout.LayoutParams(0, -2, 1.3f))
        col.addView(pr, lpTop(10))

        val setHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        setHead.addView(IconView(this, Ic.GRID, Cine.AMBER), LinearLayout.LayoutParams(dp(22), dp(22)))
        setHead.addView(label("Pengaturan pulau", 18f, true).apply { setPadding(dp(8), 0, 0, 0) })
        col.addView(setHead, lpTop(28))
        col.addView(label("Geser sampai pil hitam pas menutupi kamera depan HP-mu.", 13f)
            .apply { alpha = 0.7f }, lpTop(6))
        col.addView(slider("Vertikal (naik/turun)", "y", 0, 48, 8), lpTop(10))
        col.addView(slider("Horizontal (kiri/kanan)", "x", -80, 80, 0), lpTop(4))
        col.addView(slider("Lebar", "w", 100, 260, 150), lpTop(4))
        col.addView(slider("Tinggi", "h", 28, 52, 34), lpTop(4))
        col.addView(chip("Atur ulang posisi") {
            resetters.forEach { it() }
            OverlayService.instance?.applyIslandSettings()
        }, lpTop(12))

        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(frame)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }
    }

    private fun startPanel() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Beri izin tampil di atas aplikasi lain dulu", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java).setAction("SHOW_ORBIT"))
        moveTaskToBack(true)
    }
}
