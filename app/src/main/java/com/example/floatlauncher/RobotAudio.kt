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

    private fun tones(kind: String): List<Note> = when (kind) {
        "happy" -> listOf(Note(600f, 900f, 90, 1, 0.4f), Note(800f, 1250f, 140, 1, 0.4f))
        "sad" -> listOf(Note(520f, 320f, 260), Note(380f, 200f, 340))
        "angry" -> listOf(Note(150f, 130f, 320, 1, 0.35f), Note(120f, 100f, 260, 1, 0.35f))
        "eat" -> listOf(
            Note(240f, 180f, 60, 1, 0.4f), Note(0f, 0f, 40),
            Note(260f, 190f, 60, 1, 0.4f), Note(0f, 0f, 40),
            Note(230f, 170f, 70, 1, 0.4f)
        )
        "drink" -> listOf(
            Note(420f, 300f, 110), Note(0f, 0f, 30),
            Note(440f, 320f, 110), Note(0f, 0f, 30),
            Note(400f, 280f, 130)
        )
        "ting" -> listOf(Note(1000f, 1000f, 110), Note(1500f, 1500f, 200))
        "alarm" -> listOf(
            Note(880f, 880f, 130, 1, 0.35f), Note(660f, 660f, 130, 1, 0.35f),
            Note(880f, 880f, 130, 1, 0.35f), Note(660f, 660f, 130, 1, 0.35f)
        )
        "hello" -> listOf(Note(500f, 1000f, 160, 1, 0.4f))
        else -> emptyList()
    }

    fun play(ctx: Context, kind: String) {
        val sp = ctx.applicationContext.getSharedPreferences("robot", Context.MODE_PRIVATE)
        if (!sp.getBoolean("sound", true)) return
        val notes = tones(kind)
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

    fun speak(text: String, onStart: () -> Unit, onDone: () -> Unit) {
        val sp = ctx.applicationContext.getSharedPreferences("robot", Context.MODE_PRIVATE)
        val t = tts
        if (!ready || t == null || !sp.getBoolean("voice", true)) {
            main.post { onStart() }
            main.postDelayed({ onDone() }, (text.length * 55L).coerceIn(900L, 6000L))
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
