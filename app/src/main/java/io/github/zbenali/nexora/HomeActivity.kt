package io.github.zbenali.nexora

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.tv.TvContract
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.content.pm.PackageManager
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowInsetsController
import kotlin.math.abs
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class HomeActivity : Activity() {
    private lateinit var st: Store
    private lateinit var res: Resumes
    private val main = Handler(Looper.getMainLooper())
    /** Applis et vidéos se chargent à part : le réveil de Séance ne retarde pas les bannières. */
    private val io = Executors.newSingleThreadExecutor()
    private val net = Executors.newSingleThreadExecutor()
    private var u = 1f
    private lateinit var root: FrameLayout
    private lateinit var back: Backdrop
    private var une: Map<String, List<Card>> = emptyMap()
    private var scene = 0
    private var wanted: Cell? = null
    private val stage = Runnable { play() }
    private lateinit var clock: TextView
    private lateinit var wifiBtn: ImageView
    private val topItems = ArrayList<ImageView>()
    private var topAt = 0
    private lateinit var date: TextView
    private lateinit var heroTitle: TextView
    private lateinit var heroLine: TextView
    private lateinit var heroText: TextView
    private lateinit var play: TextView
    private lateinit var more: TextView
    private lateinit var tabs: LinearLayout
    private val sideItems = ArrayList<TextView>()
    private lateinit var box: FrameLayout
    private lateinit var lines: List<Line>
    private lateinit var vidRow: Strip
    private lateinit var recoRow: Strip
    private var cats: List<List<Card>> = List(5) { emptyList() }
    private var cat = 0
    private var reco: List<Card> = emptyList()
    private lateinit var favRow: Strip
    private var saver: Saver? = null
    /** Couleur d'accent, suit l'image sélectionnée. */
    private var hue = VIOLET
    private var tone: ValueAnimator? = null
    private var waking = false
    private val idle = Runnable { startSaver() }
    private lateinit var appRow: Strip
    private var zone = ROWS
    private var heroCard: Card? = null
    private var channels: List<Card> = emptyList()
    private var touched = false
    private var sideAt = 0
    /** Ligne choisie, même si son contenu n'est pas encore chargé. */
    private lateinit var cur: Strip
    private var apps: List<App> = emptyList()
    private var cards: List<Card>? = null
    private var moving = false
    private var menu: Menu? = null
    private var grid: Grid? = null
    private var stale = true

    private class Line(val title: View, val strip: Strip, val h: Float, var y: Float = 0f)
    private val rows get() = lines.filter { it.strip.visibility == View.VISIBLE && it.strip.cells.isNotEmpty() }.map { it.strip }
    private fun tr(i: Int, vararg a: Any) = getString(i, *a)

    private val tick = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = time() }
    private val pkgs = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (i.data?.schemeSpecificPart == SEANCE) st.dirty = true; loadAll() }
    }
    private val watch = object : ContentObserver(main) {
        override fun onChange(self: Boolean, uri: Uri?) {
            if (uri?.authority == SEANCE_LIST.authority) st.dirty = true
            stale = true; main.removeCallbacks(lazyVideos); main.postDelayed(lazyVideos, 1500)
        }
    }
    private val lazyVideos = Runnable { if (shown) loadVideos() }
    private var shown = false
    private var used = false
    private var reclaimed = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(null)
        st = Store(this); res = Resumes(this, st); depth3d = st.live
        u = resources.displayMetrics.run { maxOf(widthPixels, heightPixels) } / 1920f
        build()
        val f = IntentFilter().apply { addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package") }
        registerReceiver(pkgs, f)
        runCatching { contentResolver.registerContentObserver(SEANCE_LIST, true, watch) }
        runCatching { contentResolver.registerContentObserver(TvContract.WatchNextPrograms.CONTENT_URI, true, watch) }
        loadAll()
        if (has(YOUTUBE) && st.yt && !res.granted() && !st.asked) { st.asked = true; requestPermissions(arrayOf(PERM), 1) }
    }
    override fun onDestroy() { unregisterReceiver(pkgs); contentResolver.unregisterContentObserver(watch); io.shutdown(); net.shutdownNow(); super.onDestroy() }
    override fun onStart() {
        super.onStart(); shown = true; time(); watchLink()
        registerReceiver(tick, IntentFilter().apply { addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) })
        if (stale || st.dirty) loadVideos()
        wanted?.let { paint(it, true) }
    }
    override fun onStop() { main.removeCallbacks(idle); stopSaver(); unwatchLink(); shown = false; scene++; back.still(); unregisterReceiver(tick); super.onStop(); reclaim() }

    /** Certaines télés ouvrent leur appli TV juste après l'allumage : l'accueil repasse devant, une seule fois. */
    private fun reclaim() {
        if (used || reclaimed || android.os.SystemClock.elapsedRealtime() > 60_000 || !isTaskRoot) return
        val h = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        if (packageManager.resolveActivity(h, 0)?.activityInfo?.packageName != packageName) return
        reclaimed = true
        main.postDelayed({ if (!shown) runCatching { startActivity(h.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }, 800)
    }
    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); home() }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, g: IntArray) {
        // Observer refusé avant l'accord : on le reprend ici.
        runCatching { contentResolver.registerContentObserver(TvContract.WatchNextPrograms.CONTENT_URI, true, watch) }
        loadVideos()
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when { menu != null -> closeMenu(); moving -> endMove(); grid != null -> closeGrid(); else -> home() }
    }
    private fun home() {
        closeMenu(); if (moving) endMove(); closeGrid(); touched = false; zone = ROWS
        pick(cats.indexOfFirst { it.isNotEmpty() })
        val first = rows.firstOrNull() ?: appRow
        cur = first; first.select(0); to(first)
    }

    private fun text(size: Float, color: Int = 0xFFF2F0ED.toInt(), face: String = "sans-serif") = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u); setTextColor(color); typeface = Typeface.create(face, Typeface.NORMAL); includeFontPadding = false; maxLines = 1
    }
    private fun ViewGroup.put(v: View, start: Float, top: Float, w: Int = -2, h: Int = -2, g: Int = Gravity.START) = addView(v, FrameLayout.LayoutParams(w, h, g or Gravity.TOP).apply { if (g == Gravity.END) marginEnd = (start * u).toInt() else marginStart = (start * u).toInt(); topMargin = (top * u).toInt() })

    private fun build() {
        root = FrameLayout(this).apply { setBackgroundColor(0xFF0E0F16.toInt()); clipChildren = false; clipToPadding = false; isFocusable = true; isFocusableInTouchMode = true; descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS; defaultFocusHighlightEnabled = false }
        back = Backdrop(this); root.addView(back, FrameLayout.LayoutParams(-1, -1))
        val left = 300 * u
        box = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        fun heading(name: Int) = text(30f, face = "sans-serif-medium").apply { setText(name) }
        fun line(head: View, h: Float, gap: Float): Line {
            val st = Strip(this, 48 * u, gap * u)
            box.put(head, 60f, 0f); box.put(st, 0f, 0f, -1)
            st.onFocus = { if (cur !== st || zone != ROWS) to(st) }
            st.onMove = { c, _, _ -> show(c); paint(c); tilt(st.sel) }
            return Line(head, st, h * u)
        }
        tabs = LinearLayout(this)
        listOf(R.string.youtube, R.string.films, R.string.series, R.string.live_tab, R.string.streaming).forEachIndexed { i, name ->
            tabs.addView(text(28f, face = "sans-serif-medium").apply {
                setText(name); setPadding((18 * u).toInt(), (6 * u).toInt(), (18 * u).toInt(), (6 * u).toInt())
                setOnClickListener { touched = true; turnTo(i) }
            })
        }
        lines = listOf(line(tabs, 360f, 28f), line(heading(R.string.your_apps), 260f, 20f), line(heading(R.string.fav_channels), 360f, 28f), line(heading(R.string.recommended), 360f, 28f))
        vidRow = lines[0].strip; appRow = lines[1].strip; favRow = lines[2].strip; recoRow = lines[3].strip; cur = appRow
        root.addView(box, FrameLayout.LayoutParams(-1, (1800 * u).toInt()).apply { marginStart = left.toInt(); topMargin = (478 * u).toInt() })

        heroTitle = text(56f, face = "sans-serif-medium").apply { maxLines = 2; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; ellipsize = android.text.TextUtils.TruncateAt.END }
        heroLine = text(28f, 0xC8FFFFFF.toInt())
        heroText = text(25f, 0xB0FFFFFF.toInt()).apply { maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END }
        play = button(tr(R.string.resume_play), 28f) { heroCard?.let { resume(it) } }
        more = button(tr(R.string.more_info), 28f) { heroCard?.let { open(res.seance("FICHE", it.id), it.title) } }
        listOf(play, more).forEach { b ->
            fun rest() = if (b === play) deep() else 0x55303248
            b.setOnFocusChangeListener { v, on -> light(v as TextView, on, rest()); if (on && zone != HERO) { zone = HERO; cur.release() } }
            light(b, false, rest()); b.visibility = View.INVISIBLE
        }
        root.put(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(heroTitle, LinearLayout.LayoutParams((1100 * u).toInt(), -2))
            addView(heroLine, LinearLayout.LayoutParams(-2, -2).apply { marginStart = (2 * u).toInt(); topMargin = (12 * u).toInt() })
            addView(heroText, LinearLayout.LayoutParams((860 * u).toInt(), -2).apply { marginStart = (2 * u).toInt(); topMargin = (16 * u).toInt() })
        }, 360f, 96f)
        root.addView(LinearLayout(this).apply {
            addView(play); addView(more, LinearLayout.LayoutParams(-2, -2).apply { marginStart = (20 * u).toInt() })
        }, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.TOP).apply { marginStart = (360 * u).toInt(); topMargin = (362 * u).toInt() })

        buildSide(left)
        clock = text(44f, face = "sans-serif-light"); date = text(24f, 0xA8FFFFFF.toInt())
        wifiBtn = corner(R.drawable.ic_wifi, tr(R.string.wifi)) { open(Intent(Settings.ACTION_WIFI_SETTINGS), tr(R.string.wifi)) }
        val tools = corner(R.drawable.ic_tv_settings, tr(R.string.tv_settings)) { open(Intent(Settings.ACTION_SETTINGS), tr(R.string.tv_settings)) }
        root.put(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            for (b in listOf(wifiBtn, tools)) addView(b, LinearLayout.LayoutParams((68 * u).toInt(), (68 * u).toInt()).apply { marginEnd = (12 * u).toInt() })
            addView(clock, LinearLayout.LayoutParams(-2, -2).apply { marginStart = (12 * u).toInt() })
        }, 60f, 32f, g = Gravity.END); root.put(date, 60f, 96f, g = Gravity.END)
        setContentView(root); window.setBackgroundDrawable(null); root.requestFocus()
        place()
    }
    private fun buildSide(left: Float) {
        val side = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xF20B0C12.toInt()); val p = (20 * u).toInt(); setPadding(p, (56 * u).toInt(), p, (28 * u).toInt()) }
        side.addView(text(44f, face = "sans-serif-medium").apply { setText(R.string.app_name); setPadding((16 * u).toInt(), 0, 0, (44 * u).toInt()) })
        fun item(name: String, icon: Int, go: () -> Unit): TextView {
            val k = sideItems.size; fun rest() = if (k == 0) shade(0x33) else 0
            val b = button(name, 30f, go)
            b.setPadding((16 * u).toInt(), (16 * u).toInt(), (10 * u).toInt(), (16 * u).toInt()); b.gravity = Gravity.CENTER_VERTICAL
            b.compoundDrawablePadding = (18 * u).toInt(); b.setCompoundDrawablesRelative(glyph(icon, 34f), null, null, null)
            b.setOnFocusChangeListener { v, on -> light(v as TextView, on, rest()); if (on) { sideAt = k; if (zone != SIDE) { zone = SIDE; cur.release() } } }
            light(b, false, rest()); sideItems += b
            side.addView(b, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (6 * u).toInt() })
            return b
        }
        item(tr(R.string.home), R.drawable.ic_home) { home() }
        item(tr(R.string.channels), R.drawable.ic_channels) { openChannels() }
        item(tr(R.string.apps), R.drawable.ic_apps) { openGrid() }
        item(tr(R.string.search), R.drawable.ic_search) { askSearch() }
        item(tr(R.string.settings), R.drawable.ic_settings) { settings() }
        // TV d'abord, puis les HDMI. Un appareil sans entrées le dit.
        val inputs = loadInputs(this).sortedBy { if (it.first == tr(R.string.tv)) 0 else 1 }
        side.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        fun note(id: Int, top: Float) = side.addView(text(22f, 0x80FFFFFF.toInt()).apply { setText(id); setPadding((16 * u).toInt(), (top * u).toInt(), 0, (10 * u).toInt()) })
        note(R.string.sources, 22f)
        if (inputs.isEmpty()) note(R.string.no_sources, 0f)
        inputs.take(4).forEach { (n, i) ->
            val key = i.dataString.orEmpty()
            lateinit var v: TextView
            v = item(st.sourceName(key, n), R.drawable.ic_source) { open(i, v.text.toString()) }
            v.setOnLongClickListener { renameMenu(key, n, v); true }
        }
        root.addView(side, FrameLayout.LayoutParams(left.toInt(), -1, Gravity.START))
    }
    private fun shade(alpha: Int) = hue and 0xFFFFFF or (alpha shl 24)
    private fun deep() = Color.rgb(Color.red(hue) * 3 / 4, Color.green(hue) * 3 / 4, Color.blue(hue) * 3 / 4)
    private fun tune(to: Int) {
        tone?.cancel()
        if (to == hue) return
        tone = ValueAnimator.ofArgb(hue, to).apply { duration = 350; addUpdateListener { hue = it.animatedValue as Int; recolor() }; start() }
    }
    private fun recolor() {
        sideItems.forEachIndexed { i, v -> light(v, v.isFocused, if (i == 0) shade(0x33) else 0) }
        light(play, play.isFocused, deep()); light(more, more.isFocused, 0x55303248)
        topItems.forEach { it.background = round(if (it.isFocused) hue else 0, 16f) }
        marks()
    }

    private fun glyph(id: Int, size: Float) = getDrawable(id)!!.mutate().apply { setBounds(0, 0, (size * u).toInt(), (size * u).toInt()) }

    /** État du réseau à côté de l'heure : Wi-Fi, câble, ou coupé. */
    private var online: ConnectivityManager.NetworkCallback? = null
    private fun link(caps: NetworkCapabilities?) {
        val id = when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> R.drawable.ic_ethernet
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> R.drawable.ic_wifi
            else -> R.drawable.ic_wifi_off
        }
        wifiBtn.setImageResource(id); wifiBtn.imageAlpha = if (id == R.drawable.ic_wifi_off) 140 else 255
    }
    private fun watchLink() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        link(cm.getNetworkCapabilities(cm.activeNetwork))
        online = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { runOnUiThread { link(c) } }
            override fun onLost(n: Network) { runOnUiThread { link(null) } }
        }.also { cm.registerDefaultNetworkCallback(it) }
    }
    private fun unwatchLink() { online?.let { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }; online = null }

    /** Icône en haut à droite, à côté de l'heure. */
    private fun corner(icon: Int, name: String, go: () -> Unit) = ImageView(this).apply {
        val k = topItems.size; val p = (14 * u).toInt()
        setImageResource(icon); setPadding(p, p, p, p); contentDescription = name
        isFocusable = true; isFocusableInTouchMode = true; isClickable = true; defaultFocusHighlightEnabled = false
        setOnClickListener { used = true; go() }; oneTap()
        setOnFocusChangeListener { v, on -> v.background = round(if (on) hue else 0, 16f); if (on) { topAt = k; if (zone != TOP) { zone = TOP; cur.release() } } }
        topItems += this
    }

    private fun button(t: String, size: Float, go: () -> Unit) = text(size).apply {
        text = t; setPadding((22 * u).toInt(), (16 * u).toInt(), (26 * u).toInt(), (16 * u).toInt())
        isFocusable = true; isFocusableInTouchMode = true; isClickable = true; defaultFocusHighlightEnabled = false; setOnClickListener { used = true; go() }; oneTap()
    }
    /** Contour blanc sur l'élément sélectionné : la couleur d'accent seule ne se voit pas assez de loin. */
    private fun light(v: TextView, on: Boolean, rest: Int) { v.background = round(if (on) hue else rest, 16f).apply { if (on) setStroke((4 * u).toInt(), Color.WHITE) } }

    /** Change de catégorie de reprise ; [i] doit désigner une ligne non vide. */
    private fun pick(i: Int) {
        if (i !in cats.indices || cats[i].isEmpty()) return
        val l = fill(cats[i], reco.ifEmpty { if (st.favs) channels else emptyList() })
        val same = i == cat && vidRow.cells.size == l.size && vidRow.cells.indices.all { (vidRow.cells[it] as VideoCard).card == l[it] }
        cat = i
        if (!same) { val v = videoCards(l); vidRow.set(v, 0); pictures(v) }
        marks()
    }
    private fun marks() {
        for (k in 0 until tabs.childCount) (tabs.getChildAt(k) as TextView).apply {
            visibility = if (cats[k].isEmpty()) View.GONE else View.VISIBLE
            setTextColor(if (k == cat) Color.WHITE else 0x80FFFFFF.toInt()); background = round(if (k == cat) shade(0x55) else 0, 14f)
        }
    }
    /** Catégorie non vide suivante dans le sens [d], ou -1. */
    private fun next(d: Int) = generateSequence(cat + d) { it + d }.takeWhile { it in cats.indices }.firstOrNull { cats[it].isNotEmpty() } ?: -1

    private var turning = false
    /** Change de catégorie comme on fait tourner un cylindre : l'ancienne part, la nouvelle arrive. */
    private fun turnTo(i: Int) {
        if (turning) return
        if (!depth3d || i == cat || zone != ROWS || cur !== vidRow) { pick(i); to(vidRow); return }
        val d = if (i > cat) 40f else -40f
        turning = true
        vidRow.pivotY = vidRow.height / 2f; vidRow.cameraDistance = resources.displayMetrics.density * 3000
        vidRow.animate().rotationX(d).alpha(0f).setDuration(130).withEndAction {
            turning = false
            pick(i)
            val here = zone == ROWS && cur === vidRow && menu == null && grid == null
            if (here) to(vidRow)
            vidRow.rotationX = -d; vidRow.alpha = 0f
            vidRow.animate().rotationX(0f).alpha(if (lines.indexOfFirst { it.strip === cur } > 0) 0f else 1f).setDuration(220).withEndAction(null).start()
        }.start()
    }
    /** La grande image glisse à l'opposé de la sélection, ce qui donne la profondeur. */
    private fun tilt(i: Int) {
        val k = if (depth3d) 1.08f else 1f
        val x = if (depth3d) i.coerceAtMost(4) * 18 * u * (if (root.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1 else -1) else 0f
        back.animate().translationX(x).scaleX(k).scaleY(k).setDuration(450).start()
        heroTitle.animate().translationX(-x / 4).setDuration(450).start()
    }

    /** Empile les lignes non vides ; celles au-dessus de la ligne choisie s'effacent. */
    private fun place() {
        var y = 0f
        lines.forEach { l ->
            val v = if (l.strip.cells.isEmpty()) View.GONE else View.VISIBLE
            l.title.visibility = v; l.strip.visibility = v; l.y = y
            l.title.translationY = y; l.strip.translationY = y + 48 * u
            if (v == View.VISIBLE) y += l.h
        }
        scroll()
    }
    private fun scroll() {
        val at = lines.indexOfFirst { it.strip === cur }.coerceAtLeast(0)
        lines.forEachIndexed { i, l -> val a = if (i < at) 0f else 1f; l.title.alpha = a; l.strip.alpha = a }
        box.animate().translationY(-lines[at].y).setDuration(170).start()
    }
    /** En-tête : la vidéo choisie, ou le nom de l'appli. */
    private fun show(c: Cell) {
        val k = (c as? VideoCard)?.card
        heroCard = k?.takeIf { it.src != "une" }
        heroTitle.text = when (c) { is VideoCard -> c.card.title; is Tile -> if (moving) tr(R.string.moving, c.app.name) else c.app.name; else -> tr(R.string.all_apps) }
        if (k?.src == "se") heroTitle.text = clean(k.title)
        // Un titre sur deux lignes laisse moins de place au résumé.
        heroText.maxLines = if (heroTitle.paint.measureText(heroTitle.text.toString()) > 1100 * u) 1 else 3
        heroLine.text = k?.let { line(it) }.orEmpty()
        heroText.text = k?.synopsis.orEmpty()
        play.visibility = if (heroCard != null) View.VISIBLE else View.INVISIBLE
        more.visibility = if (heroCard?.src == "se" && heroCard?.isChannel == false && st.rich) View.VISIBLE else View.GONE
    }
    /** Le fond ne suit la sélection qu'une fois posée : parcourir une ligne vite ne charge rien. */
    private fun paint(c: Cell, again: Boolean = false) {
        if (wanted === c && !again) return
        wanted = c; scene++; main.removeCallbacks(stage); main.postDelayed(stage, 180)
    }
    private fun play() {
        val c = wanted ?: return; val s = scene; val rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val tint = (c as? Tile)?.bg ?: 0xFF0E0F16.toInt()
        if (c is VideoCard) c.art?.let { tune(accent(tint(it.copy(Bitmap.Config.ARGB_8888, false).sample()))) } else if (c is Tile && c.bg != 0) tune(accent(c.bg))
        if (tint == 0) return
        val l = if (!st.live) emptyList() else when (c) {
            is VideoCard -> listOf(if (c.card.back.isEmpty()) c.card else c.card.copy(image = c.card.back))
            is Tile -> une[c.app.pkg] ?: cards.orEmpty().filter { it.src == (when (c.app.pkg) { YOUTUBE -> "yt"; SEANCE -> "se"; else -> "" }) }
            else -> emptyList()
        }.filter { it.image.isNotEmpty() && !it.isChannel }.take(5)
        if (l.isEmpty() || c is Tile) io.execute { if (s == scene) Backdrop.bake(tint, null, rtl).let { b -> main.post { if (s == scene) back.show(b, false) } } }
        if (l.isNotEmpty()) turn(l, 0, s, tint, c is VideoCard, rtl)
    }
    /** Fait défiler les images une seule fois, puis laisse la dernière en place. */
    private fun turn(l: List<Card>, i: Int, s: Int, tint: Int, own: Boolean, rtl: Boolean) {
        if (i >= l.size || s != scene || !shown) return
        net.execute {
            if (s != scene) return@execute
            var colour: Int? = null
            val b = runCatching { res.raw(l[i], 960, 540)?.let { r -> if (own) colour = accent(tint(r.sample())); Backdrop.bake(if (own) tint(r.sample()) else tint, r, rtl).also { r.recycle() } } }.getOrNull()
            main.post {
                if (s != scene || !shown) return@post
                if (b != null) back.show(b, true)
                if (colour != null) tune(colour)
                main.postDelayed({ turn(l, i + 1, s, tint, own, rtl) }, if (b != null) Backdrop.DRIFT + 1500 else 0)
            }
        }
    }
    private fun time() {
        val l = Locale.getDefault(); val now = Date()
        clock.text = DateFormat.getTimeFormat(this).format(now)
        date.text = java.text.SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "EEEEdMMMM"), l).format(now).replaceFirstChar { it.uppercase(l) }
    }

    private fun loadAll() {
        io.execute {
            val l = loadApps(this, st.order)
            if (st.keys == null) st.keys = l.filter { it.pkg !in st.hidden }.take(9).mapIndexed { i, a -> i + 1 to a.pkg }.toMap()
            main.post { apps = l; showApps() }
        }
        loadVideos()
    }
    private fun tiles(l: List<App>, base: Float, big: Float, click: (Tile) -> Unit, long: (Tile) -> Unit) = l.map { a ->
        Tile(this, u, base * u, big * u, a).apply { setOnClickListener { click(this) }; setOnLongClickListener { long(this); true } }
    }
    private fun art(l: List<Tile>, then: (Tile) -> Unit = {}) = l.forEach { t ->
        io.execute { runCatching { t.app.load() }.getOrNull()?.let { (b, c) -> main.post { t.art = b; t.bg = c; then(t) } } }
    }
    private fun showApps(at: Int = appRow.sel) {
        if (isDestroyed) return
        moving = false
        val old = appRow.cells.filterIsInstance<Tile>().associateBy { it.app.pkg }
        val l = tiles(apps.filter { it.pkg !in st.hidden }, 232f, 280f, { if (moving) endMove() else open(it.app) }, { if (!moving) appMenu(it.app, false) })
        l.forEach { n -> old[n.app.pkg]?.let { n.art = it.art; n.bg = it.bg } }
        appRow.set(l + More(this, u, tr(R.string.all_apps)).apply { setOnClickListener { openGrid() } }, at)
        showReco()
        restore()
        art(l.filter { it.art == null || it.app.key != old[it.app.pkg]?.app?.key }) { t -> if (appRow.active && appRow.cells.getOrNull(appRow.sel) === t) paint(t, true) }
    }
    private fun loadVideos() {
        stale = false
        net.execute {
            val l = visible(res.load(), st.gone); val ch = visible(res.channels(), st.gone); val f = res.featured()
            main.post {
                if (isDestroyed) return@post
                val newChannels = ch != channels
                channels = ch
                if (newChannels) showFavorites()
                if (f != une) { une = f; showReco() }
                if (l != cards) { cards = l; showVideos(l) } else if (newChannels) { pick(cat); restore() }
            }
        }
    }
    private fun showFavorites() {
        val v = videoCards(if (st.favs) channels else emptyList())
        favRow.set(v, 0); pictures(v); place()
    }
    /** Programmes que les applis mettent à la une ; la ligne disparaît sans eux. */
    private fun showReco() {
        val names = apps.filter { it.pkg !in st.hidden }.associate { it.pkg to it.name }
        val l = une.values.flatten().filter { it.title.isNotEmpty() && it.link.isNotEmpty() && it.sub in names }.sortedByDescending { it.seen }.take(8)
        if (l != reco || recoRow.cells.isEmpty() != l.isEmpty()) {
            reco = l
            val v = l.map { k -> VideoCard(this, u, k, names.getValue(k.sub)).apply { setOnClickListener { resume(k) } } }
            recoRow.set(v, 0); pictures(v)
        }
        place()
    }
    private fun line(k: Card): String {
        if (k.src == "une") return apps.firstOrNull { it.pkg == k.sub }?.name.orEmpty()
        val src = if (k.src == "yt") "YouTube" else "Séance"
        val what = when (k.kind) { "direct" -> tr(R.string.live); "favori" -> tr(R.string.favorite); "film" -> tr(R.string.film); else -> k.sub }
        val rest = left(k.pos, k.dur)?.let { (h, m) -> if (h > 0) tr(R.string.left_h, h, m) else tr(R.string.left_m, m) }.orEmpty()
        return listOf(src, what, rest).filter { it.isNotEmpty() }.reduce { a, b -> tr(R.string.pair, a, b) }
    }
    private fun videoCards(l: List<Card>) = l.map { k -> VideoCard(this, u, k, line(k)).apply { setOnClickListener { resume(k) }; setOnLongClickListener { cardMenu(k); true } } }
    private fun pictures(l: List<VideoCard>) = l.forEach { c -> net.execute { runCatching { res.image(c.card, c.base.toInt(), (184 * u).toInt()) }.getOrNull()?.let { b -> main.post { c.art = b } } } }
    private fun showVideos(l: List<Card>) {
        cats = split(l)
        if (cats[cat].isEmpty() || !touched) cat = cats.indexOfFirst { it.isNotEmpty() }.coerceAtLeast(0)
        if (cats[cat].isEmpty()) { vidRow.set(emptyList(), 0); marks() } else pick(cat)
        place()
        // Tant que rien n'a été touché, la sélection part de la première reprise.
        if (!touched && zone == ROWS) rows.firstOrNull()?.let { cur = it }
        if (cur !in rows) cur = rows.firstOrNull() ?: appRow
        restore()
        net.execute { res.prune() }
    }

    private fun to(s: Strip) {
        cur = s; zone = ROWS
        val r = rows; if (s !in r) return
        r.forEach { if (it !== s && it.active) it.release() }
        s.focus()
        s.cells.getOrNull(s.sel)?.let { show(it); paint(it) }
        scroll()
    }
    private fun toSide() { zone = SIDE; cur.release(); sideAt = 0; sideItems[0].requestFocus() }
    private fun toPlay() { zone = HERO; cur.release(); play.requestFocus() }
    /** Redonne la sélection après un menu, une grille ou un rechargement. */
    private fun restore() { if (menu == null && grid == null && zone == ROWS) to(cur) }

    /** Haut et bas sur l'accueil : d'abord les catégories de reprise, puis les lignes. */
    private fun vertical(v: Int) {
        if (cur === vidRow) {
            val n = next(v)
            if (n >= 0) { turnTo(n); return }
        }
        val n = rows.indexOf(cur) + v
        if (n < 0) { if (heroCard != null) toPlay() } else rows.getOrNull(n)?.let { to(it) }
    }

    private var downX = 0f
    private var downY = 0f
    private var swiped = false
    /** Balayage : de côté pour avancer dans la ligne, vers le haut ou le bas pour changer de catégorie. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (wake(e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; swiped = false }
            MotionEvent.ACTION_MOVE -> if (!swiped && menu == null && !moving && maxOf(abs(e.x - downX), abs(e.y - downY)) > 60 * u) {
                swiped = true
                MotionEvent.obtain(e).let { it.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(it); it.recycle() }
            }
            MotionEvent.ACTION_UP -> if (swiped) { swipe(e.x - downX, e.y - downY); return true }
        }
        return if (swiped) true else super.dispatchTouchEvent(e)
    }
    private fun under(s: Strip): Boolean { val p = IntArray(2); s.getLocationOnScreen(p); return downY >= p[1] - 60 * u && downY <= p[1] + s.height }
    private fun swipe(dx: Float, dy: Float) {
        touched = true; used = true
        val g = grid
        val side = abs(dx) > abs(dy)
        val rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val step = if (side) (if ((dx < 0) != rtl) 1 else -1) else if (dy < 0) 1 else -1
        val times = if (side) (abs(dx) / (300 * u)).toInt().coerceIn(1, 4) else 1
        if (g != null) {
            if (!side) g.to(g.row + step) else { g.strips.indexOfFirst { under(it) }.takeIf { it >= 0 }?.let { g.to(it) }; repeat(times) { g.strips[g.row].move(step) } }
            return
        }
        val s = lines.map { it.strip }.firstOrNull { it in rows && it.alpha > 0 && under(it) }
        if (side) { s?.let { to(it); repeat(times) { _ -> it.move(step) } }; return }
        // Au-dessus de la reprise (la grande image), le balayage change aussi de catégorie.
        if (zone != ROWS) { zone = ROWS; if (cur !in rows) cur = rows.firstOrNull() ?: appRow }
        if (s != null) cur = s else if (downY < box.top && vidRow in rows) cur = vidRow
        to(cur); vertical(step)
    }

    override fun onWindowFocusChanged(on: Boolean) {
        super.onWindowFocusChanged(on)
        if (on) arm() else { main.removeCallbacks(idle); stopSaver() }
        // Sur tablette, plein écran : les barres reviennent d'un balayage depuis le bord.
        if (on && Build.VERSION.SDK_INT >= 30 && packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) window.insetsController?.run {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsets.Type.systemBars())
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (wake(e.action == KeyEvent.ACTION_UP)) return true
        val k = e.keyCode; val down = e.action == KeyEvent.ACTION_DOWN
        if (k == KeyEvent.KEYCODE_MENU && down && zone == SIDE && menu == null) { sideItems.getOrNull(sideAt)?.performLongClick(); return true }
        val rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val h = when (k) { KeyEvent.KEYCODE_DPAD_LEFT -> if (rtl) 1 else -1; KeyEvent.KEYCODE_DPAD_RIGHT -> if (rtl) -1 else 1; else -> 0 }
        val v = when (k) { KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> 0 }
        val m = menu; val g = grid
        if (h != 0 || v != 0) {
            if (down) {
                touched = true; used = true
                when {
                    m != null -> m.move(v)
                    g != null -> if (v != 0) g.to(g.row + v) else g.strips[g.row].move(h)
                    moving -> if (h != 0) shift(h)
                    zone == SIDE -> when {
                        v != 0 -> sideItems[(sideAt + v).coerceIn(0, sideItems.lastIndex)].requestFocus()
                        h > 0 -> restore0()
                    }
                    zone == TOP -> when {
                        v > 0 -> toPlay()
                        h != 0 -> topItems.getOrNull(topAt + h)?.requestFocus() ?: if (h < 0) toPlay() else Unit
                    }
                    zone == HERO -> when {
                        v > 0 -> restore0()
                        v < 0 -> topItems[0].requestFocus()
                        h > 0 -> if (more.visibility == View.VISIBLE) more.requestFocus()
                        h < 0 -> if (more.isFocused) play.requestFocus() else toSide()
                    }
                    v != 0 -> if (e.repeatCount == 0) vertical(v)
                    else -> if (!cur.move(h) && h < 0 && e.repeatCount == 0) toSide()
                }
            }
            return true
        }
        if (down && e.repeatCount == 0 && m == null && !moving) {
            if (k == KeyEvent.KEYCODE_MENU) {
                val c = if (g != null) g.strips[g.row].let { it.cells.getOrNull(it.sel) } else if (zone == ROWS) cur.cells.getOrNull(cur.sel) else null
                if (c is Tile) { appMenu(c.app, g != null); return true }
                if (c is VideoCard && c.card.src != "une") { cardMenu(c.card); return true }
            }
            val n = when (k) { in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> k - KeyEvent.KEYCODE_0; in KeyEvent.KEYCODE_NUMPAD_1..KeyEvent.KEYCODE_NUMPAD_9 -> k - KeyEvent.KEYCODE_NUMPAD_0; else -> 0 }
            if (n > 0) { apps.firstOrNull { it.pkg == st.keys?.get(n) }?.let { open(it) }; return true }
        }
        return super.dispatchKeyEvent(e)
    }

    private fun restore0() { zone = ROWS; if (cur !in rows) cur = rows.firstOrNull() ?: appRow; to(cur) }

    private fun open(i: Intent, name: String) { used = true; try { startActivity(i) } catch (e: Exception) { Toast.makeText(this, tr(R.string.failed, name), Toast.LENGTH_LONG).show() } }
    private fun open(a: App) { if (a.pkg == SEANCE) st.dirty = true; open(a.intent, a.name) }
    private fun resume(k: Card) {
        if (k.src == "se") st.dirty = true else stale = true
        res.intent(k)?.let { open(it, k.title) } ?: Toast.makeText(this, tr(R.string.failed, k.title), Toast.LENGTH_LONG).show()
    }

    private fun shift(d: Int) {
        val i = appRow.sel; val j = i + d
        if (appRow.cells.getOrNull(j) is Tile) appRow.swap(i, j)
    }
    private fun endMove() {
        moving = false
        val vis = appRow.cells.filterIsInstance<Tile>().map { it.app.pkg }
        st.order = vis + apps.map { it.pkg }.filter { it !in vis }
        val by = apps.associateBy { it.pkg }; apps = st.order.mapNotNull { by[it] }
        to(appRow)
    }

    /** Menu ouvert par appui long. */
    private fun appMenu(a: App, inGrid: Boolean) {
        val hid = a.pkg in st.hidden; val key = st.keys.orEmpty().entries.firstOrNull { it.value == a.pkg }?.key
        openMenu(buildList {
            add(tr(R.string.open) to { open(a) })
            if (!inGrid) add(tr(R.string.move) to { moving = true; to(appRow) })
            add(tr(R.string.shortcut, key ?: tr(R.string.none)) to { keyMenu(a) })
            add(tr(if (hid) R.string.show else R.string.hide) to { st.hidden = if (hid) st.hidden - a.pkg else st.hidden + a.pkg; showApps() })
            add(tr(R.string.info) to { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)), a.name) })
            if (!a.system) add(tr(R.string.uninstall) to { open(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)), a.name) })
        })
    }
    private fun keyMenu(a: App) {
        val k = st.keys.orEmpty(); val name = apps.associate { it.pkg to it.name }
        openMenu((1..9).map { n -> (k[n]?.let { p -> name[p] }?.let { "$n   $it" } ?: "$n") to { st.keys = assign(k, a.pkg, n) } } + (tr(R.string.none) to { st.keys = assign(k, a.pkg, 0) }), k.entries.firstOrNull { it.value == a.pkg }?.key?.minus(1) ?: 0)
    }
    private fun settings() {
        fun yes(b: Boolean) = tr(if (b) R.string.on else R.string.off)
        openMenu(buildList {
            if (has(YOUTUBE)) { val on = st.yt && res.granted(); add(tr(R.string.yt, yes(on)) to { toggleYt(on) }) }
            if (has(SEANCE)) add(tr(R.string.se, yes(st.se)) to { st.se = !st.se; loadVideos() })
            add(tr(R.string.live_bg, yes(st.live)) to { st.live = !st.live; depth3d = st.live; lines.forEach { it.strip.refresh() }; tilt(0); wanted?.let { paint(it, true) } })
            add(tr(R.string.saver, yes(st.saver)) to { st.saver = !st.saver; arm() })
            if (st.gone.isNotEmpty()) add(tr(R.string.unhide, st.gone.size) to { st.gone = emptySet(); cards = null; st.dirty = true; loadVideos() })
            add(tr(R.string.set_home) to { chooseHome() })
        })
    }
    private fun toggleYt(on: Boolean) {
        st.yt = !on
        if (on || res.granted()) { loadVideos(); return }
        if (shouldShowRequestPermissionRationale(PERM) || !st.asked) { st.asked = true; requestPermissions(arrayOf(PERM), 1) }
        else open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")), "Nexora")
    }
    private fun chooseHome() {
        if (Build.VERSION.SDK_INT >= 29) getSystemService(RoleManager::class.java)?.let { r ->
            if (r.isRoleAvailable(RoleManager.ROLE_HOME) && !r.isRoleHeld(RoleManager.ROLE_HOME)) { startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_HOME), 2); return }
        }
        open(Intent(Settings.ACTION_HOME_SETTINGS), tr(R.string.settings))
    }

    private fun cardMenu(k: Card) = openMenu(listOf(tr(R.string.open) to { resume(k) }, tr(R.string.hide_resume) to { hide(k) }))
    private fun hide(k: Card) {
        st.gone = st.gone + k.key
        closeGrid()
        cards = visible(cards.orEmpty(), st.gone); channels = visible(channels, st.gone)
        showFavorites(); showVideos(cards.orEmpty())
        Toast.makeText(this, tr(R.string.hidden_done), Toast.LENGTH_LONG).show()
    }

    private fun renameMenu(key: String, def: String, v: TextView) {
        fun set(name: String?) { st.renameSource(key, name); v.text = name ?: def }
        openMenu(listOf(R.string.src_console, R.string.src_box, R.string.src_pc, R.string.src_player, R.string.src_camera).map { id -> tr(id) to { set(tr(id)) } } + (def to { set(null) }))
    }

    private fun askSearch() {
        val field = EditText(this).apply { setSingleLine(); hint = tr(R.string.search_hint); imeOptions = EditorInfo.IME_ACTION_SEARCH }
        val d = AlertDialog.Builder(this).setTitle(R.string.search).setView(field).setPositiveButton(R.string.search) { _, _ -> search(field.text.toString()) }.setNegativeButton(android.R.string.cancel, null).create()
        field.setOnEditorActionListener { _, action, _ -> if (action == EditorInfo.IME_ACTION_SEARCH) { d.dismiss(); search(field.text.toString()) }; action == EditorInfo.IME_ACTION_SEARCH }
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); d.show(); field.requestFocus()
    }
    /** Une seule recherche : reprises, chaînes et applis. */
    private fun search(q: String) {
        val v = videoCards((cards.orEmpty() + channels).distinctBy { it.src + it.id }.filter { matches(clean(it.title), q) })
        val a = apps.filter { it.pkg !in st.hidden && matches(it.name, q) }
        if (v.isEmpty() && a.isEmpty()) { Toast.makeText(this, tr(R.string.no_result, q), Toast.LENGTH_LONG).show(); return }
        val t = tiles(a, 328f, 328f, { open(it.app) }, { appMenu(it.app, true) })
        show(Grid(R.string.results, v + t, v.map { "" } + a.map { it.name }, 340 * u)); pictures(v); art(t)
    }

    private fun arm() { main.removeCallbacks(idle); if (st.saver && shown) main.postDelayed(idle, IDLE) }
    /** Vrai si l'événement ne sert qu'à sortir de la veille. */
    private fun wake(last: Boolean): Boolean {
        if (saver != null) { stopSaver(); waking = true }
        arm()
        if (!waking) return false
        if (last) waking = false
        return true
    }
    private fun startSaver() {
        if (saver != null || !shown) return
        val l = (cards.orEmpty() + une.values.flatten()).filter { !it.isChannel && it.image.isNotEmpty() }
        saver = Saver(l.map { if (it.back.isEmpty()) it else it.copy(image = it.back) }).also { root.addView(it, FrameLayout.LayoutParams(-1, -1)); it.next() }
    }
    private fun stopSaver() { val s = saver ?: return; saver = null; s.stop(); root.removeView(s) }

    /** Écran de veille : affiches assombries et heure qui change de place, pour ne rien marquer sur l'écran. */
    private inner class Saver(private val art: List<Card>) : FrameLayout(this@HomeActivity) {
        private val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; imageAlpha = 120 }
        private val hour = text(140f, face = "sans-serif-light")
        private val day = text(34f, 0xA8FFFFFF.toInt())
        private val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(hour); addView(day) }
        private var n = 0
        private val step = Runnable { next() }
        init {
            setBackgroundColor(Color.BLACK); addView(image, LayoutParams(-1, -1))
            addView(panel, LayoutParams(-2, -2, Gravity.START or Gravity.BOTTOM).apply { marginStart = (96 * u).toInt(); bottomMargin = (96 * u).toInt() })
        }
        fun next() {
            hour.text = clock.text; day.text = date.text
            panel.translationX = (n % 3) * 420 * u; panel.translationY = -(n % 2) * 520 * u
            val k = art.getOrNull(if (art.isEmpty()) 0 else n % art.size)
            n++
            if (k != null) net.execute { val b = runCatching { res.raw(k, 960, 540) }.getOrNull(); main.post { if (saver === this && b != null) { image.alpha = 0f; image.setImageBitmap(b); image.animate().alpha(1f).setDuration(1200).start() } } }
            main.postDelayed(step, 30_000)
        }
        fun stop() { main.removeCallbacks(step) }
    }

    private inner class Menu(items: List<Pair<String, () -> Unit>>, private var at: Int) : FrameLayout(this@HomeActivity) {
        private val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; val p = (18 * u).toInt(); setPadding(p, p, p, p); background = round(0xFFF5F1EE.toInt(), 22f) }
        init {
            setBackgroundColor(0xB8000000.toInt()); isClickable = true
            val small = items.size > 8
            items.forEach { (t, f) ->
                box.addView(text(if (small) 28f else 32f, 0xFF241010.toInt()).apply {
                    text = t; setPadding((26 * u).toInt(), ((if (small) 13 else 19) * u).toInt(), (26 * u).toInt(), ((if (small) 13 else 19) * u).toInt())
                    isFocusable = true; isFocusableInTouchMode = true; oneTap()
                    setOnFocusChangeListener { v, on -> v.background = if (on) round(0xFF35100F.toInt(), 12f) else null; setTextColor(if (on) Color.WHITE else 0xFF241010.toInt()) }
                    setOnClickListener { closeMenu(); f() }
                }, LinearLayout.LayoutParams(-1, -2))
            }
            addView(box, LayoutParams((600 * u).toInt(), -2, Gravity.CENTER))
        }
        fun move(d: Int) { at = (at + d).coerceIn(0, box.childCount - 1); box.getChildAt(at).requestFocus() }
    }
    private fun round(c: Int, r: Float) = GradientDrawable().apply { setColor(c); cornerRadius = r * u }
    private fun openMenu(l: List<Pair<String, () -> Unit>>, at: Int = 0) {
        closeMenu()
        menu = Menu(l, at).also { root.addView(it, FrameLayout.LayoutParams(-1, -1)); it.move(0) }
    }
    private fun closeMenu() { val m = menu ?: return; menu = null; root.removeView(m); grid?.let { it.to(it.row) } ?: back() }
    /** Rend la sélection là où elle était avant l'ouverture. */
    private fun back() { when (zone) { SIDE -> sideItems[sideAt].requestFocus(); HERO -> play.requestFocus(); TOP -> topItems[topAt].requestFocus(); else -> to(cur) } }

    /** Grille plein écran, quatre par ligne : toutes les applis, ou les chaînes. */
    private inner class Grid(heading: Int, cells: List<Cell>, names: List<String>, private val stepY: Float) : FrameLayout(this@HomeActivity) {
        val strips: List<Strip>; var row = 0
        private val box = FrameLayout(context).apply { clipChildren = false; clipToPadding = false }
        init {
            setBackgroundColor(0xFF0E0F16.toInt()); isClickable = true; clipChildren = false
            val step = stepY / u
            strips = cells.chunked(4).mapIndexed { i, l ->
                Strip(context, 96 * u, 32 * u).also { s ->
                    s.set(l, 0); box.put(s, 0f, 160f + i * step, -1)
                    l.forEachIndexed { k, _ -> names.getOrNull(i * 4 + k)?.let { n -> box.put(text(26f, 0xA8FFFFFF.toInt()).apply { text = n; ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = (400 * u).toInt() }, 96f + k * 440f, 160f + i * step + 264f) } }
                }
            }
            addView(box, LayoutParams(-1, (200 * u + strips.size * stepY).toInt()))
            put(text(44f, face = "sans-serif-light").apply { setText(heading) }, 96f, 70f)
        }
        fun to(n: Int) {
            if (n !in strips.indices) return
            val col = strips[row].sel
            if (n != row) { strips[row].release(); row = n; strips[n].select(col) }
            strips[n].focus()
            box.animate().translationY(-maxOf(0, n - 1).coerceAtMost(maxOf(0, strips.size - 2)) * stepY).setDuration(170).start()
            getChildAt(1).animate().alpha(if (n > 1) 0f else 1f).setDuration(120).start()
        }
    }
    private fun show(g: Grid) { grid = g; root.addView(g, FrameLayout.LayoutParams(-1, -1)); g.to(0) }
    private fun openGrid() {
        if (apps.isEmpty()) return
        val t = tiles(apps, 408f, 408f, { open(it.app) }, { appMenu(it.app, true) })
        show(Grid(R.string.all_apps, t, apps.map { it.name }, 330 * u)); art(t)
    }
    private fun openChannels() {
        if (st.se && st.favs) { st.dirty = true; open(res.seance("DIRECT"), tr(R.string.all_live)); return }
        // Séance trop ancienne pour ouvrir son direct : la grille des dernières chaînes regardées.
        if (channels.isEmpty()) { Toast.makeText(this, tr(R.string.no_channels), Toast.LENGTH_LONG).show(); return }
        val v = videoCards(channels)
        show(Grid(R.string.channels, v, emptyList(), 320 * u)); pictures(v)
    }
    private fun closeGrid() { val g = grid ?: return; grid = null; root.removeView(g); back() }

    private companion object { const val ROWS = 0; const val SIDE = 1; const val HERO = 2; const val TOP = 3; const val IDLE = 5 * 60_000L }
}
