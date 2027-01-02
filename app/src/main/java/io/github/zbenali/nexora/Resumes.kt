package io.github.zbenali.nexora

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.media.tv.TvContract
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

const val PERM = "android.permission.READ_TV_LISTINGS"
val SEANCE_LIST: Uri = Uri.parse("content://com.seance.app.reprises/liste")
private val SEANCE_FAVS: Uri = Uri.parse("content://com.seance.app.reprises/favoris")
private const val MAX = 2 shl 20

private fun Cursor.s(n: String) = getColumnIndex(n).let { if (it < 0) "" else getString(it).orEmpty() }
private fun Cursor.l(n: String) = getColumnIndex(n).let { if (it < 0) 0L else getLong(it) }

class Resumes(private val c: Context, private val st: Store) {
    fun granted() = c.checkSelfPermission(PERM) == PackageManager.PERMISSION_GRANTED

    /** Reprises publiées par YouTube dans la liste commune d'Android TV. */
    private fun youtube(): List<Card> {
        if (!st.yt || !granted()) return emptyList()
        return runCatching {
            c.contentResolver.query(TvContract.WatchNextPrograms.CONTENT_URI, null, null, null, null)?.use { q ->
                buildList { while (q.moveToNext()) if (q.s("package_name") == YOUTUBE) add(Card("yt", q.s("_id"), q.s("title"), "", q.l("last_playback_position_millis"), q.l("duration_millis"), q.l("last_engagement_time_utc_millis"), q.s("poster_art_uri"), q.s("intent_uri"))) }
            }
        }.getOrNull().orEmpty()
    }

    /** Lit Séance seulement si quelque chose a pu changer : la lecture réveille l'appli. */
    private fun seance(): List<Card> {
        if (!st.se || !c.has(SEANCE)) return emptyList()
        if (st.dirty || st.noChannels) read(SEANCE_LIST, 100)?.let { (l, rich) ->
            val favs = read(SEANCE_FAVS, 50)?.first
            st.rich = rich; st.favs = favs != null; st.seance = l
            // Une Séance ancienne n'a pas les favoris : Chaînes garde les dernières regardées.
            st.channels = favs?.map { it.copy(kind = "favori") } ?: l.filter { it.kind == "direct" }
            st.dirty = false
        }
        return st.seance
    }

    /** Les cartes, et vrai si Séance fournit les résumés. Null si l'adresse n'existe pas. */
    private fun read(uri: Uri, max: Int): Pair<List<Card>, Boolean>? = runCatching {
        c.contentResolver.query(uri, null, null, null, null)?.use { q ->
            buildList { while (q.moveToNext() && size < max) add(Card("se", q.s("cle"), q.s("titre"), q.s("sous_titre"), q.l("position"), q.l("duree"), q.l("vu"), q.s("image"), "", q.s("genre"), q.s("synopsis"), q.s("fond"))) } to (q.getColumnIndex("synopsis") >= 0)
        }
    }.getOrNull()

    /** À appeler après [load], qui relit Séance au besoin. */
    fun channels(): List<Card> = if (st.se && c.has(SEANCE)) st.channels else emptyList()

    /** Vidéos que les applis mettent elles-mêmes à la une dans Android TV. */
    fun featured(): Map<String, List<Card>> {
        if (!granted()) return emptyMap()
        return runCatching {
            c.contentResolver.query(TvContract.PreviewPrograms.CONTENT_URI, arrayOf("_id", "package_name", "weight", "poster_art_uri", "title", "intent_uri"), null, null, null)?.use { q ->
                buildList { while (q.moveToNext() && size < 1000) add(q.s("package_name") to Card("une", q.s("_id"), q.s("title"), q.s("package_name"), 0, 0, q.l("weight"), q.s("poster_art_uri"), q.s("intent_uri"))) }
            }
        }.getOrNull().orEmpty().filter { okArt(it.second.image) }.groupBy({ it.first }, { it.second }).mapValues { (_, v) -> v.sortedByDescending { it.seen }.take(5) }
    }

    fun load() = merge(youtube(), seance())

    /** Ouvre Séance sur une action de son partage. */
    fun seance(action: String, key: String? = null) = Intent("com.seance.app.$action").setClassName(SEANCE, "com.seance.app.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (key != null) putExtra("cle", key) }

    fun intent(k: Card): Intent? {
        if (k.src == "se") return seance("REPRENDRE", k.id)
        // Le lien vient d'une autre appli : il ne peut ouvrir qu'elle.
        val owner = if (k.src == "yt") YOUTUBE else k.sub
        val i = runCatching { Intent.parseUri(k.link, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
        if (k.link.isEmpty() || (i.component != null && i.component!!.packageName != owner)) return null
        i.selector = null; i.clipData = null; i.setPackage(owner)
        i.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        return i
    }

    private val dir = File(c.cacheDir, "vignettes").apply { mkdirs() }
    private fun file(k: Card) = File(dir, "${k.src}-" + java.security.MessageDigest.getInstance("SHA-256").digest(k.image.toByteArray()).take(12).joinToString("") { "%02x".format(it) })

    /** Image telle quelle, réduite au plus près de la taille voulue. */
    fun raw(k: Card, w: Int, h: Int): Bitmap? {
        if (k.image.isEmpty()) return null
        val f = file(k)
        if (!f.exists()) runCatching { fetch(k)?.let { b -> File(dir, f.name + ".tmp").run { writeBytes(b); renameTo(f) } } }
        if (!f.exists()) return null
        f.setLastModified(System.currentTimeMillis())
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) { f.delete(); return null }
        o.inJustDecodeBounds = false; o.inSampleSize = 1
        while (o.outWidth / (o.inSampleSize * 2) >= w && o.outHeight / (o.inSampleSize * 2) >= h) o.inSampleSize *= 2
        return BitmapFactory.decodeFile(f.path, o)
    }

    fun image(k: Card, w: Int, h: Int): Bitmap? {
        val b = raw(k, w, h) ?: return null
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val cv = Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        // Les logos de chaînes restent entiers, les autres images remplissent la carte.
        val logo = k.isChannel
        val sx = w.toFloat() / b.width; val sy = h.toFloat() / b.height
        val s = if (logo) minOf(sx, sy) * .7f else maxOf(sx, sy)
        if (logo) cv.drawColor(0xFF2B2E33.toInt())
        val dw = (b.width * s).toInt(); val dh = (b.height * s).toInt()
        val y = if (logo || b.width >= b.height) (h - dh) / 2 else (h - dh) / 4
        cv.drawBitmap(b, null, Rect((w - dw) / 2, y, (w - dw) / 2 + dw, y + dh), paint); b.recycle()
        return out.rounded()
    }

    private fun fetch(k: Card): ByteArray? {
        if (k.src == "se") return Uri.parse(k.image).takeIf { it.scheme == "content" && it.authority == SEANCE_LIST.authority }?.let { u -> c.contentResolver.openInputStream(u)?.use { it.capped() } }
        if (!(if (k.src == "une") okArt(k.image) else okImage(k.image))) return null
        val h = URL(k.image).openConnection() as HttpURLConnection
        h.connectTimeout = 6000; h.readTimeout = 6000; h.instanceFollowRedirects = false
        return try { if (h.responseCode == 200) h.inputStream.use { it.capped() } else null } finally { h.disconnect() }
    }
    private fun java.io.InputStream.capped(): ByteArray? {
        val o = java.io.ByteArrayOutputStream(); val b = ByteArray(16384)
        while (true) { val n = read(b); if (n < 0) return o.toByteArray(); o.write(b, 0, n); if (o.size() > MAX) return null }
    }
    fun prune() { dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(200)?.forEach { it.delete() } }
}
