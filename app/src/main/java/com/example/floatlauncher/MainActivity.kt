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
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var homeView: ScrollView
    private lateinit var playerView: LinearLayout
    private lateinit var streakText: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var sleepInfo: TextView
    private lateinit var miniBar: LinearLayout
    private lateinit var miniArt: TextView
    private lateinit var miniTitle: TextView
    private lateinit var miniPlay: IconView
    private lateinit var pTitle: TextView
    private lateinit var pSeek: SeekBar
    private lateinit var pTime: TextView
    private lateinit var pPlay: IconView
    private lateinit var pHeart: IconView
    private lateinit var pArt: FrameLayout
    private lateinit var navHome: IconView
    private lateinit var navMusic: IconView
    private var onPlayer = false
    private var dragging = false
    private var lastIndex = -1
    private var lastCount = -1
    private val resetters = mutableListOf<() -> Unit>()

    private val palettes = listOf(
        "#C8672B" to "#4A2410", "#3F6FD9" to "#14214A", "#2E9B6B" to "#0E3B2A",
        "#B8439B" to "#3E1536", "#7A55D6" to "#251A52", "#D6A12E" to "#4A3310"
    )

    private val listener: () -> Unit = { runOnUiThread { refresh() } }
    private val tick = object : Runnable {
        override fun run() {
            updateProgress()
            ui.postDelayed(this, 500)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun <T : View> T.fx(): T {
        pressFx()
        return this
    }

    private fun grad(
        c1: String, c2: String, r: Int = 0,
        o: GradientDrawable.Orientation = GradientDrawable.Orientation.TOP_BOTTOM
    ) = GradientDrawable(o, intArrayOf(Color.parseColor(c1), Color.parseColor(c2)))
        .apply { cornerRadius = dp(r).toFloat() }

    private fun lighten(hex: String, f: Float): String {
        val c = Color.parseColor(hex)
        val r = (Color.red(c) + (255 - Color.red(c)) * f).toInt()
        val g = (Color.green(c) + (255 - Color.green(c)) * f).toInt()
        val b = (Color.blue(c) + (255 - Color.blue(c)) * f).toInt()
        return String.format("#%02X%02X%02X", r, g, b)
    }

    private fun palOf(i: Int) = palettes[((i % palettes.size) + palettes.size) % palettes.size]

    private fun label(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.WHITE)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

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

    private fun lpTop(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun fmt(ms: Int) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

    private fun favPrefs() = getSharedPreferences("fav", MODE_PRIVATE)

    private fun glassCircle() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor("#33FFFFFF"))
        setStroke(dp(1), Color.parseColor("#44FFFFFF"))
    }

    private fun fade(show: View, hide: View) {
        show.animate().cancel()
        hide.animate().cancel()
        show.alpha = 0f
        show.translationY = dp(16).toFloat()
        show.visibility = View.VISIBLE
        show.animate().alpha(1f).translationY(0f).setDuration(320)
            .setInterpolator(DecelerateInterpolator(1.5f)).start()
        hide.animate().alpha(0f).setDuration(180).withEndAction { hide.visibility = View.GONE }.start()
    }

    /** Slider pengaturan pulau (posisi/ukuran pil), tersimpan dan langsung diterapkan. */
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
        MusicController.init(this)
        val frame = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#161E2B"), Color.parseColor("#0B0E12"))
            )
        }

        // ---------- BERANDA ----------
        homeView = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(200))
        }
        homeView.addView(home)
        home.addView(label("Beranda", 30f, true))

        val streakRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = grad("#3A2412", "#1B120B", 18)
        }
        streakRow.addView(IconView(this, Ic.BOLT, Cine.AMBER), LinearLayout.LayoutParams(dp(24), dp(24)))
        streakText = label("", 15f).apply { setPadding(dp(10), 0, 0, 0) }
        streakRow.addView(streakText)
        home.addView(streakRow, lpTop(14))

        val mixRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        mixRow.addView(label("Mix lagu", 20f, true), LinearLayout.LayoutParams(0, -2, 1f))
        mixRow.addView(chip("+ Pilih lagu") { pickSongs() })
        home.addView(mixRow, lpTop(24))
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        home.addView(listBox, lpTop(6))

        val sleepHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sleepHead.addView(IconView(this, Ic.TIMER, Cine.VIOLET), LinearLayout.LayoutParams(dp(22), dp(22)))
        sleepHead.addView(label("Timer tidur", 20f, true).apply { setPadding(dp(8), 0, 0, 0) })
        home.addView(sleepHead, lpTop(26))
        val sr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(15, 30, 60).forEach { m ->
            sr.addView(chip("$m mnt") { MusicController.startSleep(m) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, dp(8), 0) })
        }
        sr.addView(chip("Batal") { MusicController.cancelSleep() }, LinearLayout.LayoutParams(0, -2, 1f))
        home.addView(sr, lpTop(10))
        sleepInfo = label("", 13f).apply { alpha = 0.7f }
        home.addView(sleepInfo, lpTop(8))

        val panelHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        panelHead.addView(IconView(this, Ic.APPS, Cine.TEAL), LinearLayout.LayoutParams(dp(22), dp(22)))
        panelHead.addView(label("Panel melayang", 20f, true).apply { setPadding(dp(8), 0, 0, 0) })
        home.addView(panelHead, lpTop(26))
        home.addView(label("Gelembung di tepi layar: buka aplikasi lain. Pulau di atas: lagu, kamera, notifikasi.", 13f)
            .apply { alpha = 0.7f }, lpTop(6))
        val pr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pr.addView(chip("Aktifkan panel") { startPanel() },
            LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, dp(8), 0) })
        pr.addView(chip("Matikan panel") {
            stopService(Intent(this@MainActivity, OverlayService::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        home.addView(pr, lpTop(10))

        val setHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        setHead.addView(IconView(this, Ic.GRID, Cine.AMBER), LinearLayout.LayoutParams(dp(22), dp(22)))
        setHead.addView(label("Pengaturan pulau", 20f, true).apply { setPadding(dp(8), 0, 0, 0) })
        home.addView(setHead, lpTop(26))
        home.addView(label("Geser sampai pil hitam pas menutupi kamera depan HP-mu.", 13f)
            .apply { alpha = 0.7f }, lpTop(6))
        home.addView(slider("Vertikal (naik/turun)", "y", 0, 48, 8), lpTop(10))
        home.addView(slider("Horizontal (kiri/kanan)", "x", -80, 80, 0), lpTop(4))
        home.addView(slider("Lebar", "w", 100, 260, 150), lpTop(4))
        home.addView(slider("Tinggi", "h", 28, 52, 34), lpTop(4))
        home.addView(chip("Atur ulang posisi") {
            resetters.forEach { it() }
            OverlayService.instance?.applyIslandSettings()
        }, lpTop(12))
        frame.addView(homeView, FrameLayout.LayoutParams(-1, -1))

        // ---------- PEMUTAR PENUH ----------
        playerView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(44), dp(28), dp(120))
            visibility = View.GONE
        }
        val backRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), dp(16), dp(6))
            setOnClickListener { showHome() }
        }
        backRow.addView(IconView(this, Ic.BACK, Cine.WHITE), LinearLayout.LayoutParams(dp(22), dp(22)))
        backRow.addView(label("Lagu sekarang", 14f).apply {
            alpha = 0.8f
            setPadding(dp(6), 0, 0, 0)
        })
        playerView.addView(backRow, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.START })

        val side = minOf(resources.displayMetrics.widthPixels - dp(56), dp(320))
        pArt = FrameLayout(this)
        pArt.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(60, 255, 255, 255))
            }
        }, FrameLayout.LayoutParams(dp(110), dp(110), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(36), dp(36))
        })
        playerView.addView(pArt, LinearLayout.LayoutParams(side, side).apply { topMargin = dp(24) })

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pTitle = label("Belum ada lagu", 22f, true).apply { maxLines = 2 }
        titleRow.addView(pTitle, LinearLayout.LayoutParams(0, -2, 1f))
        pHeart = IconView(this, Ic.HEART, Cine.WHITE, 6).apply {
            setOnClickListener { toggleFav() }
        }.fx()
        titleRow.addView(pHeart, LinearLayout.LayoutParams(dp(40), dp(40)))
        playerView.addView(titleRow, lpTop(24))
        playerView.addView(label("Lagu dari HP", 13f).apply { alpha = 0.7f }, LinearLayout.LayoutParams(-1, -2))

        pSeek = SeekBar(this).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
                override fun onStopTrackingTouch(s: SeekBar?) {
                    MusicController.seekTo(s?.progress ?: 0)
                    dragging = false
                }
            })
        }
        playerView.addView(pSeek, lpTop(18))
        pTime = label("0:00 / 0:00", 12f).apply { alpha = 0.7f }
        playerView.addView(pTime)

        val ctrl = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        ctrl.addView(IconView(this, Ic.PREV, Cine.WHITE, 12).apply {
            setOnClickListener { MusicController.prev() }
        }.fx(), LinearLayout.LayoutParams(dp(52), dp(52)))
        pPlay = IconView(this, Ic.PLAY, Cine.WHITE, 22).apply {
            background = glassCircle()
            setOnClickListener { MusicController.toggle() }
        }.fx()
        ctrl.addView(pPlay, LinearLayout.LayoutParams(dp(78), dp(78)).apply {
            setMargins(dp(20), 0, dp(20), 0)
        })
        ctrl.addView(IconView(this, Ic.NEXT, Cine.WHITE, 12).apply {
            setOnClickListener { MusicController.next() }
        }.fx(), LinearLayout.LayoutParams(dp(52), dp(52)))
        playerView.addView(ctrl, lpTop(18))
        frame.addView(playerView, FrameLayout.LayoutParams(-1, -1))

        // ---------- MINI PLAYER ----------
        miniBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61C232D"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            visibility = View.GONE
            setOnClickListener { showPlayer() }
        }
        miniArt = label("", 18f).apply { gravity = Gravity.CENTER }
        miniBar.addView(miniArt, LinearLayout.LayoutParams(dp(44), dp(44)))
        miniTitle = label("", 14f).apply {
            maxLines = 1
            setPadding(dp(12), 0, dp(8), 0)
        }
        miniBar.addView(miniTitle, LinearLayout.LayoutParams(0, -2, 1f))
        miniPlay = IconView(this, Ic.PLAY, Cine.WHITE, 10).apply {
            setOnClickListener { MusicController.toggle() }
        }.fx()
        miniBar.addView(miniPlay, LinearLayout.LayoutParams(dp(44), dp(44)))
        miniBar.addView(IconView(this, Ic.NEXT, Cine.WHITE, 10).apply {
            setOnClickListener { MusicController.next() }
        }.fx(), LinearLayout.LayoutParams(dp(44), dp(44)))
        frame.addView(miniBar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(dp(14), 0, dp(14), dp(92))
        })

        // ---------- NAVIGASI KACA ----------
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6161C26"))
                cornerRadius = dp(30).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
        }
        navHome = IconView(this, Ic.HOME, Cine.VIOLET, 18).apply {
            setOnClickListener { showHome() }
        }.fx()
        navMusic = IconView(this, Ic.MUSIC, Cine.WHITE, 18).apply {
            setOnClickListener { showPlayer() }
        }.fx()
        val navApps = IconView(this, Ic.APPS, Cine.TEAL, 18).apply {
            setOnClickListener { startPanel() }
        }.fx()
        nav.addView(navHome, LinearLayout.LayoutParams(dp(64), dp(60)))
        nav.addView(navMusic, LinearLayout.LayoutParams(dp(64), dp(60)))
        nav.addView(navApps, LinearLayout.LayoutParams(dp(64), dp(60)))
        frame.addView(nav, FrameLayout.LayoutParams(-2, dp(60), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(18)
        })

        setContentView(frame)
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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (onPlayer) showHome() else super.onBackPressed()
    }

    private fun showPlayer() {
        if (onPlayer) return
        onPlayer = true
        fade(playerView, homeView)
        refresh()
    }

    private fun showHome() {
        if (!onPlayer) return
        onPlayer = false
        fade(homeView, playerView)
        refresh()
    }

    private fun toggleFav() {
        val key = MusicController.title()
        val sp = favPrefs()
        sp.edit().putBoolean(key, !sp.getBoolean(key, false)).apply()
        refresh()
        pHeart.animate().cancel()
        pHeart.scaleX = 0.6f
        pHeart.scaleY = 0.6f
        pHeart.animate().scaleX(1f).scaleY(1f).setDuration(420)
            .setInterpolator(OvershootInterpolator(3f)).start()
    }

    private fun refresh() {
        val c = MusicController
        val (c1, c2) = palOf(c.index)
        val t = c.title()
        val playing = c.isPlaying()

        navHome.setPalette(if (onPlayer) Cine.WHITE else Cine.VIOLET)
        navMusic.setPalette(if (onPlayer) Cine.VIOLET else Cine.WHITE)

        streakText.text = "${Streak.count(this)} hari beruntun"
        val left = c.sleepLeftMin()
        sleepInfo.text = if (left > 0) "Musik berhenti dalam $left menit" else "Timer tidur mati"

        val animateList = c.names.size != lastCount
        lastCount = c.names.size
        listBox.removeAllViews()
        c.names.forEachIndexed { i, n ->
            val (a1, a2) = palOf(i)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(10), dp(10), dp(10))
                if (i == c.index) background = grad("#26334A", "#1E2838", 14)
                setOnClickListener { c.play(this@MainActivity, i) }
                pressFx()
            }
            row.addView(label(n.take(1).uppercase(), 18f, true).apply {
                gravity = Gravity.CENTER
                background = grad(a1, a2, 12, GradientDrawable.Orientation.TL_BR)
            }, LinearLayout.LayoutParams(dp(46), dp(46)))
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            col.addView(label(n, 15f, true).apply { maxLines = 1 })
            col.addView(label("Lagu ke-${i + 1}", 12f).apply { alpha = 0.6f })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            listBox.addView(row, lpTop(4))
            if (animateList) {
                row.alpha = 0f
                row.translationY = dp(14).toFloat()
                row.animate().alpha(1f).translationY(0f).setStartDelay(i * 45L).setDuration(320)
                    .setInterpolator(DecelerateInterpolator(1.5f)).start()
            }
        }

        val showMini = !onPlayer && c.songs.isNotEmpty()
        if (showMini && miniBar.visibility != View.VISIBLE) {
            miniBar.animate().cancel()
            miniBar.alpha = 0f
            miniBar.translationY = dp(30).toFloat()
            miniBar.visibility = View.VISIBLE
            miniBar.animate().alpha(1f).translationY(0f).setDuration(380)
                .setInterpolator(OvershootInterpolator(1.1f)).start()
        } else if (!showMini && miniBar.visibility == View.VISIBLE) {
            miniBar.animate().cancel()
            miniBar.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(180)
                .withEndAction {
                    if (onPlayer || MusicController.songs.isEmpty()) miniBar.visibility = View.GONE
                }.start()
        }
        miniTitle.text = t
        miniPlay.icon = if (playing) Ic.PAUSE else Ic.PLAY
        miniArt.background = grad(c1, c2, 12, GradientDrawable.Orientation.TL_BR)

        playerView.background = grad(c1, "#0F1318")
        pArt.background = grad(lighten(c1, 0.35f), c1, 28, GradientDrawable.Orientation.TL_BR)
        pTitle.text = t
        val fav = favPrefs().getBoolean(t, false)
        pHeart.filled = fav
        pHeart.setPalette(if (fav) Cine.PINK else Cine.WHITE)
        pPlay.icon = if (playing) Ic.PAUSE else Ic.PLAY

        if (c.index != lastIndex) {
            if (lastIndex != -1) {
                pArt.animate().cancel()
                pArt.scaleX = 0.92f
                pArt.scaleY = 0.92f
                pArt.animate().scaleX(1f).scaleY(1f).setDuration(520)
                    .setInterpolator(OvershootInterpolator(2f)).start()
                pTitle.animate().cancel()
                pTitle.alpha = 0f
                pTitle.animate().alpha(1f).setDuration(360).start()
            }
            lastIndex = c.index
        }
        updateProgress()
    }

    private fun updateProgress() {
        val d = MusicController.duration()
        val p = MusicController.position()
        pSeek.max = if (d > 0) d else 1
        if (!dragging) pSeek.progress = p
        pTime.text = "${fmt(p)} / ${fmt(d)}"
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
