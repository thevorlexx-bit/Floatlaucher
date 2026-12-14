package com.example.floatlauncher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

private class Meter(c: Context, private val label: String, private val good: Boolean) : View(c) {
    var value = 0f
    private val dens = c.resources.displayMetrics.density
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B3FFFFFF")
        textSize = 10.5f * dens
    }
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        cv.drawText(label, 0f, h * 0.42f, tp)
        val bh = 5f * dens
        bp.color = Color.parseColor("#26FFFFFF")
        rect.set(0f, h * 0.66f, w, h * 0.66f + bh)
        cv.drawRoundRect(rect, bh, bh, bp)
        val v = value.coerceIn(0f, 1f)
        bp.color = if (good) {
            when {
                v < 0.35f -> Color.parseColor("#FF5A5A")
                v < 0.65f -> Color.parseColor("#FFB347")
                else -> Color.parseColor("#5CFFB5")
            }
        } else {
            when {
                v > 0.8f -> Color.parseColor("#FF5A5A")
                v > 0.5f -> Color.parseColor("#FFB347")
                else -> Color.parseColor("#3CF0FF")
            }
        }
        rect.set(0f, h * 0.66f, w * maxOf(v, 0.03f), h * 0.66f + bh)
        cv.drawRoundRect(rect, bh, bh, bp)
    }
}

class RobotController(private val svc: OverlayService) {
    private val ctx: Context = svc
    private val h = Handler(Looper.getMainLooper())
    private val talker = Talker(svc)
    private var compactFace: RobotFace? = null
    private var bigFace: RobotFace? = null
    private var bubble: TextView? = null
    private var watchLine: TextView? = null
    private var meters: List<Meter> = emptyList()
    private var input: EditText? = null
    private var reaction: Mood? = null
    private var reactionUntil = 0L
    private var busy = false
    private var recognizer: SpeechRecognizer? = null
    private var lastAlertH = 0L
    private var lastAlertT = 0L
    private var lastWatchTitle = ""
    private var lastWatchAt = 0L
    private var nowWatching = ""
    private var lastBubble = ""
    private var tickCount = 0
    private val pokes = ArrayList<Long>()

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    private fun prefs() = ctx.getSharedPreferences("robot", Context.MODE_PRIVATE)

    private val loop = object : Runnable {
        override fun run() {
            tick()
            h.postDelayed(this, 1000)
        }
    }

    init {
        h.postDelayed(loop, 1000)
    }

    fun makeCompactFace(): RobotFace {
        val f = RobotFace(ctx, true)
        f.setMood(currentMood())
        compactFace = f
        return f
    }

    fun setMusicPlaying(playing: Boolean) {
        compactFace?.showWave = playing
    }

    private fun currentMood(): Mood {
        val r = reaction
        return if (r != null && System.currentTimeMillis() < reactionUntil) r else Pet.mood(ctx)
    }

    private fun applyMood() {
        val m = currentMood()
        compactFace?.setMood(m)
        bigFace?.setMood(m)
    }

    private fun react(m: Mood, ms: Long) {
        reaction = m
        reactionUntil = System.currentTimeMillis() + ms
        applyMood()
        when (m) {
            Mood.SENANG -> RobotSound.play(ctx, "happy")
            Mood.SEDIH, Mood.HAUS, Mood.LAPAR -> RobotSound.play(ctx, "sad")
            Mood.MARAH -> RobotSound.play(ctx, "angry")
            else -> {}
        }
    }

    // =====================================================
    //  kartu robot
    // =====================================================
    private fun icon(i: Ic, pal: Pal, size: Int, pad: Int, onClick: () -> Unit) =
        IconView(ctx, i, pal, pad).apply {
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
            setOnClickListener {
                onClick()
                svc.keepOpen()
            }
            pressFx()
        }

    private fun greeting(): String = when (currentMood()) {
        Mood.HAUS -> "Aku haus... minum dong."
        Mood.LAPAR -> "Perutku bunyi. Aku lapar!"
        Mood.SEDIH -> "Aku sedih... temani aku ya."
        Mood.MARAH -> "Hmph! Aku kesal kalian cuekin."
        Mood.NGANTUK -> "Zzz... aku ngantuk."
        Mood.SENANG -> "Halo! Hari ini asyik ya!"
        else -> "Hai! Tanya apa saja ke aku."
    }

    fun openCard() {
        if (svc.isRobotOpen()) return
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(14))
        }
        val face = RobotFace(ctx, false)
        face.setMood(currentMood())
        face.setOnClickListener { poke() }
        bigFace = face
        card.addView(face, LinearLayout.LayoutParams(-1, dp(150)))

        val b = TextView(ctx).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setLines(3)
            ellipsize = TextUtils.TruncateAt.END
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1FFFFFFF"))
                cornerRadius = dp(16).toFloat()
            }
            text = if (lastBubble.isEmpty()) greeting() else lastBubble
        }
        bubble = b
        card.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val wl = TextView(ctx).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#9AA0A6"))
            setLines(1)
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            text = watchText()
        }
        watchLine = wl
        card.addView(wl, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        val mrow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val m1 = Meter(ctx, "Lapar", false)
        val m2 = Meter(ctx, "Haus", false)
        val m3 = Meter(ctx, "Senang", true)
        meters = listOf(m1, m2, m3)
        meters.forEachIndexed { i, m ->
            mrow.addView(m, LinearLayout.LayoutParams(0, dp(30), 1f).apply {
                if (i < 2) setMargins(0, 0, dp(12), 0)
            })
        }
        card.addView(mrow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        refreshMeters()

        val irow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(4), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26FFFFFF"))
                cornerRadius = dp(22).toFloat()
            }
        }
        val et = EditText(ctx).apply {
            hint = "Tanya Robi..."
            setHintTextColor(Color.parseColor("#88FFFFFF"))
            setTextColor(Color.WHITE)
            textSize = 14f
            background = null
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(0, dp(12), dp(4), dp(12))
            setOnEditorActionListener { _, _, _ ->
                sendInput()
                true
            }
        }
        input = et
        svc.attachInput(et)
        irow.addView(et, LinearLayout.LayoutParams(0, -2, 1f))
        irow.addView(icon(Ic.MIC, Cine.TEAL, 40, 9) { listen() })
        irow.addView(icon(Ic.SEND, Cine.VIOLET, 40, 10) { sendInput() })
        card.addView(irow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val arow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val gap = dp(2)
        listOf(
            icon(Ic.FOOD, Cine.AMBER, 46, 11) { feed() },
            icon(Ic.DROP, Cine.TEAL, 46, 11) { drink() },
            icon(Ic.TORCH, Cine.WHITE, 46, 11) { torch() },
            icon(Ic.MUSIC, Cine.VIOLET, 46, 11) { svc.musicCard() },
            icon(Ic.CAMERA, Cine.AMBER, 46, 11) { svc.cameraScreen() },
            icon(Ic.GEAR, Cine.WHITE, 46, 11) { openSettings() }
        ).forEach {
            (it.layoutParams as LinearLayout.LayoutParams).setMargins(gap, 0, gap, 0)
            arow.addView(it)
        }
        card.addView(arow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        svc.showRobotCard(card)
        RobotSound.play(ctx, "hello")
    }

    private fun watchText(): String =
        if (nowWatching.isNotEmpty() && prefs().getBoolean("watch", true)) "▶ $nowWatching" else ""

    private fun refreshMeters() {
        if (meters.size < 3) return
        meters[0].value = Pet.hunger(ctx)
        meters[1].value = Pet.thirst(ctx)
        meters[2].value = Pet.joy(ctx)
        meters.forEach { it.invalidate() }
    }

    private fun setBubble(text: String) {
        lastBubble = text
        bubble?.let {
            it.alpha = 0f
            it.text = text
            it.animate().alpha(1f).setDuration(260).start()
        }
    }

    // =====================================================
    //  bicara
    // =====================================================
    fun say(text: String, mood: Mood? = null, speak: Boolean = true) {
        if (mood != null) react(mood, 6000)
        if (!svc.isRobotOpen()) openCard()
        setBubble(text)
        if (speak) {
            talker.speak(text, { setTalking(true) }, { setTalking(false) })
        }
    }

    private fun setTalking(t: Boolean) {
        bigFace?.talking = t
        compactFace?.talking = t
    }

    private fun alert(text: String, mood: Mood) {
        RobotSound.play(ctx, "alarm")
        h.postDelayed({ say(text, mood) }, 700)
    }

    // =====================================================
    //  interaksi
    // =====================================================
    private fun poke() {
        val now = System.currentTimeMillis()
        pokes.add(now)
        pokes.removeAll { now - it > 3000 }
        svc.keepOpen()
        if (pokes.size >= 5) {
            pokes.clear()
            say("Hei! Jangan colek terus, geli tau!", Mood.MARAH)
        } else {
            react(Mood.SENANG, 1500)
            if (pokes.size == 1 && Math.random() < 0.5) setBubble("Hihi, geli!")
        }
    }

    private fun feed() {
        if (busy) return
        if (Pet.hunger(ctx) < 0.2f) {
            say("Aku masih kenyang kok!", Mood.NETRAL)
            return
        }
        val f = bigFace ?: return
        busy = true
        h.postDelayed({ RobotSound.play(ctx, "eat") }, 600)
        f.feed(1) {
            Pet.feed(ctx)
            busy = false
            refreshMeters()
            say("Nyam nyam! Enak banget, makasih!", Mood.SENANG)
        }
    }

    private fun drink() {
        if (busy) return
        if (Pet.thirst(ctx) < 0.2f) {
            say("Aku belum haus kok!", Mood.NETRAL)
            return
        }
        val f = bigFace ?: return
        busy = true
        h.postDelayed({ RobotSound.play(ctx, "drink") }, 600)
        f.feed(2) {
            Pet.water(ctx)
            busy = false
            refreshMeters()
            say("Glek glek... segar! Makasih ya!", Mood.SENANG)
        }
    }

    private fun torch() {
        val on = svc.toggleTorch()
        setBubble(if (on) "Senter nyala!" else "Senter mati.")
    }

    private fun openSettings() {
        svc.collapse()
        ctx.startActivity(Intent(ctx, RobotSettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun watchContext(): String =
        if (nowWatching.isNotEmpty() && prefs().getBoolean("watch", true))
            "Pemilik sedang memutar atau menonton: $nowWatching." else ""

    private fun sendInput() {
        val et = input ?: return
        val q = et.text.toString().trim()
        if (q.isEmpty()) return
        et.setText("")
        svc.setFocusable(false)
        ask(q)
    }

    fun ask(q: String) {
        setBubble("Hmm...")
        bigFace?.thinking = true
        Brain.ask(ctx, q, watchContext()) { r ->
            bigFace?.thinking = false
            say(r.text, r.mood ?: Mood.NETRAL)
        }
    }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            setBubble("Pengenal suara tidak tersedia di HP ini.")
            return
        }
        if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            setBubble("Beri izin mikrofon dulu lewat pengaturan robot (ikon roda gigi).")
            return
        }
        runCatching { recognizer?.destroy() }
        val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                bigFace?.listening = true
                compactFace?.listening = true
                setBubble("Aku mendengarkan...")
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                bigFace?.listening = false
                compactFace?.listening = false
            }

            override fun onError(error: Int) {
                bigFace?.listening = false
                compactFace?.listening = false
                setBubble("Aku nggak dengar. Coba lagi ya.")
            }

            override fun onResults(results: Bundle?) {
                bigFace?.listening = false
                compactFace?.listening = false
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t.isNullOrBlank()) setBubble("Aku nggak dengar. Coba lagi ya.") else ask(t)
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
        sr.startListening(i)
    }

    // =====================================================
    //  melihat tontonan
    // =====================================================
    fun onWatching(app: String, title: String, artist: String, playing: Boolean) {
        nowWatching = if (playing && title.isNotEmpty()) "$title ($app)" else ""
        watchLine?.text = watchText()
        if (!playing || title.isEmpty() || !prefs().getBoolean("watch", true)) return
        val now = System.currentTimeMillis()
        if (title == lastWatchTitle || now - lastWatchAt < 45_000L || busy) return
        lastWatchTitle = title
        lastWatchAt = now
        Brain.comment(ctx, app, title) { r -> say(r.text, r.mood ?: Mood.SENANG) }
    }

    // =====================================================
    //  denyut tiap detik
    // =====================================================
    private fun tick() {
        tickCount++
        bigFace?.let { if (!it.isAttachedToWindow) bigFace = null }
        if (bigFace != null) refreshMeters()
        applyMood()
        if (tickCount % 15 == 0) {
            val now = System.currentTimeMillis()
            val gap = if (prefs().getBoolean("fast", false)) 90_000L else 20 * 60_000L
            val t = Pet.thirst(ctx)
            val hg = Pet.hunger(ctx)
            if (t > 0.85f && now - lastAlertT > gap) {
                lastAlertT = now
                alert("Aku haus banget... kasih minum dong!", Mood.HAUS)
            } else if (hg > 0.85f && now - lastAlertH > gap) {
                lastAlertH = now
                alert("Perutku bunyi... aku lapar!", Mood.LAPAR)
            }
        }
    }

    fun destroy() {
        h.removeCallbacksAndMessages(null)
        talker.shutdown()
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
