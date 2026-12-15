package com.example.floatlauncher

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

object RobotSound {
    private const val SR = 22050

    private class Note(
        val f0: Float, val f1: Float, val ms: Int, val wave: Int = 0, val vol: Float = 0.5f
    )

    private fun gap(ms: Int) = Note(0f, 0f, ms)

    private fun tones(kind: String): List<Note> = when (kind) {
        "happy" -> listOf(Note(600f, 900f, 90, 1, 0.4f), Note(800f, 1250f, 140, 1, 0.4f))
        "sad" -> listOf(Note(520f, 320f, 260), Note(380f, 200f, 340))
        "angry" -> listOf(Note(150f, 130f, 320, 1, 0.35f), Note(120f, 100f, 260, 1, 0.35f))
        "hmph" -> listOf(Note(260f, 120f, 340, 1, 0.3f))
        "eat" -> listOf(
            Note(240f, 180f, 60, 1, 0.4f), gap(40),
            Note(260f, 190f, 60, 1, 0.4f), gap(40),
            Note(230f, 170f, 70, 1, 0.4f)
        )
        "drink" -> listOf(
            Note(420f, 300f, 110), gap(30),
            Note(440f, 320f, 110), gap(30),
            Note(400f, 280f, 130)
        )
        "ting" -> listOf(Note(1000f, 1000f, 110), Note(1500f, 1500f, 200))
        "alarm" -> listOf(
            Note(880f, 880f, 130, 1, 0.35f), Note(660f, 660f, 130, 1, 0.35f),
            Note(880f, 880f, 130, 1, 0.35f), Note(660f, 660f, 130, 1, 0.35f)
        )
        "hello" -> listOf(Note(500f, 1000f, 160, 1, 0.4f))
        "yawn" -> listOf(Note(420f, 180f, 600, 0, 0.3f))
        "sing" -> listOf(
            Note(523f, 523f, 150, 0, 0.35f), gap(30), Note(587f, 587f, 150, 0, 0.35f), gap(30),
            Note(659f, 659f, 150, 0, 0.35f), gap(30), Note(523f, 523f, 150, 0, 0.35f), gap(30),
            Note(659f, 659f, 220, 0, 0.35f), gap(30), Note(784f, 784f, 320, 0, 0.35f)
        )
        "surprise" -> listOf(Note(900f, 1500f, 130, 1, 0.35f))
        "giggle" -> listOf(
            Note(700f, 1000f, 70, 1, 0.35f), gap(30), Note(750f, 1050f, 70, 1, 0.35f), gap(30),
            Note(800f, 1100f, 90, 1, 0.35f)
        )
        "love" -> listOf(Note(700f, 1000f, 150, 0, 0.4f), Note(900f, 1400f, 240, 0, 0.4f))
        "win" -> listOf(
            Note(523f, 523f, 110, 1, 0.35f), Note(659f, 659f, 110, 1, 0.35f),
            Note(784f, 784f, 110, 1, 0.35f), Note(1047f, 1047f, 260, 1, 0.35f)
        )
        "lose" -> listOf(Note(500f, 250f, 520, 0, 0.45f))
        "lullaby" -> listOf(
            Note(392f, 392f, 320, 0, 0.35f), gap(40), Note(330f, 330f, 320, 0, 0.35f), gap(40),
            Note(262f, 262f, 480, 0, 0.35f), gap(80), Note(330f, 330f, 320, 0, 0.35f), gap(40),
            Note(392f, 392f, 320, 0, 0.35f), gap(40), Note(262f, 262f, 600, 0, 0.35f)
        )
        "wake" -> listOf(
            Note(523f, 523f, 120, 1, 0.35f), Note(659f, 659f, 120, 1, 0.35f),
            Note(784f, 784f, 120, 1, 0.35f), Note(1047f, 1047f, 160, 1, 0.35f),
            Note(784f, 784f, 120, 1, 0.35f), Note(1047f, 1047f, 300, 1, 0.35f)
        )
        else -> emptyList()
    }

    private fun soundOn(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("robot", Context.MODE_PRIVATE).getBoolean("sound", true)

    fun play(ctx: Context, kind: String) {
        if (!soundOn(ctx)) return
        playNotes(tones(kind))
    }

    /** Suara "ngoceh" robot untuk teks. Mengembalikan perkiraan durasi (ms). */
    fun babble(ctx: Context, text: String, mood: Mood?): Long {
        if (!soundOn(ctx)) return 0L
        val base = when (mood) {
            Mood.SENANG, Mood.CINTA -> 560f
            Mood.SEDIH -> 320f
            Mood.MARAH -> 210f
            Mood.TERKEJUT -> 640f
            Mood.NGANTUK, Mood.BOSAN, Mood.NGAMBEK -> 300f
            else -> 450f
        }
        val wave = if (mood == Mood.MARAH) 1 else 0
        val notes = ArrayList<Note>()
        var count = 0
        for (ch in text) {
            if (count > 60) break
            if (ch.isLetter()) {
                val f = base * (0.8f + (ch.lowercaseChar().code % 7) * 0.07f)
                notes.add(Note(f, f * 1.06f, 48, wave, 0.28f))
                notes.add(gap(14))
                count++
            } else if (ch == ' ') {
                notes.add(gap(36))
            } else if (ch == '.' || ch == ',' || ch == '!' || ch == '?') {
                notes.add(gap(110))
            }
        }
        if (notes.isEmpty()) return 0L
        var total = 0L
        for (n in notes) total += n.ms
        playNotes(notes)
        return total
    }

    private fun playNotes(notes: List<Note>) {
        if (notes.isEmpty()) return
        Thread {
            try {
                var total = 0
                for (n in notes) total += SR * n.ms / 1000
                val buf = ShortArray(total)
                var pos = 0
                var phase = 0.0
                for (n in notes) {
                    val len = SR * n.ms / 1000
                    for (i in 0 until len) {
                        val t = i / len.toFloat()
                        val env = if (t < 0.1f) t / 0.1f else if (t > 0.7f) (1f - t) / 0.3f else 1f
                        if (n.f0 > 0f) {
                            val f = n.f0 + (n.f1 - n.f0) * t
                            phase += 2.0 * PI * f / SR
                            var s = sin(phase)
                            if (n.wave == 1) s = if (s >= 0.0) 1.0 else -1.0
                            buf[pos + i] = (s * env * n.vol * 20000.0).toInt().toShort()
                        }
                    }
                    pos += len
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(buf.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(buf, 0, buf.size)
                track.play()
                Thread.sleep(total * 1000L / SR + 150L)
                track.release()
            } catch (e: Exception) {
                // abaikan
            }
        }.start()
    }
}

class Talker(private val ctx: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val main = Handler(Looper.getMainLooper())

    init {
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale("id", "ID"))
                ready = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setPitch(1.35f)
                tts?.setSpeechRate(1.05f)
            }
        }
    }

    /** Mode suara di pengaturan: robot (ngoceh), tts (suara manusia), both. */
    fun speak(text: String, mood: Mood?, onStart: () -> Unit, onDone: () -> Unit) {
        val sp = ctx.applicationContext.getSharedPreferences("robot", Context.MODE_PRIVATE)
        val mode = sp.getString("voice_mode", "robot") ?: "robot"
        val useRobot = mode == "robot" || mode == "both"
        val t = tts
        val useTts = (mode == "tts" || mode == "both") && ready && t != null
        var dur = 0L
        if (useRobot) dur = RobotSound.babble(ctx, text, mood)
        if (!useTts || t == null) {
            val d = if (dur > 0L) dur + 200L else (text.length * 55L).coerceIn(900L, 6000L)
            main.post { onStart() }
            main.postDelayed({ onDone() }, d)
            return
        }
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                main.post { onStart() }
            }

            override fun onDone(utteranceId: String?) {
                main.post { onDone() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { onDone() }
            }
        })
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "robi")
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
    }
}
