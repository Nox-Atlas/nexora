package io.github.zbenali.nexora

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    private fun card(id: String, seen: Long, pos: Long = 100_000, dur: Long = 1_000_000) = Card("yt", id, id, "", pos, dur, seen, "", "")

    @Test fun ordreEnregistrePuisFavorisPuisAlphabetique() {
        val apps = listOf("z" to "Zed", "a" to "Alpha", YOUTUBE to "YouTube", "m" to "Mid")
        assertEquals(listOf("m", YOUTUBE, "a", "z"), order(apps, listOf("m", "disparue")))
    }
    @Test fun ordreInitialSuitLesFavoris() =
        assertEquals(listOf(YOUTUBE, SEANCE, "a"), order(listOf("a" to "A", SEANCE to "Séance", YOUTUBE to "YouTube"), emptyList()))

    @Test fun fusionLaPlusRecenteDAbordEtPlafonnee() {
        val l = merge((1L..30L).map { card("$it", it) }, listOf(card("neuf", 99)))
        assertEquals(20, l.size); assertEquals("neuf", l[0].id); assertEquals("30", l[1].id)
    }
    @Test fun fusionRetireLesVideosFiniesMaisGardeLeDirect() =
        assertEquals(listOf("direct"), merge(listOf(card("finie", 5, 960_000)), listOf(card("direct", 1, 0, 0))).map { it.id })

    @Test fun tempsRestant() {
        assertEquals(0 to 48, left(0, 48 * 60_000)); assertEquals(1 to 12, left(0, 72 * 60_000)); assertEquals(0 to 1, left(9_000, 10_000))
        assertNull(left(0, 0))
    }
    @Test fun imagesSeulementDepuisYoutubeEnHttps() {
        assertTrue(okImage("https://i.ytimg.com/vi/x/hq.jpg"))
        listOf("http://i.ytimg.com/a", "https://i.ytimg.com.mal.net/a", "https://mal.net/i.ytimg.com", "https://i.ytimg.com@mal.net/a", "file:///a", "", "pas une url").forEach { assertFalse(it, okImage(it)) }
    }
    @Test fun imagesALaUneJamaisVersLeReseauLocal() {
        assertTrue(okArt("https://images.metahub.space/a.jpg"))
        assertTrue(okArt("https://occ-0-3279-358.1.nflxso.net/a?b=c"))
        listOf("http://images.metahub.space/a", "https://192.168.1.1/a", "https://localhost/a", "https://box.lan/a", "https://[::1]/a", "https://a.b@c.net/a", "https://c.net:8443/a", "file:///a", "").forEach { assertFalse(it, okArt(it)) }
    }
    @Test fun toucheUniqueParAppli() {
        assertEquals(mapOf(1 to "b", 3 to "a"), assign(mapOf(1 to "a", 2 to "b"), "a", 3).let { assign(it, "b", 1) })
        assertEquals(mapOf(2 to "b"), assign(mapOf(1 to "a", 2 to "b"), "a", 0))
    }
    @Test fun fondSombreDansLaTeinteDeLAppli() {
        val c = tint(IntArray(9) { 0xFFE5484D.toInt() })
        val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
        assertTrue(r in 40..70 && r > g * 2 && r > b * 2)
    }
    @Test fun fondNeutrePourUnLogoGris() { val c = tint(IntArray(9) { 0xFFEEEEEE.toInt() }); assertTrue((c shr 16 and 255) < 45) }
}
