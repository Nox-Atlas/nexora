package io.github.zbenali.nexora

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Réglages et copie locale des reprises Séance. */
class Store(c: Context) {
    private val p = c.getSharedPreferences("nexora", Context.MODE_PRIVATE)
    var order: List<String>
        get() = p.getString("order", "")!!.split(',').filter { it.isNotEmpty() }
        set(v) = p.edit().putString("order", v.joinToString(",")).apply()
    var hidden: Set<String>
        get() = p.getStringSet("hidden", null)?.toSet() ?: setOf("com.android.tv.settings", "com.spocky.projengmenu")
        set(v) = p.edit().putStringSet("hidden", v).apply()
    /** Null tant que les touches n'ont jamais été attribuées. */
    var keys: Map<Int, String>?
        get() = p.getString("keys", null)?.split(',')?.filter { '=' in it }?.associate { it.substringBefore('=').toInt() to it.substringAfter('=') }
        set(v) = p.edit().putString("keys", v.orEmpty().entries.joinToString(",") { "${it.key}=${it.value}" }).apply()
    var yt: Boolean by flag("yt", true)
    var saver: Boolean by flag("veille", true)
    /** Reprises masquées de Nexora ; Séance et YouTube les gardent. */
    var gone: Set<String>
        get() = p.getStringSet("masquees", null)?.toSet().orEmpty()
        set(v) = p.edit().putStringSet("masquees", v).apply()
    /** Nom choisi pour une entrée TV ou HDMI, ou celui de la télé. */
    fun sourceName(key: String, def: String) = p.getString("source:$key", null) ?: def
    fun renameSource(key: String, name: String?) = p.edit().run { if (name == null) remove("source:$key") else putString("source:$key", name) }.apply()
    var se: Boolean by flag("se", true)
    var live: Boolean by flag("live", true)
    var asked: Boolean by flag("asked", false)
    /** Séance a peut-être changé depuis la dernière lecture. */
    var dirty: Boolean by flag("dirty", true)
    var seance: List<Card>
        get() = cards("seance")
        set(v) = cards("seance", v)
    /** Chaînes de Séance : récentes et favorites. */
    var channels: List<Card>
        get() = cards("chaines")
        set(v) = cards("chaines", v)
    /** Séance assez récente pour les fiches, et pour les favoris. */
    var rich: Boolean by flag("fiches", false)
    var favs: Boolean by flag("favoris", false)
    val noChannels get() = !p.contains("chaines")
    private fun cards(k: String): List<Card> = runCatching {
        val a = JSONArray(p.getString(k, "[]"))
        List(a.length()) { a.getJSONObject(it).run { Card("se", getString("i"), getString("t"), getString("s"), getLong("p"), getLong("d"), getLong("v"), getString("m"), "", getString("k"), optString("y"), optString("f")) } }
    }.getOrDefault(emptyList())
    private fun cards(k: String, v: List<Card>) = p.edit().putString(k, JSONArray(v.map {
        JSONObject().put("i", it.id).put("t", it.title).put("s", it.sub).put("p", it.pos).put("d", it.dur).put("v", it.seen).put("m", it.image).put("k", it.kind).put("y", it.synopsis).put("f", it.back)
    }).toString()).apply()

    private fun flag(k: String, d: Boolean) = object : kotlin.properties.ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = p.getBoolean(k, d)
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Boolean) = p.edit().putBoolean(k, value).apply()
    }
}
