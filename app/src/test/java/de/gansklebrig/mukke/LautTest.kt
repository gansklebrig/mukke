package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Test

/** Gekoppelte Anlagen, die sich so ungeschickt verhalten wie möglich. */
class LautTest {
    private val boxen = (1..3).map { Box("B$it", "", "x", "http://192.168.0.1$it:49152/d.xml") }; private val h = boxen[0]; private val m = boxen.drop(1)
    /** [spiegelt]: Mitspieler nennen den Wert der Hauptanlage. [springt]: Stellt man die Hauptanlage, springen alle auf deren Wert, auch verspätet. */
    private inner class Welt(val spiegelt: Boolean, val springt: Boolean, val listeKann: Boolean = true, val spaet: Long = 0, val eigen: Boolean = false) { val sprung = java.util.concurrent.atomic.AtomicInteger(); val v = java.util.concurrent.ConcurrentHashMap(mapOf("192.168.0.11" to 40, "192.168.0.12" to 25, "192.168.0.13" to 60)); fun stand() = boxen.map { v[Wiim.ip(it)]!! }
        val g = LautGruppe({ b -> if (spiegelt) v[Wiim.ip(h)]!! else v[Wiim.ip(b)]!! }, { b, n -> v[Wiim.ip(b)] = n; if (springt && b == h) { val f = { sprung.incrementAndGet(); for (x in m) v[Wiim.ip(x)] = n }; if (spaet > 0) Thread { Thread.sleep(spaet); f() }.start() else f() } },
            { _, was -> if (!listeKann) "unknown command" else if (was == "multiroom:getSlaveList") "{\"slaves\":2,\"slave_list\":[" + m.joinToString(",") { "{\"ip\":\"${Wiim.ip(it)}\",\"volume\":${v[Wiim.ip(it)]}}" } + "]}" else if (was.startsWith("setPlayerCmd:vol:")) { if (eigen) { v[Wiim.ip(h)] = was.substringAfterLast(':').toInt(); "OK" } else "unknown command" } else { val t = was.split(':'); v[t[2]] = t[3].toInt(); "OK" } }, 200)          // viel länger als die Verspätung, sonst entscheidet die Auslastung des Rechners
        /** Wie der Griff in der App: alle um [um] verstellen, vom gelesenen Wert aus. */
        fun um(um: Int) { val ist = g.lesen(h, m); val neu = lautZusammen(boxen.map { ist[it.ort]!! }, um); for ((i, b) in boxen.withIndex()) g.stellen(h, m, b, neu[i]) } }

    @Test fun jedeVonIhremWertAus() { for (sp in listOf(true, false)) for (spr in listOf(true, false)) for (spaet in listOf(0L, 40L)) { val w = Welt(sp, spr, spaet = spaet); w.um(-2); Thread.sleep(1500); assertEquals("$sp $spr $spaet", listOf(38, 23, 58), w.stand()); for (i in 1..5) w.um(1); Thread.sleep(1800); assertEquals("$sp $spr $spaet", listOf(43, 28, 63), w.stand()) } }
    /** Echter Fall: Der allgemeine Befehl reißt die zweite Anlage kurz mit. Mit WiiMs eigenem kommt das gar nicht erst vor. */
    @Test fun nichtsSpringtMit() { val w = Welt(true, true, eigen = true); for (i in 1..8) w.um(1); Thread.sleep(900); assertEquals(listOf(48, 33, 68), w.stand()); assertEquals("nie mitgerissen", 0, w.sprung.get()) }
    /** Kennt eine Anlage ihn nicht, stehen die anderen schon richtig, wenn der Befehl zurückkommt, nicht erst beim Nachsehen. */
    @Test fun ersatzRichtetSofort() { val w = Welt(true, true); w.g.stellen(h, m, h, 50); assertEquals(listOf(50, 25, 60), w.stand()); Thread.sleep(900); assertEquals(listOf(50, 25, 60), w.stand()) }
    @Test fun einzelnBleibenDieAnderen() { val w = Welt(true, true); for (n in 41..50) w.g.stellen(h, m, h, n); Thread.sleep(1500); assertEquals(listOf(50, 25, 60), w.stand()); w.g.stellen(h, m, m[0], 10); Thread.sleep(1200); assertEquals(listOf(50, 10, 60), w.stand()) }
    @Test fun ohneGruppenBefehl() { val w = Welt(false, true, listeKann = false); w.um(-2); Thread.sleep(1500); assertEquals(listOf(38, 23, 58), w.stand()) }
    @Test fun gruppen() { val g = BoxGruppe.von(boxen.take(2)); assertEquals("B1 + B2", g.name); val z = BoxGruppe.lesen(BoxGruppe.schreiben(listOf(g, g.copy(name = "Party\tkeller")))); assertEquals(listOf(g, g.copy(name = "Party keller")), z); assertEquals(true, g.laeuft(boxen.take(2).reversed())); assertEquals(false, g.laeuft(boxen)); assertEquals(false, g.laeuft(boxen.take(1)))
        val neu = boxen[1].copy(ort = "http://192.168.0.99:49152/d.xml"); assertEquals("neue Adresse, gleicher Name", listOf(boxen[0], neu), g.finden(listOf(boxen[0], neu, boxen[2]))); assertEquals(emptyList<BoxGruppe>(), BoxGruppe.lesen("")) }
}
