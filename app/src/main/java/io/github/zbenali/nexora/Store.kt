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
    var se: Boolean by flag("se", true)
    var live: Boolean by flag("live", true)
    var asked: Boolean by flag("asked", false)
    /** Séance a peut-être changé depuis la dernière lecture. */
    var dirty: Boolean by flag("dirty", true)
    var seance: List<Card>
        get() = runCatching {
            val a = JSONArray(p.getString("seance", "[]"))
            List(a.length()) { a.getJSONObject(it).run { Card("se", getString("i"), getString("t"), getString("s"), getLong("p"), getLong("d"), getLong("v"), getString("m"), "", getString("k")) } }
        }.getOrDefault(emptyList())
        set(v) = p.edit().putString("seance", JSONArray(v.map {
            JSONObject().put("i", it.id).put("t", it.title).put("s", it.sub).put("p", it.pos).put("d", it.dur).put("v", it.seen).put("m", it.image).put("k", it.kind)
        }).toString()).apply()

    private fun flag(k: String, d: Boolean) = object : kotlin.properties.ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = p.getBoolean(k, d)
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Boolean) = p.edit().putBoolean(k, value).apply()
    }
}
