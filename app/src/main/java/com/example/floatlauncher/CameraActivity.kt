package com.example.floatlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ExifInterface
import android.media.ImageReader
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

class CameraActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private var bgThread: HandlerThread? = null
    private var bg: Handler? = null
    private lateinit var cm: CameraManager
    private lateinit var tv: TextureView
    private lateinit var box: FrameLayout
    private lateinit var barTop: View
    private lateinit var barBottom: View
    private lateinit var info: TextView
    private lateinit var countdown: TextView
    private lateinit var flashBtn: TextView
    private lateinit var timerBtn: TextView
    private val modeChips = mutableListOf<TextView>()
    private val qualChips = mutableListOf<TextView>()

    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSize: Size? = null
    private var facing = CameraCharacteristics.LENS_FACING_BACK
    private var sensorOrientation = 90
    private var mode = 0
    private var qualityIdx = 2
    private var flashOn = false
    private var timerSec = 0
    private val modes = listOf("FOTO", "HD", "SINEMATIK", "HITAM PUTIH")
    private val quals = listOf("Rendah" to 50, "Sedang" to 80, "Tinggi" to 95)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun txt(t: String, size: Float, onClick: (() -> Unit)? = null) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(8), dp(12), dp(8))
        onClick?.let { f -> setOnClickListener { f() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cm = getSystemService(CAMERA_SERVICE) as CameraManager
        val sw = resources.displayMetrics.widthPixels
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        tv = TextureView(this)
        box = FrameLayout(this)
        box.addView(tv, FrameLayout.LayoutParams(-1, -1))
        barTop = View(this).apply { setBackgroundColor(Color.BLACK) }
        barBottom = View(this).apply { setBackgroundColor(Color.BLACK) }
        box.addView(barTop, FrameLayout.LayoutParams(-1, 0, Gravity.TOP))
        box.addView(barBottom, FrameLayout.LayoutParams(-1, 0, Gravity.BOTTOM))
        root.addView(box, FrameLayout.LayoutParams(sw, sw * 4 / 3, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(70)
        })

        // bar atas
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
        }
        top.addView(txt("✕", 22f) { finish() })
        info = txt("Foto", 14f).apply { alpha = 0.8f }
        top.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        timerBtn = txt("⏱ Mati", 14f) {
            timerSec = when (timerSec) { 0 -> 3; 3 -> 10; else -> 0 }
            refreshUi()
        }
        top.addView(timerBtn)
        flashBtn = txt("⚡ Mati", 14f) {
            flashOn = !flashOn
            refreshUi()
        }
        top.addView(flashBtn)
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(24) })

        countdown = TextView(this).apply {
            textSize = 80f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(countdown, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // bar bawah
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val qrow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        quals.forEachIndexed { i, q ->
            val c = txt(q.first, 13f) { qualityIdx = i; refreshUi() }
            qualChips.add(c)
            qrow.addView(c)
        }
        bottom.addView(qrow)
        val mrow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        modes.forEachIndexed { i, m ->
            val c = txt(m, 13f) { mode = i; refreshUi(); openCam() }
            modeChips.add(c)
            mrow.addView(c)
        }
        bottom.addView(mrow)
        val srow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        srow.addView(txt("⟲", 28f) {
            facing = if (facing == CameraCharacteristics.LENS_FACING_BACK)
                CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
            openCam()
        }, LinearLayout.LayoutParams(dp(80), -2))
        val shutter = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(dp(4), Color.parseColor("#66FFFFFF"))
            }
            setOnClickListener { startShot() }
        }
        srow.addView(shutter, LinearLayout.LayoutParams(dp(76), dp(76)).apply {
            setMargins(dp(24), dp(8), dp(24), dp(8))
        })
        srow.addView(View(this), LinearLayout.LayoutParams(dp(80), 1))
        bottom.addView(srow)
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(20) })

        setContentView(root)
        refreshUi()

        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                openIfReady()
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }
        if (!hasPerm()) requestPermissions(arrayOf(Manifest.permission.CAMERA), 10)
    }

    private fun hasPerm() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (hasPerm()) {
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
        closeCamera()
        bgThread?.quitSafely()
        bgThread = null
        bg = null
        super.onPause()
    }

    private fun refreshUi() {
        val yellow = Color.parseColor("#FFD54A")
        modeChips.forEachIndexed { i, c -> c.setTextColor(if (i == mode) yellow else Color.WHITE) }
        qualChips.forEachIndexed { i, c -> c.setTextColor(if (i == qualityIdx) yellow else Color.WHITE) }
        flashBtn.text = if (flashOn) "⚡ Nyala" else "⚡ Mati"
        timerBtn.text = if (timerSec == 0) "⏱ Mati" else "⏱ ${timerSec}d"
        info.text = when (mode) {
            0 -> "Foto"
            1 -> "HD - resolusi maksimum"
            2 -> "Sinematik 21:9"
            else -> "Hitam putih"
        }
    }

    private fun openIfReady() {
        if (hasPerm() && tv.isAvailable && bg != null) openCam()
    }

    @SuppressLint("MissingPermission")
    private fun openCam() {
        val handler = bg ?: return
        if (!hasPerm()) return
        closeCamera()
        try {
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == facing
            } ?: cm.cameraIdList.firstOrNull() ?: return
            val ch = cm.getCameraCharacteristics(id)
            sensorOrientation = ch.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
            val jpegs = map.getOutputSizes(ImageFormat.JPEG)?.toList() ?: return
            fun area(s: Size) = s.width.toLong() * s.height
            val capOpt: Size? = if (mode == 1) {
                jpegs.maxByOrNull { area(it) }
            } else {
                jpegs.filter { area(it) <= 8_000_000L }.maxByOrNull { area(it) }
                    ?: jpegs.minByOrNull { area(it) }
            }
            val cap = capOpt ?: return
            val prevs = map.getOutputSizes(SurfaceTexture::class.java).toList()
            val ratio = cap.width.toFloat() / cap.height
            val prev = prevs.filter {
                it.width <= 1920 && Math.abs(it.width.toFloat() / it.height - ratio) < 0.02f
            }.maxByOrNull { area(it) }
                ?: prevs.filter { it.width <= 1920 }.maxByOrNull { area(it) }
                ?: prevs.first()
            previewSize = prev

            val sw = resources.displayMetrics.widthPixels
            val ph = sw * prev.width / prev.height
            runOnUiThread {
                val lp = box.layoutParams as FrameLayout.LayoutParams
                lp.width = sw
                lp.height = ph
                box.layoutParams = lp
                val win = (sw / 2.39f).toInt()
                val bar = if (mode == 2) ((ph - win) / 2).coerceAtLeast(0) else 0
                (barTop.layoutParams as FrameLayout.LayoutParams).height = bar
                (barBottom.layoutParams as FrameLayout.LayoutParams).height = bar
                barTop.requestLayout()
                barBottom.requestLayout()
            }

            reader = ImageReader.newInstance(cap.width, cap.height, ImageFormat.JPEG, 2).also { r ->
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
            Toast.makeText(this, "Kamera gagal dibuka", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startSession() {
        val dev = camera ?: return
        val r = reader ?: return
        val tex = tv.surfaceTexture ?: return
        val prev = previewSize ?: return
        val handler = bg ?: return
        try {
            tex.setDefaultBufferSize(prev.width, prev.height)
            val surface = Surface(tex)
            val req = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            req.addTarget(surface)
            req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            dev.createCaptureSession(listOf(surface, r.surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s
                    runCatching { s.setRepeatingRequest(req.build(), null, handler) }
                }
                override fun onConfigureFailed(s: CameraCaptureSession) {}
            }, handler)
        } catch (e: Exception) {
            // abaikan
        }
    }

    private fun closeCamera() {
        runCatching { session?.close() }
        session = null
        runCatching { camera?.close() }
        camera = null
        runCatching { reader?.close() }
        reader = null
    }

    private fun startShot() {
        if (timerSec == 0) {
            capture()
            return
        }
        var left = timerSec
        countdown.visibility = View.VISIBLE
        val step = object : Runnable {
            override fun run() {
                if (left > 0) {
                    countdown.text = left.toString()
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
        val r = reader ?: return
        runCatching {
            val b = dev.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            b.addTarget(r.surface)
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            b.set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation)
            b.set(CaptureRequest.JPEG_QUALITY, 95.toByte())
            if (flashOn) b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
            s.capture(b.build(), null, bg)
        }
    }

    private fun applyMode(src: Bitmap): Bitmap {
        var b = src
        if (mode == 2) {
            val target = 2.39f
            if (b.width.toFloat() / b.height < target) {
                val nh = (b.width / target).toInt()
                b = Bitmap.createBitmap(b, 0, (b.height - nh) / 2, b.width, nh)
            }
        }
        val cmx = ColorMatrix()
        when (mode) {
            2 -> {
                cmx.setSaturation(0.85f)
                cmx.postConcat(ColorMatrix(floatArrayOf(
                    1.08f, 0f, 0f, 0f, -8f,
                    0f, 1.0f, 0f, 0f, -4f,
                    0f, 0f, 0.92f, 0f, 6f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            3 -> cmx.setSaturation(0f)
            else -> return b
        }
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(b, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cmx) })
        return out
    }

    private fun saveShot(bytes: ByteArray) {
        try {
            var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
            val rot = runCatching {
                val o = ExifInterface(ByteArrayInputStream(bytes))
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                when (o) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }.getOrDefault(0)
            if (rot != 0) {
                val m = Matrix()
                m.postRotate(rot.toFloat())
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            bmp = applyMode(bmp)
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, quals[qualityIdx].second, out)
            val data = out.toByteArray()
            val name = "FLOAT_${System.currentTimeMillis()}.jpg"
            var saved = false
            runCatching {
                val v = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FloatCamera")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(data) }
                    saved = true
                }
            }
            if (!saved) {
                val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                if (dir != null) {
                    FileOutputStream(File(dir, name)).use { it.write(data) }
                    saved = true
                }
            }
            val ok = saved
            runOnUiThread {
                Toast.makeText(this,
                    if (ok) "Foto tersimpan di Galeri (FloatCamera)" else "Gagal menyimpan foto",
                    Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            runOnUiThread { Toast.makeText(this, "Gagal menyimpan foto", Toast.LENGTH_SHORT).show() }
        }
    }
}
