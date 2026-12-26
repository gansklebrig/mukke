package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class BuchUndStilTest {
    private fun s(vararg m: String, bpm: Float = 0f, lufs: Float = 0f, name: String = "x", an: Boolean = bpm > 0 || lufs < 0) = Stile.zuordnen(StilFrage(m.toList(), name, if (an) Angaben(bpm = bpm, lufs = lufs) else null))
    private fun t(id: String, album: String = "A", name: String = id, dauer: Long = 0, hinzu: Long = 0, pfad: String = "", q: Quelle = Quelle.PODCAST, nr: Int = 0) = Titel(id, q, name, "K", album, album, nr, dauer, "", 0, hinzu, "", "", pfad)

    @Test fun stile() {
        assertTrue("Sleep" in s("ambient")); assertTrue("Sleep" in s("Ambient", bpm = 80f, lufs = -20f)); assertTrue("laut ist nicht zum Schlafen", "Sleep" !in s("ambient", bpm = 128f, lufs = -8f)); assertTrue("Sleep" !in s("ambient techno")); assertTrue("Sleep" !in s("ambient", "techno")); assertTrue("Sleep" !in s("dark ambient")); assertTrue("Sleep" in s("sleep music"))
        assertEquals(setOf("Darkpsy"), s("dark psytrance", bpm = 150f)); assertEquals(setOf("Trance"), s("psytrance", bpm = 145f)); assertEquals(setOf("Hi-Tech"), s("psytrance", bpm = 180f)); assertEquals("halbes Tempo", setOf("Hi-Tech"), s("psytrance", bpm = 90f)); assertEquals(setOf("Psycore"), s("psytrance", "darkpsy", bpm = 210f)); assertEquals(setOf("Hi-Tech"), s("hi-tech")); assertEquals(setOf("Psycore"), s("Psycore", "hitech")); assertEquals(setOf("Trance"), s("Goa"))
        assertTrue("Tekk" in s("hardtekk")); assertTrue("Tekk" in s("Free Tekno")); assertTrue("Tekk" !in s("techno")); assertTrue("Tekk" !in s("tech house")); assertTrue("Hi-Tech" !in s("tech house"))
        assertTrue("Hip-Hop" in s("hip-hop/rap")); assertTrue("Flow" in s("hip-hop/rap")); assertEquals(setOf("Lo-Fi"), s("lo-fi")); assertTrue("Hip-Hop" !in s("lofi hip hop")); assertTrue("Lo-Fi" in s("Lofi Hip Hop"))
        for (g in listOf("breakbeat", "Drum & Bass", "drum n bass", "dnb", "dubstep", "dub", "downtempo")) assertTrue(g, "Flow" in s(g)); assertTrue("Flow" !in s("techno")); assertTrue("Balcony Vibes" in s("Downtempo", bpm = 95f)); assertTrue("Balcony Vibes" !in s("dub", bpm = 170f))
        assertTrue("Bands" in s("Post-Rock")); assertTrue("Instrumentals" in s("Post-Rock")); assertTrue("Bands" !in s("psychedelic rock", "techno")); assertTrue("Instrumentals" in s("rap", name = "Beat (Instrumental)")); assertTrue(s().isEmpty()); assertTrue(s("").isEmpty())
        assertEquals(setOf("Sleep"), Stile.zuordnen(StilFrage(listOf("techno"), "x", null), mapOf("Sleep" to true, "Tekk" to false))); assertTrue(Stile.zuordnen(StilFrage(listOf("tekk"), "x", null), mapOf("Tekk" to false)).isEmpty())
    }
    @Test fun flowGemischt() {
        val l = (1..200).map { t("h$it") } + (1..12).map { t("d$it") } + (1..12).map { t("b$it") }; val f = { x: Titel -> StilFrage(listOf(when (x.id[0]) { 'h' -> "hip hop"; 'd' -> "dubstep"; else -> "breakbeat" }), x.name, null) }
        val m = Stile.ziehen(Stile.von("Flow")!!, l, f, 36, java.util.Random(1)); assertEquals(36, m.size); assertEquals(listOf(12, 12, 12), listOf('h', 'd', 'b').map { c -> m.count { it.id[0] == c } }); assertEquals(36, m.distinct().size); assertTrue(m != Stile.ziehen(Stile.von("Flow")!!, l, f, 36, java.util.Random(2)))
        assertEquals(224, Stile.ziehen(Stile.von("Flow")!!, l, f, 999).size); val a = mapOf("x" to Angaben(lufs = -12f), "y" to Angaben(lufs = -30f), "z" to Angaben(lufs = -20f)); assertEquals(listOf("x", "z", "u", "y"), Stile.schlafOrdnen(listOf(t("y"), t("z"), t("u"), t("x"))) { a[it] }.map { it.id })
    }
    @Test fun knopfFolge() {
        var n = ""; repeat(3) { n = Stile.gezaehlt(n, "Trance") }; n = Stile.gezaehlt(n, "Tekk"); val z = Stile.nutzung(n); assertTrue(z["Trance"]!! > z["Tekk"]!!); assertEquals(listOf("Sleep", "Trance", "Tekk", "Flow", "Bands"), Stile.ordnen(listOf("Flow", "Sleep", "Trance", "Tekk", "Bands"), listOf("Sleep", "weg"), z))
        repeat(12) { n = Stile.gezaehlt(n, "Tekk") }; assertTrue(Stile.nutzung(n)["Tekk"]!! > Stile.nutzung(n)["Trance"]!!); var h = Stile.vonHandSetzen("", "a|b", "Sleep", true); h = Stile.vonHandSetzen(h, "a|b", "Tekk", false); assertEquals(mapOf("a|b" to mapOf("Sleep" to true, "Tekk" to false)), Stile.vonHand(h)); h = Stile.vonHandSetzen(h, "a|b", "Sleep", null); assertEquals(mapOf("Tekk" to false), Stile.vonHand(h)["a|b"])
    }
    @Test fun archivLesen() {
        val u = Buecher.suchAdresse("Karl May: Winnetou OR", "de", false, 2); assertTrue(u, u.contains("language%3A%28deu+OR+ger") && u.contains("title%3AWinnetou") && !u.contains("title%3AOR") && u.endsWith("&rows=50&page=2&output=json")); assertTrue("language" !in Buecher.suchAdresse("", "", true, 1).substringBefore("&fl"))
        val (l, mehr) = Buecher.sucheLesen("""{"response":{"numFound":120,"docs":[{"identifier":"winnetou1_librivox","title":"Winnetou I","creator":"Karl May","language":"deu","runtime":"20:01:02"},{"identifier":"x","title":["A","B"],"creator":["C","D"]},{"title":"ohne"}]}}""", 1); assertEquals(listOf("Winnetou I", "A, B"), l.map { it.name }); assertEquals("C, D", l[1].autor); assertTrue(mehr)
        val j = """{"metadata":{"title":"Erz&auml;hlungen","creator":"Puschkin","description":"<p>Info</p>"},"files":[
            {"name":"e 02_128kb.mp3","source":"original","format":"128Kbps MP3","title":"02 -","track":"2","length":"1998.99"},{"name":"e_01_128kb.mp3","format":"128Kbps MP3","title":"01 - Einleitung zu","track":"1","length":"1646.11"},
            {"name":"e_01_64kb.mp3","format":"64Kbps MP3","title":"01 - Einleitung zu \"Russalka\"","track":"1","length":"27:26","original":"e_01_128kb.mp3"},{"name":"e 02_64kb.mp3","format":"64Kbps MP3","title":"02 - Fragment","track":"2","length":"33:19","original":"e 02_128kb.mp3"},{"name":"c_thumb.jpg","format":"JPEG"},{"name":"c.jpg","format":"JPEG"}]}"""
        val b = Buecher.buchLesen(j, "e_librivox"); assertEquals("Erzählungen", b.name); assertEquals(listOf("1. Einleitung zu \"Russalka\"", "2. Fragment"), b.kapitel.map { it.name }); assertEquals("https://archive.org/download/e_librivox/e%2002_128kb.mp3", b.kapitel[1].ort); assertEquals(1998990L, b.kapitel[1].dauerMs); assertTrue(b.cover.endsWith("/c.jpg")); assertTrue(b.kapitel.all { it.albumId == b.id && it.id.startsWith("pod:lv-") }); assertTrue(Podcast(b.id, "", "", "").istBuch && !Podcast(Rss.kennung("https://a.de/f"), "", "", "").istBuch)
        // fehlt in einer Güte ein Kapitel, gilt die vollständige
        assertEquals(2, Buecher.buchLesen(j.replace("\"name\":\"e_01_128kb.mp3\",\"format\":\"128Kbps MP3\"", "\"name\":\"e_01_128kb.txt\",\"format\":\"Text\""), "e").kapitel.size)
        for (x in listOf("{}", "{\"metadata\":{},\"files\":[]}")) try { Buecher.buchLesen(x, "e"); throw AssertionError("hätte scheitern müssen") } catch (_: QuellFehler) { }
    }
    @Test fun eigeneBuecher() {
        val w = "/storage/emulated/0"; assertEquals("$w/Audiobooks/Dune", Buecher.buchVon("$w/Audiobooks/Dune/01.mp3", emptyList())); assertEquals("$w/Audiobooks/Dune", Buecher.buchVon("$w/Audiobooks/Dune/CD 2/01.mp3", emptyList())); assertEquals("$w/Audiobooks/a.m4b", Buecher.buchVon("$w/Audiobooks/a.m4b", emptyList())); assertEquals(null, Buecher.buchVon("$w/Music/x.mp3", emptyList())); assertEquals("$w/Music/Buch", Buecher.buchVon("$w/Music/Buch/x.mp3", listOf("$w/Music/Buch"))); assertEquals(null, Buecher.buchVon("$w/Music/Buch2/x.mp3", listOf("$w/Music/Buch")))
        val l = Buecher.ausDateien(listOf("Teil 10", "Teil 2", "Teil 1").map { t("lokal:$it", "", it, 1000, pfad = "$w/Audiobooks/Dune/$it.mp3", q = Quelle.LOKAL) } + t("lokal:e", "", "Einzeln", pfad = "$w/Audiobooks/e.m4b", q = Quelle.LOKAL), emptyList())
        assertEquals(listOf("Teil 1", "Teil 2", "Teil 10"), l.filter { it.album == "Dune" }.map { it.name }); assertEquals(listOf(1, 2, 3), l.filter { it.album == "Dune" }.map { it.nr }); assertEquals("Einzeln", l.last().album); assertTrue(l.all { it.quelle == Quelle.BUCH && it.wort && it.id.startsWith("buch:") }); assertEquals(2, l.map { it.albumId }.distinct().size)
        val e = listOf("$w/Download/a1.mp3", "$w/Download/a2.mp3"); val x = Buecher.ausDateien(e.map { t(it, "Kafka", it, pfad = it, q = Quelle.LOKAL) }, e); assertEquals("lose Dateien mit gleichem Album sind ein Buch", 1, x.map { it.albumId }.distinct().size)
    }
    @Test fun weiterhoeren() { val k = (1..4).map { t("$it", dauer = 100) }; fun w(g: Set<String>, s: Map<String, Long>) = Buecher.weiterBei(k, g) { s[it] ?: 0 }
        assertEquals(0, w(emptySet(), emptyMap())); assertEquals(2, w(setOf("1", "2"), emptyMap())); assertEquals(1, w(setOf("1"), mapOf("2" to 50))); assertEquals(0, w(setOf("1", "2", "3", "4"), emptyMap())); assertEquals(1, w(setOf("1", "3", "4"), emptyMap())); assertEquals(0.625f, Buecher.anteil(k, setOf("1", "2")) { if (it == "3") 50 else 0 }, 0.001f) }
    @Test fun m4bKapitel() {
        fun kiste(n: String, d: ByteArray) = byteArrayOf(((d.size + 8) shr 24).toByte(), ((d.size + 8) shr 16).toByte(), ((d.size + 8) shr 8).toByte(), (d.size + 8).toByte()) + n.toByteArray() + d
        fun z8(v: Long) = ByteArray(8) { (v shr (56 - 8 * it)).toByte() }
        fun kap(ms: Long, n: String) = n.toByteArray().let { z8(ms * 10_000) + it.size.toByte() + it }
        val chpl = byteArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 2) + kap(0, "Anfang") + kap(61_000, "Größe"); val b = kiste("ftyp", ByteArray(20)) + kiste("mdat", ByteArray(5000)) + kiste("moov", kiste("mvhd", ByteArray(90)) + kiste("udta", kiste("meta", ByteArray(9)) + kiste("chpl", chpl)))
        fun h(x: ByteArray) = { o: Long, n: Int -> if (o >= x.size) ByteArray(0) else x.copyOfRange(o.toInt(), minOf(x.size, o.toInt() + n)) }
        assertEquals(listOf(Kapitel(0, "Anfang"), Kapitel(61_000, "Größe")), M4bKapitel.lesen(b.size.toLong(), h(b))); for (n in 0 until b.size step 61) M4bKapitel.lesen(n.toLong(), h(b.copyOf(n))); val r = java.util.Random(3); repeat(500) { val x = b.copyOf(); repeat(8) { x[r.nextInt(x.size)] = r.nextInt().toByte() }; M4bKapitel.lesen(x.size.toLong(), h(x)) }
    }
    @Test fun vonAllein() { val j = 100L * 86400; val f = mapOf("p" to (1..5).map { t("p$it", "p", hinzu = j - it * 86400) }, "q" to listOf(t("q1", "q", hinzu = j - 40 * 86400L)))
        fun plan(g: Set<String>, da: Set<String>, auto: Set<String>, nicht: Set<String> = emptySet(), halten: Set<String> = emptySet()) = autoPlan(f, g, da, auto, nicht, halten, 2, j).let { Pair(it.first.map { x -> x.id }, it.second) }
        assertEquals(Pair(listOf("p1", "p2"), emptyList<String>()), plan(emptySet(), emptySet(), emptySet())); assertEquals("Gehörtes geht, Nächstes kommt", Pair(listOf("p3"), listOf("p1")), plan(setOf("p1"), setOf("p1", "p2"), setOf("p1", "p2")))
        assertEquals("von Hand Geladenes bleibt", emptyList<String>(), plan(setOf("p1"), setOf("p1"), emptySet()).second); assertEquals("was läuft, bleibt", emptyList<String>(), plan(setOf("p1"), setOf("p1"), setOf("p1"), halten = setOf("p1")).second); assertEquals("von Hand Gelöschtes kommt nicht wieder", listOf("p2"), plan(emptySet(), emptySet(), emptySet(), nicht = setOf("p1")).first); assertEquals(listOf("p4"), plan(emptySet(), setOf("p1", "p2", "p4"), setOf("p4")).second) }

    private val z = TimeZone.getTimeZone("Europe/Berlin"); private fun zeit(s: String) = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").apply { timeZone = this@BuchUndStilTest.z }.parse(s)!!.time / 1000
    private fun g(wann: String, id: String, min: Int, k: String = "K$id", alb: String = "Al$id") = Gehoert(zeit(wann), id, min * 60, "T$id", k, alb)
    @Test fun rueckblick() {
        val l = listOf(g("2025-11-01 12:00", "alt", 10), g("2026-03-01 23:30", "a", 60), g("2026-03-02 00:40", "a", 60), g("2026-03-02 23:59", "b", 5), g("2026-03-03 20:00", "a", 4), g("2026-03-03 20:04", "a", 4), g("2026-03-03 20:08", "a", 4), g("2026-05-01 08:00", "alt", 3), Gehoert(zeit("2026-05-02 08:00"), "pod:x", 1200, "F", "P", "Pod"))
        val zr = Rueckblick.zeitraeume(l, zeit("2026-05-10 10:00"), z); assertEquals(listOf("2026", "2025", "Letzte 30 Tage", "Alles bisher"), zr.map { it.first }); assertEquals(zeit("2026-01-01 00:00"), zr[0].second)
        val r = Rueckblick.rechnen("2026", l, zr[0].second, zr[0].third, z, { if (it == "a") Angaben(bpm = 120f, tonart = "Dm") else if (it == "b") Angaben(bpm = 60f, tonart = "C#") else null }, { "G" }, "Am", listOf(Kauf(zeit("2026-02-01 10:00"), "x", "y", "", "s"), Kauf(zeit("2024-02-01 10:00"), "x", "y", "", "s")), listOf("ka|ala", "nie|nie"))
        assertEquals(140, r.minuten); assertEquals(7, r.mal); assertEquals(3, r.lieder); assertEquals("Ka", r.topKuenstler[0].name); assertEquals(5, r.topLieder[0].mal); assertEquals("22:30–23:30 verteilt sich", 30 * 60, r.stunden[22]); assertEquals("Mitternacht", 40 * 60, r.stunden[0]); assertEquals(140 * 60, r.wochentage.sum()); assertEquals(140 * 60, r.stunden.sum())
        assertEquals(3, r.schleife!!.first.mal); assertEquals(3, r.serie); assertEquals(120 * 60, r.sitzung.second); assertEquals("Dm", r.tonart); assertEquals(96, r.handpan); assertEquals(1, r.kaeufe.size); assertEquals(listOf(2024 to 1, 2026 to 1), r.kaeufeJeJahr); assertEquals(2, r.kaeufeGesamt); assertEquals(1, r.nieGehoert); assertEquals(2, r.neueKuenstler); assertEquals(1200, r.gesprochenSek); assertTrue(r.typ.first.startsWith("Mitternachts-"))
        val n = Rueckblick.rechnen("leer", emptyList(), 0, 10, z, { null }, { "" }, "", emptyList(), emptyList()); assertEquals(0, n.minuten); n.typ; n.spitzeStunde; assertEquals(emptyList<Any>(), Rueckblick.zeitraeume(emptyList(), 5, z))
        assertEquals(1640, Rueckblick.streamsJeKauf(8)); assertEquals(4.0, Rueckblick.streamGeld(1000), 1e-9); assertEquals("1.234.567", Rueckblick.zahl(1234567)); assertEquals("999", Rueckblick.zahl(999)); assertTrue(Rueckblick.vergleiche(5).isEmpty()); assertEquals(4, Rueckblick.vergleiche(9000).size)
    }
}
