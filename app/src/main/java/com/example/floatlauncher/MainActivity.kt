package com.floatlauncher

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun text(value: String, size: Float, color: Int = Color.WHITE): TextView =
        TextView(this).apply { text = value; textSize = size; setTextColor(color); typeface = Typeface.DEFAULT_BOLD }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 12, 20)
        window.navigationBarColor = Color.BLACK

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
            setBackgroundColor(Color.rgb(9, 12, 20))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(text("FloatLauncher", 24f), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(text("●  92%", 13f, Color.rgb(100, 220, 180)))
        page.addView(header)

        val island = TextView(this).apply {
            text = "●  Robi siap membantu     )))"
            textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(dp(22), dp(14), dp(22), dp(14))
            setBackgroundColor(Color.BLACK)
        }
        val islandParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(28); bottomMargin = dp(28) }
        page.addView(island, islandParams)

        page.addView(text("Selamat datang!", 26f))
        page.addView(text("Akses cepat aplikasi dan fitur favoritmu.", 14f, Color.LTGRAY).apply {
            setPadding(0, dp(8), 0, dp(20))
        })

        val apps = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf("☎ Telepon", "◎ Kamera", "♫ Musik").forEach { label ->
            val b = Button(this).apply { text = label; textSize = 11f; isAllCaps = false }
            apps.addView(b, LinearLayout.LayoutParams(0, dp(62), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        page.addView(apps)

        section(page, "Control Center", "Wi-Fi     Bluetooth     Jangan Ganggu     Senter")
        section(page, "Floating Bubble Apps", "Buka aplikasi favorit dalam jendela mengambang (demo tampilan).")

        val robi = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(Color.rgb(24, 32, 48))
        }
        robi.addView(text("Robi AI", 18f))
        robi.addView(text("Asisten AI FloatLauncher. Sambungan OpenAI belum diaktifkan.", 13f, Color.LTGRAY).apply {
            setPadding(0, dp(6), 0, dp(10))
        })
        val input = EditText(this).apply {
            hint = "Tulis pesan untuk Robi…"
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            setSingleLine(true)
        }
        robi.addView(input)
        robi.addView(Button(this).apply {
            text = "Kirim (demo)"
            setOnClickListener {
                Toast.makeText(this@MainActivity, "Demo UI: API OpenAI belum dikonfigurasi.", Toast.LENGTH_LONG).show()
            }
        })
        page.addView(robi, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })

        page.addView(text("Prototype awal • belum mengubah launcher sistem", 11f, Color.GRAY).apply {
            setPadding(0, dp(18), 0, 0)
        })
        val scroll = ScrollView(this).apply { addView(page) }
        setContentView(scroll)
    }

    private fun section(parent: LinearLayout, title: String, body: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(Color.rgb(22, 28, 41))
        }
        box.addView(text(title, 17f))
        box.addView(text(body, 13f, Color.LTGRAY).apply { setPadding(0, dp(7), 0, 0) })
        parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
    }
}
