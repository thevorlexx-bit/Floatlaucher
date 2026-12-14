package com.example.floatlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

private class ChipRow(val view: View, val select: (Int) -> Unit)

class MusicActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var homeScroll: ScrollView
    private lateinit var homeCol: LinearLayout
    private lateinit var libScroll: ScrollView
    private lateinit var libCol: LinearLayout
    private lateinit var searchScroll: ScrollView
    private lateinit var searchInput: EditText
    private lateinit var searchResults: LinearLayout
    private lateinit var playerView: LinearLayout
    private lateinit var miniBar: LinearLayout
    private lateinit var miniArtImg: ImageView
    private lateinit var miniTitle: TextView
    private lateinit var miniPlay: IconView
    private lateinit var pArt: FrameLayout
    private lateinit var pArtImg: ImageView
    private lateinit var pTitle: TextView
    private lateinit var pArtist: TextView
    private lateinit var pSeek: SeekBar
    private lateinit var pTime: TextView
    private lateinit var pPlay: IconView
    private lateinit var pHeart: IconView
    private lateinit var pDl: FrameLayout
    private lateinit var sleepInfo: TextView
    private lateinit var navIcons: List<IconView>
    private var tabViews: List<View> = emptyList()
    private var currentTab = 0 // 0 beranda, 1 pustaka, 2 cari, 3 pemutar
    private var dragging = false
    private var lastTrackId: String? = null
    private var lastMiniId: String? = null
    private var lastOnline = true

    // data beranda
    private lateinit var mixTitle: TextView
    private lateinit var mixBox: LinearLayout
    private lateinit var favRow: LinearLayout
    private var mixTracks: List<Track> = emptyList()
    private var mixExpanded = false
    private var mixGen = 0
    private var searchGen = 0
    private var genreRow: ChipRow? = null
    private var regionRow: ChipRow? = null

    private val rows = mutableListOf<Pair<String, View>>()
    private val dlBoxes = mutableListOf<Pair<Track, FrameLayout>>()

    private val genres = listOf(
        "Semua" to null, "Pop" to "Pop", "Elektronik" to "Electronic", "Hip-Hop" to "Hip-Hop/Rap",
        "Rock" to "Rock", "Lo-Fi" to "Lo-Fi", "Jazz" to "Jazz", "Dunia" to "World",
        "Latin" to "Latin", "R&B" to "R&B/Soul", "Ambient" to "Ambient", "Akustik" to "Acoustic",
        "Reggae" to "Reggae", "Klasik" to "Classical"
    )
    private val regions = listOf(
        "Indonesia" to "indonesia", "Korea" to "korean", "Jepang" to "japan", "India" to "india",
        "Latin" to "latino", "Afrika" to "afrobeats", "Arab" to "arab", "Eropa" to "europe", "Brasil" to "brasil"
    )
    private val palettes = listOf(
        "#C8672B" to "#4A2410", "#3F6FD9" to "#14214A", "#2E9B6B" to "#0E3B2A",
        "#B8439B" to "#3E1536", "#7A55D6" to "#251A52", "#D6A12E" to "#4A3310"
    )

    private val listener: () -> Unit = { runOnUiThread { refresh() } }
    private val tick = object : Runnable {
        override fun run() {
            updateProgress()
            ui.postDelayed(this, 500)
        }
    }
    private val searchRun = Runnable { doSearch(searchInput.text.toString()) }

    // =====================================================
    //  util
    // =====================================================
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun <T : View> T.fx(): T {
        pressFx()
        return this
    }

    private fun grad(
        c1: String, c2: String, r: Int = 0,
        o: GradientDrawable.Orientation = GradientDrawable.Orientation.TOP_BOTTOM
    ) = GradientDrawable(o, intArrayOf(Color.parseColor(c1), Color.parseColor(c2)))
        .apply { cornerRadius = dp(r).toFloat() }

    private fun palOf(i: Int) = palettes[((i % palettes.size) + palettes.size) % palettes.size]

    private fun label(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.WHITE)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun note(t: String) = label(t, 13f).apply {
        alpha = 0.65f
        setPadding(dp(4), dp(10), dp(4), dp(10))
    }

    private fun lpTop(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun fmt(ms: Int) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

    private fun glassCircle() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor("#33FFFFFF"))
        setStroke(dp(1), Color.parseColor("#44FFFFFF"))
    }

    private fun chip(t: String, onClick: () -> Unit) = TextView(this).apply {
        text = t
        textSize = 13f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#26FFFFFF"))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }
        setOnClickListener { onClick() }
        pressFx()
    }

    private fun fade(show: View, hide: View) {
        show.animate().cancel()
        hide.animate().cancel()
        show.alpha = 0f
        show.translationY = dp(16).toFloat()
        show.visibility = View.VISIBLE
        show.animate().alpha(1f).translationY(0f).setDuration(320)
            .setInterpolator(DecelerateInterpolator(1.5f)).start()
        hide.animate().alpha(0f).setDuration(180).withEndAction { hide.visibility = View.GONE }.start()
    }

    private fun chipRow(items: List<String>, selected: Int, onPick: (Int) -> Unit): ChipRow {
        val sc = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val views = ArrayList<TextView>()
        fun style(sel: Int) {
            views.forEachIndexed { i, v ->
                v.setTextColor(if (i == sel) Color.BLACK else Color.WHITE)
                v.background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (i == sel) "#F3C6FF" else "#26FFFFFF"))
                    cornerRadius = dp(18).toFloat()
                }
            }
        }
        items.forEachIndexed { i, name ->
            val v = label(name, 13f, true).apply {
                setPadding(dp(16), dp(9), dp(16), dp(9))
                setOnClickListener {
                    style(i)
                    onPick(i)
                }
                pressFx()
            }
            views.add(v)
            row.addView(v, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8), 0) })
        }
        style(selected)
        sc.addView(row)
        return ChipRow(sc) { style(it) }
    }

    // =====================================================
    //  siklus hidup
    // =====================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MusicController.init(this)
        val frame = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#161E2B"), Color.parseColor("#0B0E12"))
            )
        }
        homeCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(220))
        }
        homeScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(homeCol)
        }
        libCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(220))
        }
        libScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
            addView(libCol)
        }
        val searchCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(220))
        }
        searchScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
            addView(searchCol)
        }
        frame.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))
        frame.addView(libScroll, FrameLayout.LayoutParams(-1, -1))
        frame.addView(searchScroll, FrameLayout.LayoutParams(-1, -1))
        buildPlayer()
        frame.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        tabViews = listOf(homeScroll, libScroll, searchScroll, playerView)
        buildSearch(searchCol)
        buildMini(frame)
        buildNav(frame)
        setContentView(frame)
        buildHome()
    }

    override fun onResume() {
        super.onResume()
        MusicController.addListener(listener)
        if (Net.isOnline(this) != lastOnline) buildHome()
        refresh()
        ui.post(tick)
    }

    override fun onPause() {
        super.onPause()
        MusicController.removeListener(listener)
        ui.removeCallbacks(tick)
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (currentTab != 0) showTab(0) else super.onBackPressed()
    }

    private fun showTab(i: Int) {
        if (i == currentTab) return
        val old = tabViews[currentTab]
        val new = tabViews[i]
        currentTab = i
        fade(new, old)
        if (i == 1) buildLib()
        updateNav()
        refresh()
    }

    private fun updateNav() {
        navIcons.forEachIndexed { i, v -> v.setPalette(if (i == currentTab) Cine.VIOLET else Cine.WHITE) }
    }

    // =====================================================
    //  mini player & navigasi
    // =====================================================
    private fun buildMini(frame: FrameLayout) {
        miniBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61C232D"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            visibility = View.GONE
            setOnClickListener { showTab(3) }
        }
        val artBox = FrameLayout(this).apply {
            background = grad("#3A4858", "#1B2330", 12)
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        miniArtImg = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        artBox.addView(miniArtImg, FrameLayout.LayoutParams(-1, -1))
        miniBar.addView(artBox, LinearLayout.LayoutParams(dp(44), dp(44)))
        miniTitle = label("", 14f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(12), 0, dp(8), 0)
        }
        miniBar.addView(miniTitle, LinearLayout.LayoutParams(0, -2, 1f))
        miniPlay = IconView(this, Ic.PLAY, Cine.WHITE, 10).apply {
            setOnClickListener { MusicController.toggle() }
        }.fx()
        miniBar.addView(miniPlay, LinearLayout.LayoutParams(dp(44), dp(44)))
        miniBar.addView(IconView(this, Ic.NEXT, Cine.WHITE, 10).apply {
            setOnClickListener { MusicController.next() }
        }.fx(), LinearLayout.LayoutParams(dp(44), dp(44)))
        frame.addView(miniBar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(dp(14), 0, dp(14), dp(92))
        })
    }

    private fun buildNav(frame: FrameLayout) {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6161C26"))
                cornerRadius = dp(30).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
        }
        val list = ArrayList<IconView>()
        listOf(Ic.HOME, Ic.LIST, Ic.SEARCH, Ic.MUSIC).forEachIndexed { i, ic ->
            val v = IconView(this, ic, if (i == 0) Cine.VIOLET else Cine.WHITE, 18).apply {
                setOnClickListener { showTab(i) }
            }.fx()
            list.add(v)
            nav.addView(v, LinearLayout.LayoutParams(dp(62), dp(60)))
        }
        navIcons = list
        frame.addView(nav, FrameLayout.LayoutParams(-2, dp(60), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(18)
        })
    }

    // =====================================================
    //  BERANDA
    // =====================================================
    private fun buildHome() {
        rows.removeAll { !it.second.isAttachedToWindow }
        dlBoxes.removeAll { !it.second.isAttachedToWindow }
        homeCol.removeAllViews()
        lastOnline = Net.isOnline(this)

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(label("Beranda", 30f, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(label(if (lastOnline) "● online" else "● offline", 12f, true).apply {
            setTextColor(Color.parseColor(if (lastOnline) "#12C7A5" else "#FF9F2E"))
        })
        homeCol.addView(head)

        if (!lastOnline) {
            homeCol.addView(label("Kamu sedang offline. Hanya lagu yang sudah diunduh yang bisa diputar.", 13f)
                .apply {
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = grad("#3A2412", "#1B120B", 14)
                }, lpTop(12))
        }

        val streakRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = grad("#3A2412", "#1B120B", 18)
        }
        streakRow.addView(IconView(this, Ic.BOLT, Cine.AMBER), LinearLayout.LayoutParams(dp(24), dp(24)))
        streakRow.addView(label("${Streak.count(this)} hari beruntun", 15f).apply { setPadding(dp(10), 0, 0, 0) })
        homeCol.addView(streakRow, lpTop(14))

        homeCol.addView(label("Selera kamu", 20f, true), lpTop(22))
        val g = chipRow(genres.map { it.first }, 0) { i ->
            regionRow?.select?.invoke(-1)
            val genre = genres[i].second
            loadMix(if (genre == null) "Mix lagu" else "Mix ${genres[i].first}") {
                Api.trending(genre, "week", 25)
            }
        }
        genreRow = g
        homeCol.addView(g.view, lpTop(6))

        val mixHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        mixTitle = label("Mix lagu", 20f, true)
        mixHead.addView(mixTitle, LinearLayout.LayoutParams(0, -2, 1f))
        mixHead.addView(IconView(this, Ic.PLAY, Cine.VIOLET, 6).apply {
            background = glassCircle()
            setOnClickListener { if (mixTracks.isNotEmpty()) playList(mixTracks, 0) }
        }.fx(), LinearLayout.LayoutParams(dp(40), dp(40)))
        homeCol.addView(mixHead, lpTop(22))
        mixBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        homeCol.addView(mixBox, lpTop(6))

        homeCol.addView(label("Favorit selamanya!", 20f, true), lpTop(24))
        val favScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        favRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        favScroll.addView(favRow)
        homeCol.addView(favScroll, lpTop(8))

        homeCol.addView(label("Musik dunia", 20f, true), lpTop(24))
        val r = chipRow(regions.map { it.first }, -1) { i ->
            genreRow?.select?.invoke(-1)
            val q = regions[i].second
            loadMix("Mix ${regions[i].first}") { Api.search(q, 30) }
        }
        regionRow = r
        homeCol.addView(r.view, lpTop(6))

        mixExpanded = false
        if (lastOnline) {
            loadMix("Mix lagu") { Api.trending(null, "week", 25) }
            loadFavs()
        } else {
            mixTitle.text = "Unduhan kamu"
            mixTracks = Store.downloads(this)
            renderMix()
            favRow.addView(note("Sambungkan internet untuk melihat favorit dunia."))
        }
    }

    private fun loadMix(title: String, loader: () -> List<Track>) {
        mixTitle.text = title
        mixExpanded = false
        mixBox.removeAllViews()
        mixBox.addView(note("Memuat..."))
        val gen = ++mixGen
        Thread {
            try {
                val r = loader()
                runOnUiThread {
                    if (gen == mixGen && !isDestroyed) {
                        mixTracks = r
                        renderMix()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (gen == mixGen && !isDestroyed) {
                        mixBox.removeAllViews()
                        mixBox.addView(note("Gagal memuat. Ketuk untuk coba lagi.").apply {
                            setOnClickListener { loadMix(title, loader) }
                        })
                    }
                }
            }
        }.start()
    }

    private fun renderMix() {
        rows.removeAll { !it.second.isAttachedToWindow }
        dlBoxes.removeAll { !it.second.isAttachedToWindow }
        mixBox.removeAllViews()
        if (mixTracks.isEmpty()) {
            mixBox.addView(note("Belum ada lagu di sini."))
            return
        }
        val shown = if (mixExpanded) mixTracks else mixTracks.take(6)
        shown.forEachIndexed { i, t ->
            val row = trackRow(t, mixTracks, i)
            mixBox.addView(row, lpTop(2))
            row.alpha = 0f
            row.translationY = dp(12).toFloat()
            row.animate().alpha(1f).translationY(0f).setStartDelay(i * 40L).setDuration(300)
                .setInterpolator(DecelerateInterpolator(1.5f)).start()
        }
        if (mixTracks.size > 6) {
            mixBox.addView(label(
                if (mixExpanded) "Sembunyikan" else "Lihat semua ${mixTracks.size} lagu", 13f, true
            ).apply {
                setTextColor(Color.parseColor("#F3C6FF"))
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(6))
                setOnClickListener {
                    mixExpanded = !mixExpanded
                    renderMix()
                }
            })
        }
        refresh()
    }

    private fun loadFavs() {
        favRow.removeAllViews()
        favRow.addView(note("Memuat..."))
        Thread {
            try {
                val r = Api.trending(null, "allTime", 12)
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    favRow.removeAllViews()
                    r.forEachIndexed { i, t -> favRow.addView(albumCard(t, r, i)) }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    favRow.removeAllViews()
                    favRow.addView(note("Gagal memuat favorit."))
                }
            }
        }.start()
    }

    private fun albumCard(t: Track, list: List<Track>, idx: Int): View {
        val (a1, a2) = palOf(idx)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { playList(list, idx) }
            pressFx()
        }
        val art = FrameLayout(this).apply {
            background = grad(a1, a2, 18, GradientDrawable.Orientation.TL_BR)
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        art.addView(label(t.title.take(1).uppercase(), 30f, true).apply { gravity = Gravity.CENTER },
            FrameLayout.LayoutParams(-1, -1))
        val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        art.addView(iv, FrameLayout.LayoutParams(-1, -1))
        ImageLoader.load(t.art, iv)
        col.addView(art, LinearLayout.LayoutParams(dp(142), dp(142)))
        col.addView(label(t.title, 13f, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(8), 0, 0)
        }, LinearLayout.LayoutParams(dp(142), -2))
        col.addView(label(t.artist, 11f).apply {
            alpha = 0.6f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(dp(142), -2))
        return col.also {
            it.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(12), 0) }
        }
    }

    // =====================================================
    //  baris lagu (dipakai di semua tab)
    // =====================================================
    private fun trackRow(t: Track, list: List<Track>, idx: Int): View {
        val (a1, a2) = palOf(idx)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(6), dp(8))
            setOnClickListener { playList(list, idx) }
            pressFx()
        }
        val artBox = FrameLayout(this).apply {
            background = grad(a1, a2, 12, GradientDrawable.Orientation.TL_BR)
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        artBox.addView(label(t.title.take(1).uppercase(), 18f, true).apply { gravity = Gravity.CENTER },
            FrameLayout.LayoutParams(-1, -1))
        val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        artBox.addView(iv, FrameLayout.LayoutParams(-1, -1))
        ImageLoader.load(t.art, iv)
        row.addView(artBox, LinearLayout.LayoutParams(dp(50), dp(50)))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(6), 0)
        }
        col.addView(label(t.title, 15f, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        val dur = if (t.durationSec > 0) "  ·  ${fmt(t.durationSec * 1000)}" else ""
        col.addView(label(t.artist + dur, 12f).apply {
            alpha = 0.6f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))

        val fav = Store.isFav(this, t.id)
        row.addView(IconView(this, Ic.HEART, if (fav) Cine.PINK else Cine.WHITE, 9).apply {
            filled = fav
            setOnClickListener {
                val now = Store.toggleFav(this@MusicActivity, t)
                filled = now
                setPalette(if (now) Cine.PINK else Cine.WHITE)
                animate().cancel()
                scaleX = 0.6f
                scaleY = 0.6f
                animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(OvershootInterpolator(3f)).start()
                if (pHeartTrackId() == t.id) refresh()
            }
            pressFx()
        }, LinearLayout.LayoutParams(dp(38), dp(38)))

        if (t.localUri == null) {
            val dl = FrameLayout(this)
            bindDl(dl, t)
            dlBoxes.add(t to dl)
            row.addView(dl, LinearLayout.LayoutParams(dp(42), dp(38)))
        }
        rows.add(t.id to row)
        return row
    }

    private fun pHeartTrackId(): String? = MusicController.current()?.id

    private fun bindDl(box: FrameLayout, t: Track) {
        box.removeAllViews()
        val p = Downloader.progress[t.id]
        when {
            t.localPath != null || Store.downloaded(this, t.id) != null -> {
                box.addView(IconView(this, Ic.CHECK, Cine.TEAL, 9).apply {
                    setOnClickListener {
                        Toast.makeText(this@MusicActivity,
                            "Sudah diunduh. Tahan untuk menghapus.", Toast.LENGTH_SHORT).show()
                    }
                    setOnLongClickListener {
                        Store.removeDownload(this@MusicActivity, t.id)
                        Toast.makeText(this@MusicActivity, "Unduhan dihapus", Toast.LENGTH_SHORT).show()
                        onDlUpdate(t.id)
                        if (currentTab == 1) buildLib()
                        true
                    }
                    pressFx()
                }, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
            }
            p != null -> {
                box.addView(label("$p%", 11f, true).apply {
                    setTextColor(Color.parseColor("#FFD54A"))
                    gravity = Gravity.CENTER
                }, FrameLayout.LayoutParams(-1, -1))
            }
            else -> {
                box.addView(IconView(this, Ic.DOWNLOAD, Cine.WHITE, 9).apply {
                    setOnClickListener { startDownload(t) }
                    pressFx()
                }, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
            }
        }
    }

    private fun startDownload(t: Track) {
        if (!Net.isOnline(this)) {
            Toast.makeText(this, "Perlu internet untuk mengunduh", Toast.LENGTH_SHORT).show()
            return
        }
        Downloader.start(this, t, { id -> onDlUpdate(id) }, { ok ->
            if (!isDestroyed) {
                Toast.makeText(this,
                    if (ok) "\"${t.title}\" siap didengar offline" else "Gagal mengunduh", Toast.LENGTH_SHORT).show()
                if (currentTab == 1) buildLib()
            }
        })
    }

    private fun onDlUpdate(id: String) {
        if (isDestroyed) return
        dlBoxes.filter { it.first.id == id && it.second.isAttachedToWindow }.forEach { bindDl(it.second, it.first) }
        if (MusicController.current()?.id == id) MusicController.current()?.let { bindDl(pDl, it) }
    }

    private fun playList(list: List<Track>, idx: Int) {
        val t = list.getOrNull(idx) ?: return
        val offlineOk = t.localPath != null || t.localUri != null || Store.downloaded(this, t.id) != null
        if (!offlineOk && !Net.isOnline(this)) {
            Toast.makeText(this, "Perlu internet. Unduh dulu untuk didengar offline.", Toast.LENGTH_LONG).show()
            return
        }
        val q = list.map { Store.downloaded(this, it.id) ?: it }
        MusicController.setQueue(this, q, idx)
        startForegroundService(Intent(this, OverlayService::class.java))
    }

    // =====================================================
    //  PUSTAKA
    // =====================================================
    private fun buildLib() {
        rows.removeAll { !it.second.isAttachedToWindow }
        dlBoxes.removeAll { !it.second.isAttachedToWindow }
        libCol.removeAllViews()
        libCol.addView(label("Pustaka", 30f, true))
        libCol.addView(chip("+ Pilih lagu dari HP") { pickLocal() }, lpTop(14))

        fun section(title: String, list: List<Track>, empty: String) {
            libCol.addView(label(title, 20f, true), lpTop(24))
            if (list.isEmpty()) {
                libCol.addView(note(empty))
            } else {
                list.forEachIndexed { i, t -> libCol.addView(trackRow(t, list, i), lpTop(2)) }
            }
        }
        section("Unduhan (offline)", Store.downloads(this), "Belum ada unduhan. Ketuk ikon ↓ pada lagu.")
        section("Favorit", Store.favorites(this), "Belum ada favorit. Ketuk ikon hati pada lagu.")
        section("Dari HP", Store.locals(this), "Belum ada lagu dari HP.")
        refresh()
    }

    private fun pickLocal() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, 2)
    }

    private fun nameOf(uri: Uri): String = runCatching {
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        }
    }.getOrNull()?.substringBeforeLast('.') ?: "lagu"

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 2 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (n in 0 until clip.itemCount) uris.add(clip.getItemAt(n).uri)
        } else {
            data.data?.let { uris.add(it) }
        }
        uris.forEach {
            runCatching {
                contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val tracks = uris.map {
            Track("local:" + it.toString().hashCode(), nameOf(it), "Dari HP", null, 0, null, null, it.toString())
        }
        Store.addLocals(this, tracks)
        buildLib()
        if (tracks.isNotEmpty()) playList(tracks, 0)
    }

    // =====================================================
    //  CARI
    // =====================================================
    private fun buildSearch(col: LinearLayout) {
        col.addView(label("Cari", 30f, true))
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(2), dp(14), dp(2))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26FFFFFF"))
                cornerRadius = dp(22).toFloat()
            }
        }
        bar.addView(IconView(this, Ic.SEARCH, Cine.WHITE), LinearLayout.LayoutParams(dp(22), dp(22)))
        searchInput = EditText(this).apply {
            hint = "Cari lagu, artis, negara..."
            setHintTextColor(Color.parseColor("#88FFFFFF"))
            setTextColor(Color.WHITE)
            textSize = 15f
            background = null
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(12), dp(13), dp(4), dp(13))
            setOnEditorActionListener { _, _, _ ->
                ui.removeCallbacks(searchRun)
                doSearch(text.toString())
                true
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    ui.removeCallbacks(searchRun)
                    ui.postDelayed(searchRun, 600)
                }
            })
        }
        bar.addView(searchInput, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(bar, lpTop(14))
        searchResults = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(searchResults, lpTop(12))
        searchResults.addView(note("Ketik nama lagu, artis, atau negara."))
    }

    private fun doSearch(q: String) {
        val query = q.trim()
        searchResults.removeAllViews()
        if (query.isEmpty()) {
            searchResults.addView(note("Ketik nama lagu, artis, atau negara."))
            return
        }
        if (!Net.isOnline(this)) {
            searchResults.addView(note("Pencarian butuh internet."))
            return
        }
        searchResults.addView(note("Mencari..."))
        val gen = ++searchGen
        Thread {
            try {
                val r = Api.search(query, 30)
                runOnUiThread {
                    if (gen != searchGen || isDestroyed) return@runOnUiThread
                    rows.removeAll { !it.second.isAttachedToWindow }
                    dlBoxes.removeAll { !it.second.isAttachedToWindow }
                    searchResults.removeAllViews()
                    if (r.isEmpty()) searchResults.addView(note("Tidak ada hasil."))
                    r.forEachIndexed { i, t -> searchResults.addView(trackRow(t, r, i), lpTop(2)) }
                    refresh()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (gen != searchGen || isDestroyed) return@runOnUiThread
                    searchResults.removeAllViews()
                    searchResults.addView(note("Gagal mencari. Periksa internet."))
                }
            }
        }.start()
    }

    // =====================================================
    //  PEMUTAR PENUH
    // =====================================================
    private fun buildPlayer() {
        playerView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(44), dp(28), dp(120))
            visibility = View.GONE
        }
        val backRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), dp(16), dp(6))
            setOnClickListener { showTab(0) }
        }
        backRow.addView(IconView(this, Ic.BACK, Cine.WHITE), LinearLayout.LayoutParams(dp(22), dp(22)))
        backRow.addView(label("Lagu sekarang", 14f).apply {
            alpha = 0.8f
            setPadding(dp(6), 0, 0, 0)
        })
        playerView.addView(backRow, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.START })

        val side = minOf(resources.displayMetrics.widthPixels - dp(56), dp(320))
        pArt = FrameLayout(this).apply {
            background = grad("#3A4858", "#1B2330", 28, GradientDrawable.Orientation.TL_BR)
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        pArtImg = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        pArt.addView(pArtImg, FrameLayout.LayoutParams(-1, -1))
        playerView.addView(pArt, LinearLayout.LayoutParams(side, side).apply { topMargin = dp(20) })

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pTitle = label("Belum ada lagu", 22f, true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        pArtist = label("", 14f).apply { alpha = 0.7f }
        tcol.addView(pTitle)
        tcol.addView(pArtist)
        titleRow.addView(tcol, LinearLayout.LayoutParams(0, -2, 1f))
        pDl = FrameLayout(this)
        titleRow.addView(pDl, LinearLayout.LayoutParams(dp(44), dp(40)))
        pHeart = IconView(this, Ic.HEART, Cine.WHITE, 6).apply {
            setOnClickListener { toggleFav() }
        }.fx()
        titleRow.addView(pHeart, LinearLayout.LayoutParams(dp(40), dp(40)))
        playerView.addView(titleRow, lpTop(22))

        pSeek = SeekBar(this).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
                override fun onStopTrackingTouch(s: SeekBar?) {
                    MusicController.seekTo(s?.progress ?: 0)
                    dragging = false
                }
            })
        }
        playerView.addView(pSeek, lpTop(14))
        pTime = label("0:00 / 0:00", 12f).apply { alpha = 0.7f }
        playerView.addView(pTime)

        val ctrl = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        ctrl.addView(IconView(this, Ic.PREV, Cine.WHITE, 12).apply {
            setOnClickListener { MusicController.prev() }
        }.fx(), LinearLayout.LayoutParams(dp(52), dp(52)))
        pPlay = IconView(this, Ic.PLAY, Cine.WHITE, 22).apply {
            background = glassCircle()
            setOnClickListener { MusicController.toggle() }
        }.fx()
        ctrl.addView(pPlay, LinearLayout.LayoutParams(dp(78), dp(78)).apply {
            setMargins(dp(20), 0, dp(20), 0)
        })
        ctrl.addView(IconView(this, Ic.NEXT, Cine.WHITE, 12).apply {
            setOnClickListener { MusicController.next() }
        }.fx(), LinearLayout.LayoutParams(dp(52), dp(52)))
        playerView.addView(ctrl, lpTop(14))

        val sleepRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sleepRow.addView(IconView(this, Ic.TIMER, Cine.VIOLET), LinearLayout.LayoutParams(dp(20), dp(20)))
        sleepInfo = label("Timer tidur mati", 12f).apply {
            alpha = 0.7f
            setPadding(dp(6), 0, dp(10), 0)
        }
        sleepRow.addView(sleepInfo, LinearLayout.LayoutParams(0, -2, 1f))
        listOf(15, 30, 60).forEach { m ->
            sleepRow.addView(chip("${m}m") { MusicController.startSleep(m) },
                LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(4), 0, 0, 0) })
        }
        sleepRow.addView(chip("Batal") { MusicController.cancelSleep() },
            LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(4), 0, 0, 0) })
        playerView.addView(sleepRow, lpTop(14))
    }

    private fun toggleFav() {
        val t = MusicController.current() ?: return
        Store.toggleFav(this, t)
        refresh()
        pHeart.animate().cancel()
        pHeart.scaleX = 0.6f
        pHeart.scaleY = 0.6f
        pHeart.animate().scaleX(1f).scaleY(1f).setDuration(420)
            .setInterpolator(OvershootInterpolator(3f)).start()
    }

    // =====================================================
    //  penyegaran tampilan
    // =====================================================
    private fun refresh() {
        val c = MusicController
        val t = c.current()
        c.lastError?.let {
            Toast.makeText(this, it, Toast.LENGTH_LONG).show()
            c.lastError = null
        }

        val showMini = currentTab != 3 && t != null
        if (showMini && miniBar.visibility != View.VISIBLE) {
            miniBar.animate().cancel()
            miniBar.alpha = 0f
            miniBar.translationY = dp(30).toFloat()
            miniBar.visibility = View.VISIBLE
            miniBar.animate().alpha(1f).translationY(0f).setDuration(380)
                .setInterpolator(OvershootInterpolator(1.1f)).start()
        } else if (!showMini && miniBar.visibility == View.VISIBLE) {
            miniBar.animate().cancel()
            miniBar.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(180)
                .withEndAction {
                    if (currentTab == 3 || MusicController.current() == null) miniBar.visibility = View.GONE
                }.start()
        }
        miniTitle.text = if (c.loading) "Memuat..." else (t?.title ?: "")
        miniPlay.icon = if (c.isPlaying()) Ic.PAUSE else Ic.PLAY
        if (t != null && t.id != lastMiniId) {
            lastMiniId = t.id
            ImageLoader.load(t.art, miniArtImg)
        }

        // pemutar penuh
        pTitle.text = t?.title ?: "Belum ada lagu"
        pArtist.text = if (c.loading) "Memuat..." else (t?.artist ?: "")
        pPlay.icon = if (c.isPlaying()) Ic.PAUSE else Ic.PLAY
        val fav = t != null && Store.isFav(this, t.id)
        pHeart.filled = fav
        pHeart.setPalette(if (fav) Cine.PINK else Cine.WHITE)
        if (t != null) {
            if (t.localUri == null) bindDl(pDl, t) else pDl.removeAllViews()
            if (t.id != lastTrackId) {
                lastTrackId = t.id
                val (a1, a2) = palOf(c.index)
                pArt.background = grad(a1, a2, 28, GradientDrawable.Orientation.TL_BR)
                ImageLoader.load(t.art, pArtImg)
                pArt.animate().cancel()
                pArt.scaleX = 0.93f
                pArt.scaleY = 0.93f
                pArt.animate().scaleX(1f).scaleY(1f).setDuration(520)
                    .setInterpolator(OvershootInterpolator(2f)).start()
                pTitle.animate().cancel()
                pTitle.alpha = 0f
                pTitle.animate().alpha(1f).setDuration(360).start()
            }
        }
        val left = c.sleepLeftMin()
        sleepInfo.text = if (left > 0) "Berhenti dalam $left menit" else "Timer tidur mati"

        // sorot lagu yang sedang diputar
        rows.forEach { (id, v) ->
            v.background = if (t != null && id == t.id) grad("#26334A", "#1E2838", 14) else null
        }
        updateProgress()
    }

    private fun updateProgress() {
        val t = MusicController.current()
        var d = MusicController.duration()
        if (d <= 0 && t != null) d = t.durationSec * 1000
        val p = MusicController.position()
        pSeek.max = if (d > 0) d else 1
        if (!dragging) pSeek.progress = p
        pTime.text = "${fmt(p)} / ${fmt(d)}"
    }
}
