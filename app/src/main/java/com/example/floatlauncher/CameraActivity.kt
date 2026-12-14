package com.example.floatlauncher

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.media.ExifInterface
import android.media.Image
import android.media.ImageReader
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Size
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

private class VOpt(val key: String, val label: String, val h: Int, val fps: Int)

class CameraActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private var bgThread: HandlerThread? = null
    private var bg: Handler? = null
    private lateinit var cm: CameraManager
    private lateinit var sp: SharedPreferences

    // ---- views ----
    private lateinit var root: FrameLayout
    private lateinit var tv: TextureView
    private lateinit var box: FrameLayout
    private lateinit var gridView: GridLines
    private lateinit var focusBox: FocusBox
    private lateinit var infoText: TextView
    private lateinit var recText: TextView
    private lateinit var flashIcon: IconView
    private lateinit var stabIcon: IconView
    private lateinit var countdown: TextView
    private lateinit var evLayer: LinearLayout
    private lateinit var evLabel: TextView
    private lateinit var evSeek: SeekBar
    private lateinit var thumb: ImageView
    private lateinit var inner: View
    private lateinit var menuLayer: FrameLayout
    private lateinit var pageLayer: FrameLayout
    private val zoomChips = mutableListOf<TextView>()
    private val zoomVals = floatArrayOf(0.6f, 1f, 2f, 3f, 5f)
    private val modeChips = mutableListOf<TextView>()

    // ---- kamera ----
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var photoReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var recorder: MediaRecorder? = null
    private var previewBuilder: CaptureRequest.Builder? = null
    private var chars: CameraCharacteristics? = null
    private var previewSize: Size? = null
    private var photoSize: Size? = null
    private var curOpt: VOpt? = null
    private var facing = CameraCharacteristics.LENS_FACING_BACK
    private var sensorOrientation = 90
    private var activeRect = Rect(0, 0, 4000, 3000)
    private var useZoomRatio = false
    private var zoom = 1f
    private var zoomMin = 1f
    private var zoomMax = 8f
    private var evMin = 0
    private var evMax = 0
    private var evStep = 0.33f
    private var vOpts: List<VOpt> = emptyList()
    private var recSizes: List<Size> = emptyList()
    private var fpsRanges: List<android.util.Range<Int>> = emptyList()
    private var rawOk = false
    private var hdrOk = false
    private var flashOk = false
    private var mode = 2 // 0 sinematik, 1 video, 2 foto
    private var recording = false
    private var recStart = 0L
    private var recFile: File? = null
    private var lastUri: Uri? = null
    private var lastMime = "image/jpeg"
    private var pendingRaw: Image? = null
    private var pendingResult: TotalCaptureResult? = null
    private var menuOpen = false
    private var pageName = ""
    private var zoomAnim: ValueAnimator? = null

    private val yellow = Color.parseColor("#FFD54A")
    private val density get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    // ---- preferensi ----
    private fun gi(k: String, d: Int) = sp.getInt(k, d)
    private fun gb(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun gs(k: String, d: String) = sp.getString(k, d) ?: d
    private fun pi(k: String, v: Int) { sp.edit().putInt(k, v).apply() }
    private fun pb(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply() }
    private fun ps(k: String, v: String) { sp.edit().putString(k, v).apply() }

    private val allVOpts = listOf(
        VOpt("720p24", "720p HD pada 24 fps", 720, 24), VOpt("720p30", "720p HD pada 30 fps", 720, 30),
        VOpt("720p60", "720p HD pada 60 fps", 720, 60), VOpt("1080p24", "1080p HD pada 24 fps", 1080, 24),
        VOpt("1080p30", "1080p HD pada 30 fps", 1080, 30), VOpt("1080p60", "1080p HD pada 60 fps", 1080, 60),
        VOpt("1440p24", "2K pada 24 fps", 1440, 24), VOpt("1440p30", "2K pada 30 fps", 1440, 30),
        VOpt("2160p24", "4K pada 24 fps", 2160, 24), VOpt("2160p30", "4K pada 30 fps", 2160, 30)
    )

    // =====================================================
    //  tampilan kecil: helper
    // =====================================================
    private fun glassBg(r: Int, color: String = "#CC15181E") = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(r).toFloat()
        setStroke(dp(1), Color.parseColor("#33FFFFFF"))
    }

    private fun txt(t: String, size: Float, bold: Boolean = false, color: Int = Color.WHITE) =
        TextView(this).apply {
            text = t
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun circleBg(c: String) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor(c))
        setStroke(dp(1), Color.parseColor("#33FFFFFF"))
    }

    private inner class GridLines(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#55FFFFFF")
            strokeWidth = 1.5f * density
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            c.drawLine(w / 3, 0f, w / 3, h, p)
            c.drawLine(2 * w / 3, 0f, 2 * w / 3, h, p)
            c.drawLine(0f, h / 3, w, h / 3, p)
            c.drawLine(0f, 2 * h / 3, w, 2 * h / 3, p)
        }
    }

    private inner class FocusBox(ctx: Context) : View(ctx) {
        var label = ""
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * density
            strokeCap = Paint.Cap.ROUND
            color = yellow
        }
        private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = yellow
            textSize = 9f * density
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val l = w * 0.24f
            c.drawLine(0f, 0f, l, 0f, p); c.drawLine(0f, 0f, 0f, l, p)
            c.drawLine(w, 0f, w - l, 0f, p); c.drawLine(w, 0f, w, l, p)
            c.drawLine(0f, h, l, h, p); c.drawLine(0f, h, 0f, h - l, p)
            c.drawLine(w, h, w - l, h, p); c.drawLine(w, h, w, h - l, p)
            c.drawCircle(w / 2, h / 2, 1.6f * density, tp)
            if (label.isNotEmpty()) c.drawText(label, w / 2, h * 0.2f, tp)
        }
    }

    // =====================================================
    //  siklus hidup
    // =====================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cm = getSystemService(CAMERA_SERVICE) as CameraManager
        sp = getSharedPreferences("cam", MODE_PRIVATE)
        mode = gi("mode", 2)
        val sw = resources.displayMetrics.widthPixels
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        // --- pratinjau ---
        tv = TextureView(this)
        box = FrameLayout(this)
        box.addView(tv, FrameLayout.LayoutParams(-1, -1))
        gridView = GridLines(this)
        box.addView(gridView, FrameLayout.LayoutParams(-1, -1))
        focusBox = FocusBox(this).apply { visibility = View.GONE }
        box.addView(focusBox, FrameLayout.LayoutParams(dp(96), dp(96)))
        root.addView(box, FrameLayout.LayoutParams(sw, sw * 4 / 3, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(56)
        })
        val scaleDet = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                zoomAnim?.cancel()
                zoom = (zoom * d.scaleFactor).coerceIn(zoomMin, zoomMax)
                applyLive()
                refreshZoomChips()
                return true
            }
        })
        val tapDet = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                focusAt(e.x, e.y)
                return true
            }
        })
        box.setOnTouchListener { _, e ->
            scaleDet.onTouchEvent(e)
            if (!scaleDet.isInProgress) tapDet.onTouchEvent(e)
            true
        }

        // --- bar atas ---
        val top = FrameLayout(this)
        infoText = txt("", 13f, true).apply {
            setPadding(dp(14), dp(7), dp(14), dp(7))
            background = glassBg(16)
        }
        top.addView(infoText, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
        recText = txt("", 14f, true, Color.parseColor("#FF4B4B")).apply { visibility = View.GONE }
        top.addView(recText, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), 0)
            background = glassBg(20)
        }
        flashIcon = IconView(this, Ic.BOLT, Cine.WHITE, 8).apply {
            setOnClickListener { toggleFlash() }
            pressFx()
        }
        stabIcon = IconView(this, Ic.RING, Cine.AMBER, 8).apply {
            setOnClickListener { toggleStab() }
            pressFx()
        }
        pill.addView(flashIcon, LinearLayout.LayoutParams(dp(38), dp(38)))
        pill.addView(stabIcon, LinearLayout.LayoutParams(dp(38), dp(38)))
        pill.addView(IconView(this, Ic.RATIO, Cine.WHITE, 8).apply {
            setOnClickListener { cycleAspect() }
            pressFx()
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        pill.addView(IconView(this, Ic.GRID, Cine.WHITE, 8).apply {
            setOnClickListener { showMenu(true) }
            pressFx()
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        top.addView(pill, FrameLayout.LayoutParams(-2, dp(40), Gravity.END or Gravity.CENTER_VERTICAL))
        root.addView(top, FrameLayout.LayoutParams(-1, dp(44), Gravity.TOP).apply {
            topMargin = dp(26)
            setMargins(dp(14), dp(26), dp(14), 0)
        })

        countdown = TextView(this).apply {
            textSize = 80f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(countdown, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // --- bagian bawah ---
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.TRANSPARENT, Color.parseColor("#B3000000"))
            )
            setPadding(0, dp(36), 0, dp(14))
        }
        evLayer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), 0, dp(24), dp(6))
            visibility = View.GONE
        }
        evLabel = txt("EV 0.0", 12f, true, yellow)
        evSeek = SeekBar(this)
        evLayer.addView(evLabel, LinearLayout.LayoutParams(dp(64), -2))
        evLayer.addView(evSeek, LinearLayout.LayoutParams(0, -2, 1f))
        bottom.addView(evLayer, LinearLayout.LayoutParams(-1, -2))

        val zrow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        zoomVals.forEach { z ->
            val c = txt("", 13f, true).apply {
                gravity = Gravity.CENTER
                setOnClickListener { smoothZoom(z) }
                pressFx()
            }
            zoomChips.add(c)
            zrow.addView(c, LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        bottom.addView(zrow)

        val srow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val left = FrameLayout(this)
        thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#33FFFFFF"))
                cornerRadius = dp(12).toFloat()
            }
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
            setOnClickListener { openGallery() }
            pressFx()
        }
        left.addView(thumb, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))
        srow.addView(left, LinearLayout.LayoutParams(0, dp(80), 1f))
        val shutter = FrameLayout(this)
        shutter.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(3), Color.WHITE)
            }
        }, FrameLayout.LayoutParams(dp(78), dp(78), Gravity.CENTER))
        inner = View(this)
        shutter.addView(inner, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER))
        shutter.setOnClickListener { onShutter() }
        shutter.pressFx()
        srow.addView(shutter, LinearLayout.LayoutParams(dp(80), dp(80)))
        val right = FrameLayout(this)
        right.addView(IconView(this, Ic.FLIP, Cine.WHITE, 11).apply {
            background = circleBg("#33FFFFFF")
            setOnClickListener { flipCamera() }
            pressFx()
        }, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))
        srow.addView(right, LinearLayout.LayoutParams(0, dp(80), 1f))
        bottom.addView(srow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        val mpill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = glassBg(22)
        }
        listOf("SINEMATIK", "VIDEO", "FOTO").forEachIndexed { i, name ->
            val c = txt(name, 12f, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener { setMode(i) }
                pressFx()
            }
            modeChips.add(c)
            mpill.addView(c)
        }
        bottom.addView(mpill, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
        bottom.addView(View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#88FFFFFF"))
                cornerRadius = dp(2).toFloat()
            }
        }, LinearLayout.LayoutParams(dp(110), dp(4)).apply { topMargin = dp(12) })
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        // --- lapisan menu & halaman ---
        menuLayer = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#88000000"))
            visibility = View.GONE
            setOnClickListener { hideMenu() }
        }
        root.addView(menuLayer, FrameLayout.LayoutParams(-1, -1))
        pageLayer = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#F20B0D11"))
            visibility = View.GONE
            isClickable = true
        }
        root.addView(pageLayer, FrameLayout.LayoutParams(-1, -1))

        setContentView(root)
        refreshUi()
        refreshShutter()

        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                openIfReady()
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }
        if (!hasCamPerm()) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO), 10)
        } else if (!hasAudioPerm()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 11)
        }
    }

    private fun hasCamPerm() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun hasAudioPerm() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (hasCamPerm()) {
            openIfReady()
        } else {
            Toast.makeText(this, "Izin kamera diperlukan", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        val t = HandlerThread("cam")
        t.start()
        bgThread = t
        bg = Handler(t.looper)
        openIfReady()
    }

    override fun onPause() {
        if (recording) stopRecording(false)
        closeCamera()
        bgThread?.quitSafely()
        bgThread = null
        bg = null
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            pageName == "video" -> settingsPage()
            pageName.isNotEmpty() -> closePage()
            menuOpen -> hideMenu()
            else -> super.onBackPressed()
        }
    }

    // =====================================================
    //  UI: status, mode, zoom, shutter
    // =====================================================
    private fun resTag(h: Int) = when (h) {
        2160 -> "4K"
        1440 -> "2K"
        else -> "${h}p"
    }

    private fun refreshUi() {
        flashIcon.setPalette(if (gi("flash", 0) == 1) Cine.AMBER else Cine.WHITE)
        stabIcon.setPalette(if (gb("stab", true)) Cine.AMBER else Cine.WHITE)
        gridView.visibility = if (gb("grid", false)) View.VISIBLE else View.GONE
        modeChips.forEachIndexed { i, c ->
            val sel = i == mode
            c.setTextColor(if (sel) yellow else Color.parseColor("#CCFFFFFF"))
            c.background = if (sel) GradientDrawable().apply {
                setColor(Color.parseColor("#33FFFFFF"))
                cornerRadius = dp(18).toFloat()
            } else null
        }
        infoText.text = when (mode) {
            2 -> {
                val s = photoSize
                val mp = if (s != null) (s.width.toLong() * s.height / 1_000_000L).toInt() else 0
                (if (mp > 0) "${mp}MP" else "FOTO") + (if (gb("raw", false)) " RAW" else "")
            }
            else -> {
                val o = curOpt ?: if (mode == 0) cineOpt() else curV()
                if (o != null) "${resTag(o.h)} ${o.fps}fps" else "VIDEO"
            }
        }
        refreshZoomChips()
    }

    private fun refreshZoomChips() {
        zoomChips.forEachIndexed { i, c ->
            val v = zoomVals[i]
            c.visibility = if (v >= zoomMin - 0.01f && v <= zoomMax + 0.01f) View.VISIBLE else View.GONE
            val sel = abs(zoom - v) < 0.15f
            val name = if (v == 0.6f) "0.6" else v.toInt().toString()
            c.text = if (sel) "$name×" else name
            c.setTextColor(if (sel) yellow else Color.WHITE)
            c.background = if (sel) circleBg("#55000000") else null
        }
    }

    private fun refreshShutter() {
        val d = GradientDrawable().apply {
            setColor(if (mode == 2) Color.WHITE else Color.parseColor("#FF2B2B"))
            if (recording) {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10).toFloat()
            } else {
                shape = GradientDrawable.OVAL
            }
        }
        inner.background = d
        val s = if (recording) 0.5f else 1f
        inner.animate().scaleX(s).scaleY(s).setDuration(260)
            .setInterpolator(OvershootInterpolator(1.6f)).start()
    }

    private fun setMode(m: Int) {
        if (recording || m == mode) return
        mode = m
        pi("mode", m)
        curOpt = null
        refreshUi()
        refreshShutter()
        bg?.post { startSession() }
    }

    private fun smoothZoom(target: Float) {
        val t = target.coerceIn(zoomMin, zoomMax)
        zoomAnim?.cancel()
        zoomAnim = ValueAnimator.ofFloat(zoom, t).apply {
            duration = 320
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                zoom = it.animatedValue as Float
                applyLive()
                if (it.animatedFraction > 0.98f) refreshZoomChips()
            }
            start()
        }
        refreshZoomChips()
    }

    private fun toggleFlash() {
        pi("flash", if (gi("flash", 0) == 1) 0 else 1)
        refreshUi()
        applyLive()
    }

    private fun toggleStab() {
        pb("stab", !gb("stab", true))
        refreshUi()
        applyLive()
    }

    private fun cycleAspect() {
        if (recording || mode != 2) {
            Toast.makeText(this, "Rasio video: 16:9", Toast.LENGTH_SHORT).show()
            return
        }
        pi("aspect", if (gi("aspect", 0) == 0) 1 else 0)
        Toast.makeText(this, if (gi("aspect", 0) == 0) "Rasio 4:3" else "Rasio 16:9", Toast.LENGTH_SHORT).show()
        bg?.post { startSession() }
    }

    private fun flipCamera() {
        if (recording) return
        facing = if (facing == CameraCharacteristics.LENS_FACING_BACK)
            CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        zoom = 1f
        openCam()
    }

    // =====================================================
    //  menu kaca
    // =====================================================
    private fun menuItem(
        label: String, value: String?, ic: Ic?, glyph: String?, active: Boolean, onClick: () -> Unit
    ): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
            setOnClickListener { onClick() }
            pressFx()
        }
        val circle = FrameLayout(this).apply { background = circleBg("#26FFFFFF") }
        if (ic != null) {
            circle.addView(IconView(this, ic, if (active) Cine.AMBER else Cine.WHITE, 13),
                FrameLayout.LayoutParams(dp(54), dp(54)))
        } else {
            circle.addView(txt(glyph ?: "", 15f, true, if (active) yellow else Color.WHITE).apply {
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(dp(54), dp(54)))
        }
        col.addView(circle, LinearLayout.LayoutParams(dp(54), dp(54)))
        col.addView(txt(label, 9.5f, true, if (active) yellow else Color.parseColor("#B3FFFFFF")).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, 0)
        })
        if (value != null) {
            col.addView(txt(value, 9f, false, Color.parseColor("#80FFFFFF")).apply { gravity = Gravity.CENTER })
        }
        return col
    }

    private val qualNames = listOf("Rendah", "Sedang", "Tinggi", "Maks")

    private fun showMenu(animate: Boolean) {
        if (recording) return
        menuOpen = true
        menuLayer.removeAllViews()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(16), dp(14), dp(16))
            background = glassBg(30, "#EE15181E")
            isClickable = true
        }
        fun addRow(vararg items: View) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEach { r.addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
            repeat(3 - items.size) { r.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
            card.addView(r)
        }
        val flashOn = gi("flash", 0) == 1
        addRow(
            menuItem("FLASH", if (flashOn) "Nyala" else "Mati", Ic.BOLT, null, flashOn) {
                toggleFlash(); showMenu(false)
            },
            menuItem("STABILISASI", if (gb("stab", true)) "Nyala" else "Mati", Ic.RING, null, gb("stab", true)) {
                toggleStab(); showMenu(false)
            },
            menuItem("RASIO", if (gi("aspect", 0) == 0) "4:3" else "16:9", Ic.RATIO, null, false) {
                cycleAspect(); showMenu(false)
            }
        )
        addRow(
            menuItem("KUALITAS", qualNames[gi("quality", 3)], Ic.CAMERA, null, true) {
                pi("quality", (gi("quality", 3) + 1) % 4); showMenu(false)
            },
            menuItem("EKSPOSUR", null, null, "±", gi("ev", 0) != 0) {
                hideMenu(); toggleEv()
            },
            menuItem("GARIS", if (gb("grid", false)) "Nyala" else "Mati", Ic.GRID, null, gb("grid", false)) {
                pb("grid", !gb("grid", false)); refreshUi(); showMenu(false)
            }
        )
        val tm = gi("timer", 0)
        addRow(
            menuItem("TIMER", if (tm == 0) "Mati" else "${tm}d", Ic.TIMER, null, tm != 0) {
                pi("timer", when (tm) { 0 -> 3; 3 -> 10; else -> 0 }); showMenu(false)
            },
            menuItem("HDR", if (gb("hdr", false)) "Nyala" else "Mati", null, "HDR", gb("hdr", false)) {
                if (!hdrOk) {
                    Toast.makeText(this, "HDR tidak didukung kamera ini", Toast.LENGTH_SHORT).show()
                } else {
                    pb("hdr", !gb("hdr", false)); applyLive()
                }
                showMenu(false)
            },
            menuItem("SETELAN", null, Ic.APPS, null, false) {
                hideMenu(); settingsPage()
            }
        )
        addRow(menuItem("TENTANG", null, null, "i", false) {
            hideMenu(); aboutPage()
        })
        menuLayer.addView(card, FrameLayout.LayoutParams(dp(312), -2, Gravity.CENTER))
        if (animate) {
            menuLayer.animate().cancel()
            menuLayer.alpha = 0f
            menuLayer.visibility = View.VISIBLE
            menuLayer.animate().alpha(1f).setDuration(200).start()
            card.scaleX = 0.85f
            card.scaleY = 0.85f
            card.animate().scaleX(1f).scaleY(1f).setDuration(380)
                .setInterpolator(OvershootInterpolator(1.3f)).start()
        }
    }

    private fun hideMenu() {
        if (!menuOpen) return
        menuOpen = false
        menuLayer.animate().cancel()
        menuLayer.animate().alpha(0f).setDuration(160)
            .withEndAction { if (!menuOpen) menuLayer.visibility = View.GONE }.start()
    }

    private fun toggleEv() {
        if (evLayer.visibility == View.VISIBLE) {
            evLayer.visibility = View.GONE
            return
        }
        evSeek.max = evMax - evMin
        evSeek.progress = gi("ev", 0) - evMin
        evLabel.text = String.format("EV %+.1f", gi("ev", 0) * evStep)
        evSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = p + evMin
                evLabel.text = String.format("EV %+.1f", v * evStep)
                if (fromUser) {
                    pi("ev", v)
                    applyLive()
                }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        evLayer.visibility = View.VISIBLE
    }

    // =====================================================
    //  halaman: setelan, video, tentang
    // =====================================================
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1A1D24"))
            cornerRadius = dp(20).toFloat()
        }
    }

    private fun sectionLabel(t: String) = txt(t, 13f, false, Color.parseColor("#99FFFFFF")).apply {
        setPadding(dp(8), dp(18), 0, dp(8))
    }

    private fun rowView(title: String, tag: String?, value: String?, sw: Switch?, onClick: (() -> Unit)?): View {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(15), dp(18), dp(15))
            if (onClick != null) {
                setOnClickListener { onClick() }
                pressFx()
            }
        }
        r.addView(txt(title, 15f), LinearLayout.LayoutParams(0, -2, 1f))
        if (tag != null) {
            r.addView(txt(tag, 9f, true, Color.parseColor("#B3FFFFFF")).apply {
                setPadding(dp(7), dp(3), dp(7), dp(3))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#26FFFFFF"))
                    cornerRadius = dp(6).toFloat()
                }
            }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(10), 0) })
        }
        if (value != null) r.addView(txt(value, 14f, false, Color.parseColor("#99FFFFFF")))
        if (sw != null) r.addView(sw)
        return r
    }

    private fun toggleRow(title: String, tag: String?, key: String, def: Boolean, onChange: () -> Unit): View {
        val sw = Switch(this)
        sw.isChecked = gb(key, def)
        sw.setOnCheckedChangeListener { _, c ->
            pb(key, c)
            onChange()
        }
        return rowView(title, tag, null, sw) { sw.toggle() }
    }

    private fun showPage(titleText: String, onBack: () -> Unit, build: (LinearLayout) -> Unit) {
        pageLayer.removeAllViews()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(36), dp(16), dp(20))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bar.addView(IconView(this, Ic.BACK, Cine.WHITE, 8).apply {
            background = circleBg("#26FFFFFF")
            setOnClickListener { onBack() }
            pressFx()
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(txt(titleText, 17f, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(View(this), LinearLayout.LayoutParams(dp(40), 1))
        col.addView(bar)
        val sc = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, dp(24))
        }
        sc.addView(list)
        col.addView(sc, LinearLayout.LayoutParams(-1, 0, 1f))
        build(list)
        pageLayer.addView(col, FrameLayout.LayoutParams(-1, -1))
        if (pageLayer.visibility != View.VISIBLE) {
            pageLayer.animate().cancel()
            pageLayer.alpha = 0f
            pageLayer.visibility = View.VISIBLE
            pageLayer.animate().alpha(1f).setDuration(220).start()
        }
    }

    private fun closePage() {
        pageName = ""
        pageLayer.animate().cancel()
        pageLayer.animate().alpha(0f).setDuration(180)
            .withEndAction { if (pageName.isEmpty()) pageLayer.visibility = View.GONE }.start()
    }

    private fun settingsPage() {
        pageName = "settings"
        showPage("Setelan", { closePage() }) { list ->
            val c1 = card()
            c1.addView(rowView("Rekam Video", null, curV()?.label?.replace(" pada ", " · ") ?: "-", null) {
                videoPage()
            })
            c1.addView(toggleRow("Video efisiensi tinggi", "HEVC", "hevc", false) { restartVideo() })
            c1.addView(toggleRow("Stabilisasi", null, "stab", true) {
                refreshUi(); applyLive()
            })
            c1.addView(toggleRow("Foto resolusi maksimum", "MAX", "maxres", true) { restartPhoto() })
            c1.addView(toggleRow("Gambar RAW", "DNG", "raw", false) { restartPhoto() })
            c1.addView(toggleRow("HDR foto", "HDR", "hdr", false) { applyLive() })
            list.addView(c1)
            list.addView(sectionLabel("Komposisi"))
            val c2 = card()
            c2.addView(toggleRow("Garis bantu (grid)", null, "grid", false) { refreshUi() })
            c2.addView(toggleRow("Cermin kamera depan", null, "mirror", true) {})
            list.addView(c2)
        }
    }

    private fun videoPage() {
        pageName = "video"
        showPage("Rekam Video", { settingsPage() }) { list ->
            val c = card()
            val sel = curV()?.key
            vOpts.forEach { o ->
                c.addView(rowView(o.label, null, if (o.key == sel) "✓" else null, null) {
                    ps("vres", o.key)
                    restartVideo()
                    videoPage()
                })
            }
            if (vOpts.isEmpty()) c.addView(rowView("Tidak ada resolusi yang terdeteksi", null, null, null, null))
            list.addView(c)
        }
    }

    private fun aboutPage() {
        pageName = "about"
        showPage("Tentang", { closePage() }) { list ->
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(10), 0, dp(16))
            }
            head.addView(IconView(this, Ic.CAMERA, Cine.AMBER, 10), LinearLayout.LayoutParams(dp(90), dp(90)))
            head.addView(txt("FloatCam", 22f, true))
            head.addView(txt("Versi 1.0 - kamera Float Launcher", 13f, false, Color.parseColor("#99FFFFFF")))
            list.addView(head)
            list.addView(sectionLabel("Inspeksi perangkat"))
            val c = card()
            hardwareLines().forEach { (k, v) -> c.addView(rowView(k, null, v, null, null)) }
            list.addView(c)
        }
    }

    private fun hardwareLines(): List<Pair<String, String>> {
        val ch = chars ?: return listOf("Kamera" to "belum siap")
        val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val maxMp = map?.getOutputSizes(ImageFormat.JPEG)?.maxOfOrNull { it.width.toLong() * it.height }?.let {
            "${it / 1_000_000L} MP"
        } ?: "-"
        fun yn(b: Boolean) = if (b) "Ya" else "Tidak"
        val ois = has(ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION),
            CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
        val eis = has(ch.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES),
            CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON)
        return listOf(
            "Resolusi foto maks" to maxMp,
            "RAW (DNG)" to yn(rawOk),
            "HDR bawaan" to yn(hdrOk),
            "Stabilisasi optik (OIS)" to yn(ois),
            "Stabilisasi video (EIS)" to yn(eis),
            "Flash" to yn(flashOk),
            "Zoom" to String.format("%.1f× - %.1f×", zoomMin, zoomMax),
            "Resolusi video" to (if (vOpts.isEmpty()) "-" else resTag(vOpts.maxOf { it.h }) + " maks")
        )
    }

    private fun restartPhoto() { if (mode == 2) bg?.post { startSession() } }
    private fun restartVideo() { if (mode != 2) bg?.post { startSession() } }

    // =====================================================
    //  kamera: buka & sesi
    // =====================================================
    private fun has(arr: IntArray?, v: Int) = arr != null && arr.contains(v)
    private fun area(s: Size) = s.width.toLong() * s.height

    private fun openIfReady() {
        if (hasCamPerm() && tv.isAvailable && bg != null) openCam()
    }

    @SuppressLint("MissingPermission")
    private fun openCam() {
        val handler = bg ?: return
        if (!hasCamPerm()) return
        closeCamera()
        try {
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == facing
            } ?: cm.cameraIdList.firstOrNull() ?: return
            val ch = cm.getCameraCharacteristics(id)
            chars = ch
            sensorOrientation = ch.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            activeRect = ch.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: Rect(0, 0, 4000, 3000)
            flashOk = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            hdrOk = has(ch.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES),
                CameraMetadata.CONTROL_SCENE_MODE_HDR)
            rawOk = has(ch.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES),
                CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW)
            useZoomRatio = false
            zoomMin = 1f
            zoomMax = minOf(ch.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f, 10f)
            if (Build.VERSION.SDK_INT >= 30) {
                val zr = ch.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                if (zr != null) {
                    useZoomRatio = true
                    zoomMin = zr.lower
                    zoomMax = minOf(zr.upper, 10f)
                }
            }
            zoom = zoom.coerceIn(zoomMin, zoomMax)
            val er = ch.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            evMin = er?.lower ?: 0
            evMax = er?.upper ?: 0
            evStep = ch.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0.33f
            val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
            recSizes = map.getOutputSizes(MediaRecorder::class.java)?.toList() ?: emptyList()
            fpsRanges = ch.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList()
                ?: emptyList()
            vOpts = allVOpts.filter { o ->
                videoSizeFor(o.h) != null && fpsRanges.any { it.lower <= o.fps && it.upper >= o.fps }
            }
            runOnUiThread {
                tv.scaleX = if (facing == CameraCharacteristics.LENS_FACING_FRONT) -1f else 1f
                refreshUi()
            }
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    camera = device
                    startSession()
                }
                override fun onDisconnected(device: CameraDevice) {
                    device.close()
                    camera = null
                }
                override fun onError(device: CameraDevice, error: Int) {
                    device.close()
                    camera = null
                }
            }, handler)
        } catch (e: Exception) {
            runOnUiThread { Toast.makeText(this, "Kamera gagal dibuka", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun videoSizeFor(h: Int): Size? = recSizes.filter {
        it.height == h && abs(it.width.toFloat() / it.height - 16f / 9f) < 0.03f
    }.maxByOrNull { it.width }

    private fun curV(): VOpt? =
        vOpts.firstOrNull { it.key == gs("vres", "1080p30") }
            ?: vOpts.firstOrNull { it.key == "1080p30" } ?: vOpts.firstOrNull()

    private fun cineOpt(): VOpt? =
        vOpts.filter { it.fps == 24 }.maxByOrNull { it.h } ?: curV()

    private fun fpsRangeFor(fps: Int): android.util.Range<Int>? =
        fpsRanges.firstOrNull { it.lower == fps && it.upper == fps }
            ?: fpsRanges.filter { it.upper == fps }.maxByOrNull { it.lower }
            ?: fpsRanges.firstOrNull { it.lower <= fps && it.upper >= fps }

    private fun pickPhotoSize(map: android.hardware.camera2.params.StreamConfigurationMap): Size? {
        val jpegs = map.getOutputSizes(ImageFormat.JPEG)?.toList() ?: return null
        val target = if (gi("aspect", 0) == 0) 4f / 3f else 16f / 9f
        val same = jpegs.filter { abs(it.width.toFloat() / it.height - target) < 0.02f }
        val pool = if (same.isNotEmpty()) same else jpegs
        return if (gb("maxres", true)) {
            pool.maxByOrNull { area(it) }
        } else {
            pool.filter { area(it) <= 12_500_000L }.maxByOrNull { area(it) } ?: pool.minByOrNull { area(it) }
        }
    }

    private fun pickPreview(map: android.hardware.camera2.params.StreamConfigurationMap, ratio: Float): Size {
        val prevs = map.getOutputSizes(SurfaceTexture::class.java)?.toList() ?: emptyList()
        return prevs.filter { it.width <= 1920 && abs(it.width.toFloat() / it.height - ratio) < 0.03f }
            .maxByOrNull { area(it) }
            ?: prevs.filter { it.width <= 1920 }.maxByOrNull { area(it) }
            ?: prevs.first()
    }

    private fun layoutPreview(prev: Size) {
        val sw = resources.displayMetrics.widthPixels
        val bh = sw * prev.width / prev.height
        val lp = box.layoutParams as FrameLayout.LayoutParams
        lp.width = sw
        lp.height = bh
        lp.topMargin = if (prev.width.toFloat() / prev.height > 1.6f) 0 else dp(56)
        box.layoutParams = lp
    }

    private fun startSession() {
        val dev = camera ?: return
        val tex = tv.surfaceTexture ?: return
        val handler = bg ?: return
        val ch = chars ?: return
        val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
        runCatching { session?.close() }
        session = null
        runCatching { photoReader?.close() }
        photoReader = null
        runCatching { rawReader?.close() }
        rawReader = null
        runCatching { pendingRaw?.close() }
        pendingRaw = null
        pendingResult = null
        releaseRecorder()
        try {
            val prev: Size
            if (mode == 2) {
                val cap = pickPhotoSize(map) ?: return
                photoSize = cap
                prev = pickPreview(map, cap.width.toFloat() / cap.height)
                photoReader = ImageReader.newInstance(cap.width, cap.height, ImageFormat.JPEG, 2).also { r ->
                    r.setOnImageAvailableListener({ rd ->
                        val img = rd.acquireLatestImage()
                        if (img != null) {
                            val buf = img.planes[0].buffer
                            val bytes = ByteArray(buf.remaining())
                            buf.get(bytes)
                            img.close()
                            saveShot(bytes)
                        }
                    }, handler)
                }
                if (gb("raw", false) && rawOk) {
                    val rs = map.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { area(it) }
                    if (rs != null) {
                        rawReader = ImageReader.newInstance(rs.width, rs.height, ImageFormat.RAW_SENSOR, 2).also { r ->
                            r.setOnImageAvailableListener({ rd ->
                                val img = rd.acquireLatestImage()
                                if (img != null) {
                                    pendingRaw = img
                                    tryDng()
                                }
                            }, handler)
                        }
                    }
                }
            } else {
                val opt = (if (mode == 0) cineOpt() else curV()) ?: run {
                    runOnUiThread {
                        Toast.makeText(this, "Video tidak didukung kamera ini", Toast.LENGTH_SHORT).show()
                    }
                    return
                }
                curOpt = opt
                val vs = videoSizeFor(opt.h) ?: return
                prev = pickPreview(map, vs.width.toFloat() / vs.height)
                recorder = prepareRecorder(vs, opt)
            }
            previewSize = prev
            runOnUiThread {
                layoutPreview(prev)
                refreshUi()
            }
            tex.setDefaultBufferSize(prev.width, prev.height)
            val ps = Surface(tex)
            val surfaces = ArrayList<Surface>()
            surfaces.add(ps)
            photoReader?.let { surfaces.add(it.surface) }
            rawReader?.let { surfaces.add(it.surface) }
            recorder?.let { surfaces.add(it.surface) }
            val b = dev.createCaptureRequest(
                if (mode == 2) CameraDevice.TEMPLATE_PREVIEW else CameraDevice.TEMPLATE_RECORD)
            b.addTarget(ps)
            recorder?.let { b.addTarget(it.surface) }
            previewBuilder = b
            applyCommon(b, false)
            dev.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s
                    runCatching { s.setRepeatingRequest(b.build(), null, handler) }
                }
                override fun onConfigureFailed(s: CameraCaptureSession) {
                    if (rawReader != null) {
                        pb("raw", false)
                        runOnUiThread {
                            Toast.makeText(this@CameraActivity, "RAW tidak didukung, dimatikan", Toast.LENGTH_SHORT).show()
                        }
                        handler.post { startSession() }
                    }
                }
            }, handler)
        } catch (e: Exception) {
            runOnUiThread { Toast.makeText(this, "Sesi kamera gagal", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun closeCamera() {
        runCatching { session?.close() }
        session = null
        runCatching { camera?.close() }
        camera = null
        runCatching { photoReader?.close() }
        photoReader = null
        runCatching { rawReader?.close() }
        rawReader = null
        runCatching { pendingRaw?.close() }
        pendingRaw = null
        releaseRecorder()
    }

    private fun releaseRecorder() {
        recorder?.let {
            runCatching { it.reset() }
            runCatching { it.release() }
        }
        recorder = null
    }

    // =====================================================
    //  parameter permintaan: kualitas, zoom, dll
    // =====================================================
    private fun applyZoom(b: CaptureRequest.Builder) {
        if (Build.VERSION.SDK_INT >= 30 && useZoomRatio) {
            b.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom.coerceIn(zoomMin, zoomMax))
        } else {
            val z = zoom.coerceIn(1f, zoomMax)
            val a = activeRect
            val w = (a.width() / z).toInt()
            val h = (a.height() / z).toInt()
            val l = a.left + (a.width() - w) / 2
            val t = a.top + (a.height() - h) / 2
            b.set(CaptureRequest.SCALER_CROP_REGION, Rect(l, t, l + w, t + h))
        }
    }

    private fun applyLive() {
        val b = previewBuilder ?: return
        val s = session ?: return
        applyCommon(b, false)
        runCatching { s.setRepeatingRequest(b.build(), null, bg) }
    }

    private fun applyCommon(b: CaptureRequest.Builder, still: Boolean) {
        val c = chars ?: return
        val af = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
        val wantAf = if (still || mode == 2) CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
        else CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
        if (has(af, wantAf)) b.set(CaptureRequest.CONTROL_AF_MODE, wantAf)
        if (gb("hdr", false) && hdrOk && mode == 2) {
            b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_USE_SCENE_MODE)
            b.set(CaptureRequest.CONTROL_SCENE_MODE, CameraMetadata.CONTROL_SCENE_MODE_HDR)
        }
        b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, gi("ev", 0).coerceIn(evMin, evMax))
        applyZoom(b)
        val ois = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
        if (gb("stab", true) && has(ois, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)) {
            b.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
        }
        if (!still) {
            val vs = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            if (mode != 2 && gb("stab", true) &&
                has(vs, CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON)
            ) {
                b.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON)
            }
            if (mode != 2) {
                curOpt?.let { o -> fpsRangeFor(o.fps)?.let { b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) } }
                if (flashOk && gi("flash", 0) == 1) b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)
            }
        } else {
            if (flashOk && gi("flash", 0) == 1) {
                b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
            }
            if (has(c.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES),
                    CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY)) {
                b.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY)
            }
            if (has(c.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES), CameraMetadata.EDGE_MODE_HIGH_QUALITY)) {
                b.set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_HIGH_QUALITY)
            }
            if (has(c.get(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES),
                    CameraMetadata.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)) {
                b.set(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
                    CameraMetadata.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)
            }
            if (has(c.get(CameraCharacteristics.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES),
                    CameraMetadata.HOT_PIXEL_MODE_HIGH_QUALITY)) {
                b.set(CaptureRequest.HOT_PIXEL_MODE, CameraMetadata.HOT_PIXEL_MODE_HIGH_QUALITY)
            }
            if (has(c.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES),
                    CameraMetadata.TONEMAP_MODE_HIGH_QUALITY)) {
                b.set(CaptureRequest.TONEMAP_MODE, CameraMetadata.TONEMAP_MODE_HIGH_QUALITY)
            }
            if (has(c.get(CameraCharacteristics.SHADING_AVAILABLE_MODES), CameraMetadata.SHADING_MODE_HIGH_QUALITY)) {
                b.set(CaptureRequest.SHADING_MODE, CameraMetadata.SHADING_MODE_HIGH_QUALITY)
            }
        }
    }

    // =====================================================
    //  fokus (ketuk)
    // =====================================================
    private fun focusAt(x: Float, y: Float) {
        focusBox.label = if (mode == 0) "• TRACKING" else ""
        focusBox.translationX = x - dp(48)
        focusBox.translationY = y - dp(48)
        focusBox.alpha = 0f
        focusBox.scaleX = 1.5f
        focusBox.scaleY = 1.5f
        focusBox.visibility = View.VISIBLE
        focusBox.invalidate()
        focusBox.animate().cancel()
        focusBox.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260)
            .setInterpolator(OvershootInterpolator(1.4f)).withEndAction {
                focusBox.animate().alpha(0f).setStartDelay(if (mode == 0) 2600 else 1100).setDuration(300)
                    .withEndAction { focusBox.visibility = View.GONE }.start()
            }.start()
        val b = previewBuilder ?: return
        val s = session ?: return
        val a = activeRect
        val w = box.width.toFloat().coerceAtLeast(1f)
        val h = box.height.toFloat().coerceAtLeast(1f)
        val nx = if (facing == CameraCharacteristics.LENS_FACING_FRONT) 1f - x / w else x / w
        val ny = y / h
        val sx: Int
        val sy: Int
        if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
            sx = a.left + ((1f - ny) * a.width()).toInt()
            sy = a.top + (nx * a.height()).toInt()
        } else {
            sx = a.left + (ny * a.width()).toInt()
            sy = a.top + ((1f - nx) * a.height()).toInt()
        }
        val half = (minOf(a.width(), a.height()) * 0.08f).toInt()
        val rect = MeteringRectangle(
            (sx - half).coerceIn(a.left, a.right - 2 * half), (sy - half).coerceIn(a.top, a.bottom - 2 * half),
            2 * half, 2 * half, 1000
        )
        runCatching {
            b.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(rect))
            b.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(rect))
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
            s.capture(b.build(), null, bg)
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
            s.setRepeatingRequest(b.build(), null, bg)
        }
    }

    // =====================================================
    //  foto
    // =====================================================
    private fun onShutter() {
        if (menuOpen || pageName.isNotEmpty()) return
        if (mode == 2) startShot() else toggleRecord()
    }

    private fun startShot() {
        val t = gi("timer", 0)
        if (t == 0) {
            capture()
            return
        }
        var left = t
        countdown.visibility = View.VISIBLE
        val step = object : Runnable {
            override fun run() {
                if (left > 0) {
                    countdown.text = left.toString()
                    countdown.scaleX = 1.4f
                    countdown.scaleY = 1.4f
                    countdown.animate().scaleX(1f).scaleY(1f).setDuration(400).start()
                    left--
                    ui.postDelayed(this, 1000)
                } else {
                    countdown.visibility = View.GONE
                    capture()
                }
            }
        }
        ui.post(step)
    }

    private fun capture() {
        val dev = camera ?: return
        val s = session ?: return
        val r = photoReader ?: return
        runCatching {
            val b = dev.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            b.addTarget(r.surface)
            rawReader?.let { b.addTarget(it.surface) }
            applyCommon(b, true)
            b.set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation)
            val q = when (gi("quality", 3)) { 0 -> 55; 1 -> 80; 2 -> 95; else -> 100 }
            b.set(CaptureRequest.JPEG_QUALITY, q.toByte())
            val cb = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult
                ) {
                    if (rawReader != null) {
                        pendingResult = result
                        tryDng()
                    }
                }
            }
            s.capture(b.build(), cb, bg)
        }
        flashShutter()
    }

    private fun flashShutter() {
        box.animate().cancel()
        box.alpha = 0.3f
        box.animate().alpha(1f).setDuration(220).start()
    }

    private fun exifRot(bytes: ByteArray): Int = runCatching {
        when (ExifInterface(ByteArrayInputStream(bytes))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)

    private fun saveShot(bytes: ByteArray) {
        Thread {
            try {
                var data = bytes
                val front = facing == CameraCharacteristics.LENS_FACING_FRONT
                if (front && gb("mirror", true)) {
                    var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) {
                        val m = Matrix()
                        val rot = exifRot(bytes)
                        if (rot != 0) m.postRotate(rot.toFloat())
                        m.postScale(-1f, 1f)
                        bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                        val out = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 100, out)
                        data = out.toByteArray()
                    }
                }
                val name = "FLOAT_${System.currentTimeMillis()}.jpg"
                var uri: Uri? = null
                runCatching {
                    val v = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FloatCamera")
                    }
                    val u = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
                    if (u != null) {
                        contentResolver.openOutputStream(u)?.use { it.write(data) }
                        uri = u
                    }
                }
                if (uri == null) {
                    val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                    if (dir != null) {
                        val f = File(dir, name)
                        FileOutputStream(f).use { it.write(data) }
                        uri = Uri.fromFile(f)
                    }
                }
                val saved = uri
                val o = BitmapFactory.Options().apply { inSampleSize = 16 }
                var tb = BitmapFactory.decodeByteArray(data, 0, data.size, o)
                if (tb != null && !(front && gb("mirror", true))) {
                    val rot = exifRot(data)
                    if (rot != 0) {
                        val m = Matrix()
                        m.postRotate(rot.toFloat())
                        tb = Bitmap.createBitmap(tb, 0, 0, tb.width, tb.height, m, true)
                    }
                }
                val thumbBmp = tb
                runOnUiThread {
                    lastUri = saved
                    lastMime = "image/jpeg"
                    if (thumbBmp != null) thumb.setImageBitmap(thumbBmp)
                    Toast.makeText(this,
                        if (saved != null) "Foto tersimpan di Galeri (FloatCamera)" else "Gagal menyimpan foto",
                        Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Gagal menyimpan foto", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    @Synchronized
    private fun tryDng() {
        val img = pendingRaw
        val res = pendingResult
        val ch = chars
        if (img == null || res == null || ch == null) return
        pendingRaw = null
        pendingResult = null
        val orient = when (sensorOrientation) {
            90 -> ExifInterface.ORIENTATION_ROTATE_90
            180 -> ExifInterface.ORIENTATION_ROTATE_180
            270 -> ExifInterface.ORIENTATION_ROTATE_270
            else -> ExifInterface.ORIENTATION_NORMAL
        }
        Thread {
            try {
                val dng = DngCreator(ch, res)
                dng.setOrientation(orient)
                val v = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "FLOAT_${System.currentTimeMillis()}.dng")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FloatCamera")
                }
                val u = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
                if (u != null) contentResolver.openOutputStream(u)?.use { dng.writeImage(it, img) }
                dng.close()
            } catch (e: Exception) {
                // abaikan
            } finally {
                runCatching { img.close() }
            }
        }.start()
    }

    private fun openGallery() {
        val u = lastUri ?: return
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, lastMime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }

    // =====================================================
    //  video
    // =====================================================
    private fun bitrate(o: VOpt): Int {
        val base = when {
            o.h >= 2160 -> 60_000_000
            o.h >= 1440 -> 40_000_000
            o.h >= 1080 -> 20_000_000
            else -> 10_000_000
        }
        val k = if (o.fps >= 60) 1.6 else 1.0
        val hevc = if (gb("hevc", false)) 0.6 else 1.0
        return (base * k * hevc).toInt()
    }

    private fun prepareRecorder(size: Size, opt: VOpt): MediaRecorder {
        val f = File(cacheDir, "rec_${System.currentTimeMillis()}.mp4")
        recFile = f
        fun build(hevc: Boolean): MediaRecorder {
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
            val audio = hasAudioPerm()
            if (audio) r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setOutputFile(f.absolutePath)
            r.setVideoEncodingBitRate(bitrate(opt))
            r.setVideoFrameRate(opt.fps)
            r.setVideoSize(size.width, size.height)
            r.setVideoEncoder(if (hevc) MediaRecorder.VideoEncoder.HEVC else MediaRecorder.VideoEncoder.H264)
            if (audio) {
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(192_000)
                r.setAudioSamplingRate(48_000)
            }
            r.setOrientationHint(sensorOrientation)
            r.prepare()
            return r
        }
        return try {
            build(gb("hevc", false))
        } catch (e: Exception) {
            build(false)
        }
    }

    private val recTick = object : Runnable {
        override fun run() {
            val s = ((SystemClock.elapsedRealtime() - recStart) / 1000).toInt()
            recText.text = String.format("● %02d:%02d", s / 60, s % 60)
            ui.postDelayed(this, 500)
        }
    }

    private fun toggleRecord() {
        if (!recording) {
            val r = recorder ?: return
            try {
                r.start()
                recording = true
                recStart = SystemClock.elapsedRealtime()
                recText.visibility = View.VISIBLE
                infoText.visibility = View.INVISIBLE
                ui.post(recTick)
                refreshShutter()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal mulai merekam", Toast.LENGTH_SHORT).show()
                bg?.post { startSession() }
            }
        } else {
            stopRecording(true)
        }
    }

    private fun stopRecording(restart: Boolean) {
        recording = false
        ui.removeCallbacks(recTick)
        recText.visibility = View.GONE
        infoText.visibility = View.VISIBLE
        val f = recFile
        recorder?.let {
            runCatching { it.stop() }
            runCatching { it.reset() }
            runCatching { it.release() }
        }
        recorder = null
        refreshShutter()
        if (f != null && f.exists() && f.length() > 0) saveVideo(f)
        if (restart) bg?.post { startSession() }
    }

    private fun saveVideo(f: File) {
        Thread {
            var uri: Uri? = null
            runCatching {
                val v = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "FLOAT_${System.currentTimeMillis()}.mp4")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/FloatCamera")
                }
                val u = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)
                if (u != null) {
                    contentResolver.openOutputStream(u)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                    uri = u
                }
            }
            if (uri == null) {
                val dir = getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                if (dir != null) {
                    runCatching {
                        val dest = File(dir, f.name)
                        f.copyTo(dest, true)
                        uri = Uri.fromFile(dest)
                    }
                }
            }
            f.delete()
            val saved = uri
            runOnUiThread {
                if (saved != null) {
                    lastUri = saved
                    lastMime = "video/mp4"
                }
                Toast.makeText(this,
                    if (saved != null) "Video tersimpan di Galeri (FloatCamera)" else "Gagal menyimpan video",
                    Toast.LENGTH_SHORT).show()
            }
        }.start()
    }
}
