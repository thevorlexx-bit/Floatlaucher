package com.example.floatlauncher

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import java.util.TimeZone

object MusicController {
    val songs = mutableListOf<Uri>()
    val names = mutableListOf<String>()
    var index = 0
        private set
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

    fun isPlaying(): Boolean = runCatching { player?.isPlaying == true }.getOrDefault(false)
    fun duration(): Int = runCatching { player?.duration ?: 0 }.getOrDefault(0)
    fun position(): Int = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
    fun title(): String = if (songs.isEmpty()) "Belum ada lagu" else names[index]

    private fun nameOf(ctx: Context, uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        }
    }.getOrNull()?.substringBeforeLast('.') ?: "lagu"

    fun setSongs(ctx: Context, uris: List<Uri>) {
        init(ctx)
        songs.clear()
        names.clear()
        uris.forEach { songs.add(it); names.add(nameOf(ctx, it)) }
        play(ctx, 0)
    }

    fun play(ctx: Context, i: Int = index) {
        if (songs.isEmpty()) return
        init(ctx)
        val c = appCtx ?: return
        index = ((i % songs.size) + songs.size) % songs.size
        runCatching { player?.release() }
        player = null
        try {
            val mp = MediaPlayer()
            player = mp
            mp.setDataSource(c, songs[index])
            mp.setOnCompletionListener { next() }
            mp.setOnPreparedListener {
                runCatching { it.start() }
                Streak.mark(c)
                notifyChange()
            }
            mp.setOnErrorListener { _, _, _ ->
                notifyChange()
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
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
