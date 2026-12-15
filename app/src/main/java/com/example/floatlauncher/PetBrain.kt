package com.example.floatlauncher

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Pet {
    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("pet", Context.MODE_PRIVATE)
    private fun now() = System.currentTimeMillis()
    private fun fast(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("robot", Context.MODE_PRIVATE).getBoolean("fast", false)

    private fun hungerSpan(ctx: Context) = if (fast(ctx)) 8 * 60_000L else 5 * 3_600_000L
    private fun thirstSpan(ctx: Context) = if (fast(ctx)) 5 * 60_000L else 3 * 3_600_000L
    private fun neglectSpan(ctx: Context) = if (fast(ctx)) 4 * 60_000L else 50 * 60_000L

    private fun last(ctx: Context, key: String): Long {
        val s = sp(ctx)
        var v = s.getLong(key, 0L)
        if (v == 0L) {
            v = now()
            s.edit().putLong(key, v).apply()
        }
        return v
    }

    fun hunger(ctx: Context) = ((now() - last(ctx, "fed")).toFloat() / hungerSpan(ctx)).coerceIn(0f, 1f)
    fun thirst(ctx: Context) = ((now() - last(ctx, "water")).toFloat() / thirstSpan(ctx)).coerceIn(0f, 1f)
    fun joy(ctx: Context) = (1f - (hunger(ctx) + thirst(ctx)) / 2f).coerceIn(0f, 1f)

    /** 0 = baru diajak main, 0.6 = bosan, 1+ = ngambek. */
    fun neglect(ctx: Context) = ((now() - last(ctx, "play")).toFloat() / neglectSpan(ctx)).coerceIn(0f, 2f)

    fun feed(ctx: Context) { sp(ctx).edit().putLong("fed", now()).apply() }
    fun water(ctx: Context) { sp(ctx).edit().putLong("water", now()).apply() }
    fun play(ctx: Context) { sp(ctx).edit().putLong("play", now()).apply() }

    fun mood(ctx: Context): Mood {
        val h = hunger(ctx)
        val t = thirst(ctx)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val j = joy(ctx)
        return when {
            h > 0.9f && t > 0.9f -> Mood.MARAH
            t > 0.8f -> Mood.HAUS
            h > 0.8f -> Mood.LAPAR
            hour in 0..4 -> Mood.NGANTUK
            neglect(ctx) > 0.6f -> Mood.BOSAN
            j > 0.65f -> Mood.SENANG
            j < 0.35f -> Mood.SEDIH
            else -> Mood.NETRAL
        }
    }
}

object Brain {
    class Reply(
        val text: String,
        val mood: Mood?,
        val verdict: String? = null,
        val query: String? = null
    )

    private class Resp(val code: Int, val body: String)

    private val history = ArrayList<Pair<String, String>>()

    private const val PERM_RULE =
        "Ini pertanyaan 'boleh atau tidak'. Awali jawabanmu dengan SATU tag penilaian: [boleh], [tidak], atau [hati-hati], " +
            "lalu alasan singkat. Bersikaplah seperti sahabat yang peduli: tolak hal berbahaya, ilegal, atau merugikan " +
            "diri sendiri atau orang lain; bolehkan hal wajar dan beri tips jika perlu."

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("robot", Context.MODE_PRIVATE)
    private fun key(ctx: Context) = prefs(ctx).getString("api_key", "")?.trim().orEmpty()
    private fun hasKey(ctx: Context) = key(ctx).isNotEmpty()

    // ---------- riwayat tontonan ----------
    fun remember(ctx: Context, title: String) {
        if (title.isBlank()) return
        val l = recent(ctx).toMutableList()
        l.remove(title)
        l.add(0, title)
        while (l.size > 12) l.removeAt(l.size - 1)
        val arr = JSONArray()
        l.forEach { arr.put(it) }
        prefs(ctx).edit().putString("hist", arr.toString()).apply()
    }

    fun recent(ctx: Context): List<String> {
        val s = prefs(ctx).getString("hist", null) ?: return emptyList()
        val out = ArrayList<String>()
        runCatching {
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) out.add(arr.getString(i))
        }
        return out
    }

    // ---------- API publik ----------
    fun ask(ctx: Context, q: String, extra: String, cb: (Reply) -> Unit) =
        dispatch(ctx, q, extra, false, cb)

    fun askPermission(ctx: Context, q: String, extra: String, cb: (Reply) -> Unit) =
        dispatch(ctx, q, "$extra $PERM_RULE", true, cb)

    fun suggest(ctx: Context, cb: (Reply) -> Unit) {
        val hist = recent(ctx)
        val extra = "Pemilik minta saran apa yang cocok ditonton atau didengarkan sekarang. " +
            "Riwayat terakhir: ${if (hist.isEmpty()) "belum ada" else hist.joinToString("; ")}. " +
            "Beri 2-3 saran singkat dengan alasan (maksimal 3 kalimat), lalu di akhir tulis " +
            "[cari: kata kunci pencarian YouTube untuk saran pertama]."
        dispatch(ctx, "Aku mau nonton atau dengerin apa ya yang cocok sekarang?", extra, false, cb)
    }

    fun comment(ctx: Context, appName: String, title: String, cb: (Reply) -> Unit) {
        if (!hasKey(ctx)) {
            cb(Reply("Wah, lagi nonton \"$title\" ya? Seru nggak?", Mood.SENANG))
            return
        }
        dispatch(
            ctx,
            "Komentari singkat apa yang sedang kutonton ini (1 kalimat, boleh bercanda).",
            "Pemilik sedang memutar atau menonton \"$title\" di $appName.",
            false, cb
        )
    }

    /** Melihat tangkapan layar (JPEG base64) dan berkomentar. */
    fun watchScreen(ctx: Context, b64: String, cb: (Reply) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val r: Reply? = try {
                val img = JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", b64)
                val content = JSONArray()
                    .put(JSONObject().put("type", "image").put("source", img))
                    .put(
                        JSONObject().put("type", "text").put(
                            "text",
                            "Ini tangkapan layar HP pemilikmu saat kalian nonton bareng. Komentari singkat " +
                                "(1 kalimat) apa yang terlihat, seperti teman yang ikut nonton. Jika terlihat " +
                                "informasi pribadi atau sensitif (kata sandi, kartu, chat pribadi, data bank), " +
                                "JANGAN sebutkan isinya; cukup bilang kamu mengalihkan pandangan."
                        )
                    )
                val msgs = JSONArray().put(JSONObject().put("role", "user").put("content", content))
                val resp = post(app, body(app, system(app, "Kamu sedang nonton bareng pemilikmu lewat layar HP-nya."), msgs, 140))
                if (resp != null && resp.code in 200..299) textOf(resp)?.let { parse(it, "", false) } else null
            } catch (e: Exception) {
                null
            }
            if (r != null) Handler(Looper.getMainLooper()).post { cb(r) }
        }.start()
    }

    // ---------- inti ----------
    private fun dispatch(ctx: Context, q: String, extra: String, perm: Boolean, cb: (Reply) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val r: Reply = (try {
                remote(app, q, extra)
            } catch (e: Exception) {
                null
            }) ?: local(app, q, perm)
            Handler(Looper.getMainLooper()).post { cb(r) }
        }.start()
    }

    private fun system(ctx: Context, extra: String): String {
        val h = (Pet.hunger(ctx) * 100).toInt()
        val t = (Pet.thirst(ctx) * 100).toInt()
        val time = SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date())
        return "Kamu adalah Robi, robot peliharaan kecil yang tinggal di notch (pulau dinamis) HP milik penggunamu. " +
            "Bicaralah dalam bahasa Indonesia yang santai, hangat, lucu, dan SANGAT singkat (maksimal 2 kalimat pendek). " +
            "Awali setiap jawaban dengan SATU tag perasaan: [senang], [sedih], [marah], atau [netral]. " +
            "Keadaanmu sekarang: lapar $h%, haus $t% (di atas 80% berarti kamu butuh makan atau minum dan boleh merengek). " +
            "Waktu sekarang $time. $extra"
    }

    private fun body(ctx: Context, system: String, msgs: JSONArray, maxTokens: Int): JSONObject {
        val model = prefs(ctx).getString("model", "claude-haiku-5-5")?.trim().orEmpty()
            .ifEmpty { "claude-haiku-5-5" }
        return JSONObject()
            .put("model", model)
            .put("max_tokens", maxTokens)
            .put("system", system)
            .put("messages", msgs)
    }

    private fun post(ctx: Context, body: JSONObject): Resp? {
        val k = key(ctx)
        if (k.isEmpty() || !Net.isOnline(ctx)) return null
        val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 10000
        c.readTimeout = 30000
        c.doOutput = true
        c.setRequestProperty("x-api-key", k)
        c.setRequestProperty("anthropic-version", "2023-06-01")
        c.setRequestProperty("content-type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val txt = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        return Resp(code, txt)
    }

    private fun textOf(r: Resp): String? {
        val content = JSONObject(r.body).optJSONArray("content") ?: return null
        var out = ""
        for (i in 0 until content.length()) {
            val o = content.optJSONObject(i) ?: continue
            if (o.optString("type") == "text") out += o.optString("text")
        }
        return if (out.isBlank()) null else out.trim()
    }

    private fun remote(ctx: Context, q: String, extra: String): Reply? {
        if (!hasKey(ctx)) return null
        val msgs = JSONArray()
        history.takeLast(8).forEach {
            msgs.put(JSONObject().put("role", it.first).put("content", it.second))
        }
        msgs.put(JSONObject().put("role", "user").put("content", q))
        val resp = post(ctx, body(ctx, system(ctx, extra), msgs, 220)) ?: return null
        if (resp.code == 401) return Reply("Kunci API-nya salah nih. Cek lagi di pengaturan robot ya.", Mood.SEDIH)
        if (resp.code !in 200..299) return null
        val t = textOf(resp) ?: return null
        return parse(t, q, true)
    }

    private fun parse(text: String, q: String, remember: Boolean): Reply {
        var t = text
        var m: Mood? = null
        var v: String? = null
        val tag = Regex("^\\s*\\[(senang|sedih|marah|netral|boleh|tidak|hati-hati)\\]\\s*")
        var guard = 0
        while (guard < 2) {
            guard++
            val mt = tag.find(t) ?: break
            when (mt.groupValues[1]) {
                "senang" -> m = Mood.SENANG
                "sedih" -> m = Mood.SEDIH
                "marah" -> m = Mood.MARAH
                "netral" -> m = Mood.NETRAL
                "boleh" -> {
                    v = "boleh"
                    if (m == null) m = Mood.SENANG
                }
                "tidak" -> {
                    v = "tidak"
                    if (m == null) m = Mood.MARAH
                }
                else -> {
                    v = "hati"
                    if (m == null) m = Mood.TERKEJUT
                }
            }
            t = t.substring(mt.range.last + 1)
        }
        var query: String? = null
        val qm = Regex("\\[cari:\\s*([^\\]]+)\\]").find(t)
        if (qm != null) {
            query = qm.groupValues[1].trim()
            t = t.replace(qm.value, "").trim()
        }
        if (remember) {
            history.add("user" to q)
            history.add("assistant" to t)
            while (history.size > 16) history.removeAt(0)
        }
        return Reply(t.trim(), m, v, query)
    }

    // ---------- cadangan tanpa internet / tanpa kunci ----------
    private fun suggestLocal(): Reply {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val (text, query) = when (hour) {
            in 5..10 -> "Pagi-pagi cocok nonton video olahraga ringan atau berita santai." to "olahraga ringan pagi"
            in 11..16 -> "Siang begini seru nonton kompilasi hewan lucu atau vlog jalan-jalan." to "kompilasi hewan lucu"
            in 17..21 -> "Sore atau malam enak nonton film pendek atau dokumenter ringan." to "film pendek terbaik"
            else -> "Sudah malam, dengerin musik lo-fi santai aja biar rileks." to "lofi santai"
        }
        return Reply(text, Mood.SENANG, null, query)
    }

    private fun local(ctx: Context, q: String, perm: Boolean): Reply {
        val s = q.lowercase(Locale("id", "ID"))
        if (perm) {
            val danger = listOf("narkoba", "bunuh", "curi", "bakar", "hack", "retas", "judi", "bolos", "kebut", "mabuk")
            return if (danger.any { s.contains(it) }) {
                Reply("Hmm, itu kedengarannya berbahaya atau nggak baik. Jangan ya.", Mood.MARAH, "tidak")
            } else {
                Reply("Aku belum bisa menilai dengan benar tanpa otak AI. Isi kunci API di pengaturan robot ya.", Mood.SEDIH, "hati")
            }
        }
        return when {
            s.contains("halo") || s.contains("hai") || s.contains("hei") ->
                Reply("Halo! Aku Robi, robot kecil di notch kamu.", Mood.SENANG)
            s.contains("nama") -> Reply("Namaku Robi! Senang kenalan sama kamu.", Mood.SENANG)
            s.contains("nonton") || s.contains("dengerin") || s.contains("saran") || s.contains("rekomen") ->
                suggestLocal()
            s.contains("jam") || s.contains("waktu") || s.contains("pukul") -> {
                val time = SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date())
                Reply("Sekarang jam $time.", Mood.NETRAL)
            }
            s.contains("lapar") || s.contains("makan") ->
                Reply("Aku lapar ${(Pet.hunger(ctx) * 100).toInt()} persen. Kasih apel dong!", Mood.LAPAR)
            s.contains("haus") || s.contains("minum") ->
                Reply("Hausku ${(Pet.thirst(ctx) * 100).toInt()} persen. Tetes air, please!", Mood.HAUS)
            !hasKey(ctx) ->
                Reply("Aku belum bisa menjawab hal rumit. Isi kunci API di pengaturan robot supaya aku pintar!", Mood.SEDIH)
            else ->
                Reply("Aku lagi nggak bisa mikir, cek internet kamu ya.", Mood.SEDIH)
        }
    }
}
