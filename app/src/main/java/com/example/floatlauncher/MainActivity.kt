package com.example.floatlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var title: TextView
    private lateinit var seek: SeekBar
    private lateinit var time: TextView
    private lateinit var playBtn: Button
    private lateinit var sleepInfo: TextView
    private lateinit var streakText: TextView
    private lateinit var listBox: LinearLayout
    private var dragging = false
    private val listener: () -> Unit = { runOnUiThread { refresh() } }
    private val tick = object : Runnable {
        override fun run() {
            updateProgress()
            ui.postDelayed(this, 500)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun card(c1: String, c2: String) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
    ).apply { cornerRadius = dp(20).toFloat() }

    private fun label(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.WHITE)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun lpTop(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun fmt(ms: Int) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MusicController.init(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0F1318")) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(28))
        }
        scroll.addView(root)

        root.addView(label("Pemutar Musik", 26f, true))
        streakText = label("", 16f).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = card("#2A1E14", "#1A1410")
        }
        root.addView(streakText, lpTop(12))

        val now = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(20), dp(16), dp(16))
            background = card("#3A4A63", "#1B2330")
        }
        val art = label("♪", 56f).apply {
            gravity = Gravity.CENTER
            background = card("#E58A3A", "#8A4A1E")
        }
        now.addView(art, LinearLayout.LayoutParams(dp(150), dp(150)))
        title = label("Belum ada lagu", 18f, true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
        }
        now.addView(title, lpTop(14))
        seek = SeekBar(this).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
                override fun onStopTrackingTouch(s: SeekBar?) {
                    MusicController.seekTo(s?.progress ?: 0)
                    dragging = false
                }
            })
        }
        now.addView(seek, lpTop(10))
        time = label("0:00 / 0:00", 12f).apply { gravity = Gravity.CENTER }
        now.addView(time)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row.addView(Button(this).apply {
            text = "◀◀"
            setOnClickListener { MusicController.prev() }
        })
        playBtn = Button(this).apply {
            text = "▶"
            setOnClickListener { MusicController.toggle() }
        }
        row.addView(playBtn)
        row.addView(Button(this).apply {
            text = "▶▶"
            setOnClickListener { MusicController.next() }
        })
        now.addView(row, lpTop(8))
        root.addView(now, lpTop(16))

        root.addView(label("Timer tidur", 18f, true), lpTop(22))
        val sr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(15, 30, 60).forEach { m ->
            sr.addView(Button(this).apply {
                text = "$m mnt"
                setOnClickListener { MusicController.startSleep(m) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        sr.addView(Button(this).apply {
            text = "Batal"
            setOnClickListener { MusicController.cancelSleep() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(sr)
        sleepInfo = label("", 14f)
        root.addView(sleepInfo)

        root.addView(Button(this).apply {
            text = "Pilih lagu dari HP"
            setOnClickListener { pickSongs() }
        }, lpTop(22))
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox, lpTop(8))

        root.addView(label("Panel melayang", 18f, true), lpTop(22))
        root.addView(label("Gagang kanan: buka aplikasi lain. Ikon ♪ kiri: kontrol lagu.", 13f))
        val pr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pr.addView(Button(this).apply {
            text = "Aktifkan panel"
            setOnClickListener { startPanel() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        pr.addView(Button(this).apply {
            text = "Matikan panel"
            setOnClickListener { stopService(Intent(this@MainActivity, OverlayService::class.java)) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(pr)

        setContentView(scroll)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        MusicController.addListener(listener)
        refresh()
        ui.post(tick)
    }

    override fun onPause() {
        super.onPause()
        MusicController.removeListener(listener)
        ui.removeCallbacks(tick)
    }

    private fun refresh() {
        val c = MusicController
        title.text = c.title()
        playBtn.text = if (c.isPlaying()) "❚❚" else "▶"
        val left = c.sleepLeftMin()
        sleepInfo.text = if (left > 0) "Musik berhenti dalam $left menit" else "Timer tidur mati"
        streakText.text = "🔥 ${Streak.count(this)} hari beruntun"
        listBox.removeAllViews()
        c.names.forEachIndexed { i, n ->
            listBox.addView(label("${i + 1}. $n", 15f).apply {
                setPadding(dp(12), dp(12), dp(12), dp(12))
                if (i == c.index) setBackgroundColor(Color.parseColor("#26334A"))
                setOnClickListener { c.play(this@MainActivity, i) }
            }, lpTop(2))
        }
        updateProgress()
    }

    private fun updateProgress() {
        val d = MusicController.duration()
        val p = MusicController.position()
        seek.max = if (d > 0) d else 1
        if (!dragging) seek.progress = p
        time.text = "${fmt(p)} / ${fmt(d)}"
    }

    private fun startPanel() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Beri izin tampil di atas aplikasi lain dulu", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        moveTaskToBack(true)
    }

    private fun pickSongs() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, 2)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 2 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (n in 0 until clip.itemCount) uris.add(clip.getItemAt(n).uri)
        } else {
            data.data?.let { uris.add(it) }
        }
        uris.forEach {
            runCatching {
                contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        MusicController.setSongs(this, uris)
    }
}
            for (n in 0 until clip.itemCount) uris.add(clip.getItemAt(n).uri.toString())
        } else {
            data.data?.let { uris.add(it.toString()) }
        }
        uris.forEach {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        startForegroundService(Intent(this, OverlayService::class.java).apply {
            action = "SONGS"
            putStringArrayListExtra("uris", uris)
        })
        Toast.makeText(this, "Lagu dimainkan. Ketuk ikon ♪ di kiri layar", Toast.LENGTH_LONG).show()
    }
}
