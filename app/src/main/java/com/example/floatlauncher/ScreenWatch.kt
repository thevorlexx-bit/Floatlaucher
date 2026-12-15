package com.example.floatlauncher

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Base64
import java.io.ByteArrayOutputStream

/** Activity transparan untuk meminta izin rekam layar. */
class ProjectionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), 77)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 77 && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, ScreenWatchService::class.java)
                .putExtra("code", resultCode)
                .putExtra("data", data)
            startForegroundService(i)
        } else {
            RobotController.instance?.say("Yah, nggak jadi nonton bareng.", Mood.SEDIH)
        }
        finish()
    }
}

/** Mengambil tangkapan layar kecil secara berkala dan meminta Robi berkomentar. */
class ScreenWatchService : Service() {
    companion object {
        @Volatile
        var running = false
        const val STOP = "STOP_WATCH"
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private val h = Handler(Looper.getMainLooper())
    private var w = 0
    private var hgt = 0
    private var lastHash = 0L
    private var hasHash = false
    private var lastAt = 0L
    private var startedAt = 0L

    private val loop = object : Runnable {
        override fun run() {
            capture()
            h.postDelayed(this, 20_000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("robi_watch", "Nonton bareng Robi", NotificationManager.IMPORTANCE_LOW)
        )
        val stop = PendingIntent.getService(
            this, 5, Intent(this, ScreenWatchService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, "robi_watch")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Robi sedang melihat layarmu")
            .setContentText("Ketuk Berhenti kapan saja.")
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel, "Berhenti", stop
                ).build()
            )
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(2, n)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val code = intent?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra("data", Intent::class.java)
        } else {
            intent?.getParcelableExtra("data")
        }
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startFg()
        try {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(code, data)
            projection = mp
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    h.post { stopSelf() }
                }
            }, h)
            val dm = resources.displayMetrics
            w = 540
            hgt = (dm.heightPixels * 540f / dm.widthPixels).toInt()
            val r = ImageReader.newInstance(w, hgt, PixelFormat.RGBA_8888, 2)
            reader = r
            display = mp.createVirtualDisplay(
                "robi", w, hgt, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, h
            )
            running = true
            startedAt = System.currentTimeMillis()
            h.postDelayed(loop, 6000L)
            RobotController.instance?.say("Yuk nonton bareng! Aku ikut lihat ya.", Mood.SENANG)
        } catch (e: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun avgHash(b: Bitmap): Long {
        val s = Bitmap.createScaledBitmap(b, 8, 8, true)
        val g = IntArray(64)
        var sum = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val px = s.getPixel(x, y)
                val gray = (((px shr 16) and 0xFF) * 30 + ((px shr 8) and 0xFF) * 59 + (px and 0xFF) * 11) / 100
                g[y * 8 + x] = gray
                sum += gray
            }
        }
        val mean = sum / 64
        var hash = 0L
        for (i in 0 until 64) if (g[i] > mean) hash = hash or (1L shl i)
        return hash
    }

    private fun capture() {
        val now = System.currentTimeMillis()
        if (now - startedAt > 60 * 60_000L) {
            RobotController.instance?.say("Kita sudah nonton sejam, aku istirahat melihat dulu ya.", Mood.NGANTUK)
            stopSelf()
            return
        }
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (!pm.isInteractive) return
        val img = runCatching { reader?.acquireLatestImage() }.getOrNull() ?: return
        var bmp: Bitmap? = null
        try {
            val plane = img.planes[0]
            val rowPad = plane.rowStride - plane.pixelStride * w
            val full = Bitmap.createBitmap(w + rowPad / plane.pixelStride, hgt, Bitmap.Config.ARGB_8888)
            full.copyPixelsFromBuffer(plane.buffer)
            bmp = Bitmap.createBitmap(full, 0, 0, w, hgt)
        } catch (e: Exception) {
            bmp = null
        } finally {
            img.close()
        }
        val b = bmp ?: return
        val hash = avgHash(b)
        if (hasHash && java.lang.Long.bitCount(lastHash xor hash) < 6) return
        lastHash = hash
        hasHash = true
        if (now - lastAt < 40_000L) return
        lastAt = now
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, 60, out)
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        Brain.watchScreen(this, b64) { r -> RobotController.instance?.onScreenComment(r) }
    }

    override fun onDestroy() {
        running = false
        h.removeCallbacksAndMessages(null)
        runCatching { display?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        RobotController.instance?.onScreenStopped()
        super.onDestroy()
    }
}
