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
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var handle: View? = null
    private var panel: View? = null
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
            .setContentText("Ketuk gagang di sisi kanan layar")
            .setSmallIcon(android.R.drawable.ic_menu_more)
            .build())
        showHandle()
    }

    private fun lp(w: Int, h: Int, outside: Boolean = false) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            (if (outside) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0),
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }

    private fun rounded(color: Int, r: Float) = GradientDrawable().apply {
        setColor(color); cornerRadius = r * dp
    }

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

    override fun onDestroy() {
        hidePanel()
        handle?.let { wm.removeView(it) }
        handle = null
        super.onDestroy()
    }
}
