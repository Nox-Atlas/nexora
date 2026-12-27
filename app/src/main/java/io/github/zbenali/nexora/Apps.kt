package io.github.zbenali.nexora

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.Drawable
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager

/** Bannières, couleurs et noms préparés une fois par version d'appli : ouvrir les autres APK à chaque démarrage coûte cher en mémoire. */
class Shelf(c: Context) {
    private val dir = java.io.File(c.cacheDir, "bannieres").apply { mkdirs() }
    private val p = c.getSharedPreferences("bannieres", Context.MODE_PRIVATE)
    private val lang = java.util.Locale.getDefault().toLanguageTag()
    fun name(k: String, make: () -> String) = p.getString("n:$k:$lang", null) ?: make().also { p.edit().putString("n:$k:$lang", it).apply() }
    fun art(k: String): Pair<Bitmap, Int>? {
        val f = java.io.File(dir, k); if (!f.exists() || !p.contains("c:$k")) return null
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE }) ?: return null
        return b to p.getInt("c:$k", 0)
    }
    fun keep(k: String, b: Bitmap, tint: Int) {
        val t = java.io.File(dir, "$k.tmp")
        @Suppress("DEPRECATION") val f = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.PNG
        if (t.outputStream().use { b.compress(f, 90, it) } && t.renameTo(java.io.File(dir, k))) p.edit().putInt("c:$k", tint).apply()
    }
    /** Oublie les versions d'applis disparues. */
    fun prune(keys: Set<String>) {
        dir.listFiles()?.filter { it.name !in keys }?.forEach { it.delete() }
        val old = p.all.keys.filter { it.substring(2).substringBefore(':') !in keys }
        if (old.isNotEmpty()) p.edit().apply { old.forEach { remove(it) } }.apply()
    }
}

class App(val pkg: String, val name: String, val intent: Intent, val system: Boolean, val key: String, private val shelf: Shelf, private val art: () -> Pair<Drawable?, Drawable?>) {
    /** Bannière prête à l'emploi et couleur de fond associée. */
    fun load(): Pair<Bitmap, Int> {
        shelf.art(key)?.let { return it }
        val (b, t) = draw(400, 225)
        runCatching { shelf.keep(key, b, t) }
        val h = b.copy(Bitmap.Config.HARDWARE, false) ?: return b to t
        b.recycle(); return h to t
    }
    private fun draw(w: Int, h: Int): Pair<Bitmap, Int> {
        val (banner, icon) = art()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        if (banner != null) {
            val iw = banner.intrinsicWidth.coerceAtLeast(1); val ih = banner.intrinsicHeight.coerceAtLeast(1)
            val k = if (banner.intrinsicWidth > 0) maxOf(w.toFloat() / iw, h.toFloat() / ih) else 0f
            if (k > 0) { val x = (w - iw * k) / 2; val y = (h - ih * k) / 2; banner.setBounds(x.toInt(), y.toInt(), (x + iw * k + 1).toInt(), (y + ih * k + 1).toInt()) } else banner.setBounds(0, 0, w, h)
            banner.draw(c)
            val t = tint(b.sample())
            return b.rounded(false) to t
        }
        val s = h * 48 / 100; val i = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        icon?.apply { setBounds(0, 0, s, s); draw(Canvas(i)) }
        val t = tint(i.sample())
        c.drawColor(Color.rgb((Color.red(t) * 1.5f).toInt().coerceAtMost(255), (Color.green(t) * 1.5f).toInt().coerceAtMost(255), (Color.blue(t) * 1.5f).toInt().coerceAtMost(255)))
        c.drawBitmap(i, (w - s) / 2f, h * .14f, null)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = h * .12f; textAlign = Paint.Align.CENTER }
        c.drawText(android.text.TextUtils.ellipsize(name, android.text.TextPaint(p), w * .9f, android.text.TextUtils.TruncateAt.END).toString(), w / 2f, h * .84f, p)
        return b.rounded(false) to t
    }
}

fun Bitmap.sample(): IntArray { val s = Bitmap.createScaledBitmap(this, 24, 24, true); return IntArray(576).also { s.getPixels(it, 0, 24, 0, 0, 24, 24) } }

/** Coins arrondis une fois pour toutes, puis copie en mémoire graphique si [gpu]. */
fun Bitmap.rounded(gpu: Boolean = true): Bitmap {
    val o = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val r = height * .115f
    Canvas(o).drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(this@rounded, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
    if (!gpu) { recycle(); return o }
    return (o.copy(Bitmap.Config.HARDWARE, false) ?: return o).also { o.recycle(); recycle() }
}

fun loadApps(c: Context, saved: List<String>): List<App> {
    val pm = c.packageManager; val shelf = Shelf(c)
    val seen = LinkedHashMap<String, App>()
    for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
        for (r in pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(cat), 0).sortedByDescending { it.priority }) {
            val a = r.activityInfo; val pkg = a.packageName
            if (pkg == c.packageName || pkg in seen) continue
            val go = Intent(Intent.ACTION_MAIN).addCategory(cat).setComponent(ComponentName(pkg, a.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            val sys = a.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
            // Le dossier d'installation change à chaque mise à jour ; la taille couvre les applis système.
            val src = a.applicationInfo.sourceDir
            val key = Integer.toHexString("$src/${java.io.File(src).length()}/${a.name}".hashCode()) + "-" + pkg
            seen[pkg] = App(pkg, shelf.name(key) { a.applicationInfo.loadLabel(pm).toString() }, go, sys, key, shelf) {
                val b = runCatching { a.loadBanner(pm) ?: a.applicationInfo.loadBanner(pm) }.getOrNull()
                b to if (b == null) runCatching { r.loadIcon(pm) }.getOrNull() else null
            }
        }
    }
    shelf.prune(seen.values.mapTo(HashSet()) { it.key })
    return order(seen.values.map { it.pkg to it.name }, saved).map { seen.getValue(it) }
}

/** Entrées HDMI puis tuner. */
fun loadInputs(c: Context): List<Pair<String, Intent>> = runCatching {
    val l = c.getSystemService(TvInputManager::class.java)?.tvInputList.orEmpty()
    val hdmi = l.filter { it.type == TvInputInfo.TYPE_HDMI && it.isPassthroughInput && it.parentId == null }.map { it.loadLabel(c).toString() to Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(it.id)) }
    val tv = if (l.any { it.type == TvInputInfo.TYPE_TUNER }) listOf(c.getString(R.string.tv) to Intent(Intent.ACTION_VIEW, TvContract.Channels.CONTENT_URI)) else emptyList()
    (hdmi.sortedBy { it.first } + tv).onEach { it.second.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
}.getOrDefault(emptyList())

fun Context.has(pkg: String) = try { packageManager.getApplicationInfo(pkg, 0).enabled } catch (e: PackageManager.NameNotFoundException) { false }
