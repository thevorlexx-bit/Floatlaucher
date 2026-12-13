package com.example.floatlauncher

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.IBinder
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var handle: View? = null
    private var panel: View? = null
    private var musicBubble: View? = null
    private var musicPanel: View? = null
    private var miniText: TextView? = null
    private var miniPlay: TextView? = null
    private val songs = mutableListOf<Uri>()
    private var index = 0
    private var player: MediaPlayer? = null
    private val dp get() = resources.displayMetrics.density

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("float", "Float Launcher", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "float")
            .setContentTitle("Float Launcher aktif")
            .setContentText("Gagang kanan: aplikasi, ikon kiri: lagu")
            .setSmallIcon(android.R.drawable.ic_menu_more)
            .build())
        showHandle()
        showMusicBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "SONGS") {
            val list = intent.getStringArrayListExtra("uris") ?: arrayListOf()
            songs.clear()
            list.forEach { songs.add(Uri.parse(it)) }
            index = 0
            playCurrent()
        }
        return START_STICKY
    }

    private fun lp(
        w: Int, h: Int, outside: Boolean = false,
        grav: Int = Gravity.END or Gravity.CENTER_VERTICAL
    ) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            (if (outside) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0),
        PixelFormat.TRANSLUCENT
    ).apply { gravity = grav }

    private fun rounded(color: Int, r: Float) = GradientDrawable().apply {
        setColor(color); cornerRadius = r * dp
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
        val h = (resources.displayMetrics.heightPixels * 0.7).toInt()
        wm.addView(root, lp((68 * dp).toInt(), h, outside = true))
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
        val h = (dm.heightPixels * 0.55).toInt()
        val l = (dm.widthPixels - w) / 2
        val t = (dm.heightPixels - h) / 2
        val opts = ActivityOptions.makeBasic().setLaunchBounds(Rect(l, t, l + w, t + h))
        startActivity(intent, opts.toBundle())
    }

    // ---------- Pemutar lagu (kiri) ----------
    private val leftCenter = Gravity.START or Gravity.CENTER_VERTICAL

    private fun showMusicBubble() {
        val v = TextView(this).apply {
            text = "♪"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = rounded(Color.argb(210, 30, 30, 30), 22f)
            setOnClickListener { showMusicPanel() }
        }
        musicBubble = v
        wm.addView(v, lp((44 * dp).toInt(), (44 * dp).toInt(), grav = leftCenter))
    }

    private fun ctrl(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 20f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
        setOnClickListener { onClick() }
    }

    private fun showMusicPanel() {
        if (musicPanel != null) return
        musicBubble?.let { wm.removeView(it) }
        musicBubble = null
        val col = object : LinearLayout(this) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_OUTSIDE) hideMusicPanel()
                return super.onTouchEvent(event)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            val p = (10 * dp).toInt()
            setPadding(p, p, p, p)
            background = rounded(Color.argb(235, 30, 30, 30), 14f)
        }
        val title = TextView(this).apply {
            text = currentName()
            setTextColor(Color.WHITE)
            textSize = 14f
            maxLines = 2
            gravity = Gravity.CENTER
        }
        miniText = title
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row.addView(ctrl("◀◀") { prev() })
        val play = ctrl(if (player?.isPlaying == true) "❚❚" else "▶") { toggle() }
        miniPlay = play
        row.addView(play)
        row.addView(ctrl("▶▶") { next() })
        col.addView(title)
        col.addView(row)
        musicPanel = col
        wm.addView(col, lp((220 * dp).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
            outside = true, grav = leftCenter))
    }

    private fun hideMusicPanel() {
        musicPanel?.let { wm.removeView(it) }
        musicPanel = null
        miniText = null
        miniPlay = null
        if (musicBubble == null) showMusicBubble()
    }

    private fun nameOf(uri: Uri): String = runCatching {
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        }
    }.getOrNull() ?: "lagu"

    private fun currentName() =
        if (songs.isEmpty()) "Belum ada lagu.\nPilih lagu di aplikasi." else nameOf(songs[index])

    private fun refreshMini() {
        miniText?.text = currentName()
        miniPlay?.text = if (player?.isPlaying == true) "❚❚" else "▶"
    }

    private fun playCurrent() {
        if (songs.isEmpty()) return
        player?.release()
        player = null
        try {
            player = MediaPlayer().apply {
                setDataSource(this@OverlayService, songs[index])
                setOnCompletionListener { next() }
                prepare()
                start()
            }
        } catch (e: Exception) {
            player?.release()
            player = null
        }
        refreshMini()
    }

    private fun toggle() {
        val p = player
        if (p == null) {
            playCurrent()
            return
        }
        if (p.isPlaying) p.pause() else p.start()
        refreshMini()
    }

    private fun next() {
        if (songs.isEmpty()) return
        index = (index + 1) % songs.size
        playCurrent()
    }

    private fun prev() {
        if (songs.isEmpty()) return
        index = (index - 1 + songs.size) % songs.size
        playCurrent()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        hidePanel()
        musicPanel?.let { wm.removeView(it) }
        musicPanel = null
        musicBubble?.let { wm.removeView(it) }
        musicBubble = null
        handle?.let { wm.removeView(it) }
        handle = null
        super.onDestroy()
    }
}
