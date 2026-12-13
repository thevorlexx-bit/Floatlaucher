package com.example.floatlauncher

import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

private class AppItem(val pkg: String, val label: String, val icon: Drawable)

class OverlayService : Service() {
    companion object {
        var instance: OverlayService? = null
    }

    private lateinit var wm: WindowManager
    private var destroyed = false

    // gelembung Orbit
    private var orbit: LinearLayout? = null
    private var orbitParams: WindowManager.LayoutParams? = null
    private var orbitPanel: View? = null
    private val recents = mutableListOf<String>()

    // pulau dinamis
    private var islandSmall: View? = null
    private var islandBig: View? = null
    private var smallArt: View? = null
    private var smallWave: Wave? = null
    private var bigArt: View? = null
    private var bigWave: Wave? = null
    private var barView: Bar? = null
    private var tCur: TextView? = null
    private var tTot: TextView? = null
    private var miniText: TextView? = null
    private var miniPlay: IconView? = null

    private val h = Handler(Looper.getMainLooper())
    private val autoClose = Runnable { collapseIsland() }
    private val tick = object : Runnable {
        override fun run() {
            updateBar()
            h.postDelayed(this, 500)
        }
    }
    private val dp get() = resources.displayMetrics.density
    private val listener: () -> Unit = { refreshMini() }
    private val pals = listOf(
        "#C8672B" to "#7A3A14", "#3F6FD9" to "#1F3A8A", "#2E9B6B" to "#14573C",
        "#B8439B" to "#6A2159", "#7A55D6" to "#3E2A85", "#D6A12E" to "#7A5A12"
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        MusicController.init(this)
        MusicController.addListener(listener)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("float", "Float Launcher", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "float")
            .setContentTitle("Float Launcher aktif")
            .setContentText("Gelembung: aplikasi, pulau atas: lagu, kamera, notifikasi")
            .setSmallIcon(android.R.drawable.ic_menu_more)
            .build())
        if (Settings.canDrawOverlays(this)) {
            showOrbit()
            showIsland()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    // ---------- util ----------
    private fun lp(
        w: Int, hh: Int, outside: Boolean = false, focusable: Boolean = false,
        grav: Int = Gravity.TOP or Gravity.START
    ): WindowManager.LayoutParams {
        var f = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!focusable) f = f or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (outside) f = f or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        return WindowManager.LayoutParams(
            w, hh, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, f, PixelFormat.TRANSLUCENT
        ).apply { gravity = grav }
    }

    private fun lpTop(w: Int, hh: Int, outside: Boolean = false) =
        lp(w, hh, outside, false, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { y = (8 * dp).toInt() }

    private fun rounded(color: Int, r: Float) = GradientDrawable().apply {
        setColor(color); cornerRadius = r * dp
    }

    private fun gradient(c1: String, c2: String, r: Float) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
    ).apply { cornerRadius = r * dp }

    private fun glassCircle() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor("#33FFFFFF"))
        setStroke((1 * dp).toInt(), Color.parseColor("#44FFFFFF"))
    }

    private fun fmt(ms: Int) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

    private fun listenerEnabled() =
        Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true

    // ---------- gelombang & bar ----------
    private inner class Wave(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B05CFF") }
        private var running = false

        fun setRunning(r: Boolean) {
            if (r && !running) {
                running = true
                invalidate()
            } else {
                running = r
            }
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val hh = height.toFloat()
            val bw = w / 7f
            for (i in 0 until 4) {
                val f = if (running) 0.25f + 0.75f * Math.random().toFloat() else 0.3f
                val bh = hh * f
                val x = bw * (i * 2)
                c.drawRoundRect(x, (hh - bh) / 2, x + bw, (hh + bh) / 2, bw / 2, bw / 2, p)
            }
            if (running) postInvalidateDelayed(160)
        }
    }

    private inner class Bar(ctx: Context) : View(ctx) {
        var frac = 0f
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#55FFFFFF") }
        private val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

        override fun onDraw(c: Canvas) {
            val cy = height / 2f
            val t = 2 * dp
            c.drawRoundRect(0f, cy - t, width.toFloat(), cy + t, t, t, bg)
            c.drawRoundRect(0f, cy - t, width * frac, cy + t, t, t, fg)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE ||
                e.action == MotionEvent.ACTION_UP
            ) {
                val f = (e.x / width).coerceIn(0f, 1f)
                frac = f
                invalidate()
                if (e.action == MotionEvent.ACTION_UP) {
                    MusicController.seekTo((f * MusicController.duration()).toInt())
                }
                scheduleClose()
                return true
            }
            return super.onTouchEvent(e)
        }
    }

    // =====================================================
    //  ORBIT: gelembung aplikasi
    // =====================================================
    private val orbitTouch = object : View.OnTouchListener {
        var sx = 0f
        var sy = 0f
        var px = 0
        var py = 0
        var moved = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val p = orbitParams ?: return false
            val root = orbit ?: return false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    px = p.x
                    py = p.y
                    moved = false
                    v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(100).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt()
                    val dy = (e.rawY - sy).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    if (moved) {
                        p.x = px + dx
                        p.y = py + dy
                        runCatching { wm.updateViewLayout(root, p) }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                    if (moved) {
                        snapOrbit()
                    } else if (e.action == MotionEvent.ACTION_UP) {
                        toggleOrbitPanel()
                    }
                }
            }
            return true
        }
    }

    private fun showOrbit() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        orbit = col
        buildOrbitContent(null)
        val sp = getSharedPreferences("orbit", MODE_PRIVATE)
        val dm = resources.displayMetrics
        val w = (62 * dp).toInt()
        val p = lp(w, WindowManager.LayoutParams.WRAP_CONTENT)
        p.x = if (sp.getBoolean("right", true)) dm.widthPixels - w else 0
        p.y = sp.getInt("y", (dm.heightPixels * 0.42f).toInt())
        orbitParams = p
        wm.addView(col, p)
    }

    private fun buildOrbitContent(newPkg: String?) {
        val col = orbit ?: return
        col.removeAllViews()
        val main = IconView(this, Ic.APPS, Cine.TEAL, 17).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#33414F"), Color.parseColor("#12171E"))
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke((1 * dp).toInt(), Color.parseColor("#55FFFFFF"))
            }
            setOnTouchListener(orbitTouch)
        }
        col.addView(main, LinearLayout.LayoutParams((56 * dp).toInt(), (56 * dp).toInt()).apply {
            topMargin = (3 * dp).toInt()
        })
        recents.forEach { pkg ->
            val iv = ImageView(this).apply {
                setImageDrawable(runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull())
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#222A35"))
                }
                outlineProvider = ViewOutlineProvider.BACKGROUND
                clipToOutline = true
                setOnClickListener { launch(pkg) }
                setOnLongClickListener {
                    recents.remove(pkg)
                    buildOrbitContent(null)
                    true
                }
            }
            col.addView(iv, LinearLayout.LayoutParams((46 * dp).toInt(), (46 * dp).toInt()).apply {
                topMargin = (8 * dp).toInt()
            })
            if (pkg == newPkg) {
                iv.scaleX = 0f
                iv.scaleY = 0f
                iv.animate().scaleX(1f).scaleY(1f).setDuration(320)
                    .setInterpolator(OvershootInterpolator(1.4f)).start()
            }
        }
    }

    private fun snapOrbit() {
        val p = orbitParams ?: return
        val v = orbit ?: return
        val dm = resources.displayMetrics
        val w = (62 * dp).toInt()
        val toRight = p.x + w / 2 > dm.widthPixels / 2
        val tx = if (toRight) dm.widthPixels - w else 0
        val maxY = (dm.heightPixels - v.height).coerceAtLeast(0)
        p.y = p.y.coerceIn(0, maxY)
        getSharedPreferences("orbit", MODE_PRIVATE).edit()
            .putBoolean("right", toRight).putInt("y", p.y).apply()
        ValueAnimator.ofInt(p.x, tx).apply {
            duration = 240
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                p.x = it.animatedValue as Int
                runCatching { wm.updateViewLayout(v, p) }
            }
            start()
        }
    }

    private fun loadApps(): List<AppItem> {
        val pm = packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { AppItem(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
            .sortedBy { it.label.lowercase() }
    }

    private fun toggleOrbitPanel() {
        if (orbitPanel != null) closeOrbitPanel() else openOrbitPanel()
    }

    private fun openOrbitPanel() {
        if (orbitPanel != null) return
        val dm = resources.displayMetrics
        val apps = loadApps()
        val root = object : LinearLayout(this) {
            override fun onTouchEvent(e: MotionEvent): Boolean {
                if (e.action == MotionEvent.ACTION_OUTSIDE) closeOrbitPanel()
                return super.onTouchEvent(e)
            }

            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode == KeyEvent.KEYCODE_BACK && e.action == KeyEvent.ACTION_UP) {
                    closeOrbitPanel()
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            val pd = (16 * dp).toInt()
            setPadding(pd, pd, pd, pd)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE141A22"))
                cornerRadius = 30 * dp
                setStroke((1 * dp).toInt(), Color.parseColor("#33FFFFFF"))
            }
        }
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * dp).toInt(), (2 * dp).toInt(), (14 * dp).toInt(), (2 * dp).toInt())
            background = rounded(Color.parseColor("#26FFFFFF"), 22f)
        }
        searchRow.addView(IconView(this, Ic.SEARCH, Cine.WHITE),
            LinearLayout.LayoutParams((22 * dp).toInt(), (22 * dp).toInt()))
        val input = EditText(this).apply {
            hint = "Cari aplikasi..."
            setHintTextColor(Color.parseColor("#88FFFFFF"))
            setTextColor(Color.WHITE)
            textSize = 15f
            background = null
            setSingleLine(true)
            setPadding((12 * dp).toInt(), (12 * dp).toInt(), (4 * dp).toInt(), (12 * dp).toInt())
        }
        searchRow.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(searchRow)

        val gridBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (12 * dp).toInt(), 0, (4 * dp).toInt())
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(gridBox)
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        fun fill(q: String) {
            gridBox.removeAllViews()
            val filtered = apps.filter { q.isBlank() || it.label.contains(q, ignoreCase = true) }
            filtered.chunked(4).forEach { rowApps ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                rowApps.forEach { a ->
                    val cell = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
                        setOnClickListener {
                            launch(a.pkg)
                            closeOrbitPanel()
                        }
                    }
                    cell.addView(ImageView(this).apply { setImageDrawable(a.icon) },
                        LinearLayout.LayoutParams((52 * dp).toInt(), (52 * dp).toInt()))
                    cell.addView(TextView(this).apply {
                        text = a.label
                        setTextColor(Color.WHITE)
                        textSize = 10f
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        gravity = Gravity.CENTER
                        setPadding((2 * dp).toInt(), (4 * dp).toInt(), (2 * dp).toInt(), 0)
                    }, LinearLayout.LayoutParams(-1, -2))
                    row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
                }
                repeat(4 - rowApps.size) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                }
                gridBox.addView(row)
            }
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                fill(s?.toString() ?: "")
            }
        })
        fill("")

        val p = lp(
            (dm.widthPixels * 0.9f).toInt(), (dm.heightPixels * 0.58f).toInt(),
            outside = true, focusable = true, grav = Gravity.CENTER
        )
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        orbitPanel = root
        root.alpha = 0f
        wm.addView(root, p)
        root.post {
            root.pivotX = root.width / 2f
            root.pivotY = root.height / 2f
            root.scaleX = 0.9f
            root.scaleY = 0.9f
            root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
                .setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun closeOrbitPanel() {
        val v = orbitPanel ?: return
        orbitPanel = null
        v.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f).setDuration(160)
            .withEndAction { runCatching { wm.removeView(v) } }.start()
    }

    private fun launch(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val dm = resources.displayMetrics
        val w = (dm.widthPixels * 0.78).toInt()
        val hh = (dm.heightPixels * 0.58).toInt()
        val off = (recents.size.coerceAtMost(4) * 24 * dp).toInt()
        val l = ((dm.widthPixels - w) / 2 + off).coerceAtMost(dm.widthPixels - w)
        val t = ((dm.heightPixels - hh) / 3 + off).coerceAtMost(dm.heightPixels - hh)
        val opts = ActivityOptions.makeBasic().setLaunchBounds(Rect(l, t, l + w, t + hh))
        runCatching { startActivity(intent, opts.toBundle()) }
        recents.remove(pkg)
        recents.add(0, pkg)
        while (recents.size > 4) recents.removeAt(recents.size - 1)
        buildOrbitContent(pkg)
    }

    // =====================================================
    //  PULAU DINAMIS (gaya DNotch)
    // =====================================================
    private fun showIsland() {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * dp).toInt(), 0, (12 * dp).toInt(), 0)
            background = rounded(Color.BLACK, 17f)
            setOnClickListener { expandMusic() }
        }
        val art = View(this)
        smallArt = art
        row.addView(art, LinearLayout.LayoutParams((20 * dp).toInt(), (20 * dp).toInt()))
        row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val wv = Wave(this)
        smallWave = wv
        row.addView(wv, LinearLayout.LayoutParams((22 * dp).toInt(), (16 * dp).toInt()))
        islandSmall = row
        row.alpha = 0f
        wm.addView(row, lpTop((150 * dp).toInt(), (34 * dp).toInt()))
        row.animate().alpha(1f).setDuration(200).start()
        refreshMini()
    }

    private fun newCard() = object : LinearLayout(this) {
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_OUTSIDE) collapseIsland()
            return super.onTouchEvent(event)
        }
    }.apply {
        orientation = LinearLayout.VERTICAL
        val p = (16 * dp).toInt()
        setPadding(p, p, p, p)
        background = rounded(Color.BLACK, 30f)
    }

    private fun ic(i: Ic, pal: Pal, size: Int, pad: Int, onClick: () -> Unit) =
        IconView(this, i, pal, pad).apply {
            layoutParams = LinearLayout.LayoutParams((size * dp).toInt(), (size * dp).toInt())
            setOnClickListener {
                onClick()
                scheduleClose()
            }
        }

    private fun scheduleClose() {
        h.removeCallbacks(autoClose)
        h.postDelayed(autoClose, 7000)
    }

    private fun clearBigRefs() {
        bigArt = null
        bigWave = null
        barView = null
        tCur = null
        tTot = null
        miniText = null
        miniPlay = null
    }

    private fun showCard(card: View) {
        h.removeCallbacks(tick)
        islandSmall?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        islandSmall = null
        smallArt = null
        smallWave = null
        islandBig?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        islandBig = card
        val w = resources.displayMetrics.widthPixels - (20 * dp).toInt()
        card.alpha = 0f
        wm.addView(card, lpTop(w, WindowManager.LayoutParams.WRAP_CONTENT, outside = true))
        card.post {
            card.pivotX = card.width / 2f
            card.pivotY = 0f
            card.scaleX = 0.55f
            card.scaleY = 0.35f
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320)
                .setInterpolator(OvershootInterpolator(0.8f)).start()
        }
        scheduleClose()
    }

    private fun collapseIsland() {
        h.removeCallbacks(autoClose)
        h.removeCallbacks(tick)
        val big = islandBig
        islandBig = null
        clearBigRefs()
        if (big == null) {
            if (islandSmall == null) showIsland()
            return
        }
        big.animate().alpha(0f).scaleX(0.6f).scaleY(0.4f).setDuration(200)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                if (destroyed) return@withEndAction
                runCatching { wm.removeView(big) }
                if (islandSmall == null && islandBig == null) showIsland()
            }.start()
    }

    // ---------- kartu musik ----------
    private fun expandMusic() {
        if (islandBig != null) return
        clearBigRefs()
        val card = newCard()
        val r1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val art = IconView(this, Ic.MUSIC, Cine.WHITE, 11)
        bigArt = art
        r1.addView(art, LinearLayout.LayoutParams((44 * dp).toInt(), (44 * dp).toInt()))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((12 * dp).toInt(), 0, (8 * dp).toInt(), 0)
        }
        val title = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        miniText = title
        col.addView(title)
        col.addView(TextView(this).apply {
            text = "Lagu dari HP"
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 12f
        })
        r1.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val bw = Wave(this)
        bigWave = bw
        r1.addView(bw, LinearLayout.LayoutParams((22 * dp).toInt(), (18 * dp).toInt()))
        r1.addView(ic(Ic.CAMERA, Cine.AMBER, 40, 9) { openCamera() })
        if (!listenerEnabled()) r1.addView(ic(Ic.BELL, Cine.PINK, 40, 9) { openNotifAccess() })
        card.addView(r1)

        val r2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cur = TextView(this).apply {
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 11f
        }
        val tot = TextView(this).apply {
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 11f
        }
        val bar = Bar(this)
        tCur = cur
        tTot = tot
        barView = bar
        r2.addView(cur)
        r2.addView(bar, LinearLayout.LayoutParams(0, (24 * dp).toInt(), 1f).apply {
            setMargins((8 * dp).toInt(), 0, (8 * dp).toInt(), 0)
        })
        r2.addView(tot)
        card.addView(r2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() })

        val r3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        r3.addView(ic(Ic.PREV, Cine.WHITE, 48, 12) { MusicController.prev() })
        val play = ic(if (MusicController.isPlaying()) Ic.PAUSE else Ic.PLAY, Cine.WHITE, 58, 16) {
            MusicController.toggle()
        }
        play.background = glassCircle()
        play.layoutParams = LinearLayout.LayoutParams((58 * dp).toInt(), (58 * dp).toInt()).apply {
            setMargins((18 * dp).toInt(), 0, (18 * dp).toInt(), 0)
        }
        miniPlay = play
        r3.addView(play)
        r3.addView(ic(Ic.NEXT, Cine.WHITE, 48, 12) { MusicController.next() })
        card.addView(r3)

        showCard(card)
        refreshMini()
        updateBar()
        h.postDelayed(tick, 500)
    }

    private fun updateBar() {
        val d = MusicController.duration()
        val p = MusicController.position()
        barView?.let {
            if (d > 0) it.frac = p.toFloat() / d
            it.invalidate()
        }
        tCur?.text = fmt(p)
        tTot?.text = fmt(d)
    }

    private fun refreshMini() {
        val (c1, c2) = pals[MusicController.index % pals.size]
        smallArt?.background = gradient(c1, c2, 6f)
        bigArt?.background = gradient(c1, c2, 12f)
        val playing = MusicController.isPlaying()
        smallWave?.setRunning(playing)
        bigWave?.setRunning(playing)
        miniText?.text = MusicController.title()
        miniPlay?.icon = if (playing) Ic.PAUSE else Ic.PLAY
    }

    // ---------- kartu notifikasi ----------
    fun showNotification(app: String, title: String, text: String, icon: Drawable?, pi: PendingIntent?) {
        if (!Settings.canDrawOverlays(this)) return
        clearBigRefs()
        val card = newCard()
        card.setOnClickListener { openPi(pi) }
        val r1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val av = ImageView(this).apply {
            setImageDrawable(icon)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2A2F36"))
            }
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        r1.addView(av, LinearLayout.LayoutParams((44 * dp).toInt(), (44 * dp).toInt()))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((12 * dp).toInt(), 0, (8 * dp).toInt(), 0)
        }
        col.addView(TextView(this).apply {
            this.text = app
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 11f
            maxLines = 1
        })
        col.addView(TextView(this).apply {
            this.text = title
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (text.isNotEmpty()) {
            col.addView(TextView(this).apply {
                this.text = text
                setTextColor(Color.WHITE)
                textSize = 13f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
        }
        r1.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(r1)

        val r2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((56 * dp).toInt(), (6 * dp).toInt(), 0, 0)
        }
        val pink = Color.parseColor("#FF4F9A")
        r2.addView(TextView(this).apply {
            this.text = "BALAS"
            setTextColor(pink)
            textSize = 13f
            setPadding(0, (6 * dp).toInt(), (22 * dp).toInt(), (6 * dp).toInt())
            setOnClickListener { openPi(pi) }
        })
        r2.addView(TextView(this).apply {
            this.text = "TUTUP"
            setTextColor(pink)
            textSize = 13f
            setPadding(0, (6 * dp).toInt(), (22 * dp).toInt(), (6 * dp).toInt())
            setOnClickListener { collapseIsland() }
        })
        card.addView(r2)
        showCard(card)
    }

    private fun openPi(pi: PendingIntent?) {
        runCatching { pi?.send() }
        collapseIsland()
    }

    private fun openCamera() {
        collapseIsland()
        startActivity(Intent(this, CameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun openNotifAccess() {
        collapseIsland()
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onDestroy() {
        destroyed = true
        h.removeCallbacks(autoClose)
        h.removeCallbacks(tick)
        MusicController.removeListener(listener)
        MusicController.stop()
        if (instance === this) instance = null
        orbitPanel?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        orbitPanel = null
        orbit?.let { runCatching { wm.removeView(it) } }
        orbit = null
        islandBig?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        islandBig = null
        islandSmall?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        islandSmall = null
        super.onDestroy()
    }
}
