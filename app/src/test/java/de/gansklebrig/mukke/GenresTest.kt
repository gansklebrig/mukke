package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenresTest {
    private val z = java.util.Random(11)
    private val arten = listOf("Psycore" to 210f, "Dub" to 72f, "Hip Hop" to 88f, "Hardtekk" to 172f, "Ambient" to 0f)
    private val mitte = arten.map { FloatArray(Klangfarbe.N) { (z.nextGaussian() * 20).toFloat() } }
    private fun a(g: Int, streu: Double = 8.0) = Angaben(bpm = if (arten[g].second > 0) (arten[g].second * (1 + z.nextGaussian() * 0.03)).toFloat() else 0f, lufs = if (g == 4) -24f else -9f, tonart = "Am", klang = ByteArray(Klangfarbe.N) { (mitte[g][it] + z.nextGaussian() * streu).toInt().coerceIn(-127, 127).toByte() })
    private fun t(id: String, wer: String, album: String, genre: String = "", pfad: String = "") = Titel(id, Quelle.LOKAL, "Lied $id", wer, album, "a:$album", 1, 250_000, genre, pfad = pfad)

    /** Ein Viertel der Sammlung hat Schlagworte, der Rest nicht – wie bei Dateien ohne Genre. */
    @Test fun nachKlang() { val l = ArrayList<Titel>(); val an = HashMap<String, Angaben>(); val soll = HashMap<String, Int>()
        for (i in 0 until 600) { val g = i % 5; val id = "x$i"; l += t(id, "K${i / 10 * 5 + g}", "Alb${i / 5}-$g", if (i / 5 % 4 == 0) arten[g].first else ""); an[id] = a(g); soll[id] = g }
        val s = System.nanoTime(); val b = Genres.rechnen(l, { listOf(it.genre).filter { x -> x.isNotEmpty() } }, { an[it] }); println("  600 Titel in ${(System.nanoTime() - s) / 1_000_000} ms, geahnt ${b.geahnt.size}, offen ${b.offen}, weitere ${b.weitere}")
        val namen = listOf("Psycore", "Dub", "Hip-Hop", "Tekk", "Ambient"); val g = b.geahnt.toList(); val richtig = g.count { namen[soll[it]!!] in b.je[it]!! }; println("  richtig $richtig von ${g.size}")
        assertTrue("${g.size}", g.size > 380); assertTrue(richtig > g.size * 0.95); assertTrue("geraten wird nie für Sleep", g.none { "Sleep" in b.je[it]!! }); assertTrue(b.titel["Sleep"]!!.size <= 30) }
    @Test fun nichtsErfinden() { val l = (1..40).map { t("d$it", "K$it", "D$it", "Dub") } + (1..20).map { t("u$it", "U$it", "U$it") }; val an = l.associate { it.id to a(if (it.id[0] == 'd') 1 else 3) }
        val b = Genres.rechnen(l, { listOf(it.genre).filter { x -> x.isNotEmpty() } }, { an[it] }); assertTrue("Unbekanntes bleibt offen: ${b.geahnt.size}", b.geahnt.size <= 2); assertEquals(20 - b.geahnt.size, b.offen)
        val ohne = Genres.rechnen(l, { emptyList() }, { null }); assertEquals(60, ohne.offen); assertTrue(Genres.rechnen(emptyList(), { emptyList() }, { null }).titel.isEmpty()) }
    @Test fun kuenstlerUndOrdner() { val l = listOf(t("1", "Kobaryo Gans", "A", "Psycore"), t("2", "Kobaryo Gans", "B", "Psycore"), t("3", "Kobaryo Gans", "C"), t("4", "Va", "Sampler", "Dub"), t("5", "Va", "Sampler 2", "Dub"), t("6", "Va", "Sampler 3"), t("7", "Wer", "Lose", pfad = "datei:D:\\Musik\\Dubstep\\x.mp3"))
        val b = Genres.rechnen(l, { listOf(it.genre).filter { x -> x.isNotEmpty() } }, { null }); assertTrue("Psycore" in b.je["3"]!!); assertTrue("Sampler sagen nichts", b.je["6"]!!.isEmpty()); assertTrue("${b.je["7"]}", "Flow" in b.je["7"]!!); assertEquals(setOf("3"), b.geahnt) }
    @Test fun weitereKnoepfe() { val l = (1..30).map { t("$it", "K$it", "A$it", if (it <= 12) "Techno" else if (it <= 14) "Polka" else "Berlin") }; val b = Genres.rechnen(l, { listOf(it.genre) }, { null }); assertEquals(listOf("Techno"), b.weitere); assertEquals(12, b.titel["Techno"]!!.size) }
    @Test fun grossUndSchnell() { val l = ArrayList<Titel>(); val an = HashMap<String, Angaben>(); for (i in 0 until 9000) { val g = i % 5; l += t("x$i", "K$i", "Alb$i", if (i % 3 == 0) arten[g].first else ""); an["x$i"] = a(g) }; val s = System.nanoTime(); Genres.rechnen(l, { listOf(it.genre).filter { x -> x.isNotEmpty() } }, { an[it] }); val ms = (System.nanoTime() - s) / 1_000_000; println("  9000 Titel: $ms ms"); assertTrue("$ms", ms < 9000) }
    private fun b(id: String, wer: String, album: String, name: String = "Lied $id", haus: String = "") = Titel(id, Quelle.BANDCAMP, name, wer, album, "bc:$album", 1, 250_000, "", ort = if (haus.isEmpty()) "" else "https://$haus.bandcamp.com/album/x")
    @Test fun schreibweisen() { for ((x, y) in listOf("DnB" to "Drum & Bass", "Drum'n'Bass" to "drum and bass", "HipHop" to "Hip-Hop", "Dark Psychedelic Trance" to "Darkpsy", "Hi-Tech" to "hitech", "Hard Tekk" to "Hardtek", "Trip-Hop" to "triphop")) assertEquals(Stile.marke(x), Stile.marke(y)); assertEquals("  ", Stile.marke("")) ; assertEquals(" r and b ", Stile.marke("R&B"))
        val l = (1..12).map { b("$it", "K$it", "A$it") }; val w = listOf("Melodic Techno", "Dub Techno", "techno", "Berlin"); val g = Genres.rechnen(l, { listOf(w[it.id.toInt() % 4], "Electronic") }, { null }); assertEquals("nur Techno, kein Berlin, kein Electronic", listOf("Techno"), g.weitere.filter { it in listOf("Techno", "Berlin", "Electronic") }); assertEquals(9, g.titel["Techno"]!!.size); assertEquals(3, g.offen) }
    /** Ein Sampler nennt alles, was darauf vorkommt. Jedes Lied bekommt nur, was zu seinem Tempo passt. */
    @Test fun samplerNachTempo() { val l = listOf(b("1", "A", "S"), b("2", "B", "S"), b("3", "C", "S"), b("4", "D", "S")); val an = mapOf("1" to 174f, "2" to 90f, "3" to 210f).mapValues { a(0).copy(bpm = it.value) }; val g = Genres.rechnen(l, { listOf("Drum and Bass", "Deep House", "Hip Hop", "Psycore") }, { an[it] })
        assertEquals(setOf("Flow", "Drum and Bass"), g.je["1"]); assertTrue("${g.je["2"]}", "Hip-Hop" in g.je["2"]!! && "Psycore" !in g.je["2"]!!); assertEquals(setOf("Psycore"), g.je["3"]); assertTrue("ohne Tempo gilt alles", g.je["4"]!!.containsAll(listOf("Psycore", "Hip-Hop", "Flow")))
        assertEquals("passt nichts, bleibt es dabei", listOf("House", "Techno"), Stile.passende(listOf("House", "Techno"), a(0).copy(bpm = 300f))) }
    /** Nur „Electronic“ und eine Stadt: Das sagt nichts, also helfen Album, Künstler im Liednamen und Label. */
    @Test fun nichtssagendes() { val l = listOf(b("1", "Kobaryo", "A", haus = "lab"), b("2", "Kobaryo", "B", haus = "lab"), b("3", "Zeta", "C", haus = "lab"), b("4", "Neu", "D", haus = "lab"), b("5", "Label", "Sampler", "Kobaryo - Nacht"), b("6", "Fremd", "E", haus = "wer"), b("7", "Label", "Sampler", "Omikron - Tag")); val w = setOf("1", "2", "3")
        val g = Genres.rechnen(l, { if (it.id in w) listOf("Psycore", "Berlin") else listOf("Electronic", "Experimental", "Leipzig", "2024") }, { null }); assertTrue("Label", "Psycore" in g.je["4"]!!); assertTrue("Künstler im Liednamen", "Psycore" in g.je["5"]!!); assertTrue(g.je["6"]!!.isEmpty()); assertTrue(g.je["7"]!!.isEmpty()); assertEquals(2, g.offen); assertEquals(setOf("4", "5"), g.geahnt)
        val laut = Genres.rechnen(l, { if (it.id in w) listOf("Psycore") else listOf("Electronic") }, { a(0).copy(bpm = 70f) }); assertTrue("Tempo widerspricht", laut.je["4"]!!.isEmpty()) }
    @Test fun ausgeblendet() { var s = Stile.vonHandSetzen("", "a|x", Stile.WEG, true); s = Stile.vonHandSetzen(s, "a|x", "Dub", true); s = Stile.vonHandSetzen(s, "b|y", "Dub", true); assertEquals(setOf("a|x"), Stile.weg(Stile.vonHand(s))); assertEquals("kein Genre", setOf("Dub"), Stile.zuordnen(StilFrage(emptyList(), "", null), Stile.vonHand(s)["a|x"]!!))
        assertTrue(Stile.weg(Stile.vonHand(Stile.vonHandSetzen(s, "a|x", Stile.WEG, null))).isEmpty()); val l = listOf(t("1", "A", "X"), t("2", "B", "Y")); assertEquals(listOf("2"), Stile.ohneWeg(l, setOf("a:X")).map { it.id }); assertEquals("genau dieses Album gemischt", 1, Stile.ohneWeg(l.take(1), setOf("a:X")).size) }
    private fun k(name: String) = Titel("x", Quelle.LOKAL, name, "K", "A", "A").schluessel
    @Test fun analysenReisen() { val an = (1..50).associate { k("Lied $it") to a(it % 5).copy(dauer = 200_000, bpmVorn = 100f, welle = ByteArray(160) { i -> i.toByte() }) }; val l = AbAnalyse.lesen(AbAnalyse.schreiben(an)); assertEquals(50, l.size); val x = an[k("Lied 7")]!!; val y = l[k("Lied 7")]!!; assertEquals(x.bpm, y.bpm, 0f); assertEquals(x.klang.toList(), y.klang.toList()); assertEquals(x.welle.toList(), y.welle.toList()); assertEquals(ANALYSE_STAND, y.stand)
        fun s(id: String, name: String, ms: Long) = Titel(id, Quelle.BANDCAMP, name, "K", "A", "A", 1, ms)
        val t = listOf(s("1", "Lied 6", 200_000), s("2", "Lied 7", 200_700), s("3", "Lied 8", 260_000), s("4", "Fremd", 200_000)); val d = AbAnalyse.dazu(l, t) { null }; assertEquals(listOf("1", "2"), d.keys.map { it.id }); assertEquals(100f, d[t[0]]!!.bpmVorn, 0f); assertEquals("Länge weicht ab: nicht auf dem Schlag mischen", 0f, d[t[1]]!!.bpmVorn, 0f)
        assertTrue(AbAnalyse.dazu(l, t) { l[k("Lied 6")] }.isEmpty()); assertTrue(AbAnalyse.lesen("kaputt").isEmpty()); assertTrue(AbAnalyse.eigene(t, l) { l[k("Lied 6")] }.keys.all { "fremd" in it }) }
    @Test fun teilenLinks() { val u = "https://band.bandcamp.com/album/platte"; fun t(q: Quelle, ort: String) = Titel("1", q, "Lied", "Band", "Platte", "A", 1, 1000, ort = ort)
        fun p(q: Quelle, seite: String) = Platte(Album("A", q, "Platte", "Band", seite = seite), listOf(Album("A", q, "Platte", "Band", seite = seite)))
        assertEquals(u, bandcampLink(t(Quelle.BANDCAMP, u), null)); assertEquals("Datei mit Kauf: Seite vom Album", u, bandcampLink(t(Quelle.LOKAL, "content://media/1"), p(Quelle.BANDCAMP, u))); assertEquals(null, bandcampLink(t(Quelle.LOKAL, "content://media/1"), p(Quelle.LOKAL, "")))
        assertEquals("nie Ton-Adressen oder Zugänge", null, bandcampLink(t(Quelle.BANDCAMP, "https://t4.bcbits.com/stream/abc?token=1"), null)); assertEquals(null, bandcampLink(t(Quelle.SERVER, "https://ich:geheim@heim.de/album/x"), p(Quelle.SERVER, "https://heim.de/album/x")))
        assertEquals("Band – Lied\n$u", linkText(listOf(Pair(t(Quelle.BANDCAMP, u), u)))) }
}
