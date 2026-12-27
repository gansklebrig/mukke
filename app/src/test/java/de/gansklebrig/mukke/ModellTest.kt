package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModellTest {
    @Test fun lautstaerkeInHalbenProzent() {
        for (stufen in listOf(15, 25, 30, 100, 150)) { val db = { i: Int -> if (i == 0) -758f else -50f * (1 - i / stufen.toFloat()) }
            var alt = 0.0
            for (v in 1..200) { val (i, f) = feinLaut(v, stufen, db); assertTrue("$stufen/$v", i in 1..stufen && f > 0f && f <= 1f); val laut = Math.pow(10.0, db(i) / 20.0) * f; assertTrue("jeder Schritt wird lauter: $stufen/$v", laut > alt); if (v > 2 * 200 / stufen) assertTrue("kein Sprung: $stufen/$v", laut / alt < 1.12); alt = laut }
            assertEquals(Pair(stufen, 1f), feinLaut(200, stufen, db)); assertEquals(Pair(0, 1f), feinLaut(0, stufen, db)) }
        assertTrue("ohne Angaben vom Handy", feinLaut(101, 15) { null }.second in 0.5f..1f)
        // mehrere Anlagen: jede von ihrem Wert aus, der Unterschied bleibt; hoch nur, bis die lauteste voll ist
        assertEquals(listOf(25, 45), lautZusammen(listOf(20, 40), 5)); assertEquals(listOf(0, 10), lautZusammen(listOf(20, 40), -30)); assertEquals(-40..60, lautSpanne(listOf(20, 40)))
        assertEquals(listOf(80, 100), lautZusammen(listOf(20, 40), lautSpanne(listOf(20, 40)).last)); assertEquals(listOf(0, 0), lautZusammen(listOf(20, 40), lautSpanne(listOf(20, 40)).first)); assertEquals(0..0, lautSpanne(emptyList()))
        assertEquals(7f, lautWeg(0.1f, 7f, 2f), 0.001f); assertEquals(2f, lautWeg(3f, 7f, 2f), 0.001f)
    }

    private fun t(n: Int, q: Quelle = Quelle.LOKAL, name: String = "T$n", d: Long = 100000) = Titel("${q.name}:$n", q, name, "K", "A", "a", n, d)

    @Test fun doppelteUndPlatten() {
        val l = listOf(t(1, Quelle.BANDCAMP, "Nacht (feat. X)"), t(2, Quelle.LOKAL, "Nacht", 101000), t(3, Quelle.BANDCAMP, "Nacht", 300000), t(4, Quelle.LOKAL, "Nacht", 101000))
        assertEquals(listOf("LOKAL:2", "BANDCAMP:3", "LOKAL:4"), ohneDoppelte(l).map { it.id })
        val p = zusammenlegen(listOf(Album("b", Quelle.BANDCAMP, "Nebel [Bonus Edition]", "Reh", "cb"), Album("l", Quelle.LOKAL, "nebel", "REH"), Album("x", Quelle.LOKAL, "Anders", "Reh")))
        assertEquals(2, p.size); assertEquals("l", p[0].haupt.id); assertEquals("cb", p[0].cover); assertEquals(listOf(Quelle.LOKAL, Quelle.BANDCAMP), p[0].quellen)
    }

    @Test fun suche() { val s = Suche("frosch  SUSS"); assertTrue(s.passt("Süße Frösche".replace("ö", "o"), "")); assertFalse(s.passt("Süß")); assertTrue(Suche("").leer); assertTrue(Suche("fro").passt("Frösche")) }

    @Test fun warteschlange() {
        val w = Warteschlange(); val l = (1..6).map { t(it) }
        w.setzen(l, 2); assertEquals("LOKAL:3", w.jetzt!!.id); assertEquals("LOKAL:4", w.kommt!!.id)
        w.mischen(true, java.util.Random(3)); assertEquals("LOKAL:3", w.jetzt!!.id); assertEquals(6, w.titel.toSet().size); w.weiter(false); val j = w.jetzt
        w.mischen(false); assertEquals(j, w.jetzt); assertEquals(l, w.titel)
        w.gehe(5); assertFalse(w.weiter(false)); w.wiederholung = Wiederholung.ALLE; assertTrue(w.weiter(false)); assertEquals(0, w.stelle)
        w.wiederholung = Wiederholung.EINS; assertEquals("LOKAL:1", w.kommt!!.id); assertTrue(w.weiter(true)); assertEquals(1, w.stelle)
        w.wiederholung = Wiederholung.AUS; w.alsNaechstes(listOf(t(9))); assertEquals("LOKAL:9", w.kommt!!.id)
        w.verschieben(0, 3); assertEquals("LOKAL:2", w.jetzt!!.id); w.verschieben(w.stelle, 5); assertEquals("LOKAL:2", w.jetzt!!.id); assertEquals(5, w.stelle)
        w.entfernen(0); assertEquals("LOKAL:2", w.jetzt!!.id); w.setzen(emptyList(), 0); assertEquals(null, w.jetzt); assertEquals(-1, w.naechsteStelle())
        w.ansEnde(listOf(t(1))); assertEquals("LOKAL:1", w.jetzt!!.id)
    }

    @Test fun m3uHinUndZurueck() {
        val e = listOf(M3u.Eintrag("/a/b.mp3", "Reh", "Tau - Teil 2", 200)); val (n, l) = M3u.lesen(M3u.schreiben("Abend", e)); assertEquals("Abend", n); assertEquals(e, l)
        val o = M3u.lesen("C:\\Musik\\03 Reh - Tau.mp3").second[0]; assertEquals("Reh", o.kuenstler); assertEquals("Tau", o.name)
        val x = t(1, name = "Tau"); assertEquals(x, M3u.finden(M3u.Eintrag("", "", "tau", 0), emptyMap(), mapOf("tau" to listOf(x))))
    }

    @Test fun sicherheit() {
        assertEquals("mp3", sichereEndung("/../../boese")); assertEquals("flac", sichereEndung("FLAC")); assertEquals("mp3", sichereEndung("apk"))
        for (u in listOf("http://192.168.0.42:4533", "http://100.101.1.2:4533", "http://zynthian.local:8091", "http://server:1")) assertTrue(u, imHeimnetz(u))
        for (u in listOf("http://8.8.8.8", "http://172.32.0.1", "http://beispiel.de/dav", "http://192.168.0.1.boese.de")) assertFalse(u, imHeimnetz(u))
        try { nurSicher("http://beispiel.de"); assertTrue(false) } catch (e: QuellFehler) { }; nurSicher("https://beispiel.de")
        assertTrue(bandcampLink("https://bandcamp.com/login_x?t=1&s=2") && bandcampLink("https://links.bandcamp.com/a")); for (u in listOf("http://bandcamp.com/x", "https://bandcamp.com.boese.de", "https://bandcamp.com@boese.de/", "javascript:alert(1)", "")) assertFalse(u, bandcampLink(u))
        val w = Attrappe { _, _, _ -> Antwort(207, "<d:multistatus xmlns:d=\"DAV:\"><d:response><d:href>http://boese.de/dav/a.mp3</d:href></d:response></d:multistatus>") }
        assertEquals("https://nc.de/dav/a.mp3", WebDav("https://nc.de/dav", "a", "b", w).alles().titel[0].ort)
    }

    @Test fun playlistsNeuesteUndOftGespielteOben() {
        val l = listOf(Playliste(1, "Alt", "eigen", emptyList()), Playliste(2, "Mittel", "eigen", emptyList()), Playliste(3, "Neu", "eigen", emptyList()),
            Playliste(4, "BC alt", "bandcamp:100", emptyList()), Playliste(5, "BC neu", "bandcamp:900", emptyList()), Playliste(6, "Server", "server:x", emptyList()))
        val (o, oft) = listenOrdnen(l, emptyMap()); assertEquals(listOf(3L, 2L, 1L, 5L, 4L, 6L), o.map { it.id }); assertTrue(oft.isEmpty())
        // zwei Starts reichen noch nicht; ab drei rückt die Liste nach oben, die meistgespielte zuerst
        val (p, oft2) = listenOrdnen(l, mapOf(1L to 5, 4L to 9, 2L to 2)); assertEquals(listOf(4L, 1L, 3L, 2L, 5L, 6L), p.map { it.id }); assertEquals(setOf(1L, 4L), oft2)
        assertEquals(4, listenOrdnen(l, l.associate { it.id to 3 + it.id.toInt() }).second.size)
    }

    @Test fun doppelteInPlaylistsWerdenErkannt() {
        val drin = listOf(t(1, name = "Tau"), t(2, name = "Nebel"))
        assertEquals(listOf(3), nochNichtDrin(drin, listOf(t(1, name = "Tau"), t(3, name = "Reif"), t(3, name = "Reif"))).map { it.nr })
        assertTrue(nochNichtDrin(drin, listOf(t(9, name = "tau"))).isEmpty())          // dasselbe Lied aus anderer Quelle
    }

    @Test fun warteschlangeLaesstSichGenauZurueckholen() {
        val w = Warteschlange(); w.setzen((1..6).map { t(it) }, 2, false); w.ansEnde(listOf(t(9))); w.mischen(true); w.weiter(true)
        val vorher = w.titel.map { it.nr }; val stelle = w.stelle; val s = w.stand()
        w.setzen(listOf(t(20)), 0, false); w.entfernen(0); assertTrue(w.jetzt == null)
        w.zurueckZu(s); assertEquals(vorher, w.titel.map { it.nr }); assertEquals(stelle, w.stelle); assertTrue(w.zufall)
        w.mischen(false); assertEquals(listOf(1, 2, 3, 4, 5, 6, 9), w.titel.map { it.nr })
    }

    @Test fun warteschlangeHaeltUnsinnAus() {
        val w = Warteschlange(); w.entfernen(0); w.gehe(5); w.verschieben(3, 1); w.mischen(true); w.mischen(false); assertFalse(w.weiter(true)); assertFalse(w.zurueck()); assertTrue(w.kommt == null)
        val z = java.util.Random(4)
        repeat(20000) { when (z.nextInt(9)) { 0 -> w.setzen((0 until z.nextInt(7)).map { t(it) }, z.nextInt(12) - 3, z.nextBoolean()); 1 -> w.ansEnde(listOf(t(z.nextInt(7)))); 2 -> w.alsNaechstes(listOf(t(z.nextInt(7)))); 3, 4 -> w.entfernen(z.nextInt(12) - 3); 5 -> w.verschieben(z.nextInt(12) - 3, z.nextInt(12) - 3); 6 -> w.mischen(z.nextBoolean()); 7 -> w.weiter(z.nextBoolean()); else -> w.zurueck() }
            if (w.titel.isEmpty()) assertTrue(w.jetzt == null) else assertTrue(w.jetzt != null) }
    }

    @Test fun gestenAufDemSperrbildschirm() {
        fun weg(vararg p: Pair<Int, Int>): Pair<List<Float>, List<Float>> { val x = ArrayList<Float>(); val y = ArrayList<Float>(); for (i in 1 until p.size) for (k in 0..10) { x += (p[i - 1].first + (p[i].first - p[i - 1].first) * k / 10f) * 3; y += (p[i - 1].second + (p[i].second - p[i - 1].second) * k / 10f) * 3 }; return Pair(x, y) }
        fun g(f: Int, vararg p: Pair<Int, Int>) = weg(*p).let { gesteLesen(it.first, it.second, f, 3f) }
        assertEquals(Geste.PLAY, g(2, 200 to 100, 210 to 300)); assertEquals(Geste.NICHTS, g(2, 200 to 300, 210 to 100)); assertEquals(Geste.NICHTS, g(3, 200 to 100, 200 to 300))
        assertEquals(Geste.WEITER, g(1, 100 to 200, 220 to 280, 105 to 350)); assertEquals(Geste.WEITER, g(1, 100 to 350, 200 to 280, 110 to 200))
        assertEquals(Geste.ZURUECK, g(1, 260 to 200, 140 to 280, 255 to 350))
        assertEquals(Geste.ENTSPERREN, g(1, 200 to 600, 215 to 300)); assertEquals(Geste.NICHTS, g(1, 200 to 300, 200 to 600)); assertEquals(Geste.NICHTS, g(1, 100 to 300, 300 to 310)); assertEquals(Geste.NICHTS, g(1, 100 to 300, 120 to 310))
    }

    @Test fun flussUndPassend() {
        val an = mapOf("LOKAL:1" to Angaben(120f, "Am", -10f), "LOKAL:2" to Angaben(174f, "C#m", -8f), "LOKAL:3" to Angaben(122f, "Em", -10f), "LOKAL:4" to Angaben(125f, "Bm", -9f))
        assertEquals(listOf(1, 3, 4, 2), Mischung.flussOrdnen((1..4).map { t(it) }, { an[it] }).map { it.nr })
        assertEquals(listOf(3), Mischung.passendZu(t(1), (1..4).map { t(it) }) { an[it] }.map { it.nr })
    }
}
