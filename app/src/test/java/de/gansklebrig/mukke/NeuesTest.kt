package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class NeuesTest {
    private fun k(vararg p: Pair<Int, String>) = p.map { Kapitel(it.first * 1000L, it.second) }

    @Test fun werbungErkennen() {
        for (s in listOf("Werbung", "WERBUNG", "Werbung: Firma X", "Anzeige", "[Anzeige] Firma", "Werbepause", "Werbeblock 2", "Sponsor", "Unser Sponsor", "Ad break", "Ads", "Kurze Werbung", "Firma X (Werbung)", "Sponsored by Y", "Werbung 1", "– Werbung –")) assertTrue(s, Kapitelwerk.istWerbung(s))
        for (s in listOf("Anzeige gegen Unbekannt", "Werbung im Wandel der Zeit", "Adele live", "Begrüßung", "Die Anzeigetafel", "Bewerbung schreiben", "Promotion an der Uni", "Partnerschaft", "Addis Abeba", "Sponsoren verlassen den Verein", "Adblocker")) assertTrue(s, !Kapitelwerk.istWerbung(s))
        val l = k(0 to "Hallo", 60 to "Werbung", 90 to "Anzeige: X", 120 to "Thema", 600 to "Werbung")
        assertEquals(120_000L, Kapitelwerk.nachWerbung(l, 60_100, emptySet())); assertEquals(120_000L, Kapitelwerk.nachWerbung(l, 95_000, emptySet())); assertEquals(null, Kapitelwerk.nachWerbung(l, 60_100, setOf(60_000L)))
        assertEquals(null, Kapitelwerk.nachWerbung(l, 30_000, emptySet())); assertEquals("am Ende gibt es nichts, wohin", null, Kapitelwerk.nachWerbung(l, 610_000, emptySet())); assertEquals(null, Kapitelwerk.nachWerbung(l, 119_000, emptySet())); assertEquals(-1, Kapitelwerk.bei(k(5 to "x"), 0))
    }
    @Test fun kapitelAusText() {
        assertEquals(k(0 to "Intro", 754 to "Thema: Gänse", 3723 to "Ende"), Kapitelwerk.ausText("Heute geht es um Gänse.\n00:00 Intro\n(12:34) – Thema: Gänse\n1:02:03 Ende\nMehr Infos", 4000_000))
        assertTrue("Uhrzeiten sind keine Kapitel", Kapitelwerk.ausText("Montag\n20:15 Film\n18:00 Nachrichten\n22:00 Spiel", 0).isEmpty()); assertTrue(Kapitelwerk.ausText("0:00 a\n5:00 b", 0).isEmpty()); assertTrue("hinter dem Ende", Kapitelwerk.ausText("0:00 a\n5:00 b\n50:00 c", 600_000).isEmpty())
        assertEquals(k(0 to "A", 90 to "B"), Kapitelwerk.ausJson("""{"version":"1.2.0","chapters":[{"startTime":90.0,"title":"B"},{"startTime":0,"title":"A"},{"startTime":95,"title":"nur Bild","toc":false},{"startTime":99}]}""")); assertTrue(Kapitelwerk.ausJson("Unsinn").isEmpty())
        val l = k(0 to "A\tB", 5 to "C"); assertEquals(k(0 to "A B", 5 to "C"), Kapitelwerk.lesen(Kapitelwerk.schreiben(l)))
    }
    private fun be(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte()); private fun syn(n: Int) = byteArrayOf((n shr 21 and 127).toByte(), (n shr 14 and 127).toByte(), (n shr 7 and 127).toByte(), (n and 127).toByte())
    private fun id3(v: Int, l: List<Triple<Int, Int, String>>): ByteArray { fun r(n: String, d: ByteArray) = n.toByteArray() + (if (v == 4) syn(d.size) else be(d.size)) + byteArrayOf(0, 0) + d
        val x = r("TIT2", byteArrayOf(3) + "Folge".toByteArray()) + r("APIC", ByteArray(3000) { 7 }) + l.map { (a, b, n) -> r("CHAP", "c$a".toByteArray() + 0 + be(a) + be(b) + be(-1) + be(-1) + r("TIT2", if (v == 4) byteArrayOf(3) + n.toByteArray() else byteArrayOf(1) + n.toByteArray(Charsets.UTF_16))) }.reduce { a, b -> a + b } + ByteArray(50)
        return "ID3".toByteArray() + byteArrayOf(v.toByte(), 0, 0) + syn(x.size) + x }
    @Test fun kapitelAusId3() {
        for (v in 3..4) { val b = id3(v, listOf(Triple(60_000, 90_000, "Werbung"), Triple(0, 60_000, "Begrüßung"))); assertEquals("ID3 2.$v", k(0 to "Begrüßung", 60 to "Werbung"), Kapitelwerk.ausId3(b + ByteArray(500) { 1 })); assertEquals(b.size, Kapitelwerk.id3Laenge(b))
            for (n in 0 until b.size step 37) Kapitelwerk.ausId3(b.copyOf(n)) }          // abgeschnitten: nie ein Absturz
        val z = java.util.Random(4); repeat(300) { val b = id3(4, listOf(Triple(0, 1, "x"), Triple(5, 6, "y"))); repeat(20) { b[z.nextInt(b.size)] = z.nextInt().toByte() }; Kapitelwerk.ausId3(b) }
    }
    @Test fun kapitelImVerzeichnis() {
        fun f(n: Int, mehr: String) = "<item><title>F$n</title><guid>g$n</guid><enclosure url=\"https://z.example/$n.mp3\" type=\"audio/mpeg\"/>$mehr</item>"
        val v = Rss.lesen(("<rss><channel><title>P</title>" + f(1, """<psc:chapters version="1.2"><psc:chapter start="00:00:00.000" title="Los"/><psc:chapter start="00:01:30.500" title="Werbung"/></psc:chapters>""") + f(2, """<podcast:chapters url="https://a.example/k.json" type="application/json+chapters"/>""") + f(3, "<description>0:00 a&lt;br&gt;1:00 b&lt;br&gt;2:00 c</description>") + f(4, "") + "</channel></rss>").byteInputStream(), "https://a.example/f")
        val m = v.folgen.associate { it.name to v.kapitel[it.id] }; assertEquals(listOf(Kapitel(0, "Los"), Kapitel(90_500, "Werbung")), Kapitelwerk.lesen(m["F1"]!!)); assertEquals("@https://a.example/k.json", m["F2"]); assertEquals(k(0 to "a", 60 to "b", 120 to "c"), Kapitelwerk.lesen(m["F3"]!!.removePrefix("~"))); assertTrue(m["F3"]!!.startsWith("~")); assertEquals(null, m["F4"])
    }
    private class Fest(val seiten: Map<String, String>) : BcNetz { override fun text(url: String) = seiten[url]; override fun post(url: String, json: String): String? = null; override fun datei(url: String, ziel: java.io.File, fortschritt: (Float) -> Unit) = BcDatei(false, "", "") }
    @Test fun neuesAufBandcamp() {
        val gitter = """<meta property="og:site_name" content="Gans &amp; Co"><ol id="music-grid" data-client-items="[{&quot;id&quot;:33,&quot;type&quot;:&quot;track&quot;,&quot;title&quot;:&quot;Drei&quot;,&quot;art_id&quot;:7,&quot;page_url&quot;:&quot;/track/drei&quot;}]">
            <li data-item-id="album-11" data-band-id="1" class="music-grid-item square first-four"><a href="/album/eins?x=1"><div class="art"><img src="https://f4.bcbits.com/img/a0123456789_2.jpg"/></div><p class="title">
              Eins &amp; Anders <br><span class="artist-override">Ente</span></p></a></li><li data-item-id="album-22" class="x"><a href="https://g.bandcamp.com/album/zwei"><p class="title">Zwei</p></a></li></ol>"""
        val b = Bandcamp(Fest(mapOf("https://g.bandcamp.com/music" to gitter, "https://e.bandcamp.com/music" to """<div data-tralbum="{&quot;id&quot;:5,&quot;item_type&quot;:&quot;album&quot;,&quot;url&quot;:&quot;https://e.bandcamp.com/album/solo&quot;,&quot;artist&quot;:&quot;Einer&quot;,&quot;art_id&quot;:9,&quot;current&quot;:{&quot;title&quot;:&quot;Solo&quot;,&quot;release_date&quot;:&quot;20 Dec 2026 00:00:00 GMT&quot;}}">""")))
        val l = b.angebot("https://g.bandcamp.com"); assertEquals(listOf("album-11", "album-22", "track-33"), l.map { it.id }); assertEquals(listOf("Eins & Anders", "Zwei", "Drei"), l.map { it.titel }); assertEquals(listOf("Ente", "Gans & Co", "Gans & Co"), l.map { it.kuenstler })
        assertEquals("https://g.bandcamp.com/album/eins", l[0].seite); assertEquals("https://f4.bcbits.com/img/a0123456789_16.jpg", l[0].cover); assertEquals("https://g.bandcamp.com/track/drei", l[2].seite)
        assertEquals(listOf("Solo"), b.angebot("https://e.bandcamp.com").map { it.titel }); assertEquals(1797724800L, b.erschienen("https://e.bandcamp.com/music")); assertEquals("https://g.bandcamp.com", bcHaus("https://g.bandcamp.com/album/x")); assertEquals(null, bcHaus("https://bandcamp.com/x")); assertEquals(null, bcHaus(""))
    }
    @Test fun ausgaengeMerken() {
        var s = Ausgaenge.setzen("", "bt:JBL", Ausgang(80, 3, 0, -2)); s = Ausgaenge.setzen(s, "box:WiiM", Ausgang(35)); s = Ausgaenge.setzen(s, "bt:JBL", Ausgang(90, 3, 0, -2))
        assertEquals(listOf("bt:JBL", "box:WiiM"), Ausgaenge.lesen(s).keys.toList()); assertEquals(Ausgang(90, 3, 0, -2), Ausgaenge.lesen(s)["bt:JBL"]); assertTrue(Ausgaenge.lesen("kaputt\nx\ty").isEmpty()); for (i in 0..60) s = Ausgaenge.setzen(s, "bt:$i", Ausgang(i)); assertEquals(40, Ausgaenge.lesen(s).size)
    }
    @Test fun startReihen() { val da = listOf("a", "b", "c", "d")
        assertEquals(da, reihenOrdnen(da, emptyList())); assertEquals(listOf("c", "d", "a", "b"), reihenOrdnen(da, listOf("c", "a"))); assertEquals(listOf("d", "c", "b", "a"), reihenOrdnen(da, listOf("d", "weg", "c", "b", "a"))); assertEquals("Neues bleibt an seinem Platz", listOf("c", "a", "b", "d"), reihenOrdnen(da, listOf("c", "a", "d"))) }
    @Test fun klangregelung() {
        fun pegel(hz: Double, b: Float, m: Float, h: Float): Double { val r = Klangregler(); r.bass = b; r.mitte = m; r.hoehen = h; var e = 0.0; var i = 0L; val a = FloatArray(960)
            repeat(200) { n -> for (j in 0 until 480) { val x = (0.1 * sin(2 * PI * hz * i++ / RATE)).toFloat(); a[2 * j] = x; a[2 * j + 1] = x }; r.lauf(a, 480); if (n >= 100) for (j in 0 until 480) { e += a[2 * j] * a[2 * j]; assertEquals(a[2 * j], a[2 * j + 1], 1e-6f) } }
            return 20 * log10(sqrt(e / 48000) / (0.1 / sqrt(2.0))) }
        assertEquals(0.0, pegel(1000.0, 0f, 0f, 0f), 0.01); assertEquals(8.0, pegel(30.0, 8f, 0f, 0f), 0.6); assertEquals(0.0, pegel(8000.0, 8f, 0f, 0f), 0.2); assertEquals(-6.0, pegel(1000.0, 0f, -6f, 0f), 0.2); assertEquals(6.0, pegel(16000.0, 0f, 0f, 6f), 0.5); assertEquals(0.0, pegel(200.0, 0f, 0f, 6f), 0.2)
        // Regler mitten im Ton verstellen: kein Knacken
        val r = Klangregler(); val a = FloatArray(960); var i = 0L; var alt = 0f; var sprung = 0f; repeat(100) { n -> if (n == 30) r.bass = 10f; if (n == 60) r.bass = 0f; for (j in 0 until 480) { val x = (0.1 * sin(2 * PI * 100 * i++ / RATE)).toFloat(); a[2 * j] = x; a[2 * j + 1] = x }; r.lauf(a, 480); for (j in 0 until 480) { sprung = maxOf(sprung, abs(a[2 * j] - alt)); alt = a[2 * j] } }; assertTrue("$sprung", sprung < 0.006f)
    }
}
