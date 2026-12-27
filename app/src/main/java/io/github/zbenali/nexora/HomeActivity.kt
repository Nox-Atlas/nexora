package io.github.zbenali.nexora

import android.app.Activity
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.tv.TvContract
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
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
    private lateinit var date: TextView
    private lateinit var label: TextView
    private lateinit var title: TextView
    private lateinit var appRow: Strip
    private lateinit var vidRow: Strip
    private lateinit var barRow: Strip
    /** Ligne choisie, même si son contenu n'est pas encore chargé. */
    private lateinit var cur: Strip
    private var apps: List<App> = emptyList()
    private var cards: List<Card>? = null
    private var moving = false
    private var menu: Menu? = null
    private var grid: Grid? = null
    private var stale = true

    private val rows get() = listOf(appRow, vidRow, barRow).filter { it.visibility == View.VISIBLE && it.cells.isNotEmpty() }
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
        st = Store(this); res = Resumes(this, st)
        u = resources.displayMetrics.widthPixels / 1920f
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
        super.onStart(); shown = true; time()
        registerReceiver(tick, IntentFilter().apply { addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) })
        if (stale || st.dirty) loadVideos()
        wanted?.let { paint(it, true) }
    }
    override fun onStop() { shown = false; scene++; back.still(); unregisterReceiver(tick); super.onStop(); reclaim() }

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
    private fun home() { closeMenu(); if (moving) endMove(); closeGrid(); cur = appRow; appRow.select(0); to(appRow) }

    private fun text(size: Float, color: Int = 0xFFF2F0ED.toInt(), face: String = "sans-serif") = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u); setTextColor(color); typeface = Typeface.create(face, Typeface.NORMAL); includeFontPadding = false; maxLines = 1
    }
    private fun ViewGroup.put(v: View, start: Float, top: Float, w: Int = -2, h: Int = -2, g: Int = Gravity.START) = addView(v, FrameLayout.LayoutParams(w, h, g or Gravity.TOP).apply { if (g == Gravity.END) marginEnd = (start * u).toInt() else marginStart = (start * u).toInt(); topMargin = (top * u).toInt() })

    private fun build() {
        root = FrameLayout(this).apply { setBackgroundColor(0xFF1D2023.toInt()); clipChildren = false; clipToPadding = false; isFocusable = true; isFocusableInTouchMode = true; descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS; defaultFocusHighlightEnabled = false }
        clock = text(112f, face = "sans-serif-light"); date = text(28f, 0xA8FFFFFF.toInt()); label = text(32f, face = "sans-serif-medium"); title = text(32f, face = "sans-serif-medium").apply { setText(R.string.resume) }
        appRow = Strip(this, 96 * u, 28 * u); vidRow = Strip(this, 96 * u, 28 * u); barRow = Strip(this, 76 * u, 16 * u)
        back = Backdrop(this); root.addView(back, FrameLayout.LayoutParams(-1, -1))
        root.put(clock, 92f, 60f); root.put(date, 96f, 84f, g = Gravity.END)
        root.put(appRow, 0f, 220f, -1); root.put(label, 0f, 478f); root.put(title, 96f, 580f); root.put(vidRow, 0f, 628f, -1); root.put(barRow, 0f, 948f, -1)
        cur = appRow
        listOf(appRow, vidRow, barRow).forEach { s -> s.onFocus = { if (cur !== s) to(s) } }
        appRow.onMove = { c, x, _ -> (c as Tile).let { t -> name(t, x); paint(t) } }
        vidRow.onMove = { c, _, _ -> paint(c) }
        setContentView(root); window.setBackgroundDrawable(null); root.requestFocus()
        val bar = loadInputs(this).map { (n, i) -> Pill(this, u, n) { open(i, n) } } +
            Pill(this, u, tr(R.string.all_apps)) { openGrid() } + 
            Pill(this, u, tr(R.string.wifi)) { open(Intent(Settings.ACTION_WIFI_SETTINGS), tr(R.string.wifi)) } +
            Pill(this, u, tr(R.string.settings)) { open(Intent(Settings.ACTION_SETTINGS), tr(R.string.settings)) } +
            Pill(this, u, tr(R.string.app_name)) { settings() }
        barRow.set(bar); place(false)
    }
    /** Sans reprise, l'heure s'agrandit et les applis descendent. */
    private fun place(videos: Boolean) {
        val v = if (videos) View.VISIBLE else View.GONE
        vidRow.visibility = v; title.visibility = v
        val d = if (videos) 0f else 320 * u
        appRow.translationY = d; label.translationY = d
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, (if (videos) 112 else 168) * u)
    }
    private fun name(t: Tile, x: Float) {
        label.text = if (moving) tr(R.string.moving, t.app.name) else t.app.name
        label.measure(0, 0)
        label.translationX = if (root.layoutDirection == View.LAYOUT_DIRECTION_RTL) -x else x
    }
    /** Le fond ne suit la sélection qu'une fois posée : parcourir une ligne vite ne charge rien. */
    private fun paint(c: Cell, again: Boolean = false) {
        if (wanted === c && !again) return
        wanted = c; scene++; main.removeCallbacks(stage); main.postDelayed(stage, 180)
    }
    private fun play() {
        val c = wanted ?: return; val s = scene; val rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val tint = (c as? Tile)?.bg ?: 0xFF1D2023.toInt()
        if (tint == 0) return
        val l = if (!st.live) emptyList() else when (c) {
            is VideoCard -> listOf(c.card)
            is Tile -> une[c.app.pkg] ?: cards.orEmpty().filter { it.src == (when (c.app.pkg) { YOUTUBE -> "yt"; SEANCE -> "se"; else -> "" }) }
            else -> emptyList()
        }.filter { it.image.isNotEmpty() && it.kind != "direct" }.take(5)
        if (l.isEmpty() || c is Tile) io.execute { if (s == scene) Backdrop.bake(tint, null, rtl).let { b -> main.post { if (s == scene) back.show(b, false) } } }
        if (l.isNotEmpty()) turn(l, 0, s, tint, c is VideoCard, rtl)
    }
    /** Fait défiler les images une seule fois, puis laisse la dernière en place. */
    private fun turn(l: List<Card>, i: Int, s: Int, tint: Int, own: Boolean, rtl: Boolean) {
        if (i >= l.size || s != scene || !shown) return
        net.execute {
            if (s != scene) return@execute
            val b = runCatching { res.raw(l[i], 960, 540)?.let { r -> Backdrop.bake(if (own) tint(r.sample()) else tint, r, rtl).also { r.recycle() } } }.getOrNull()
            main.post {
                if (s != scene || !shown) return@post
                if (b != null) back.show(b, true)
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
        val old = appRow.cells.associateBy { (it as Tile).app.pkg }
        val l = tiles(apps.filter { it.pkg !in st.hidden }, 264f, 400f, { if (moving) endMove() else open(it.app) }, { if (!moving) appMenu(it.app, false) })
        l.forEach { n -> (old[n.app.pkg] as? Tile)?.let { n.art = it.art; n.bg = it.bg } }
        appRow.set(l, at)
        if (menu == null && grid == null) to(cur)
        art(l.filter { it.art == null || it.app.key != (old[it.app.pkg] as? Tile)?.app?.key }) { t -> if (appRow.active && appRow.cells.getOrNull(appRow.sel) === t) paint(t, true) }
    }
    private fun loadVideos() {
        stale = false
        net.execute { val l = res.load(); val f = res.featured(); main.post { une = f; if (!isDestroyed && l != cards) { cards = l; showVideos(l) } } }
    }
    private fun line(k: Card): String {
        val src = if (k.src == "yt") "YouTube" else "Séance"
        val what = when (k.kind) { "direct" -> tr(R.string.live); "film" -> tr(R.string.film); else -> k.sub }
        val rest = left(k.pos, k.dur)?.let { (h, m) -> if (h > 0) tr(R.string.left_h, h, m) else tr(R.string.left_m, m) }.orEmpty()
        return listOf(src, what, rest).filter { it.isNotEmpty() }.reduce { a, b -> tr(R.string.pair, a, b) }
    }
    private fun showVideos(l: List<Card>) {
        val v = l.map { k -> VideoCard(this, u, k, line(k)).apply { setOnClickListener { resume(k) } } }
        vidRow.set(v, 0); place(v.isNotEmpty())
        if (v.isEmpty() && cur === vidRow) cur = appRow
        if (menu == null && grid == null) to(cur)
        v.forEach { c -> net.execute { runCatching { res.image(c.card, c.base.toInt(), (184 * u).toInt()) }.getOrNull()?.let { b -> main.post { c.art = b } } } }
        net.execute { res.prune() }
    }

    private fun to(s: Strip) {
        cur = s
        val r = rows; if (s !in r) return
        r.forEach { if (it !== s && it.active) it.release() }
        s.focus()
        label.visibility = if (s === appRow) View.VISIBLE else View.INVISIBLE
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val k = e.keyCode; val down = e.action == KeyEvent.ACTION_DOWN
        val rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val h = when (k) { KeyEvent.KEYCODE_DPAD_LEFT -> if (rtl) 1 else -1; KeyEvent.KEYCODE_DPAD_RIGHT -> if (rtl) -1 else 1; else -> 0 }
        val v = when (k) { KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> 0 }
        val m = menu; val g = grid
        if (h != 0 || v != 0) {
            if (down) when {
                m != null -> m.move(v)
                g != null -> if (v != 0) g.to(g.row + v) else g.strips[g.row].move(h)
                moving -> if (h != 0) shift(h)
                v != 0 -> { if (e.repeatCount == 0) rows.getOrNull(rows.indexOf(cur) + v)?.let { to(it) } }
                else -> cur.move(h)
            }
            return true
        }
        if (down && e.repeatCount == 0 && m == null && !moving) {
            if (k == KeyEvent.KEYCODE_MENU) {
                val c = if (g != null) g.strips[g.row].let { it.cells[it.sel] } else cur.cells.getOrNull(cur.sel)
                if (c is Tile) { appMenu(c.app, g != null); return true }
            }
            val n = when (k) { in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> k - KeyEvent.KEYCODE_0; in KeyEvent.KEYCODE_NUMPAD_1..KeyEvent.KEYCODE_NUMPAD_9 -> k - KeyEvent.KEYCODE_NUMPAD_0; else -> 0 }
            if (n > 0) { apps.firstOrNull { it.pkg == st.keys?.get(n) }?.let { open(it) }; return true }
        }
        return super.dispatchKeyEvent(e)
    }

    private fun open(i: Intent, name: String) { used = true; try { startActivity(i) } catch (e: Exception) { Toast.makeText(this, tr(R.string.failed, name), Toast.LENGTH_LONG).show() } }
    private fun open(a: App) { if (a.pkg == SEANCE) st.dirty = true; open(a.intent, a.name) }
    private fun resume(k: Card) {
        if (k.src == "se") st.dirty = true else stale = true
        res.intent(k)?.let { open(it, k.title) } ?: Toast.makeText(this, tr(R.string.failed, k.title), Toast.LENGTH_LONG).show()
    }

    private fun shift(d: Int) {
        val i = appRow.sel; val j = i + d
        if (j in appRow.cells.indices) appRow.swap(i, j)
    }
    private fun endMove() {
        moving = false
        val vis = appRow.cells.map { (it as Tile).app.pkg }
        st.order = vis + apps.map { it.pkg }.filter { it !in vis }
        val by = apps.associateBy { it.pkg }; apps = st.order.mapNotNull { by[it] }
        appRow.focus()
    }

    /** Menu ouvert par appui long. */
    private fun appMenu(a: App, inGrid: Boolean) {
        val hid = a.pkg in st.hidden; val key = st.keys.orEmpty().entries.firstOrNull { it.value == a.pkg }?.key
        openMenu(buildList {
            add(tr(R.string.open) to { open(a) })
            if (!inGrid) add(tr(R.string.move) to { moving = true; appRow.focus() })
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
            add(tr(R.string.live_bg, yes(st.live)) to { st.live = !st.live; wanted?.let { paint(it, true) } })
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

    private inner class Menu(items: List<Pair<String, () -> Unit>>, private var at: Int) : FrameLayout(this@HomeActivity) {
        private val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; val p = (18 * u).toInt(); setPadding(p, p, p, p); background = round(0xFFF5F1EE.toInt(), 22f) }
        init {
            setBackgroundColor(0xB8000000.toInt()); isClickable = true
            val small = items.size > 8
            items.forEach { (t, f) ->
                box.addView(text(if (small) 28f else 32f, 0xFF241010.toInt()).apply {
                    text = t; setPadding((26 * u).toInt(), ((if (small) 13 else 19) * u).toInt(), (26 * u).toInt(), ((if (small) 13 else 19) * u).toInt())
                    isFocusable = true; isFocusableInTouchMode = true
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
    private fun closeMenu() { val m = menu ?: return; menu = null; root.removeView(m); grid?.let { it.to(it.row) } ?: to(cur) }

    /** Toutes les applis, masquées comprises, quatre par ligne. */
    private inner class Grid : FrameLayout(this@HomeActivity) {
        val strips: List<Strip>; var row = 0
        private val box = FrameLayout(context).apply { clipChildren = false; clipToPadding = false }
        private val stepY = 330 * u
        init {
            setBackgroundColor(0xFF17191C.toInt()); isClickable = true; clipChildren = false
            put(text(44f, face = "sans-serif-light").apply { setText(R.string.all_apps) }, 0f, 0f).also { (getChildAt(0).layoutParams as LayoutParams).apply { marginStart = (96 * u).toInt(); topMargin = (70 * u).toInt() } }
            val t = tiles(apps, 408f, 408f, { open(it.app) }, { appMenu(it.app, true) })
            strips = t.chunked(4).mapIndexed { i, l ->
                Strip(context, 96 * u, 32 * u).also { s ->
                    s.set(l, 0); box.put(s, 0f, 160f + i * 330f, -1)
                    l.forEachIndexed { k, c -> box.put(text(26f, 0xA8FFFFFF.toInt()).apply { text = c.app.name; ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = (400 * u).toInt() }, 96f + k * 440f, 160f + i * 330f + 264f) }
                }
            }
            addView(box, 0, LayoutParams(-1, (200 * u + strips.size * stepY).toInt()))
            art(t)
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
    private fun openGrid() { if (apps.isEmpty()) return; grid = Grid().also { root.addView(it, FrameLayout.LayoutParams(-1, -1)); it.to(0) } }
    private fun closeGrid() { val g = grid ?: return; grid = null; root.removeView(g); to(cur) }
}
