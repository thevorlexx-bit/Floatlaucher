package com.example.floatlauncher

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "Float Launcher\nAktifkan panel: gagang di kanan untuk membuka aplikasi lain, ikon ♪ di kiri untuk pemutar lagu."
            textSize = 16f
            gravity = Gravity.CENTER
        })
        root.addView(Button(this).apply {
            text = "Aktifkan panel"
            setOnClickListener { start() }
        })
        root.addView(Button(this).apply {
            text = "Matikan panel"
            setOnClickListener { stopService(Intent(this@MainActivity, OverlayService::class.java)) }
        })
        root.addView(TextView(this).apply {
            text = "\nPemutar Lagu"
            textSize = 18f
            gravity = Gravity.CENTER
        })
        root.addView(Button(this).apply {
            text = "Pilih lagu"
            setOnClickListener { pickSongs() }
        })
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }
    }

    private fun ensureOverlay(): Boolean {
        if (Settings.canDrawOverlays(this)) return true
        Toast.makeText(this, "Beri izin tampil di atas aplikasi lain dulu", Toast.LENGTH_LONG).show()
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")))
        return false
    }

    private fun start() {
        if (!ensureOverlay()) return
        startForegroundService(Intent(this, OverlayService::class.java))
        moveTaskToBack(true)
    }

    private fun pickSongs() {
        if (!ensureOverlay()) return
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, 2)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 2 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<String>()
        val clip = data.clipData
        if (clip != null) {
            for (n in 0 until clip.itemCount) uris.add(clip.getItemAt(n).uri.toString())
        } else {
            data.data?.let { uris.add(it.toString()) }
        }
        uris.forEach {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        startForegroundService(Intent(this, OverlayService::class.java).apply {
            action = "SONGS"
            putStringArrayListExtra("uris", uris)
        })
        Toast.makeText(this, "Lagu dimainkan. Ketuk ikon ♪ di kiri layar", Toast.LENGTH_LONG).show()
    }
}
