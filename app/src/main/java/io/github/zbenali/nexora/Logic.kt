package io.github.zbenali.nexora

import java.net.URI

const val YOUTUBE = "com.google.android.youtube.tv"
const val SEANCE = "com.seance.app"
private val FIRST = listOf(YOUTUBE, SEANCE, "com.stremio.one", "com.nst.iptvsmarterstvbox", "net.mbc.shahidTV", "com.netflix.ninja")

/** Une vidéo à reprendre. [dur] vaut 0 pour le direct. */
data class Card(val src: String, val id: String, val title: String, val sub: String, val pos: Long, val dur: Long, val seen: Long, val image: String, val link: String, val kind: String = "")

/** Paquets dans l'ordre choisi ; les applis nouvelles passent à la fin. */
fun order(apps: List<Pair<String, String>>, saved: List<String>): List<String> {
    fun rank(list: List<String>, p: String) = list.indexOf(p).let { if (it < 0) Int.MAX_VALUE else it }
    return apps.sortedWith(compareBy({ rank(saved, it.first) }, { rank(FIRST, it.first) }, { it.second.lowercase() })).map { it.first }
}

fun merge(a: List<Card>, b: List<Card>) = (a + b).filter { it.dur <= 0 || it.pos < it.dur * 95 / 100 }.sortedByDescending { it.seen }.take(20)

/** Heures et minutes restantes, ou null pour le direct. */
fun left(pos: Long, dur: Long): Pair<Int, Int>? {
    if (dur <= 0) return null
    val m = ((dur - pos) / 60_000).coerceAtLeast(1).toInt()
    return m / 60 to m % 60
}

fun okImage(u: String) = runCatching { URI(u).let { it.scheme == "https" && it.host == "i.ytimg.com" && it.userInfo == null && it.port == -1 } }.getOrDefault(false)

/** Image à la une fournie par une appli installée : HTTPS, vers un vrai nom de domaine public. */
fun okArt(u: String) = runCatching {
    URI(u).let { it.scheme == "https" && it.userInfo == null && it.port == -1 && Regex("([a-z0-9-]+\\.)+[a-z]{2,}", RegexOption.IGNORE_CASE).matches(it.host) && it.host.substringAfterLast('.').lowercase() !in setOf("local", "lan", "home", "internal", "localhost") }
}.getOrDefault(false)

/** Associe [app] à la touche [n] ; 0 retire sa touche. */
fun assign(keys: Map<Int, String>, app: String, n: Int) = keys.filter { it.value != app && it.key != n } + if (n in 1..9) mapOf(n to app) else emptyMap()

/** Fond sombre tiré de la couleur dominante d'une bannière. */
fun tint(px: IntArray): Int {
    val sum = FloatArray(12); val rgb = Array(12) { FloatArray(3) }
    var total = 0f
    for (p in px) {
        if (p ushr 24 < 128) continue
        val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
        val max = maxOf(r, g, b); val d = max - minOf(r, g, b)
        total += 255f
        if (d < 40) continue
        val h = when (max) { r -> ((g - b).toFloat() / d + 6) % 6; g -> (b - r).toFloat() / d + 2; else -> (r - g).toFloat() / d + 4 }
        val k = (h * 2).toInt().coerceIn(0, 11); val w = d.toFloat()
        sum[k] += w; rgb[k][0] += r * w; rgb[k][1] += g * w; rgb[k][2] += b * w
    }
    val k = sum.indices.maxBy { sum[it] }
    if (total == 0f || sum[k] < total * .03f) return 0xFF1D2023.toInt()
    val c = FloatArray(3) { rgb[k][it] / sum[k] }
    val max = c.max(); val min = c.min()
    val s = ((max - min) / max).coerceAtMost(.72f)
    val o = IntArray(3) { val t = if (max == min) 1f else (c[it] - min) / (max - min); (54 * (1 - s + s * t)).toInt() }
    return 0xFF shl 24 or (o[0] shl 16) or (o[1] shl 8) or o[2]
}
