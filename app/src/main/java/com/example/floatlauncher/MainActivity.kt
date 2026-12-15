package com.floatlauncher

import android.app.Activity
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.OutputStreamWriter
import java.util.concurrent.Executors

class MainActivity : Activity() {
    // Ganti dengan alamat HTTPS server milikmu setelah backend dipasang.
    private val backendUrl = "https://GANTI-DENGAN-ALAMAT-SERVER-KAMU"
    private val networkExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bg = Color.rgb(10, 14, 24)
    private val panel = Color.rgb(23, 31, 47)
    private val accent = Color.rgb(90, 190, 255)
    private var wifi = true
    private var bluetooth = false
    private var dnd = false
    private var islandExpanded = false
    private lateinit var root: LinearLayout
    private lateinit var islandText: TextView
    private lateinit var statusText: TextView
    private lateinit var controlText: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int = 22): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun label(value: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = Color.BLACK
        buildScreen()
    }

    private fun buildScreen() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isSmoothScrollingEnabled = true
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(root)
        }
        setContentView(scroll)

        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(label("FloatLauncher", 25f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        statusText = label("● Siap", 12f, Color.rgb(105, 225, 175), true)
        top.addView(statusText)
        root.addView(top)

        islandText = label("●   Float Island                         )))", 14f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(15), dp(22), dp(15))
            background = rounded(Color.BLACK, 32)
            setOnClickListener {
                islandExpanded = !islandExpanded
                text = if (islandExpanded) "♫  Float Island\nTidak ada media aktif" else "●   Float Island                         )))"
            }
        }
        root.addView(islandText, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(26); bottomMargin = dp(22)
        })

        root.addView(label("Beranda", 25f, Color.WHITE, true))
        root.addView(label("Akses cepat untuk aktivitas harianmu.", 13f, Color.LTGRAY).apply {
            setPadding(0, dp(5), 0, dp(18))
        })

        val apps = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        addApp(apps, "☎", "Telepon", Intent(Intent.ACTION_DIAL))
        addApp(apps, "◉", "Kamera", Intent("android.media.action.IMAGE_CAPTURE"))
        addApp(apps, "♫", "Musik", Intent("android.intent.action.MUSIC_PLAYER"))
        root.addView(apps)

        root.addView(sectionTitle("Control Center"))
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = rounded(panel)
        }
        controlText = label("", 14f, Color.WHITE)
        controls.addView(controlText)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(toggleButton("Wi-Fi") { wifi = !wifi; refreshControls() }, weight())
        row.addView(toggleButton("Bluetooth") { bluetooth = !bluetooth; refreshControls() }, weight())
        controls.addView(row)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(toggleButton("Jangan Ganggu") { dnd = !dnd; refreshControls() }, weight())
        row2.addView(toggleButton("Pengaturan") {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }, weight())
        controls.addView(row2)
        root.addView(controls)
        refreshControls()

        root.addView(sectionTitle("Floating Bubble Apps"))
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(panel)
        }
        bubble.addView(label("◉   ☎   ♫   ◎", 24f, accent, true))
        bubble.addView(label("Pintasan aplikasi di satu tempat.", 13f, Color.LTGRAY).apply {
            setPadding(0, dp(7), 0, dp(10))
        })
        bubble.addView(Button(this).apply {
            text = "Kelola izin tampil di atas aplikasi"
            isAllCaps = false
            setOnClickListener {
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")))
                }
            }
        })
        root.addView(bubble)

        root.addView(sectionTitle("Robi AI"))
        val ai = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(Color.rgb(27, 39, 59))
        }
        val aiHeader = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        aiHeader.addView(label("●", 18f, Color.rgb(105, 225, 175), true))
        aiHeader.addView(label("  Robi • Asisten FloatLauncher", 16f, Color.WHITE, true))
        ai.addView(aiHeader)
        ai.addView(label("Didukung OpenAI • perlu koneksi internet", 11f, Color.LTGRAY).apply {
            setPadding(0, dp(4), 0, dp(10))
        })

        val chatScroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val chatHistory = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(8))
        }
        chatScroll.addView(chatHistory, ScrollView.LayoutParams(-1, -2))
        ai.addView(chatScroll, LinearLayout.LayoutParams(-1, dp(190)))
        addChatBubble(chatHistory, "Robi", "Halo! Aku Robi. Kamu bisa tanya tentang FloatLauncher, minta ide, atau ngobrol santai. Pilih topik di bawah atau ketik pesan.")

        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Fitur aplikasi", "Bantu aku", "Tips HP").forEach { quick ->
            quickRow.addView(Button(this).apply {
                text = quick
                textSize = 10f
                isAllCaps = false
                setOnClickListener {
                    addChatBubble(chatHistory, "Kamu", quick)
                    sendToRobi(quick, chatHistory, chatScroll)
                    chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
                }
            }, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                setMargins(dp(2), dp(4), dp(2), dp(4))
            })
        }
        ai.addView(quickRow)

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val entry = EditText(this).apply {
            hint = "Tulis pesan untuk Robi…"
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            singleLine = true
            textSize = 14f
        }
        inputRow.addView(entry, LinearLayout.LayoutParams(0, dp(54), 1f))
        inputRow.addView(Button(this).apply {
            text = "Kirim"; isAllCaps = false
            setOnClickListener {
                val msg = entry.text.toString().trim()
                if (msg.isNotEmpty()) {
                    addChatBubble(chatHistory, "Kamu", msg)
                    sendToRobi(msg, chatHistory, chatScroll)
                    entry.text.clear()
                    chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
                }
            }
        })
        ai.addView(inputRow)
        ai.addView(Button(this).apply {
            text = "Bersihkan percakapan"; isAllCaps = false
            setOnClickListener {
                chatHistory.removeAllViews()
                addChatBubble(chatHistory, "Robi", "Obrolan sudah dibersihkan. Mau mulai dari topik apa?")
            }
        })
        root.addView(ai)

        root.addView(label("FloatLauncher 1.4 • Robi OpenAI", 11f, Color.GRAY).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        })

        // Entrance animation: each section fades and slides into place.
        root.post {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                child.alpha = 0f
                child.translationY = dp(12).toFloat()
                child.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay((i * 35L).coerceAtMost(280L))
                    .setDuration(360L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
                addTouchFeedback(child)
            }
        }
    }

    private fun animateIslandChange(newText: String) {
        islandText.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f)
            .setDuration(110L).setInterpolator(DecelerateInterpolator())
            .withEndAction {
                islandText.text = newText
                islandText.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(190L).setInterpolator(DecelerateInterpolator()).start()
            }.start()
    }

    private fun animateTap(view: View) {
        AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(view, View.SCALE_X, 1f, 0.97f, 1f),
                ObjectAnimator.ofFloat(view, View.SCALE_Y, 1f, 0.97f, 1f)
            )
            duration = 180L
            interpolator = DecelerateInterpolator()
            start()
        }
    }

    private fun addTouchFeedback(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(0.985f).scaleY(0.985f)
                        .setDuration(90L).setInterpolator(DecelerateInterpolator()).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(150L).setInterpolator(DecelerateInterpolator()).start()
                }
            }
            false
        }
    }

    private fun addChatBubble(parent: LinearLayout, speaker: String, message: String) {
        val isRobi = speaker == "Robi"
        val bubble = TextView(this).apply {
            text = "$speaker\n$message"
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = rounded(if (isRobi) Color.rgb(39, 57, 82) else Color.rgb(37, 75, 105), 16)
        }
        val params = LinearLayout.LayoutParams(
            if (isRobi) (resources.displayMetrics.widthPixels * 0.72f).toInt() else -2,
            -2
        ).apply {
            topMargin = dp(5)
            bottomMargin = dp(5)
            gravity = if (isRobi) Gravity.START else Gravity.END
        }
        parent.addView(bubble, params)
        bubble.alpha = 0f
        bubble.translationY = dp(7).toFloat()
        bubble.animate().alpha(1f).translationY(0f).setDuration(220L)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun sendToRobi(message: String, chatHistory: LinearLayout, chatScroll: ScrollView) {
        if (backendUrl.contains("GANTI-DENGAN-ALAMAT-SERVER-KAMU")) {
            addChatBubble(chatHistory, "Robi", "Server OpenAI belum diatur. Pasang backend terlebih dahulu, lalu isi alamat HTTPS server di MainActivity.kt.")
            chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
            return
        }

        val loading = TextView(this).apply {
            text = "Robi sedang berpikir…"
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        chatHistory.addView(loading)
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }

        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("${backendUrl.trimEnd('/')}/chat").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 60000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }

                val payload = JSONObject().put("message", message).toString()
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload)
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val responseText = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(responseText)
                if (code !in 200..299) {
                    throw Exception(json.optString("error", "Server memberi respons $code"))
                }
                val reply = json.optString("reply", "Maaf, aku belum menerima jawaban.")
                mainHandler.post {
                    chatHistory.removeView(loading)
                    addChatBubble(chatHistory, "Robi", reply)
                    chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
                }
            } catch (e: Exception) {
                val reason = e.message ?: "Periksa koneksi internet dan alamat server."
                mainHandler.post {
                    chatHistory.removeView(loading)
                    addChatBubble(chatHistory, "Robi", "Belum bisa terhubung ke AI. $reason")
                    chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun weight() = LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }

    private fun addApp(parent: LinearLayout, symbol: String, name: String, intent: Intent) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(panel)
            setPadding(dp(5), dp(12), dp(5), dp(12))
            setOnClickListener {
                try { startActivity(intent) }
                catch (_: Exception) { Toast.makeText(this@MainActivity, "$name tidak tersedia di perangkat ini", Toast.LENGTH_SHORT).show() }
            }
        }
        item.addView(label(symbol, 25f, accent, true))
        item.addView(label(name, 12f, Color.WHITE, true))
        parent.addView(item, LinearLayout.LayoutParams(0, dp(82), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
    }

    private fun sectionTitle(s: String) = label(s, 18f, Color.WHITE, true).apply {
        setPadding(0, dp(22), 0, dp(10))
    }

    private fun toggleButton(name: String, action: () -> Unit) = Button(this).apply {
        text = name; isAllCaps = false; textSize = 11f
        setOnClickListener { action() }
    }

    private fun refreshControls() {
        controlText.text = "Wi-Fi: ${if (wifi) "Aktif" else "Nonaktif"}   •   Bluetooth: ${if (bluetooth) "Aktif" else "Nonaktif"}\nJangan Ganggu: ${if (dnd) "Aktif" else "Nonaktif"}"
    }
}
