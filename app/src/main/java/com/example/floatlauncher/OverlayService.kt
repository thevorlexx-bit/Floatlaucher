package com.example.floatlauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Bundle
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
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot

private class AppItem(val pkg: String, val label: String, val icon: Drawable)

private class Spring(private val damp: Float, private val freq: Float) : Interpolator {
    override fun getInterpolation(t: Float): Float {
        if (t >= 1f) return 1f
        return (1.0 - Math.exp((-damp * t).toDouble()) * Math.cos(2.0 * Math.PI * freq * t)).toFloat()
    }
}

/** Efek tekan halus: mengecil saat disentuh, melenting saat dilepas. */
fun View.pressFx() {
    setOnTouchListener { v, e ->
        when (e.action) {
            MotionEvent.ACTION_DOWN ->
                v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90)
                    .setInterpolator(DecelerateInterpolator()).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(240)
                    .setInterpolator(OvershootInterpolator(2.2f)).start()
        }
        false
    }
}

class OverlayService : Service() {
    companion object {
        var instance: OverlayService? = null
    }

    private lateinit var wm: WindowManager
    private lateinit var robot: RobotController
    private var destroyed = false

    // gelembung Orbit
    private var orbit: LinearLayout? = null
    private var orbitParams: WindowManager.LayoutParams? = null
    private var orbitPanel: View? = null
    private var scrim: View? = null
    private var dismissView: IconView? = null
    private var dismissActive = false
    private var orbitRight = true
    private val recents = mutableListOf<String>()
    private var appCache: List<AppItem>? = null
    private var panelFill: ((List<AppItem>) -> Unit)? = null

    // pulau dinamis
    private var islandRoot: IslandRoot? = null
    private var islandBody: FrameLayout? = null
    private var islandParams: WindowManager.LayoutParams? = null
    private val oRect = RectF()
    private var oRadius = 0f
    private var smallContent: View? = null
    private var bigContent: View? = null
    private var cardKind = ""
    private var morphAnim: ValueAnimator? = null
    private var focusableOn = false
    private var torchOn = false
    private var torchId: String? = null
    private var isX = 0
    private var isY = 0
    private var isW = 0
    private var isH = 0
    private var bigArt: View? = null
    private var bigWave: Wave? = null
    private var barView: Bar? = null
    private var tCur: TextView? = null
    private var tTot: TextView? = null
    private var miniText: TextView? = null
    private var miniPlay: IconView? = null

    private val h = Handler(Looper.getMainLooper())
    private val autoClose = Runnable { collapseIsland() }
    private val orbitFade = Runnable {
        orbit?.animate()?.alpha(0.55f)?.setDuration(450)?.start()
    }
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
        robot = RobotController(this)
        MusicController.init(this)
        MusicController.addListener(listener)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("float", "Float Launcher", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "float")
            .setContentTitle("Float Launcher aktif")
            .setContentText("Robi menjaga pulau dinamismu")
            .setSmallIcon(android.R.drawable.ic_menu_more)
            .build())
        preloadApps()
        if (Settings.canDrawOverlays(this)) {
            if (!getSharedPreferences("orbit", MODE_PRIVATE).getBoolean("off", false)) showOrbit()
            showIsland()
            wakeOrbit()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "SHOW_ORBIT") restoreOrbit()
        return START_STICKY
    }

    // ---------- util ----------
    private fun lp(
        w: Int, hh: Int, outside: Boolean = false, focusable: Boolean = false,
        grav: Int = Gravity.TOP or Gravity.START, touchable: Boolean = true
    ): WindowManager.LayoutParams {
        var f = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!focusable) f = f or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (outside) f = f or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        if (!touchable) f = f or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(
            w, hh, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, f, PixelFormat.TRANSLUCENT
        ).apply { gravity = grav }
    }

    private fun rounded(color: Int, r: Float) = GradientDrawable().apply {
        setColor(color); cornerRadius = r * dp
    }

    private fun gradient(c1: String, c2: String, r: Float) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
    ).apply { cornerRadius = r * dp }

    private fun fmt(ms: Int) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

    private fun listenerEnabled() =
        Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true

    // ---------- fungsi untuk RobotController ----------
    internal fun isOpen() = bigContent != null
    internal fun isRobotOpen() = cardKind == "robot"
    internal fun keepOpen() = scheduleClose()
    internal fun collapse() = collapseIsland()
    internal fun musicCard() = expandMusic()
    internal fun cameraScreen() = openCamera()

    internal fun showRobotCard(card: View) {
        h.removeCallbacks(tick)
        clearBigRefs()
        cardKind = "robot"
        morph(card)
        scheduleClose()
    }

    internal fun setFocusable(on: Boolean) {
        val p = islandParams ?: return
        val root = islandRoot ?: return
        if (focusableOn == on) return
        focusableOn = on
        p.flags = if (on) p.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else p.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        p.softInputMode = if (on) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        else WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
        runCatching { wm.updateViewLayout(root, p) }
        if (on) {
            h.removeCallbacks(autoClose)
        } else {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            runCatching { imm.hideSoftInputFromWindow(root.windowToken, 0) }
        }
    }

    internal fun attachInput(et: EditText) {
        et.setOnTouchListener { v, e ->
            if (e.action == MotionEvent.ACTION_DOWN && !focusableOn) {
                setFocusable(true)
                v.postDelayed({
                    v.requestFocus()
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                }, 160)
            }
            false
        }
    }

    internal fun toggleTorch(): Boolean {
        val cm = getSystemService(CAMERA_SERVICE) as CameraManager
        if (torchId == null) {
            torchId = runCatching {
                cm.cameraIdList.firstOrNull {
                    cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
            }.getOrNull()
        }
        val id = torchId ?: return false
        torchOn = !torchOn
        runCatching { cm.setTorchMode(id, torchOn) }.onFailure { torchOn = !torchOn }
        return torchOn
    }

    fun onWatching(app: String, title: String, artist: String, playing: Boolean) {
        if (::robot.isInitialized) robot.onWatching(app, title, artist, playing)
    }

    // ---------- gelombang & bar (kartu musik) ----------
    private inner class Wave(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B05CFF") }
        private val cur = floatArrayOf(0.3f, 0.3f, 0.3f, 0.3f)
        private val tgt = floatArrayOf(0.5f, 0.8f, 0.4f, 0.9f)
        private var running = false

        fun setRunning(r: Boolean) {
            running = r
            postInvalidateOnAnimation()
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val hh = height.toFloat()
            val bw = w / 7f
            var settled = true
            for (i in 0 until 4) {
                if (running) {
                    if (abs(cur[i] - tgt[i]) < 0.06f) tgt[i] = 0.25f + 0.75f * Math.random().toFloat()
                    cur[i] += (tgt[i] - cur[i]) * 0.18f
                    settled = false
                } else {
                    cur[i] += (0.3f - cur[i]) * 0.2f
                    if (abs(cur[i] - 0.3f) > 0.01f) settled = false
                }
                val bh = hh * cur[i]
                val x = bw * (i * 2)
                c.drawRoundRect(x, (hh - bh) / 2, x + bw, (hh + bh) / 2, bw / 2, bw / 2, p)
            }
            if (!settled) postInvalidateOnAnimation()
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
    private fun wakeOrbit() {
        h.removeCallbacks(orbitFade)
        orbit?.animate()?.alpha(1f)?.setDuration(150)?.start()
        h.postDelayed(orbitFade, 3500)
    }

    private fun preloadApps() {
        Thread {
            val l = runCatching { loadApps() }.getOrDefault(emptyList())
            h.post {
                appCache = l
                panelFill?.invoke(l)
            }
        }.start()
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
                    wakeOrbit()
                    sx = e.rawX
                    sy = e.rawY
                    px = p.x
                    py = p.y
                    moved = false
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(100)
                        .setInterpolator(DecelerateInterpolator()).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt()
                    val dy = (e.rawY - sy).toInt()
                    if (!moved && (abs(dx) > 8 || abs(dy) > 8)) {
                        moved = true
                        v.animate().scaleX(1.12f).scaleY(1.12f).setDuration(140)
                            .setInterpolator(DecelerateInterpolator()).start()
                        showDismiss()
                    }
                    if (moved) {
                        p.x = px + dx
                        p.y = py + dy
                        runCatching { wm.updateViewLayout(root, p) }
                        updateDismiss()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(300)
                        .setInterpolator(OvershootInterpolator(2f)).start()
                    if (moved) {
                        val hit = dismissActive
                        hideDismiss()
                        if (hit) dismissOrbit() else snapOrbit()
                    } else if (e.action == MotionEvent.ACTION_UP) {
                        toggleOrbitPanel()
                    }
                    wakeOrbit()
                }
            }
            return true
        }
    }

    private fun showOrbit() {
        if (orbit != null) return
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        orbit = col
        buildOrbitContent(null)
        val sp = getSharedPreferences("orbit", MODE_PRIVATE)
        val dm = resources.displayMetrics
        val w = (62 * dp).toInt()
        orbitRight = sp.getBoolean("right", true)
        val p = lp(w, WindowManager.LayoutParams.WRAP_CONTENT)
        p.x = if (orbitRight) dm.widthPixels - w else 0
        p.y = sp.getInt("y", (dm.heightPixels * 0.42f).toInt())
        orbitParams = p
        col.alpha = 0f
        col.scaleX = 0.3f
        col.scaleY = 0.3f
        wm.addView(col, p)
        col.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(480)
            .setInterpolator(Spring(7f, 1.3f)).start()
    }

    private fun restoreOrbit() {
        getSharedPreferences("orbit", MODE_PRIVATE).edit().putBoolean("off", false).apply()
        if (orbit == null && Settings.canDrawOverlays(this)) {
            showOrbit()
            wakeOrbit()
        }
    }

    private fun dismissOrbit() {
        getSharedPreferences("orbit", MODE_PRIVATE).edit().putBoolean("off", true).apply()
        closeOrbitPanel()
        val v = orbit ?: return
        orbit = null
        h.removeCallbacks(orbitFade)
        v.animate().cancel()
        v.animate().alpha(0f).scaleX(0.2f).scaleY(0.2f).setDuration(240)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { runCatching { wm.removeView(v) } }.start()
    }

    private fun showDismiss() {
        if (dismissView != null) return
        val size = (64 * dp).toInt()
        val v = IconView(this, Ic.CLOSE, Cine.RED, 19).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E61A1F26"))
                setStroke((1.5f * dp).toInt(), Color.parseColor("#66FF3B3B"))
            }
            alpha = 0f
            scaleX = 0.4f
            scaleY = 0.4f
        }
        dismissView = v
        val p = lp(size, size, grav = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, touchable = false)
        p.y = (56 * dp).toInt()
        wm.addView(v, p)
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(280)
            .setInterpolator(OvershootInterpolator(1.6f)).start()
    }

    private fun hideDismiss() {
        val v = dismissView ?: return
        dismissView = null
        dismissActive = false
        v.animate().cancel()
        v.animate().alpha(0f).scaleX(0.4f).scaleY(0.4f).setDuration(180)
            .withEndAction { runCatching { wm.removeView(v) } }.start()
    }

    private fun updateDismiss() {
        val v = dismissView ?: return
        val p = orbitParams ?: return
        val dm = resources.displayMetrics
        val bx = p.x + 31 * dp
        val by = p.y + 3 * dp + 28 * dp
        val tx = dm.widthPixels / 2f
        val ty = dm.heightPixels - (56 * dp + 32 * dp)
        val hit = hypot(bx - tx, by - ty) < 84 * dp
        if (hit != dismissActive) {
            dismissActive = hit
            val s = if (hit) 1.3f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(160)
                .setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun buildOrbitContent(newPkg: String?) {
        val col = orbit ?: return
        col.removeAllViews()
        val main = IconView(this, Ic.APPS, Cine.TEAL, 17).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#3A4858"), Color.parseColor("#10151B"))
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke((1.5f * dp).toInt(), Color.parseColor("#6612C7A5"))
            }
            setOnTouchListener(orbitTouch)
        }
        col.addView(main, LinearLayout.LayoutParams((56 * dp).toInt(), (56 * dp).toInt()).apply {
            topMargin = (3 * dp).toInt()
        })
        recents.forEach { pkg ->
            val cell = FrameLayout(this)
            val iv = ImageView(this).apply {
                setImageDrawable(runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull())
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#222A35"))
                }
                outlineProvider = ViewOutlineProvider.BACKGROUND
                clipToOutline = true
                setOnClickListener {
                    wakeOrbit()
                    launch(pkg)
                }
                setOnLongClickListener {
                    removeRecent(pkg, cell)
                    true
                }
                pressFx()
            }
            cell.addView(iv, FrameLayout.LayoutParams((46 * dp).toInt(), (46 * dp).toInt(), Gravity.CENTER))
            val badge = IconView(this, Ic.CLOSE, Cine.WHITE, 4).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#EE222A35"))
                    setStroke((1 * dp).toInt(), Color.parseColor("#66FFFFFF"))
                }
                setOnClickListener { removeRecent(pkg, cell) }
                pressFx()
            }
            cell.addView(badge, FrameLayout.LayoutParams(
                (18 * dp).toInt(), (18 * dp).toInt(), Gravity.TOP or Gravity.END))
            col.addView(cell, LinearLayout.LayoutParams((54 * dp).toInt(), (52 * dp).toInt()).apply {
                topMargin = (6 * dp).toInt()
            })
            if (pkg == newPkg) {
                cell.scaleX = 0f
                cell.scaleY = 0f
                cell.animate().scaleX(1f).scaleY(1f).setDuration(520)
                    .setInterpolator(Spring(6f, 1.3f)).start()
            }
        }
    }

    private fun removeRecent(pkg: String, cell: View) {
        cell.animate().scaleX(0f).scaleY(0f).setDuration(200)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                recents.remove(pkg)
                buildOrbitContent(null)
            }.start()
    }

    private fun snapOrbit() {
        val p = orbitParams ?: return
        val v = orbit ?: return
        val dm = resources.displayMetrics
        val w = (62 * dp).toInt()
        val toRight = p.x + w / 2 > dm.widthPixels / 2
        orbitRight = toRight
        val tx = if (toRight) dm.widthPixels - w else 0
        val maxY = (dm.heightPixels - v.height).coerceAtLeast(0)
        p.y = p.y.coerceIn(0, maxY)
        getSharedPreferences("orbit", MODE_PRIVATE).edit()
            .putBoolean("right", toRight).putInt("y", p.y).apply()
        val x0 = p.x
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = Spring(6.5f, 1.1f)
            addUpdateListener {
                val f = it.animatedValue as Float
                p.x = (x0 + (tx - x0) * f).toInt()
                runCatching { wm.updateViewLayout(v, p) }
            }
            start()
        }
    }

    private fun toggleOrbitPanel() {
        if (orbitPanel != null) closeOrbitPanel() else openOrbitPanel()
    }

    private fun openOrbitPanel() {
        if (orbitPanel != null) return
        val dm = resources.displayMetrics
        var current: List<AppItem> = appCache ?: emptyList()

        val sc = View(this).apply {
            setBackgroundColor(Color.parseColor("#88000000"))
            alpha = 0f
            setOnClickListener { closeOrbitPanel() }
        }
        scrim = sc
        wm.addView(sc, lp(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT))
        sc.animate().alpha(1f).setDuration(240).start()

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
                setColor(Color.parseColor("#F0141A22"))
                cornerRadius = 30 * dp
                setStroke((1 * dp).toInt(), Color.parseColor("#33FFFFFF"))
            }
        }
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * dp).toInt(), (2 * dp).toInt(), (8 * dp).toInt(), (2 * dp).toInt())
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
        val closeBtn = IconView(this, Ic.CLOSE, Cine.WHITE, 6).apply {
            setOnClickListener { closeOrbitPanel() }
            pressFx()
        }
        searchRow.addView(closeBtn, LinearLayout.LayoutParams((34 * dp).toInt(), (34 * dp).toInt()))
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

        var gen = 0
        fun fill(q: String, animate: Boolean) {
            gen++
            val my = gen
            gridBox.removeAllViews()
            val rows = current.filter { q.isBlank() || it.label.contains(q, ignoreCase = true) }.chunked(4)
            var idx = 0
            fun addRows(from: Int) {
                if (my != gen || orbitPanel == null) return
                val to = minOf(from + 3, rows.size)
                for (ri in from until to) {
                    val rowApps = rows[ri]
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    rowApps.forEach { a ->
                        val cell = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER_HORIZONTAL
                            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
                            setOnClickListener {
                                closeOrbitPanel()
                                launch(a.pkg)
                            }
                            pressFx()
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
                        if (animate && idx < 24) {
                            cell.alpha = 0f
                            cell.scaleX = 0.7f
                            cell.scaleY = 0.7f
                            cell.animate().alpha(1f).scaleX(1f).scaleY(1f)
                                .setStartDelay(80L + idx * 20L).setDuration(340)
                                .setInterpolator(OvershootInterpolator(1.5f)).start()
                        }
                        idx++
                    }
                    repeat(4 - rowApps.size) {
                        row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                    }
                    gridBox.addView(row)
                }
                if (to < rows.size) h.postDelayed({ addRows(to) }, 16)
            }
            addRows(0)
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                fill(s?.toString() ?: "", false)
            }
        })
        panelFill = if (appCache == null) {
            { list: List<AppItem> ->
                current = list
                fill(input.text.toString(), true)
            }
        } else {
            null
        }

        val p = lp(
            (dm.widthPixels * 0.9f).toInt(), (dm.heightPixels * 0.58f).toInt(),
            outside = true, focusable = true, grav = Gravity.CENTER
        )
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        orbitPanel = root
        root.alpha = 0f
        wm.addView(root, p)
        h.removeCallbacks(orbitFade)
        root.post {
            root.pivotX = if (orbitRight) root.width.toFloat() else 0f
            root.pivotY = root.height / 2f
            root.scaleX = 0.3f
            root.scaleY = 0.3f
            root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(480)
                .setInterpolator(Spring(7f, 1.3f)).start()
            fill("", true)
        }
    }

    private fun closeOrbitPanel() {
        val v = orbitPanel ?: return
        orbitPanel = null
        panelFill = null
        v.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(180)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { runCatching { wm.removeView(v) } }.start()
        val sc = scrim
        scrim = null
        sc?.animate()?.alpha(0f)?.setDuration(200)
            ?.withEndAction { runCatching { wm.removeView(sc) } }?.start()
        wakeOrbit()
        preloadApps()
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
    //  PULAU DINAMIS (robot Robi)
    // =====================================================
    private inner class IslandRoot(ctx: Context) : FrameLayout(ctx) {
        var downY = 0f
        var swiped = false

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.action == MotionEvent.ACTION_DOWN) {
                downY = e.rawY
                swiped = false
            } else if (e.action == MotionEvent.ACTION_MOVE && bigContent != null &&
                downY - e.rawY > 40 * dp
            ) {
                swiped = true
                return true
            }
            return false
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.action == MotionEvent.ACTION_OUTSIDE) {
                if (bigContent != null) collapseIsland()
                return true
            }
            if (swiped) {
                if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) {
                    swiped = false
                    collapseIsland()
                }
                return true
            }
            return super.onTouchEvent(e)
        }
    }

    private fun loadIslandPrefs() {
        val sp = getSharedPreferences("island", MODE_PRIVATE)
        isX = (sp.getInt("x", 0) * dp).toInt()
        isY = (sp.getInt("y", 8) * dp).toInt()
        isW = (sp.getInt("w", 150) * dp).toInt()
        isH = (sp.getInt("h", 34) * dp).toInt()
    }

    private fun setRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {
        oRect.set(l, t, r, b)
        oRadius = rad
        islandBody?.invalidateOutline()
    }

    private fun showIsland() {
        if (islandRoot != null) return
        loadIslandPrefs()
        val root = IslandRoot(this)
        val body = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(
                        oRect.left.toInt(), oRect.top.toInt(),
                        oRect.right.toInt(), oRect.bottom.toInt(), oRadius
                    )
                }
            }
        }
        islandBody = body
        root.addView(body, FrameLayout.LayoutParams(isW, isH, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        setRect(0f, 0f, isW.toFloat(), isH.toFloat(), isH / 2f)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setOnClickListener { robot.openCard() }
        }
        row.addView(robot.makeCompactFace(), LinearLayout.LayoutParams(-1, -1))
        smallContent = row
        body.addView(row, FrameLayout.LayoutParams(isW, isH, Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        val p = lp(isW, isH, outside = true, grav = Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        p.x = isX
        p.y = isY
        islandParams = p
        islandRoot = root
        root.alpha = 0f
        wm.addView(root, p)
        root.animate().alpha(1f).setDuration(260).start()
        refreshMini()
    }

    /** Dipanggil dari pengaturan (geser slider) untuk menyesuaikan pil ke kamera depan. */
    fun applyIslandSettings() {
        h.post {
            if (islandRoot == null || bigContent != null) return@post
            loadIslandPrefs()
            applyPillSize()
        }
    }

    private fun applyPillSize() {
        val root = islandRoot ?: return
        val body = islandBody ?: return
        val p = islandParams ?: return
        p.width = isW
        p.height = isH
        p.x = isX
        p.y = isY
        (body.layoutParams as FrameLayout.LayoutParams).apply {
            width = isW
            height = isH
        }
        body.requestLayout()
        (smallContent?.layoutParams as? FrameLayout.LayoutParams)?.apply {
            width = isW
            height = isH
        }
        smallContent?.requestLayout()
        setRect(0f, 0f, isW.toFloat(), isH.toFloat(), isH / 2f)
        runCatching { wm.updateViewLayout(root, p) }
    }

    /**
     * Ubah bentuk pil menjadi kartu (content) atau kembali ke pil (null).
     * Jendela hanya diubah ukurannya sekali; gerakan dilakukan lewat outline (GPU).
     */
    private fun morph(content: View?) {
        val root = islandRoot ?: return
        val body = islandBody ?: return
        val p = islandParams ?: return
        if (content == null && bigContent == null) return
        val sw = resources.displayMetrics.widthPixels
        val margin = (10 * dp).toInt()
        val extra = (16 * dp).toInt()
        val wasPill = bigContent == null
        morphAnim?.cancel()

        val pillL = (sw - isW) / 2f + isX
        if (wasPill) setRect(0f, 0f, isW.toFloat(), isH.toFloat(), isH / 2f)

        var tl = pillL
        var tt = 0f
        var tr = pillL + isW
        var tb = isH.toFloat()
        var tRad = isH / 2f

        val old = bigContent
        if (content != null) {
            val cw = sw - 2 * margin
            content.measure(
                View.MeasureSpec.makeMeasureSpec(cw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val ch = content.measuredHeight
            if (wasPill) {
                setRect(pillL, 0f, pillL + isW, isH.toFloat(), isH / 2f)
            }
            p.width = sw
            p.height = ch + extra
            p.x = 0
            (body.layoutParams as FrameLayout.LayoutParams).apply {
                width = sw
                height = ch + extra
            }
            body.requestLayout()
            (smallContent?.layoutParams as? FrameLayout.LayoutParams)?.apply {
                width = isW
                height = isH
            }
            runCatching { wm.updateViewLayout(root, p) }
            body.addView(content, FrameLayout.LayoutParams(
                cw, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
            content.alpha = 0f
            content.animate().alpha(1f).setStartDelay(120).setDuration(260).start()
            smallContent?.animate()?.cancel()
            smallContent?.animate()?.alpha(0f)?.setStartDelay(0)?.setDuration(140)
                ?.withEndAction { if (bigContent != null) smallContent?.visibility = View.INVISIBLE }
                ?.start()
            tl = margin.toFloat()
            tr = (sw - margin).toFloat()
            tt = 0f
            tb = ch.toFloat()
            tRad = minOf(40 * dp, ch / 2f)
        } else {
            smallContent?.animate()?.cancel()
            smallContent?.visibility = View.VISIBLE
            smallContent?.animate()?.alpha(1f)?.setStartDelay(170)?.setDuration(240)?.start()
        }
        bigContent = content
        if (old != null) {
            old.animate().cancel()
            old.animate().alpha(0f).setStartDelay(0).setDuration(130)
                .withEndAction { runCatching { body.removeView(old) } }.start()
        }

        val sl = oRect.left
        val st = oRect.top
        val sr = oRect.right
        val sb = oRect.bottom
        val sRad = oRadius
        val collapsing = content == null
        morphAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (collapsing) 380 else 560
            interpolator = if (collapsing) DecelerateInterpolator(1.8f) else Spring(7.5f, 1.4f)
            addUpdateListener {
                val f = it.animatedValue as Float
                setRect(
                    sl + (tl - sl) * f, st + (tt - st) * f,
                    sr + (tr - sr) * f, sb + (tb - sb) * f,
                    sRad + (tRad - sRad) * f
                )
            }
            var cancelled = false
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(a: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(a: Animator) {
                    if (!cancelled && collapsing && !destroyed) {
                        loadIslandPrefs()
                        applyPillSize()
                    }
                }
            })
            start()
        }
    }

    private fun newCard() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val p = (18 * dp).toInt()
        setPadding(p, p, p, p)
    }

    private fun ic(i: Ic, pal: Pal, size: Int, pad: Int, onClick: () -> Unit) =
        IconView(this, i, pal, pad).apply {
            layoutParams = LinearLayout.LayoutParams((size * dp).toInt(), (size * dp).toInt())
            setOnClickListener {
                onClick()
                scheduleClose()
            }
            pressFx()
        }

    private fun scheduleClose() {
        if (focusableOn) return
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

    private fun collapseIsland() {
        h.removeCallbacks(autoClose)
        h.removeCallbacks(tick)
        clearBigRefs()
        cardKind = ""
        setFocusable(false)
        morph(null)
    }

    // ---------- kartu musik ----------
    private fun expandMusic() {
        if (cardKind == "music") return
        clearBigRefs()
        val card = newCard()
        val r1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val art = IconView(this, Ic.MUSIC, Cine.WHITE, 14)
        bigArt = art
        r1.addView(art, LinearLayout.LayoutParams((56 * dp).toInt(), (56 * dp).toInt()))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * dp).toInt(), 0, (8 * dp).toInt(), 0)
        }
        val title = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        miniText = title
        col.addView(title)
        col.addView(TextView(this).apply {
            text = MusicController.artist().ifEmpty { "Lagu" }
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 13f
            maxLines = 1
        })
        r1.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val bw = Wave(this)
        bigWave = bw
        r1.addView(bw, LinearLayout.LayoutParams((24 * dp).toInt(), (20 * dp).toInt()))
        r1.addView(ic(Ic.ROBOT, Cine.TEAL, 40, 9) { robot.openCard() })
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
        card.addView(r2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (10 * dp).toInt() })

        val r3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val gap = (8 * dp).toInt()
        r3.addView(ic(Ic.CAMERA, Cine.AMBER, 40, 9) { openCamera() }.apply {
            (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, gap, 0)
        })
        r3.addView(ic(Ic.PREV, Cine.WHITE, 50, 12) { MusicController.prev() })
        val play = ic(if (MusicController.isPlaying()) Ic.PAUSE else Ic.PLAY, Cine.WHITE, 62, 14) {
            MusicController.toggle()
        }
        miniPlay = play
        r3.addView(play)
        r3.addView(ic(Ic.NEXT, Cine.WHITE, 50, 12) { MusicController.next() })
        val right: View = when {
            orbit == null -> ic(Ic.APPS, Cine.TEAL, 40, 9) { restoreOrbit() }
            !listenerEnabled() -> ic(Ic.BELL, Cine.PINK, 40, 9) { openNotifAccess() }
            else -> View(this).apply {
                layoutParams = LinearLayout.LayoutParams((40 * dp).toInt(), (40 * dp).toInt())
            }
        }
        (right.layoutParams as LinearLayout.LayoutParams).setMargins(gap, 0, 0, 0)
        r3.addView(right)
        card.addView(r3, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (4 * dp).toInt() })

        cardKind = "music"
        morph(card)
        refreshMini()
        updateBar()
        h.removeCallbacks(tick)
        h.postDelayed(tick, 500)
        scheduleClose()
    }

    private fun updateBar() {
        val d = MusicController.duration()
        val p = MusicController.position()
        barView?.let {
            if (d > 0) it.frac = p.toFloat() / d
            it.invalidate()
        }
        tCur?.text = fmt(p)
        tTot?.text = "-" + fmt((d - p).coerceAtLeast(0))
    }

    private fun refreshMini() {
        val (c1, c2) = pals[MusicController.index % pals.size]
        bigArt?.background = gradient(c1, c2, 14f)
        val playing = MusicController.isPlaying()
        bigWave?.setRunning(playing)
        if (::robot.isInitialized) robot.setMusicPlaying(playing)
        miniText?.text = MusicController.title()
        miniPlay?.icon = if (playing) Ic.PAUSE else Ic.PLAY
    }

    // ---------- kartu notifikasi ----------
    fun showNotification(
        app: String, title: String, text: String, icon: Drawable?,
        pi: PendingIntent?, reply: Notification.Action?
    ) {
        if (!Settings.canDrawOverlays(this) || islandRoot == null) return
        h.removeCallbacks(tick)
        clearBigRefs()
        RobotSound.play(this, "ting")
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
        r1.addView(av, LinearLayout.LayoutParams((46 * dp).toInt(), (46 * dp).toInt()))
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

        if (reply != null) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((14 * dp).toInt(), 0, (4 * dp).toInt(), 0)
                background = rounded(Color.parseColor("#26FFFFFF"), 22f)
            }
            val et = EditText(this).apply {
                hint = "Balas..."
                setHintTextColor(Color.parseColor("#88FFFFFF"))
                setTextColor(Color.WHITE)
                textSize = 14f
                background = null
                setSingleLine(true)
                setPadding(0, (12 * dp).toInt(), (4 * dp).toInt(), (12 * dp).toInt())
            }
            attachInput(et)
            row.addView(et, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(ic(Ic.SEND, Cine.TEAL, 40, 10) { sendReply(reply, et.text.toString()) })
            card.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (10 * dp).toInt() })
        }

        val r2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((58 * dp).toInt(), (6 * dp).toInt(), 0, 0)
        }
        val pink = Color.parseColor("#FF4F9A")
        r2.addView(TextView(this).apply {
            this.text = "BUKA"
            setTextColor(pink)
            textSize = 13f
            setPadding(0, (6 * dp).toInt(), (22 * dp).toInt(), (6 * dp).toInt())
            setOnClickListener { openPi(pi) }
            pressFx()
        })
        r2.addView(TextView(this).apply {
            this.text = "TUTUP"
            setTextColor(pink)
            textSize = 13f
            setPadding(0, (6 * dp).toInt(), (22 * dp).toInt(), (6 * dp).toInt())
            setOnClickListener { collapseIsland() }
            pressFx()
        })
        card.addView(r2)
        cardKind = "notif"
        morph(card)
        scheduleClose()
    }

    private fun sendReply(a: Notification.Action, text: String) {
        if (text.isBlank()) return
        runCatching {
            val inputs = a.remoteInputs ?: return
            val b = Bundle()
            b.putCharSequence(inputs[0].resultKey, text)
            val i = Intent()
            RemoteInput.addResultsToIntent(inputs, i, b)
            a.actionIntent.send(this, 0, i)
        }
        collapseIsland()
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
        h.removeCallbacksAndMessages(null)
        morphAnim?.cancel()
        if (::robot.isInitialized) robot.destroy()
        MusicController.removeListener(listener)
        MusicController.stop()
        if (instance === this) instance = null
        orbitPanel?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        orbitPanel = null
        scrim?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        scrim = null
        dismissView?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        dismissView = null
        orbit?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        orbit = null
        islandRoot?.let {
            it.animate().cancel()
            runCatching { wm.removeView(it) }
        }
        islandRoot = null
        super.onDestroy()
    }
}
