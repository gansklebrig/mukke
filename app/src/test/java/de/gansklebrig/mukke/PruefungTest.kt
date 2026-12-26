package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PruefungTest {
    private val I = Integer.TYPE; private val B = java.lang.Boolean.TYPE; private val S = String::class.java

    @Test fun sicherungNimmtNurHarmloses() {
        val R = Sicherungsregeln
        for (k in listOf("g_davWort", "bereit", "boxenAn", "schlange", "bcStand", "podAuto", "widgetListen")) assertNull(k, R.annehmen(k, "x", S))
        assertNull("unbekannt", R.annehmen("quatsch", 1, null)); assertNull("falsche Art", R.annehmen("podTempo", "100", I)); assertEquals(true, R.annehmen("gleichLaut", true, B))
        assertEquals(50, R.annehmen("podTempo", 0, I)); assertEquals(1, R.annehmen("spalten", 0, I)); assertEquals(8, R.annehmen("blendSekunden", 8, I))
        assertNull(R.annehmen("zynthian", "http://boese.example", S)); assertEquals("http://192.168.0.5:8091", R.annehmen("zynthian", "http://192.168.0.5:8091", S))
        val gut = "Bad\thttp://192.168.0.7/a\thttp://192.168.0.7/r\thttp://192.168.0.7/d.xml"; assertEquals(gut, R.annehmen("boxen", "$gut\nX\thttp://boese.example/a\t\thttp://boese.example/d", S))
    }
    @Test fun passwortGehtNieAnFremdenServer() {
        val alt = mapOf("davAdresse" to "https://meins.example", "davName" to "ich", "serverAdresse" to "http://192.168.0.4"); val a = { k: String -> alt[k] ?: "" }
        assertEquals(setOf("g_davWort"), Sicherungsregeln.vergessen(mapOf("davAdresse" to "https://boese.example", "serverAdresse" to "http://192.168.0.4"), a)); assertTrue(Sicherungsregeln.vergessen(alt, a).isEmpty())
    }
    @Test fun verlaufVomAltenHandy() {
        fun g(id: String, name: String, zeit: Long = 1000, sek: Int = 60) = Gehoert(zeit, id, sek, name, "K", "A")
        val hier = mapOf("lokal:1" to "Eins", "lokal:2" to "Fremd"); val finde = { x: Gehoert -> if (x.name == "Zwei") "lokal:9" else null }
        val r = Sicherungsregeln.verlauf(listOf(g("lokal:1", "Eins"), g("lokal:2", "Zwei"), g("lokal:3", "Weg"), g("weg:lokal:3", "Weg"), g("pod:a:b", "Folge"), g("lokal:1", "Eins", sek = 0), g("lokal:1", "Eins", zeit = 999_999_999), g("bct:1", "Lang", sek = Int.MAX_VALUE)), { hier[it] }, finde, 5000)
        assertEquals(listOf("lokal:1", "lokal:9", "weg:lokal:3", "weg:lokal:3", "pod:a:b", "bct:1"), r.map { it.id }); assertEquals(86400, r.last().sek)
    }
    @Test fun fremdeEingaben() {
        try { Json.lesen("[".repeat(100_000)); throw AssertionError("hätte ablehnen müssen") } catch (_: IllegalArgumentException) { }
        Json.lesen("[".repeat(150) + "]".repeat(150)); val viele = Json.lesen("[" + List(1000) { "{}" }.joinToString(",") + "]") as List<*>; assertEquals(1000, viele.size)
        assertEquals(360_000_000L, Rss.dauer("1e300")); assertEquals(0L, Rss.dauer("NaN")); assertEquals(3_723_000L, Rss.dauer("1:02:03"))
        assertEquals(Ausgang(200, 12, -12, 0), Ausgaenge.lesen("bt:x\t9999\t500\t-500\t0")["bt:x"])
    }
    /** Beim Ende muss noch zu erkennen sein, welches Stück zu Ende ging. */
    @Test fun endeNenntDasStueck() {
        val r = RingStrom(4800); r.schreiben(FloatArray(2000), 1000); r.beenden(-1); val m = Mischer(); m.starten(Stimme(r, 0, 1f, "Stück")); var wer: Any? = null
        m.rendern(FloatArray(4000), 2000) { if (it == Ereignis.ENDE) wer = m.laufend?.kennung }; assertEquals("Stück", wer); assertNull(m.laufend)
    }
}
