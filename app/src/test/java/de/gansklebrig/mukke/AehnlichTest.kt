package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AehnlichTest {
    private fun t(id: String, wer: String, album: String = wer, genre: String = "", dauer: Long = 300_000, name: String = "Lied $id", q: Quelle = Quelle.LOKAL) = Titel(id, q, name, wer, album, "a:$album", 1, dauer, genre)
    private fun a(bpm: Float, ton: String = "Am", lufs: Float = -12f) = Angaben(bpm = bpm, tonart = ton, lufs = lufs)
    private fun werk(l: List<Titel>, marken: Map<String, List<String>> = emptyMap(), an: Map<String, Angaben> = emptyMap(), verlauf: List<Gehoert> = emptyList()) = Aehnlich(l, { marken[it.albumId] ?: emptyList() }, { an[it] }, verlauf = verlauf)
    private fun ids(l: List<Vorschlag>) = l.map { it.t.id }

    @Test fun tempo() { assertEquals(1f, Aehnlich.tempoNaehe(120f, 120f), 0.001f); assertTrue(Aehnlich.tempoNaehe(70f, 140f) > 0.85f); assertTrue(Aehnlich.tempoNaehe(140f, 70f) > 0.85f); assertTrue(Aehnlich.tempoNaehe(120f, 90f) < 0.05f); assertTrue(Aehnlich.tempoNaehe(100f, 145f) < 0.1f) }

    @Test fun genreUndGrund() {
        val l = listOf(t("v", "A", genre = "Dub"), t("dub", "B", genre = "Dub"), t("dub2", "C", genre = "dub"), t("rock", "D", genre = "Rock"), t("pod", "E", genre = "Dub", q = Quelle.PODCAST), t("buch", "F", genre = "Dub", q = Quelle.BUCH))
        val w = werk(l, an = mapOf("v" to a(72f), "dub" to a(72.4f), "dub2" to a(110f, "F#m"), "rock" to a(72f)))
        val o = w.passend(listOf(l[0]), 10); assertEquals("gleiches Tempo macht aus Rock keinen Dub, Folgen und Bücher nie", listOf("dub", "dub2"), ids(o)); assertEquals("Dub, 72 BPM, gleiche Tonart", o[0].grund); assertEquals("Dub", o[1].grund)
    }
    @Test fun seltenesZaehltMehr() {
        val l = listOf(t("v", "V")) + (1..30).map { t("e$it", "E$it") } + t("s", "S"); val m = HashMap<String, List<String>>(); m["a:V"] = listOf("electronic", "psydub", "Berlin"); for (i in 1..30) m["a:E$i"] = listOf("electronic", "pop $i", "Berlin"); m["a:S"] = listOf("electronic", "psydub", "Leipzig")
        val o = werk(l, m).passend(listOf(l[0]), 10); assertEquals("s", o[0].t.id); assertTrue(o.size < 4); assertEquals("Psydub", o[0].grund)
    }
    @Test fun unbekanntesBestraftNicht() {
        val l = listOf(t("v", "V", genre = "Techno"), t("passt", "A", genre = "Techno"), t("offen", "B", genre = "Techno"), t("falsch", "C", genre = "Techno"))
        assertEquals("bekannt passend vor unbekannt, bekannt unpassend gar nicht", listOf("passt", "offen"), ids(werk(l, an = mapOf("v" to a(125f), "passt" to a(126f), "falsch" to a(90f, "F#m", -26f))).passend(listOf(l[0]), 10)))
    }
    @Test fun gemischteListe() {
        val tekk = (1..40).map { t("t$it", "T$it", genre = "Tekk") }; val amb = (1..40).map { t("a$it", "A$it", genre = "Ambient") }; val pop = (1..40).map { t("p$it", "P$it", genre = "Pop") }
        val an = (tekk.map { it.id to a(170f) } + amb.map { it.id to a(0f, "C", -22f) } + pop.map { it.id to a(100f, "Am", -14f) }).toMap()
        val o = ids(werk(tekk + amb + pop, an = an).passend(tekk.take(6) + amb.take(3), 10)); assertEquals(10, o.size); assertTrue("$o", o.none { it.startsWith("p") }); val n = o.count { it.startsWith("a") }; assertTrue("Ambient kommt auch vor, aber seltener: $o", n in 2..5)
    }
    @Test fun vielfalt() {
        val l = listOf(t("v", "V", genre = "Techno")) + (1..8).map { t("x$it", "X", genre = "Techno") } + (1..3).map { t("y$it", "Y$it", album = "Sampler", genre = "Techno") }
        val o = ids(werk(l).passend(listOf(l[0]), 10)); assertEquals("$o", 2, o.count { it[0] == 'x' }); assertEquals("$o", 2, o.count { it[0] == 'y' })
    }
    @Test fun doppelte() {
        val l = listOf(t("lokal:1", "V", genre = "Techno", name = "Nacht"), t("bct:1", "V", "V2", "Techno", name = "Nacht (Remastered)", q = Quelle.BANDCAMP), t("lokal:2", "W", genre = "Techno", name = "Tag"), t("bct:2", "W", "W2", "Techno", name = "Tag", q = Quelle.BANDCAMP), t("z", "Z", genre = "Techno"))
        val o = ids(werk(l).passend(listOf(l[0]), 10)); assertEquals("$o", 2, o.size); assertTrue("z" in o); assertEquals(listOf("lokal:2"), ids(werk(l).passend(listOf(l[0]), 10, ohne = setOf("z", "bct:2"))))
    }
    /** Frische Bandcamp-Sammlung: keine Schlagworte, keine Analyse. */
    @Test fun fastKeineAngaben() {
        val l = (1..20).map { t("$it", "K${it % 7}", "Alb$it", dauer = 0) }; val w = werk(l)
        assertEquals("nur derselbe Künstler, sonst lieber nichts", setOf("8", "15"), ids(w.passend(listOf(l[0]), 10)).toSet()); assertEquals("gleicher Künstler", w.passend(listOf(l[0]), 1)[0].grund)
        val o = w.passend(listOf(l[0]), 10, listen = listOf(Playliste(1, "Abend", "eigen", listOf("1", "3", "4")))); assertTrue(ids(o).containsAll(listOf("3", "4"))); assertTrue(o.any { it.grund == "zusammen in Playlists" })
        assertTrue(w.passend(listOf(t("fremd", "Niemand")), 10).isEmpty()); assertTrue(w.passend(emptyList(), 10).isEmpty()); assertTrue(werk(emptyList()).passend(listOf(l[0]), 10).isEmpty())
    }
    @Test fun zusammenGehoert() {
        val l = (1..6).map { t("$it", "K$it") }; fun g(zeit: Long, i: Int) = Gehoert(zeit, "$i", 200, "Lied $i", "K$i", "")
        val v = (0L..3L).flatMap { x -> listOf(g(x * 100_000 + 1000, 1), g(x * 100_000 + 1250, 2), g(x * 100_000 + 9000, 3)) }
        val o = werk(l, verlauf = v).passend(listOf(l[0]), 10); assertEquals("was Stunden später lief, gehört nicht dazu", listOf("2"), ids(o)); assertEquals("oft zusammen gehört", o[0].grund)
    }
    @Test fun eineStunde() {
        val l = (1..200).map { t("$it", "K${it % 25}", "Alb${it % 40}", if (it % 2 == 0) "Techno" else "Ambient", 200_000L + it * 1370L % 260_000) }; val w = werk(l)
        for (min in listOf(30, 60, 120)) { val o = w.strecke(listOf(l[1]), listOf(l[1]), min * 60_000L); val s = o.sumOf { it.dauerMs }; assertEquals("2", o[0].id); assertTrue("$min min: ${s / 1000} s", Math.abs(s - min * 60_000L) < 20_000); assertTrue(o.all { it.genre == "Techno" }); assertEquals(o.size, o.map { it.id }.toSet().size)
            if (min == 60) assertTrue(o.groupingBy { it.kuenstler }.eachCount().values.max() <= 3) }
        val alb = listOf(l[3], l[43], l[83]); val o = w.strecke(alb, alb.take(2), 3_600_000L); assertEquals(alb.take(2), o.take(2)); assertTrue(alb[2] !in o)
        val e = w.strecke(l.take(4), emptyList(), 1_800_000L, l[3]); assertTrue(e.none { it in l.take(4) }); assertTrue("${e.sumOf { it.dauerMs }}", Math.abs(e.sumOf { it.dauerMs } - 1_800_000L) < 40_000)
        val set = t("set", "DJ", genre = "Techno", dauer = 5_400_000); val x = w.strecke(listOf(set), listOf(set), 3_600_000); assertEquals("set", x[0].id); assertTrue("nach einem langen Set kommt trotzdem noch eine Stunde", x.size > 8)
    }
    @Test fun laengeGeschaetzt() {
        val l = listOf(t("1", "A", "X", dauer = 400_000), t("2", "A", "X", dauer = 0), t("3", "A", "Y", dauer = 0), t("4", "B", "Z", dauer = 0)); val w = werk(l); assertEquals(400_000L, w.dauer(l[1])); assertEquals(400_000L, w.dauer(l[2])); assertEquals(270_000L, w.dauer(l[3]))
        val b = (1..60).map { t("$it", "K$it", dauer = 0, genre = "Dub") }; val n = werk(b).strecke(b.take(1), b.take(1), 3_600_000).size; assertTrue("$n", n in 12..15)
    }
    @Test fun schnell() {
        val worte = listOf("techno", "ambient", "dub", "psytrance", "darkpsy", "tekk", "hip hop", "lofi", "jazz", "rock", "house", "drone", "downtempo", "electronic", "experimental", "dubstep"); val r = java.util.Random(3)
        val l = (1..10_000).map { t("$it", "K${it / 25}", "Alb${it / 10}", dauer = 200_000L + it) }; val m = l.map { it.albumId }.distinct().associateWith { List(6) { worte[r.nextInt(worte.size)] } + "wort${r.nextInt(300)}" }
        val an = l.associate { it.id to a(70f + r.nextInt(120), listOf("Am", "C", "F#m", "Gm")[r.nextInt(4)], -8f - r.nextInt(14)) }; l.forEach { it.schluessel }
        val v = (1..20_000).map { val x = l[r.nextInt(l.size)]; Gehoert(it * 300L, x.id, 200, x.name, x.kuenstler, x.album) }
        val s = System.nanoTime(); val w = werk(l, m, an, v); val b = System.nanoTime(); val o = w.passend(l.shuffled(r).take(300), 10); val e = System.nanoTime(); assertEquals(10, o.size)
        println("Ähnlich: bauen ${(b - s) / 1_000_000} ms, fragen ${(e - b) / 1_000_000} ms"); assertTrue("zu langsam: ${(e - s) / 1_000_000} ms", e - s < 3_000_000_000L)
    }
}
