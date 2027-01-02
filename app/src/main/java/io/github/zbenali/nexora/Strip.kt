package io.github.zbenali.nexora

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator

/** Au doigt, un seul appui ouvre, même si l'élément n'avait pas encore la sélection. */
fun View.oneTap() = setOnTouchListener { v, e ->
    val tap = e.action == android.view.MotionEvent.ACTION_UP && !v.isFocused && e.x >= 0 && e.y >= 0 && e.x <= v.width && e.y <= v.height &&
        e.eventTime - e.downTime < android.view.ViewConfiguration.getLongPressTimeout()
    if (tap) { v.isPressed = false; v.requestFocus(); v.performClick() }
    tap
}

/** Relief des cartes, coupé avec le réglage « Fond animé ». Rien ne bouge au repos. */
var depth3d = true

/** Élément d'une ligne. [base] et [big] sont ses largeurs au repos et sélectionné, hors marge [pad]. */
abstract class Cell(c: Context, val u: Float, var base: Float, var big: Float, val h: Float) : View(c) {
    val pad = 12 * u
    protected val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 5 * u }
    init { isFocusable = true; isFocusableInTouchMode = true; isClickable = true; isSoundEffectsEnabled = true; defaultFocusHighlightEnabled = false; oneTap() }
    /** Hauteur de l'image : elle porte l'ombre et le reflet. */
    open val face: Float get() = h
    var grown = 1f
    private var shine = 1f
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glint = android.animation.ValueAnimator.ofFloat(0f, 1f).apply { duration = 800; startDelay = 220; addUpdateListener { shine = it.animatedValue as Float; invalidate() } }
    init {
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { o.setRoundRect(pad.toInt(), pad.toInt(), (pad + big).toInt(), (pad + face).toInt(), face * .115f); o.alpha = .9f }
        }
    }
    /** Un seul passage de lumière sur la carte qui prend la sélection. */
    protected fun glint(cv: Canvas) {
        if (!depth3d || !isFocused || shine >= 1f || shine <= 0f) return
        val x = pad - big * .6f + shine * big * 1.9f
        sweep.shader = LinearGradient(x, pad, x + big * .35f, pad + face * .35f, intArrayOf(0, 0x55FFFFFF, 0), null, Shader.TileMode.CLAMP)
        cv.drawRoundRect(pad, pad, pad + big, pad + face, face * .115f, face * .115f, sweep)
    }
    override fun hasOverlappingRendering() = false
    override fun onMeasure(w: Int, hs: Int) = setMeasuredDimension((big + 2 * pad).toInt(), (h + 2 * pad).toInt())
    override fun onFocusChanged(on: Boolean, d: Int, r: Rect?) { super.onFocusChanged(on, d, r); glint.cancel(); shine = 1f; if (on && depth3d) { shine = 0f; glint.start() }; invalidate(); if (on) (parent as? Strip)?.focused(this) }
    protected fun ring(cv: Canvas, w: Float, h: Float) { val r = h * .115f + 7 * u; val o = 7.5f * u; cv.drawRoundRect(pad - o, pad - o, pad + w + o, pad + h + o, r, r, ring) }
}

private val DIM = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = LightingColorFilter(0xCFCFCF, 0) }
private val FULL = Paint(Paint.FILTER_BITMAP_FLAG)

class Tile(c: Context, u: Float, base: Float, big: Float, val app: App) : Cell(c, u, base, big, big * 9 / 16) {
    var art: Bitmap? = null; set(v) { field = v; invalidate() }
    var bg = 0
    init { contentDescription = app.name; isLongClickable = true }
    override fun onDraw(cv: Canvas) {
        art?.let { cv.drawBitmap(it, null, RectF(pad, pad, pad + big, pad + h), if (isFocused) FULL else DIM) }
        glint(cv)
        if (isFocused) ring(cv, big, h)
    }
}

class VideoCard(c: Context, u: Float, val card: Card, private val line: String) : Cell(c, u, 328 * u, 328 * u, 268 * u) {
    private val ih = 184 * u
    override val face: Float get() = 184 * u
    var art: Bitmap? = null; set(v) { field = v; invalidate() }
    private val t1 = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F0ED.toInt(); textSize = 26 * u }
    private val t2 = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xA8FFFFFF.toInt(); textSize = 23 * u }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val a = TextUtils.ellipsize(if (card.src == "se") clean(card.title) else card.title, t1, base, TextUtils.TruncateAt.END).toString()
    private val b = TextUtils.ellipsize(line, t2, base, TextUtils.TruncateAt.END).toString()
    init { contentDescription = "${if (card.src == "se") clean(card.title) else card.title}, $line" }
    override fun onDraw(cv: Canvas) {
        val img = art
        if (img != null) cv.drawBitmap(img, null, RectF(pad, pad, pad + base, pad + ih), if (isFocused) FULL else DIM)
        else { fill.color = 0xFF2B2E33.toInt(); cv.drawRoundRect(pad, pad, pad + base, pad + ih, ih * .115f, ih * .115f, fill) }
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        if (card.dur > 0) {
            val x0 = pad + 18 * u; val x1 = pad + base - 18 * u; val y = pad + ih - 22 * u; val r = 3 * u
            fill.color = 0x99000000.toInt(); cv.drawRoundRect(x0 - 2 * u, y - 2 * u, x1 + 2 * u, y + 8 * u, r, r, fill)
            fill.color = 0x66FFFFFF; cv.drawRoundRect(x0, y, x1, y + 6 * u, r, r, fill)
            val w = (x1 - x0) * (card.pos.toFloat() / card.dur).coerceIn(0f, 1f)
            fill.color = Color.WHITE; if (rtl) cv.drawRoundRect(x1 - w, y, x1, y + 6 * u, r, r, fill) else cv.drawRoundRect(x0, y, x0 + w, y + 6 * u, r, r, fill)
        }
        val al = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT; t1.textAlign = al; t2.textAlign = al
        val x = if (rtl) pad + base else pad
        cv.drawText(a, x, pad + ih + 40 * u, t1); cv.drawText(b, x, pad + ih + 74 * u, t2)
        glint(cv)
        if (isFocused) ring(cv, base, ih)
    }
}

/** Dernière case des applis : ouvre la grille complète. */
class More(c: Context, u: Float, private val text: String) : Cell(c, u, 232 * u, 280 * u, 280 * u * 9 / 16) {
    private val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30 * u; textAlign = Paint.Align.CENTER; color = Color.WHITE }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E2030.toInt() }
    init { contentDescription = text }
    override fun onDraw(cv: Canvas) {
        cv.drawRoundRect(pad, pad, pad + big, pad + h, h * .115f, h * .115f, bg)
        cv.drawText(text, pad + big / 2, pad + h / 2 - (p.ascent() + p.descent()) / 2, p)
        glint(cv)
        if (isFocused) ring(cv, big, h)
    }
}

/** Ligne horizontale animée par simples translations : aucun calcul de mise en page pendant le mouvement. */
class Strip(c: Context, private val margin: Float, private val gap: Float) : ViewGroup(c) {
    val cells = ArrayList<Cell>()
    var sel = 0; private set
    /** Sens du dernier déplacement, pour la bascule de la carte. */
    private var lean = 0
    var active = false; private set
    /** Bord et largeur visés par l'élément sélectionné. */
    var onFocus: (() -> Unit)? = null
    var onMove: ((Cell, Float, Float) -> Unit)? = null
    private var w0 = FloatArray(0); private var w1 = FloatArray(0); private var cw = FloatArray(0)
    private var s0 = 0f; private var s1 = 0f; private var sc = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply { duration = 170; interpolator = DecelerateInterpolator(1.6f); addUpdateListener { step(it.animatedFraction) } }
    init { clipChildren = false; clipToPadding = false }

    fun set(l: List<Cell>, at: Int = sel) {
        anim.cancel(); removeAllViews(); cells.clear(); cells += l
        l.forEach { addView(it) }
        lean = 0; sel = at.coerceIn(0, maxOf(0, l.size - 1)); w0 = FloatArray(l.size); w1 = FloatArray(l.size); cw = FloatArray(l.size)
        jump()
    }
    fun swap(i: Int, j: Int) {
        val c = cells[i]; cells[i] = cells[j]; cells[j] = c
        val f = cw[i]; cw[i] = cw[j]; cw[j] = f
        sel = j; go()
    }
    fun focus() { active = true; cells.getOrNull(sel)?.let { if (it.isFocused) go() else it.requestFocus() } }
    fun release() { active = false; go() }
    fun move(d: Int): Boolean { val n = sel + d; if (n !in cells.indices) return false; lean = d; sel = n; cells[n].requestFocus(); return true }
    fun select(i: Int) { sel = i.coerceIn(0, maxOf(0, cells.size - 1)); if (active) focus() else jump() }
    fun focused(c: Cell) { val i = cells.indexOf(c); if (i >= 0) { if (i != sel) lean = if (i > sel) 1 else -1; sel = i; active = true; go(); onFocus?.invoke() } }

    private fun target() {
        cells.forEachIndexed { i, c -> w1[i] = if (i == sel && active) c.big else c.base }
        if (cells.isEmpty() || width == 0) return
        var x = margin; for (i in 0 until sel) x += w1[i] + gap
        val e = x + w1[sel]; s1 = sc
        if (e - s1 > width - margin) s1 = e - (width - margin)
        if (x - s1 < margin) s1 = x - margin
        if (sel == 0) s1 = 0f
        onMove?.takeIf { active }?.invoke(cells[sel], x - s1, w1[sel])
    }
    private fun go() { anim.cancel(); anim.duration = if (depth3d) 260L else 170L; target(); cw.copyInto(w0); s0 = sc; pose(); if (isLaidOut) anim.start() else step(1f) }
    private fun jump() { target(); w1.copyInto(w0); s0 = s1; pose(); step(1f) }
    fun refresh() = jump()

    /** Relief de départ de chaque carte ; [step] l'amène à sa place. */
    private var from = FloatArray(0)
    private fun pose() {
        from = FloatArray(cells.size * 4)
        cells.forEachIndexed { i, c -> from[i * 4] = c.rotationY; from[i * 4 + 1] = c.translationZ; from[i * 4 + 2] = c.alpha; from[i * 4 + 3] = c.grown }
    }
    private fun step(f: Float) {
        sc = s0 + (s1 - s0) * f; var x = margin - sc
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        for (i in cells.indices) {
            val c = cells[i]; cw[i] = w0[i] + (w1[i] - w0[i]) * f
            val k = cw[i] / c.big
            val on = depth3d && active; val mine = i == sel
            // Les voisines s'inclinent comme sur un arc, la choisie avance.
            val turn = if (!on || mine) 0f else (if (i < sel) 14f else -14f) * (if (rtl) -1 else 1)
            val grow = if (!on) 1f else if (!mine) .94f else if (c.base == c.big) 1.08f else 1f
            fun mix(at: Int, to: Float) = from[i * 4 + at] + (to - from[i * 4 + at]) * f
            val g = mix(3, grow); c.grown = g
            // La carte choisie arrive penchée dans le sens du déplacement, puis se remet à plat.
            c.rotationY = mix(0, turn) + if (on && mine) -lean * (if (rtl) -1 else 1) * 13f * kotlin.math.sin(f * Math.PI).toFloat() else 0f
            c.translationZ = mix(1, if (on && mine) 24 * c.u else 0f)
            c.alpha = mix(2, if (on && !mine) .85f else 1f)
            c.cameraDistance = resources.displayMetrics.density * 3000
            val cx = c.pad + c.big / 2
            c.pivotX = cx; c.pivotY = c.pad + c.h / 2; c.scaleX = k * g; c.scaleY = k * g
            c.translationX = (if (rtl) width - x - cw[i] else x) - cx + (cx - c.pad) * k
            x += cw[i] + gap
        }
    }
    override fun onMeasure(w: Int, h: Int) { measureChildren(w, h); setMeasuredDimension(MeasureSpec.getSize(w), cells.maxOfOrNull { it.measuredHeight } ?: 0) }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { for (c in cells) c.layout(0, 0, c.measuredWidth, c.measuredHeight); if (ch || !anim.isRunning) jump() }
}
