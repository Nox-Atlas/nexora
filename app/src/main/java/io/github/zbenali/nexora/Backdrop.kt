package io.github.zbenali.nexora

import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout

/** Fond : deux calques qui se croisent. Chaque image arrive déjà assombrie, l'écran n'a qu'à la poser. */
class Backdrop(c: Context) : FrameLayout(c) {
    private class Layer(c: Context) : View(c) {
        var art: Bitmap? = null; set(v) { field = v; invalidate() }
        private val p = Paint(Paint.FILTER_BITMAP_FLAG); private val r = Rect()
        override fun onDraw(cv: Canvas) { r.set(0, 0, width, height); art?.let { cv.drawBitmap(it, null, r, p) } }
        override fun hasOverlappingRendering() = false
    }
    private var front = Layer(c); private var back = Layer(c)
    init { addView(back, LayoutParams(-1, -1)); addView(front, LayoutParams(-1, -1)) }

    /** [drift] : lent rapprochement de quelques secondes, puis plus aucun calcul. */
    fun show(b: Bitmap, drift: Boolean) {
        val old = front; front = back; back = old
        front.animate().cancel(); front.art = b; front.alpha = 0f; front.scaleX = 1f; front.scaleY = 1f
        front.bringToFront()
        front.animate().alpha(1f).setStartDelay(0).setDuration(500).setInterpolator(DecelerateInterpolator()).withEndAction {
            back.animate().cancel(); back.art = null
            if (drift) front.animate().scaleX(1.07f).scaleY(1.07f).setDuration(DRIFT).setInterpolator(LinearInterpolator()).start()
        }.start()
    }
    fun still() { front.animate().cancel(); front.alpha = 1f }

    companion object {
        const val DRIFT = 7000L
        private fun lift(c: Int, k: Float) = Color.rgb((Color.red(c) * k).toInt().coerceAtMost(255), (Color.green(c) * k).toInt().coerceAtMost(255), (Color.blue(c) * k).toInt().coerceAtMost(255))
        private fun fade(c: Int, a: Int) = (c and 0xFFFFFF) or (a shl 24)

        /** Halo de la couleur [tint], et par-dessus l'image fondue vers la gauche et le bas. */
        fun bake(tint: Int, img: Bitmap?, rtl: Boolean): Bitmap {
            val w = if (img == null) 480 else 960; val h = w * 9 / 16
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val cv = Canvas(b)
            val p = Paint(Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
            val fw = w.toFloat(); val fh = h.toFloat()
            fun wash(s: Shader) { p.shader = s; cv.drawRect(0f, 0f, fw, fh, p) }
            cv.drawColor(tint)
            if (rtl) cv.scale(-1f, 1f, fw / 2, 0f)
            if (img == null) {
                wash(RadialGradient(fw * .82f, fh * .1f, fw * .75f, lift(tint, 2.6f), fade(lift(tint, 2.6f), 0), Shader.TileMode.CLAMP))
                wash(RadialGradient(fw * .05f, fh, fw * .6f, fade(lift(tint, 1.8f), 150), fade(lift(tint, 1.8f), 0), Shader.TileMode.CLAMP))
            } else {
                cv.save(); if (rtl) cv.scale(-1f, 1f, fw / 2, 0f)
                val x0 = fw * .3f; val iw = fw - x0; val ih = fh * .74f
                val k = maxOf(iw / img.width, ih / img.height); val dw = img.width * k; val dh = img.height * k
                val y = if (img.width >= img.height) (ih - dh) / 2 else (ih - dh) / 5
                p.shader = null; p.alpha = 215
                if (rtl) cv.clipRect(0f, 0f, iw, ih) else cv.clipRect(x0, 0f, fw, ih)
                val x = (if (rtl) 0f else x0) + (iw - dw) / 2
                cv.drawBitmap(img, null, RectF(x, y, x + dw, y + dh), p); p.alpha = 255
                cv.restore()
                wash(LinearGradient(x0, 0f, fw * .78f, 0f, intArrayOf(fade(tint, 255), fade(tint, 150), fade(tint, 0)), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP))
                wash(LinearGradient(0f, fh * .22f, 0f, ih, fade(tint, 0), fade(tint, 255), Shader.TileMode.CLAMP))
                wash(LinearGradient(0f, 0f, 0f, fh * .2f, fade(tint, 130), fade(tint, 0), Shader.TileMode.CLAMP))
            }
            return (b.copy(Bitmap.Config.HARDWARE, false) ?: return b).also { b.recycle() }
        }
    }
}
