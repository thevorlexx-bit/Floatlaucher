package com.example.floatlauncher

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
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class OverlayService : Service() {
    companion object {
        var instance: OverlayService? = null
    }

    private lateinit var wm: WindowManager
    private var handle: View? = null
    private var panel: View? = null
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
    private var miniPlay: TextView? = null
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
            .setContentText("Gagang kanan: aplikasi, pulau atas: lagu, kamera, notifikasi")
            .setSmallIcon(android.R.drawable.ic_menu_more)
            .build())
        if (Settings.canDrawOverlays(this)) {
            showHandle()
            showIsland()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    // ---------- util ----------
    private fun lp(
        w: Int, hh: Int, outside: Boolean = false,
        grav: Int = Gravity.END or Gravity.CENTER_VERTICAL
    ) = WindowManager.LayoutParams(
        w, hh, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (outside) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0),
        PixelFormat.TRANSLUCENT
    ).apply { gravity = grav }

    private fun lpTop(w: Int, hh: Int, outside: Boolean = false) =
        lp(w, hh, outside, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { y = (8 * dp).toInt() }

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

    // ---------- Panel aplikasi (kanan) ----------
    private fun showHandle() {
        val v = View(this).apply {
            background = rounded(Color.argb(160, 60, 60, 60), 8f)
            setOnClickListener { showPanel() }
        }
        handle = v
        wm.addView(v, lp((14 * dp).toInt(), (120 * dp).toInt()))
    }

    private fun showPanel() {
        if (panel != null) return
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
        }
        val pm = packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(main, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
            .forEach { ri ->
                val size = (48 * dp).toInt()
                val m = (6 * dp).toInt()
                list.addView(ImageView(this).apply {
                    setImageDrawable(ri.loadIcon(pm))
                    setOnClickListener { launch(ri.activityInfo.packageName); hidePanel() }
                }, LinearLayout.LayoutParams(size, size).apply { setMargins(m, m, m, m) })
            }
        val scroll = ScrollView(this).apply {
            background = rounded(Color.argb(235, 30, 30, 30), 12f)
            addView(list)
        }
        val root = object : LinearLayout(this) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_OUTSIDE) hidePanel()
                return super.onTouchEvent(event)
            }
        }.apply { addView(scroll, LinearLayout.LayoutParams(-1, -1)) }
        panel = root
        val ph = (resources.displayMetrics.heightPixels * 0.7).toInt()
        wm.addView(root, lp((68 * dp).toInt(), ph, outside = true))
    }

    private fun hidePanel() {
        panel?.let { wm.removeView(it) }
        panel = null
    }

    private fun launch(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val dm = resources.displayMetrics
        val w = (dm.widthPixels * 0.75).toInt()
        val hh = (dm.heightPixels * 0.55).toInt()
        val l = (dm.widthPixels - w) / 2
        val t = (dm.heightPixels - hh) / 2
        val opts = ActivityOptions.makeBasic().setLaunchBounds(Rect(l, t, l + w, t + hh))
        startActivity(intent, opts.toBundle())
    }

    // ---------- Pulau dinamis: pil kecil ----------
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
        wm.addView(row, lpTop((150 * dp).toInt(), (34 * dp).toInt()))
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

    private fun btn(label: String, size: Float, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
        setOnClickListener { onClick(); scheduleClose() }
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
        islandSmall?.let { wm.removeView(it) }
        islandSmall = null
        smallArt = null
        smallWave = null
        islandBig?.let { wm.removeView(it) }
        islandBig = card
        val w = resources.displayMetrics.widthPixels - (20 * dp).toInt()
        wm.addView(card, lpTop(w, WindowManager.LayoutParams.WRAP_CONTENT, outside = true))
        scheduleClose()
    }

    private fun collapseIsland() {
        h.removeCallbacks(autoClose)
        h.removeCallbacks(tick)
        islandBig?.let { wm.removeView(it) }
        islandBig = null
        clearBigRefs()
        if (islandSmall == null) showIsland()
    }

    // ---------- Kartu musik ----------
    private fun expandMusic() {
        if (islandBig != null) return
        clearBigRefs()
        val card = newCard()
        val r1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val art = TextView(this).apply {
            text = "♪"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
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
        r1.addView(btn("📷", 18f) { openCamera() })
        if (!listenerEnabled()) r1.addView(btn("🔔", 18f) { openNotifAccess() })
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
        r3.addView(btn("◀◀", 24f) { MusicController.prev() })
        val play = btn(if (MusicController.isPlaying()) "❚❚" else "▶", 28f) { MusicController.toggle() }
        miniPlay = play
        r3.addView(play, LinearLayout.LayoutParams(-2, -2).apply {
            setMargins((20 * dp).toInt(), 0, (20 * dp).toInt(), 0)
        })
        r3.addView(btn("▶▶", 24f) { MusicController.next() })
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
        miniPlay?.text = if (playing) "❚❚" else "▶"
    }

    // ---------- Kartu notifikasi ----------
    fun showNotification(app: String, title: String, text: String, icon: Drawable?, pi: PendingIntent?) {
        if (!Settings.canDrawOverlays(this)) return
        clearBigRefs()
        val card = newCard()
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
        r1.addView(btn("↗", 18f) { openPi(pi) })
        card.addView(r1)

        val r2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((56 * dp).toInt(), (6 * dp).toInt(), 0, 0)
        }
        val pink = Color.parseColor("#FF4F9A")
        r2.addView(btn("BALAS", 13f) { openPi(pi) }.apply { setTextColor(pink) })
        r2.addView(btn("TUTUP", 13f) { collapseIsland() }.apply { setTextColor(pink) })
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
        h.removeCallbacks(autoClose)
        h.removeCallbacks(tick)
        MusicController.removeListener(listener)
        MusicController.stop()
        if (instance === this) instance = null
        hidePanel()
        islandBig?.let { wm.removeView(it) }
        islandBig = null
        islandSmall?.let { wm.removeView(it) }
        islandSmall = null
        handle?.let { wm.removeView(it) }
        handle = null
        super.onDestroy()
    }
}
