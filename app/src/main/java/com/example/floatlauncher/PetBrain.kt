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
    fun feed(ctx: Context) { sp(ctx).edit().putLong("fed", now()).apply() }
    fun water(ctx: Context) { sp(ctx).edit().putLong("water", now()).apply() }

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
            j > 0.65f -> Mood.SENANG
            j < 0.35f -> Mood.SEDIH
            else -> Mood.NETRAL
        }
    }
}

object Brain {
    class Reply(val text: String, val mood: Mood?)

    private val history = ArrayList<Pair<String, String>>()

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("robot", Context.MODE_PRIVATE)

    fun ask(ctx: Context, q: String, extra: String, cb: (Reply) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val r: Reply = (try {
                remote(app, q, extra)
            } catch (e: Exception) {
                null
            }) ?: local(app, q)
            Handler(Looper.getMainLooper()).post { cb(r) }
        }.start()
    }

    fun comment(ctx: Context, appName: String, title: String, cb: (Reply) -> Unit) {
        val key = prefs(ctx).getString("api_key", "")?.trim().orEmpty()
        if (key.isEmpty()) {
            cb(Reply("Wah, lagi nonton \"$title\" ya? Seru nggak?", Mood.SENANG))
            return
        }
        ask(
            ctx,
            "Komentari singkat apa yang sedang kutonton ini (1 kalimat, boleh bercanda).",
            "Pemilik sedang memutar atau menonton \"$title\" di $appName.",
            cb
        )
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

    private fun remote(ctx: Context, q: String, extra: String): Reply? {
        val sp = prefs(ctx)
        val key = sp.getString("api_key", "")?.trim().orEmpty()
        if (key.isEmpty() || !Net.isOnline(ctx)) return null
        val model = sp.getString("model", "claude-haiku-5-5")?.trim().orEmpty().ifEmpty { "claude-haiku-5-5" }
        val msgs = JSONArray()
        history.takeLast(8).forEach {
            msgs.put(JSONObject().put("role", it.first).put("content", it.second))
        }
        msgs.put(JSONObject().put("role", "user").put("content", q))
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 180)
            .put("system", system(ctx, extra))
            .put("messages", msgs)
        val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 10000
        c.readTimeout = 25000
        c.doOutput = true
        c.setRequestProperty("x-api-key", key)
        c.setRequestProperty("anthropic-version", "2023-06-01")
        c.setRequestProperty("content-type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val txt = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code == 401) return Reply("Kunci API-nya salah nih. Cek lagi di pengaturan robot ya.", Mood.SEDIH)
        if (code !in 200..299) return null
        val content = JSONObject(txt).optJSONArray("content") ?: return null
        var out = ""
        for (i in 0 until content.length()) {
            val o = content.optJSONObject(i) ?: continue
            if (o.optString("type") == "text") out += o.optString("text")
        }
        if (out.isBlank()) return null
        return parse(out.trim(), q)
    }

    private fun parse(text: String, q: String): Reply {
        var t = text
        var m: Mood? = null
        val mt = Regex("^\\s*\\[(senang|sedih|marah|netral)\\]\\s*").find(t)
        if (mt != null) {
            m = when (mt.groupValues[1]) {
                "senang" -> Mood.SENANG
                "sedih" -> Mood.SEDIH
                "marah" -> Mood.MARAH
                else -> Mood.NETRAL
            }
            t = t.substring(mt.range.last + 1)
        }
        history.add("user" to q)
        history.add("assistant" to t)
        while (history.size > 16) history.removeAt(0)
        return Reply(t.trim(), m)
    }

    private fun local(ctx: Context, q: String): Reply {
        val s = q.lowercase(Locale("id", "ID"))
        val key = prefs(ctx).getString("api_key", "")?.trim().orEmpty()
        return when {
            s.contains("halo") || s.contains("hai") || s.contains("hei") ->
                Reply("Halo! Aku Robi, robot kecil di notch kamu.", Mood.SENANG)
            s.contains("nama") -> Reply("Namaku Robi! Senang kenalan sama kamu.", Mood.SENANG)
            s.contains("jam") || s.contains("waktu") || s.contains("pukul") -> {
                val time = SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date())
                Reply("Sekarang jam $time.", Mood.NETRAL)
            }
            s.contains("lapar") || s.contains("makan") ->
                Reply("Aku lapar ${(Pet.hunger(ctx) * 100).toInt()} persen. Kasih apel dong!", Mood.LAPAR)
            s.contains("haus") || s.contains("minum") ->
                Reply("Hausku ${(Pet.thirst(ctx) * 100).toInt()} persen. Tetes air, please!", Mood.HAUS)
            key.isEmpty() ->
                Reply("Aku belum bisa menjawab hal rumit. Isi kunci API di pengaturan robot supaya aku pintar!", Mood.SEDIH)
            else ->
                Reply("Aku lagi nggak bisa mikir, cek internet kamu ya.", Mood.SEDIH)
        }
    }
}
