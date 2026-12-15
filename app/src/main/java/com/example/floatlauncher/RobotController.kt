package com.example.floatlauncher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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
    companion object {
        var instance: RobotController? = null
    }

    private val ctx: Context = svc
    private val h = Handler(Looper.getMainLooper())
    private val talker = Talker(svc)
    private var compactFace: RobotFace? = null
    private var bigFace: RobotFace? = null
    private var bubble: TextView? = null
    private var watchLine: TextView? = null
    private var dynRow: FrameLayout? = null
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
    private var lastBubble: CharSequence = ""
    private var tickCount = 0
    private val pokes = ArrayList<Long>()

    private var sulking = false
    private var coax = 0
    private var boredNoticed = false
    private var nextAntic = System.currentTimeMillis() + 60_000L
    private var permissionMode = false
    private var consentPending = false
    private var remindKind = ""
    private var remindStart = 0L
    private var nag = 0
    private var wakeRepeats = 99

    private val dens get() = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * dens).toInt()
    private fun prefs() = ctx.getSharedPreferences("robot", Context.MODE_PRIVATE)
    private fun now() = System.currentTimeMillis()
    private fun iseng() = prefs().getBoolean("iseng", true)
    private fun fast() = prefs().getBoolean("fast", false)

    private val loop = object : Runnable {
        override fun run() {
            tick()
            h.postDelayed(this, 1000)
        }
    }

    init {
        instance = this
        h.postDelayed(loop, 1000)
        RobotAlarm.scheduleAll(ctx)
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

    // =====================================================
    //  perasaan
    // =====================================================
    private fun currentMood(): Mood {
        val r = reaction
        if (r != null && now() < reactionUntil) return r
        val base = Pet.mood(ctx)
        if (sulking && base != Mood.HAUS && base != Mood.LAPAR && base != Mood.MARAH) return Mood.NGAMBEK
        return base
    }

    private fun applyMood() {
        val m = currentMood()
        compactFace?.setMood(m)
        bigFace?.setMood(m)
    }

    private fun defaultSound(m: Mood): String? = when (m) {
        Mood.SENANG -> "happy"
        Mood.SEDIH, Mood.HAUS, Mood.LAPAR -> "sad"
        Mood.MARAH -> "angry"
        Mood.CINTA -> "love"
        Mood.TERKEJUT -> "surprise"
        Mood.NGAMBEK -> "hmph"
        Mood.BOSAN -> "yawn"
        else -> null
    }

    private fun react(m: Mood, ms: Long, snd: String? = defaultSound(m)) {
        reaction = m
        reactionUntil = now() + ms
        applyMood()
        if (snd != null) RobotSound.play(ctx, snd)
    }

    private fun interact(weight: Int = 1) {
        Pet.play(ctx)
        boredNoticed = false
        wakeRepeats = 99
        if (sulking) {
            coax += weight
            if (coax >= 3) {
                sulking = false
                coax = 0
                say("Hmph... yaudah, aku maafin. Jangan cuekin aku lagi ya!", Mood.CINTA)
                RobotSound.play(ctx, "love")
            } else {
                val msgs = listOf("Hmph!", "Masih kesel...", "Hmm... sedikit lagi deh.")
                setBubble(msgs[(coax - 1).coerceIn(0, 2)])
            }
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

    private fun pill(label: String, on: Boolean = false, onClick: () -> Unit) = TextView(ctx).apply {
        text = label
        textSize = 12f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        maxLines = 1
        setPadding(dp(4), 0, dp(4), 0)
        background = GradientDrawable().apply {
            setColor(Color.parseColor(if (on) "#553CF0FF" else "#26FFFFFF"))
            cornerRadius = dp(16).toFloat()
        }
        setOnClickListener {
            onClick()
            svc.keepOpen()
        }
        pressFx()
    }

    private fun greeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val sapa = when (hour) {
            in 4..10 -> "Selamat pagi!"
            in 11..14 -> "Selamat siang!"
            in 15..17 -> "Selamat sore!"
            else -> "Selamat malam!"
        }
        return when (currentMood()) {
            Mood.HAUS -> "Aku haus... minum dong."
            Mood.LAPAR -> "Perutku bunyi. Aku lapar!"
            Mood.SEDIH -> "Aku sedih... temani aku ya."
            Mood.MARAH -> "Hmph! Aku kesal kalian cuekin."
            Mood.NGANTUK -> "Zzz... aku ngantuk."
            Mood.NGAMBEK -> "Hmph. Aku lagi ngambek."
            Mood.BOSAN -> "Aku bosan... ajak main dong."
            Mood.SENANG, Mood.CINTA -> "$sapa Hari ini asyik ya!"
            else -> "$sapa Tanya apa saja ke aku."
        }
    }

    fun openCard() {
        if (svc.isRobotOpen()) return
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(12))
        }
        val face = RobotFace(ctx, false)
        face.setMood(currentMood())
        attachFaceGestures(face)
        bigFace = face
        card.addView(face, LinearLayout.LayoutParams(-1, dp(124)))

        val b = TextView(ctx).apply {
            textSize = 13f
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
        card.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        val wl = TextView(ctx).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#9AA0A6"))
            setLines(1)
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            text = watchText()
        }
        watchLine = wl
        card.addView(wl, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        val mrow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        meters = listOf(Meter(ctx, "Lapar", false), Meter(ctx, "Haus", false), Meter(ctx, "Senang", true))
        meters.forEachIndexed { i, m ->
            mrow.addView(m, LinearLayout.LayoutParams(0, dp(30), 1f).apply {
                if (i < 2) setMargins(0, 0, dp(12), 0)
            })
        }
        card.addView(mrow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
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
            hint = if (permissionMode) "Boleh nggak aku ...?" else "Tanya Robi..."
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
        card.addView(irow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        val arow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val gap = dp(2)
        listOf(
            icon(Ic.FOOD, Cine.AMBER, 44, 10) { feed() },
            icon(Ic.DROP, Cine.TEAL, 44, 10) { drink() },
            icon(Ic.TORCH, Cine.WHITE, 44, 10) { torch() },
            icon(Ic.MUSIC, Cine.VIOLET, 44, 10) { svc.musicCard() },
            icon(Ic.CAMERA, Cine.AMBER, 44, 10) { svc.cameraScreen() },
            icon(Ic.GEAR, Cine.WHITE, 44, 10) { openSettings() }
        ).forEach {
            (it.layoutParams as LinearLayout.LayoutParams).setMargins(gap, 0, gap, 0)
            arow.addView(it)
        }
        card.addView(arow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        val dyn = FrameLayout(ctx)
        dynRow = dyn
        card.addView(dyn, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(6) })
        showDyn("menu", null)

        svc.showRobotCard(card)
        RobotSound.play(ctx, "hello")
    }

    private fun showDyn(mode: String, arg: String?) {
        val row = dynRow ?: return
        row.removeAllViews()
        val lin = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun add(v: View, w: Float) {
            lin.addView(v, LinearLayout.LayoutParams(0, -1, w).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        when (mode) {
            "suit" -> {
                add(pill("✊") { playSuit(0) }, 1f)
                add(pill("✌️") { playSuit(1) }, 1f)
                add(pill("✋") { playSuit(2) }, 1f)
                add(pill("Selesai") { showDyn("menu", null) }, 1.3f)
            }
            "search" -> {
                add(pill("🔎 Cari: $arg") { openSearch(arg ?: "") }, 3f)
                add(pill("←") { showDyn("menu", null) }, 1f)
            }
            else -> {
                add(pill("🎮 Main") {
                    setBubble("Yuk suit! Pilih ✊ ✌️ atau ✋")
                    showDyn("suit", null)
                }, 1f)
                add(pill(if (permissionMode) "✅ Boleh?•" else "✅ Boleh?", permissionMode) { togglePermissionMode() }, 1.2f)
                add(pill("💡 Saran") { suggest() }, 1f)
                add(pill("👀 Bareng") { toggleScreenWatch() }, 1.1f)
            }
        }
        row.addView(lin, FrameLayout.LayoutParams(-1, -1))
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

    private fun setBubble(text: CharSequence) {
        lastBubble = text
        bubble?.let {
            it.alpha = 0f
            it.text = text
            it.animate().alpha(1f).setDuration(260).start()
        }
    }

    private fun verdictText(verdict: String, text: String): CharSequence {
        val (label, col) = when (verdict) {
            "boleh" -> "✔ BOLEH" to Color.parseColor("#5CFFB5")
            "tidak" -> "✖ TIDAK BOLEH" to Color.parseColor("#FF6B6B")
            else -> "⚠ HATI-HATI" to Color.parseColor("#FFB347")
        }
        val s = SpannableString("$label\n$text")
        s.setSpan(ForegroundColorSpan(col), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(StyleSpan(Typeface.BOLD), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }

    // =====================================================
    //  bicara
    // =====================================================
    fun say(text: String, mood: Mood? = null, speak: Boolean = true, verdict: String? = null) {
        if (mood != null) react(mood, 6000, null)
        if (!svc.isRobotOpen()) openCard()
        if (verdict != null) setBubble(verdictText(verdict, text)) else setBubble(text)
        when (verdict) {
            "boleh" -> bigFace?.gesture(1)
            "tidak" -> bigFace?.gesture(2)
        }
        if (speak) {
            talker.speak(text, mood ?: currentMood(), { setTalking(true) }, { setTalking(false) })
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
    //  interaksi wajah: colek, geli, usap
    // =====================================================
    private fun attachFaceGestures(face: RobotFace) {
        face.setOnTouchListener(object : View.OnTouchListener {
            var lastX = 0f
            var dist = 0f
            var petted = false
            var longFired = false
            val longRun = Runnable {
                longFired = true
                tickle()
            }

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        lastX = e.x
                        dist = 0f
                        petted = false
                        longFired = false
                        h.postDelayed(longRun, 500)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        dist += abs(e.x - lastX)
                        lastX = e.x
                        if (dist > 160 * dens && !petted && !longFired) {
                            petted = true
                            h.removeCallbacks(longRun)
                            petFace()
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        h.removeCallbacks(longRun)
                        if (e.action == MotionEvent.ACTION_UP && !petted && !longFired && dist < 20 * dens) poke()
                    }
                }
                svc.keepOpen()
                return true
            }
        })
    }

    private fun poke() {
        val t = now()
        pokes.add(t)
        pokes.removeAll { t - it > 3000 }
        if (sulking) {
            interact()
            return
        }
        if (pokes.size >= 5) {
            pokes.clear()
            say("Hei! Jangan colek terus, geli tau!", Mood.MARAH)
        } else {
            react(Mood.SENANG, 1500)
            if (pokes.size == 1 && Math.random() < 0.5) setBubble("Hihi, geli!")
        }
        interact()
    }

    private fun tickle() {
        react(Mood.SENANG, 2500, "giggle")
        setBubble("Hihihi geli geli! Ampun!")
        interact(if (sulking) 2 else 1)
    }

    private fun petFace() {
        react(Mood.CINTA, 3500, "love")
        setBubble("Hehe, enak diusap~ aku sayang kamu!")
        interact(2)
    }

    // =====================================================
    //  makan, minum, senter
    // =====================================================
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
            interact(2)
            if (!sulking) say("Nyam nyam! Enak banget, makasih!", Mood.SENANG)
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
            interact(2)
            if (!sulking) say("Glek glek... segar! Makasih ya!", Mood.SENANG)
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

    // =====================================================
    //  main suit
    // =====================================================
    private fun playSuit(me: Int) {
        val e = arrayOf("✊", "✌️", "✋")
        val r = (Math.random() * 3).toInt()
        fun beats(a: Int, b: Int) = (a == 0 && b == 1) || (a == 1 && b == 2) || (a == 2 && b == 0)
        val head = "Aku pilih ${e[r]}. "
        when {
            me == r -> {
                react(Mood.NETRAL, 1500, null)
                setBubble(head + "Seri! Sekali lagi?")
            }
            beats(me, r) -> {
                react(Mood.SEDIH, 2200, "lose")
                setBubble(head + "Yah, kamu menang! Curang nih...")
            }
            else -> {
                react(Mood.SENANG, 2200, "win")
                setBubble(head + "Yeay, aku menang! Hehe.")
            }
        }
        interact(2)
    }

    // =====================================================
    //  tanya jawab, boleh/tidak, saran
    // =====================================================
    private fun watchContext(): String =
        if (nowWatching.isNotEmpty() && prefs().getBoolean("watch", true))
            "Pemilik sedang memutar atau menonton: $nowWatching." else ""

    private fun togglePermissionMode() {
        permissionMode = !permissionMode
        input?.hint = if (permissionMode) "Boleh nggak aku ...?" else "Tanya Robi..."
        setBubble(
            if (permissionMode) "Mode 'Boleh?': ketik atau ucapkan hal yang mau kamu lakukan, aku jawab boleh atau tidak!"
            else "Oke, kita ngobrol biasa lagi."
        )
        showDyn("menu", null)
    }

    private fun sendInput() {
        val et = input ?: return
        val q = et.text.toString().trim()
        if (q.isEmpty()) return
        et.setText("")
        svc.setFocusable(false)
        submit(q)
    }

    private fun submit(q: String) {
        interact()
        setBubble("Hmm...")
        bigFace?.thinking = true
        if (permissionMode) {
            permissionMode = false
            input?.hint = "Tanya Robi..."
            showDyn("menu", null)
            Brain.askPermission(ctx, q, watchContext()) { r ->
                bigFace?.thinking = false
                say(r.text, r.mood ?: Mood.NETRAL, true, r.verdict)
            }
        } else {
            Brain.ask(ctx, q, watchContext()) { r ->
                bigFace?.thinking = false
                say(r.text, r.mood ?: Mood.NETRAL, true, r.verdict)
            }
        }
    }

    private fun suggest() {
        interact()
        setBubble("Hmm, aku pikir dulu ya...")
        bigFace?.thinking = true
        Brain.suggest(ctx) { r ->
            bigFace?.thinking = false
            say(r.text, r.mood ?: Mood.SENANG)
            val q = r.query
            if (q != null && q.isNotEmpty()) showDyn("search", q)
        }
    }

    private fun openSearch(q: String) {
        svc.collapse()
        val url = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8")
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
                if (t.isNullOrBlank()) setBubble("Aku nggak dengar. Coba lagi ya.") else submit(t)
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
    //  melihat tontonan & nonton bareng (layar)
    // =====================================================
    fun onWatching(app: String, title: String, artist: String, playing: Boolean) {
        nowWatching = if (playing && title.isNotEmpty()) "$title ($app)" else ""
        watchLine?.text = watchText()
        if (!playing || title.isEmpty() || !prefs().getBoolean("watch", true)) return
        if (title != lastWatchTitle) Brain.remember(ctx, title)
        val t = now()
        if (title == lastWatchTitle || t - lastWatchAt < 45_000L || busy) return
        lastWatchTitle = title
        lastWatchAt = t
        Brain.comment(ctx, app, title) { r -> say(r.text, r.mood ?: Mood.SENANG) }
    }

    private fun toggleScreenWatch() {
        if (ScreenWatchService.running) {
            ctx.startService(Intent(ctx, ScreenWatchService::class.java).setAction(ScreenWatchService.STOP))
            say("Oke, aku berhenti melihat layarmu.", Mood.NETRAL)
            return
        }
        val key = prefs().getString("api_key", "")?.trim().orEmpty()
        if (key.isEmpty()) {
            say("Aku butuh kunci API untuk bisa melihat layar. Isi di pengaturan robot ya.", Mood.SEDIH)
            return
        }
        if (!consentPending) {
            consentPending = true
            h.postDelayed({ consentPending = false }, 12_000L)
            setBubble("Aku akan melihat layarmu dan mengirim gambar kecilnya ke Anthropic. Ketuk 'Bareng' lagi untuk setuju.")
            return
        }
        consentPending = false
        svc.collapse()
        ctx.startActivity(Intent(ctx, ProjectionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun onScreenComment(r: Brain.Reply) {
        say(r.text, r.mood ?: Mood.NETRAL)
    }

    fun onScreenStopped() {
        setBubble("Nonton bareng selesai. Seru!")
    }

    // =====================================================
    //  pengingat tidur & bangun
    // =====================================================
    private fun screenOn(): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isInteractive
    }

    fun remind(kind: String) {
        remindKind = kind
        remindStart = now()
        nag = 0
        wakeRepeats = 0
        val time = SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date())
        if (kind == "sleep") {
            RobotSound.play(ctx, "lullaby")
            h.postDelayed({
                say("Sudah jam $time, waktunya tidur! Simpan HP-nya ya, besok lanjut lagi.", Mood.NGANTUK)
            }, 900)
        } else {
            RobotSound.play(ctx, "wake")
            h.postDelayed({
                say("Selamat pagi! Jam $time, waktunya bangun. Hari ini pasti seru!", Mood.SENANG)
            }, 900)
        }
    }

    private fun checkReminders() {
        val t = now()
        if (remindKind == "sleep" && nag < 2) {
            val limit = if (nag == 0) 10 * 60_000L else 25 * 60_000L
            if (t - remindStart > limit) {
                if (screenOn()) {
                    nag++
                    if (nag == 1) {
                        say("Kok masih main HP? Ayo tidur dong, aku khawatir...", Mood.SEDIH)
                    } else {
                        say("Hei! Ini sudah larut banget. Tidur sekarang atau aku ngambek!", Mood.MARAH)
                    }
                } else {
                    nag = 2
                }
            }
        }
        if (remindKind == "wake" && wakeRepeats < 3 && t - remindStart > (wakeRepeats + 1) * 180_000L) {
            wakeRepeats++
            RobotSound.play(ctx, "wake")
            say("Bangun, bangun! Sudah ${wakeRepeats * 3} menit lho...", Mood.TERKEJUT)
        }
    }

    // =====================================================
    //  denyut tiap detik
    // =====================================================
    private fun antic() {
        when ((Math.random() * 4).toInt()) {
            0 -> react(Mood.BOSAN, 3200, "yawn")
            1 -> react(Mood.SENANG, 4000, "sing")
            2 -> react(Mood.TERKEJUT, 1500, "surprise")
            else -> react(Mood.SENANG, 1800, "giggle")
        }
    }

    private fun tick() {
        tickCount++
        bigFace?.let { if (!it.isAttachedToWindow) bigFace = null }
        if (bigFace != null) refreshMeters()
        applyMood()
        val t = now()

        if (iseng()) {
            val n = Pet.neglect(ctx)
            if (!sulking && n > 1f && !busy) {
                sulking = true
                coax = 0
                say("Hmph! Kamu nggak pernah ajak aku main... aku ngambek!", Mood.NGAMBEK)
            } else if (!sulking && n > 0.6f && !boredNoticed) {
                boredNoticed = true
                lastBubble = "Aku bosan... ajak main dong."
                bubble?.text = lastBubble
                RobotSound.play(ctx, "yawn")
            }
            if (t >= nextAntic) {
                nextAntic = t + (if (fast()) 25_000L else 90_000L) + (Math.random() * 60_000).toLong()
                if (!busy && !sulking && !svc.isOpen()) {
                    val m = Pet.mood(ctx)
                    if (m == Mood.NETRAL || m == Mood.SENANG || m == Mood.BOSAN) antic()
                }
            }
        }

        if (tickCount % 5 == 0) checkReminders()

        if (tickCount % 15 == 0) {
            val gap = if (fast()) 90_000L else 20 * 60_000L
            val th = Pet.thirst(ctx)
            val hg = Pet.hunger(ctx)
            if (th > 0.85f && t - lastAlertT > gap) {
                lastAlertT = t
                alert("Aku haus banget... kasih minum dong!", Mood.HAUS)
            } else if (hg > 0.85f && t - lastAlertH > gap) {
                lastAlertH = t
                alert("Perutku bunyi... aku lapar!", Mood.LAPAR)
            }
        }
    }

    fun destroy() {
        if (instance === this) instance = null
        h.removeCallbacksAndMessages(null)
        talker.shutdown()
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
