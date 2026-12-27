package io.github.zbenali.nexora

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator

/** Élément d'une ligne. [base] et [big] sont ses largeurs au repos et sélectionné, hors marge [pad]. */
abstract class Cell(c: Context, val u: Float, var base: Float, var big: Float, val h: Float) : View(c) {
    val pad = 12 * u
    protected val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 5 * u }
    init { isFocusable = true; isFocusableInTouchMode = true; isClickable = true; isSoundEffectsEnabled = true }
    override fun onMeasure(w: Int, hs: Int) = setMeasuredDimension((big + 2 * pad).toInt(), (h + 2 * pad).toInt())
    override fun onFocusChanged(on: Boolean, d: Int, r: Rect?) { super.onFocusChanged(on, d, r); invalidate(); if (on) (parent as? Strip)?.focused(this) }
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
        if (isFocused) ring(cv, big, h)
    }
}

class VideoCard(c: Context, u: Float, val card: Card, private val line: String) : Cell(c, u, 328 * u, 328 * u, 268 * u) {
    private val ih = 184 * u
    var art: Bitmap? = null; set(v) { field = v; invalidate() }
    private val t1 = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F0ED.toInt(); textSize = 26 * u }
    private val t2 = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xA8FFFFFF.toInt(); textSize = 23 * u }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val a = TextUtils.ellipsize(card.title, t1, base, TextUtils.TruncateAt.END).toString()
    private val b = TextUtils.ellipsize(line, t2, base, TextUtils.TruncateAt.END).toString()
    init { contentDescription = "${card.title}, $line" }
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
        if (isFocused) ring(cv, base, ih)
    }
}

class Pill(c: Context, u: Float, val text: String, val go: () -> Unit) : Cell(c, u, 0f, 0f, 52 * u) {
    private val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 28 * u; textAlign = Paint.Align.CENTER }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5F1EE.toInt() }
    init { base = p.measureText(text) + 40 * u; big = base; contentDescription = text; setOnClickListener { go() } }
    override fun onDraw(cv: Canvas) {
        if (isFocused) cv.drawRoundRect(pad, pad, pad + base, pad + h, 14 * u, 14 * u, bg)
        p.color = if (isFocused) 0xFF1D1210.toInt() else 0xA8FFFFFF.toInt()
        cv.drawText(text, pad + base / 2, pad + h / 2 - (p.ascent() + p.descent()) / 2, p)
    }
}

/** Ligne horizontale animée par simples translations : aucun calcul de mise en page pendant le mouvement. */
class Strip(c: Context, private val margin: Float, private val gap: Float) : ViewGroup(c) {
    val cells = ArrayList<Cell>()
    var sel = 0; private set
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
        sel = at.coerceIn(0, maxOf(0, l.size - 1)); w0 = FloatArray(l.size); w1 = FloatArray(l.size); cw = FloatArray(l.size)
        jump()
    }
    fun swap(i: Int, j: Int) {
        val c = cells[i]; cells[i] = cells[j]; cells[j] = c
        val f = cw[i]; cw[i] = cw[j]; cw[j] = f
        sel = j; go()
    }
    fun focus() { active = true; cells.getOrNull(sel)?.let { if (it.isFocused) go() else it.requestFocus() } }
    fun release() { active = false; go() }
    fun move(d: Int): Boolean { val n = sel + d; if (n !in cells.indices) return false; sel = n; cells[n].requestFocus(); return true }
    fun select(i: Int) { sel = i.coerceIn(0, maxOf(0, cells.size - 1)); if (active) focus() else jump() }
    fun focused(c: Cell) { val i = cells.indexOf(c); if (i >= 0) { sel = i; active = true; go(); onFocus?.invoke() } }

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
    private fun go() { anim.cancel(); target(); cw.copyInto(w0); s0 = sc; if (isLaidOut) anim.start() else step(1f) }
    private fun jump() { target(); w1.copyInto(w0); s0 = s1; step(1f) }
    private fun step(f: Float) {
        sc = s0 + (s1 - s0) * f; var x = margin - sc
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        for (i in cells.indices) {
            val c = cells[i]; cw[i] = w0[i] + (w1[i] - w0[i]) * f
            val k = cw[i] / c.big
            c.pivotX = 0f; c.pivotY = c.pad + c.h / 2; c.scaleX = k; c.scaleY = k
            c.translationX = (if (rtl) width - x - cw[i] else x) - c.pad * k
            x += cw[i] + gap
        }
    }
    override fun onMeasure(w: Int, h: Int) { measureChildren(w, h); setMeasuredDimension(MeasureSpec.getSize(w), cells.maxOfOrNull { it.measuredHeight } ?: 0) }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { for (c in cells) c.layout(0, 0, c.measuredWidth, c.measuredHeight); if (ch || !anim.isRunning) jump() }
}
