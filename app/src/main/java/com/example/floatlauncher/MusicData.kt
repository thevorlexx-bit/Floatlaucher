package com.example.floatlauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class Track(
    val id: String,
    val title: String,
    val artist: String,
    val art: String?,
    val durationSec: Int,
    val streamUrl: String?,
    var localPath: String? = null,
    val localUri: String? = null
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("artist", artist)
        .put("art", art ?: "")
        .put("dur", durationSec)
        .put("stream", streamUrl ?: "")
        .put("path", localPath ?: "")
        .put("uri", localUri ?: "")

    companion object {
        fun fromJson(o: JSONObject) = Track(
            o.optString("id"),
            o.optString("title"),
            o.optString("artist"),
            o.optString("art").ifEmpty { null },
            o.optInt("dur"),
            o.optString("stream").ifEmpty { null },
            o.optString("path").ifEmpty { null },
            o.optString("uri").ifEmpty { null }
        )
    }
}

object Net {
    fun isOnline(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val n = cm.activeNetwork ?: return false
        val c = cm.getNetworkCapabilities(n) ?: return false
        return c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

/** Katalog musik terbuka (Audius): karya artis independen dari seluruh dunia. */
object Api {
    private const val APP = "FloatLauncher"
    private val hosts = listOf(
        "https://api.audius.co",
        "https://discoveryprovider.audius.co",
        "https://discoveryprovider2.audius.co"
    )

    @Volatile
    var host = hosts[0]

    private fun http(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 12000
        c.setRequestProperty("Accept", "application/json")
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun parse(arr: JSONArray, h: String): List<Track> {
        val out = ArrayList<Track>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isEmpty()) continue
            if (o.has("is_streamable") && !o.optBoolean("is_streamable", true)) continue
            val user = o.optJSONObject("user")
            val art = o.optJSONObject("artwork")
            var artUrl: String? = null
            if (art != null) {
                val a = art.optString("480x480").ifEmpty { art.optString("150x150") }
                if (a.isNotEmpty()) artUrl = a
            }
            out.add(Track(
                id,
                o.optString("title", "Tanpa judul"),
                user?.optString("name") ?: "Artis",
                artUrl,
                o.optInt("duration"),
                "$h/v1/tracks/$id/stream?app_name=$APP"
            ))
        }
        return out
    }

    private fun getTracks(path: String): List<Track> {
        var last: Exception? = null
        val order = listOf(host) + hosts.filter { it != host }
        for (h in order) {
            try {
                val sep = if (path.contains("?")) "&" else "?"
                val body = http("$h$path${sep}app_name=$APP")
                val arr = JSONObject(body).optJSONArray("data") ?: JSONArray()
                host = h
                return parse(arr, h)
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("gagal")
    }

    fun trending(genre: String?, time: String, limit: Int): List<Track> {
        val g = if (genre.isNullOrEmpty()) "" else "&genre=" + URLEncoder.encode(genre, "UTF-8")
        return getTracks("/v1/tracks/trending?time=$time&limit=$limit$g")
    }

    fun search(q: String, limit: Int = 30): List<Track> =
        getTracks("/v1/tracks/search?query=" + URLEncoder.encode(q, "UTF-8") + "&limit=$limit")
}

object ImageLoader {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun load(url: String?, iv: ImageView) {
        iv.tag = url
        if (url.isNullOrEmpty()) {
            iv.setImageDrawable(null)
            return
        }
        val c = cache.get(url)
        if (c != null) {
            iv.setImageBitmap(c)
            return
        }
        iv.setImageDrawable(null)
        pool.execute {
            val bmp = runCatching { fetch(url) }.getOrNull()
            if (bmp != null) {
                cache.put(url, bmp)
                main.post {
                    if (iv.tag == url) {
                        iv.alpha = 0f
                        iv.setImageBitmap(bmp)
                        iv.animate().alpha(1f).setDuration(240).start()
                    }
                }
            }
        }
    }

    private fun fetch(url: String): Bitmap? {
        if (url.startsWith("/")) return BitmapFactory.decodeFile(url)
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 12000
        return try {
            c.inputStream.use { BitmapFactory.decodeStream(it) }
        } finally {
            c.disconnect()
        }
    }
}

object Store {
    private var favs: MutableList<Track>? = null
    private var dls: MutableList<Track>? = null
    private var locs: MutableList<Track>? = null

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("music_store", Context.MODE_PRIVATE)

    private fun read(ctx: Context, key: String): MutableList<Track> {
        val out = mutableListOf<Track>()
        val s = sp(ctx).getString(key, null) ?: return out
        runCatching {
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) out.add(Track.fromJson(arr.getJSONObject(i)))
        }
        return out
    }

    private fun write(ctx: Context, key: String, list: List<Track>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        sp(ctx).edit().putString(key, arr.toString()).apply()
    }

    @Synchronized
    fun favorites(ctx: Context): List<Track> {
        val l = favs ?: read(ctx, "favs").also { favs = it }
        return l
    }

    fun isFav(ctx: Context, id: String) = favorites(ctx).any { it.id == id }

    @Synchronized
    fun toggleFav(ctx: Context, t: Track): Boolean {
        val l = favs ?: read(ctx, "favs")
        val has = l.any { it.id == t.id }
        if (has) l.removeAll { it.id == t.id } else l.add(0, t)
        favs = l
        write(ctx, "favs", l)
        return !has
    }

    @Synchronized
    fun downloads(ctx: Context): List<Track> {
        val l = dls ?: read(ctx, "dl").also { dls = it }
        return l.filter { val p = it.localPath; p != null && File(p).exists() }
    }

    fun downloaded(ctx: Context, id: String): Track? = downloads(ctx).firstOrNull { it.id == id }

    @Synchronized
    fun addDownload(ctx: Context, t: Track) {
        val l = dls ?: read(ctx, "dl")
        l.removeAll { it.id == t.id }
        l.add(0, t)
        dls = l
        write(ctx, "dl", l)
    }

    @Synchronized
    fun removeDownload(ctx: Context, id: String) {
        val l = dls ?: read(ctx, "dl")
        val t = l.firstOrNull { it.id == id }
        t?.localPath?.let { runCatching { File(it).delete() } }
        l.removeAll { it.id == id }
        dls = l
        write(ctx, "dl", l)
    }

    @Synchronized
    fun locals(ctx: Context): List<Track> {
        val l = locs ?: read(ctx, "loc").also { locs = it }
        return l
    }

    @Synchronized
    fun addLocals(ctx: Context, list: List<Track>) {
        val l = locs ?: read(ctx, "loc")
        list.forEach { n ->
            l.removeAll { it.id == n.id }
            l.add(0, n)
        }
        locs = l
        write(ctx, "loc", l)
    }
}

object Downloader {
    val progress = ConcurrentHashMap<String, Int>()
    private val main = Handler(Looper.getMainLooper())

    fun start(ctx: Context, t: Track, onUpdate: (String) -> Unit, onDone: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        val url = t.streamUrl ?: return
        if (progress.containsKey(t.id)) return
        progress[t.id] = 0
        main.post { onUpdate(t.id) }
        Thread {
            var ok = false
            val dir = File(app.filesDir, "music")
            dir.mkdirs()
            val f = File(dir, "${t.id}.mp3")
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 10000
                c.readTimeout = 20000
                val total = c.contentLength
                c.inputStream.use { ins ->
                    FileOutputStream(f).use { out ->
                        val buf = ByteArray(32 * 1024)
                        var n = 0
                        var read = 0L
                        var last = -1
                        while (ins.read(buf).also { n = it } > 0) {
                            out.write(buf, 0, n)
                            read += n
                            if (total > 0) {
                                val p = (read * 100 / total).toInt()
                                if (p != last) {
                                    last = p
                                    progress[t.id] = p
                                    main.post { onUpdate(t.id) }
                                }
                            }
                        }
                    }
                }
                c.disconnect()
                var artPath: String? = t.art
                val art = t.art
                if (!art.isNullOrEmpty() && !art.startsWith("/")) {
                    runCatching {
                        val af = File(dir, "${t.id}.jpg")
                        val ac = URL(art).openConnection() as HttpURLConnection
                        ac.connectTimeout = 8000
                        ac.readTimeout = 12000
                        ac.inputStream.use { ai -> FileOutputStream(af).use { ai.copyTo(it) } }
                        ac.disconnect()
                        if (af.length() > 0) artPath = af.absolutePath
                    }
                }
                ok = f.length() > 10_000
                if (ok) {
                    Store.addDownload(app, Track(t.id, t.title, t.artist, artPath, t.durationSec, t.streamUrl, f.absolutePath))
                }
            } catch (e: Exception) {
                ok = false
            }
            if (!ok) runCatching { f.delete() }
            progress.remove(t.id)
            main.post {
                onUpdate(t.id)
                onDone(ok)
            }
        }.start()
    }
}
