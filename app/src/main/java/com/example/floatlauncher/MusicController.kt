package com.example.floatlauncher

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.io.File
import java.util.TimeZone

object MusicController {
    val queue = mutableListOf<Track>()
    var index = 0
        private set
    var loading = false
        private set
    var lastError: String? = null

    private var player: MediaPlayer? = null
    private var appCtx: Context? = null
    private val handler = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null
    private var sleepEndAt = 0L
    private val listeners = mutableSetOf<() -> Unit>()

    fun init(ctx: Context) { appCtx = ctx.applicationContext }
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun notifyChange() { listeners.toList().forEach { it() } }

    fun current(): Track? = queue.getOrNull(index)
    fun title(): String = current()?.title ?: "Belum ada lagu"
    fun artist(): String = current()?.artist ?: ""

    fun isPlaying(): Boolean = runCatching { player?.isPlaying == true }.getOrDefault(false)
    fun duration(): Int = runCatching { player?.duration ?: 0 }.getOrDefault(0)
    fun position(): Int = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)

    fun setQueue(ctx: Context, list: List<Track>, start: Int) {
        init(ctx)
        queue.clear()
        queue.addAll(list)
        play(ctx, start)
    }

    fun play(ctx: Context, i: Int = index) {
        if (queue.isEmpty()) return
        init(ctx)
        val c = appCtx ?: return
        index = ((i % queue.size) + queue.size) % queue.size
        val t = queue[index]
        runCatching { player?.release() }
        player = null
        val path = t.localPath?.takeIf { File(it).exists() }
        if (path == null && t.localUri == null) {
            if (t.streamUrl == null || !Net.isOnline(c)) {
                loading = false
                lastError = "Perlu internet. Unduh dulu untuk didengar offline."
                notifyChange()
                return
            }
        }
        loading = true
        try {
            val mp = MediaPlayer()
            player = mp
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            runCatching { mp.setWakeMode(c, PowerManager.PARTIAL_WAKE_LOCK) }
            when {
                path != null -> mp.setDataSource(path)
                t.localUri != null -> mp.setDataSource(c, Uri.parse(t.localUri))
                else -> mp.setDataSource(t.streamUrl ?: "")
            }
            mp.setOnCompletionListener { next() }
            mp.setOnPreparedListener {
                runCatching { it.start() }
                loading = false
                Streak.mark(c)
                notifyChange()
            }
            mp.setOnErrorListener { _, _, _ ->
                loading = false
                lastError = "Gagal memutar lagu ini"
                notifyChange()
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            loading = false
            lastError = "Gagal memutar lagu ini"
            runCatching { player?.release() }
            player = null
        }
        notifyChange()
    }

    fun toggle() {
        val p = player
        if (p == null) {
            appCtx?.let { play(it) }
            return
        }
        runCatching { if (p.isPlaying) p.pause() else p.start() }
        notifyChange()
    }

    fun next() { appCtx?.let { play(it, index + 1) } }
    fun prev() { appCtx?.let { play(it, index - 1) } }
    fun seekTo(ms: Int) { runCatching { player?.seekTo(ms) } }

    fun startSleep(minutes: Int) {
        sleepRunnable?.let { handler.removeCallbacks(it) }
        sleepEndAt = System.currentTimeMillis() + minutes * 60_000L
        val r = Runnable {
            runCatching { player?.pause() }
            sleepEndAt = 0L
            sleepRunnable = null
            notifyChange()
        }
        sleepRunnable = r
        handler.postDelayed(r, minutes * 60_000L)
        notifyChange()
    }

    fun cancelSleep() {
        sleepRunnable?.let { handler.removeCallbacks(it) }
        sleepRunnable = null
        sleepEndAt = 0L
        notifyChange()
    }

    fun sleepLeftMin(): Int =
        if (sleepEndAt == 0L) 0 else ((sleepEndAt - System.currentTimeMillis() + 59_999) / 60_000).toInt()

    fun stop() {
        cancelSleep()
        runCatching { player?.release() }
        player = null
        loading = false
        notifyChange()
    }
}

object Streak {
    private fun today(): Long {
        val now = System.currentTimeMillis()
        return (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L
    }

    fun mark(ctx: Context) {
        val sp = ctx.getSharedPreferences("streak", Context.MODE_PRIVATE)
        val t = today()
        val last = sp.getLong("last", -1L)
        if (last == t) return
        val count = if (last == t - 1) sp.getInt("count", 0) + 1 else 1
        sp.edit().putLong("last", t).putInt("count", count).apply()
    }

    fun count(ctx: Context): Int {
        val sp = ctx.getSharedPreferences("streak", Context.MODE_PRIVATE)
        val last = sp.getLong("last", -1L)
        return if (last >= today() - 1) sp.getInt("count", 0) else 0
    }
}
