package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

class WuerfelTest {
    private fun hz(midi: Double) = 440 * 2.0.pow((midi - 69) / 12)
    /** 24 Sekunden Kunstmusik; [v] ändert Tonart, Tempo, Lautheit und Klang ein wenig. */
    private fun stueck(art: String, v: Int): FloatArray { val n = RATE * 24; val o = FloatArray(n * 2); val z = java.util.Random(v * 31L + art.hashCode()); val grund = 45 + (v * 5) % 12; val laut = 0.55 + 0.1 * (v % 3)
        val bpm = when (art) { "techno" -> 126 + v * 2; "psy" -> 143 + v * 2; "hiphop" -> 84 + v * 3; else -> 0 }.toDouble(); var tp = 0.0; var rausch = 0.0
        for (i in 0 until n) { val t = i / RATE.toDouble(); var x = 0.0; val r = z.nextDouble() * 2 - 1; rausch += 0.25 * (r - rausch)
            if (art == "flaeche") { for ((k, d) in intArrayOf(0, 7, 12, 15).withIndex()) x += sin(2 * PI * hz(grund + 12.0 + d) * t + k + sin(2 * PI * 0.1 * t + k)) * (0.5 + 0.5 * sin(2 * PI * (0.03 + 0.01 * k) * t + k)) * 0.22 }
            else if (art == "band") { val takt = 60.0 / (150 + v * 4); val b = t % (takt * 2); for (d in intArrayOf(0, 7, 12)) x += tanh(6 * sin(2 * PI * hz(grund + 7.0 + d + (if ((t / 3.2).toInt() % 2 == 0) 0 else 5)) * t)) * 0.2; x += r * exp(-(b % takt) * 14) * 0.35; if (b < takt) x += sin(2 * PI * 90 * b) * exp(-b * 18) * 0.6 }
            else { val schlag = 60 / bpm; val b = t % schlag; val nr = (t / schlag).toInt(); val kick = art != "hiphop" || nr % 4 == 0 || nr % 4 == 2 && v % 2 == 0; if (kick) x += sin(2 * PI * (48 * b + 6 * (1 - exp(-b * 35)))) * exp(-b * 9) * 0.9
                if (art == "techno") { val h = (t + schlag / 2) % schlag; x += (r - rausch) * exp(-h * 40) * 0.25; x += sin(2 * PI * hz(grund + 24.0) * t) * 0.06 }
                if (art == "psy") { val s = schlag / 4; val q = t % s; if ((t / s).toInt() % 4 != 0) x += tanh(3 * sin(2 * PI * hz(grund - 9.0) * t)) * exp(-q * 14) * 0.5; x += tanh(4 * sin(2 * PI * (900 + 700 * sin(2 * PI * t / 7)) * t)) * exp(-q * 30) * 0.13; x += (r - rausch) * exp(-q * 70) * 0.18 }
                if (art == "hiphop") { if (nr % 4 == 1 || nr % 4 == 3) x += r * exp(-b * 16) * 0.35; for (d in intArrayOf(0, 3, 7, 10)) x += sin(2 * PI * hz(grund + 12.0 + d) * t) * 0.09 * exp(-(t % (schlag * 4)) * 0.9); x += rausch * 0.02 } }
            tp += (0.35 + 0.12 * (v % 4)) * (x - tp); val y = (tanh(tp) * laut).toFloat(); o[2 * i] = y; o[2 * i + 1] = y }
        return o }
    private fun hoeren(o: FloatArray): Angaben { val a = Analyse(o.size / 2 * 1000L / RATE); val b = FloatArray(9600); var i = 0; while (i < o.size) { val k = minOf(b.size, o.size - i); System.arraycopy(o, i, b, 0, k); a.dazu(b, k / 2); i += k }; return a.fertig() }

    @Test fun klangfarbeErkenntVerwandtes() { val arten = listOf("flaeche", "techno", "psy", "hiphop", "band"); val l = arten.flatMap { a -> (0..3).map { v -> Triple(a, v, stueck(a, v)) } }; val k = l.map { hoeren(it.third) }
        k.forEachIndexed { i, a -> println("  ${l[i].first} ${l[i].second}: ${a.bpm.toInt()} ${a.tonart} ${"%.1f".format(a.lufs)} ${a.klang.joinToString(" ")}") }
        val m = Klangfarbe.Mass(emptyList()); val o = k.map { m.ort(it.klang)!! }; var fremd = 0f; var fz = 0; var gleich = 0f; var gz = 0
        for (i in o.indices) { val j = o.indices.filter { it != i }.minByOrNull { Klangfarbe.abstand(o[i], o[it]) }!!; assertEquals("nächster zu ${l[i].first} ${l[i].second} ist ${l[j].first} ${l[j].second}", l[i].first, l[j].first); for (x in 0 until i) { val d = Klangfarbe.abstand(o[i], o[x]); if (l[i].first == l[x].first) { gleich += d; gz++ } else { fremd += d; fz++ } } }
        println("  Abstand gleiche Art ${gleich / gz}, fremde ${fremd / fz}"); assertTrue(gleich / gz * 2 < fremd / fz)
        assertEquals(1, hoeren(FloatArray(RATE * 2)).klang.size.coerceAtMost(1)) }

    /** Echter Fall: Zu einem ruhigen RnB-Titel (90) kam ein Darkpsy-Track (180) mit gleicher Tonart, weil „doppelt so schnell“ als gleich galt. */
    @Test fun rnbBekommtKeinDarkpsy() { val ruhig = (0..5).map { hoeren(stueck("hiphop", it)).copy(bpm = 88f + it, tonart = "Am") }; val hart = (0..5).map { hoeren(stueck("psy", it)).copy(bpm = 176f + 2 * it, tonart = "Am") }
        fun t(id: String, g: String) = Titel(id, Quelle.LOKAL, "Lied $id", "K$id", "A$id", "A$id", 1, 240_000, g)
        val an = HashMap<String, Angaben>(); ruhig.forEachIndexed { i, a -> an["r$i"] = a }; hart.forEachIndexed { i, a -> an["p$i"] = a }
        for ((gr, gp) in listOf("R&B" to "Darkpsy", "R&B" to "", "" to "Darkpsy", "" to "")) { val l = (0..5).map { t("r$it", gr) } + (0..5).map { t("p$it", gp) }; val o = Aehnlich(l, { emptyList() }, { an[it] }).passend(listOf(l[0]), 10); println("  „$gr“/„$gp“: ${o.joinToString { "${it.t.id} ${"%.2f".format(it.wert)}" }}"); assertTrue("„$gr“/„$gp“: ${o.map { it.t.id }}", o.none { it.t.id[0] == 'p' } && o.size >= 3)
            val u = Aehnlich(l, { emptyList() }, { an[it] }).passend(listOf(l[6]), 10); assertTrue("umgekehrt", u.none { it.t.id[0] == 'r' } && u.size >= 3) }
        assertTrue("ohne Klang zählt doppelt nur halb", Aehnlich.tempoNaehe(Angaben(bpm = 90f), Angaben(bpm = 180f)) < 0.5f); val dnb = hart[0]; assertTrue("halb gezählt bleibt gleich", Aehnlich.tempoNaehe(dnb.copy(bpm = 87f), dnb.copy(bpm = 174f)) > 0.85f) }
    /** Nachgebauter Noise-Metal: übersteuerte Gitarren, Dauerbecken, Geschrei. */
    private fun metal(v: Int): FloatArray { val n = RATE * 24; val o = FloatArray(n * 2); val z = java.util.Random(v.toLong()); val bpm = 120.0 + 25 * v; var alt = 0.0; var tief = 0.0; var ph = 0.0
        for (i in 0 until n) { val t = i / RATE.toDouble(); val r = z.nextGaussian(); ph += 82.4 * (1 + (t / 1.6).toInt() % 4 * 0.19) / RATE; var g = 0.0; for (k in doubleArrayOf(1.0, 1.498, 2.0, 2.005)) g += (ph * k) % 1.0 * 2 - 1; g = tanh(9 * g); tief += 0.55 * (g - tief); val hoch = r - alt; alt = r; val b = (t * bpm / 60) % 1; val y = tanh(0.6 * tief + hoch * 0.12 + 0.9 * sin(2 * PI * 55 * b * 60 / bpm) * exp(-b * 10) + r * exp(-((t * bpm / 60 + 1) % 2) * 9) * 0.5 + r * 0.12) * 0.8; o[2 * i] = y.toFloat(); o[2 * i + 1] = y.toFloat() }; return o }
    private fun kleben(l: List<FloatArray>) = FloatArray(l.sumOf { it.size }).also { o -> var i = 0; for (x in l) { x.copyInto(o, i); i += x.size } }
    /** Echter Fall: In einen gemütlichen Balkon-Mix gerieten Stücke mit Ambient-Teilen, die sonst Noise-Metal waren. */
    @Test fun metalGehoertNichtAufDenBalkon() { val f = (0..3).map { hoeren(stueck("flaeche", it)) }; val h = (0..5).map { hoeren(stueck("hiphop", it)) }; val m = (0..2).map { hoeren(metal(it)) }; val halb = hoeren(kleben(listOf(stueck("flaeche", 1), stueck("flaeche", 2), metal(1), stueck("flaeche", 3), metal(1), metal(2))))
        println("  rau: Fläche ${f.map { Klangfarbe.rauteil(it.klang) }}, Hip-Hop ${h.map { Klangfarbe.rauteil(it.klang) }}, Techno ${Klangfarbe.rauteil(hoeren(stueck("techno", 1)).klang)}, Metal ${m.map { Klangfarbe.rauteil(it.klang) }}, halb ${Klangfarbe.rauteil(halb.klang)}")
        for (x in f + h) assertTrue("ruhig", !Stile.rau(x)); for (x in m + halb) assertTrue("rau", Stile.rau(x)); fun auf(w: List<String>, a: Angaben?) = "Balcony Vibes" in Stile.zuordnen(StilFrage(w, "", a))
        assertTrue(auf(listOf("Downtempo"), h[0].copy(bpm = 88f))); assertTrue("Klang schließt aus", !auf(listOf("Downtempo"), halb.copy(bpm = 0f))); assertTrue("Schlagwort schließt aus", !auf(listOf("Chill", "Noise", "Post-Punk"), null)); assertTrue("ungemessen bleibt", auf(listOf("Downtempo"), h[0].copy(bpm = 88f, klang = h[0].klang.copyOf(16))))
        // und in einem Mix aus Ruhigem hat es nichts verloren, auch ohne Schlagworte
        val l = (0..23).map { Titel("h$it", Quelle.LOKAL, "L$it", "K$it", "A$it", "A$it", 1, 240_000, "") } + (0..5).map { Titel("m$it", Quelle.LOKAL, "M$it", "Q$it", "B$it", "B$it", 1, 240_000, "") }; val an = l.withIndex().associate { (i, t) -> t.id to (if (t.id[0] == 'h') h[i % 6] else halb.copy(bpm = 90f)) }
        for (saat in 1L..12L) { val w = Wuerfel(l, { an[it] }, { _, _ -> -1f }, Klangfarbe.Mass(emptyList())).werfen(20, java.util.Random(saat)); val n = w.titel.count { it.id[0] == 'm' }; assertTrue("Saat $saat: $n von ${w.titel.size}", n == 0 || n == w.titel.size) } }
    /** Dasselbe gilt für jedes Genre, nicht nur für den Balkon. */
    @Test fun laermVerfehltAlleSanftenGenres() { val m = hoeren(metal(1)); val h = hoeren(stueck("hiphop", 1)); fun auf(w: String, a: Angaben?) = Stile.zuordnen(StilFrage(listOf(w), "", a))
        for ((w, s) in listOf("Downtempo" to "Flow", "Dub" to "Flow", "Lo-Fi" to "Lo-Fi", "Hip-Hop" to "Hip-Hop", "Hip-Hop" to "Flow", "Piano" to "Instrumentals", "Chillout" to "Balcony Vibes")) { assertTrue("$w $s", s !in auf(w, m)); assertTrue("$w $s", s in auf(w, h)) }
        assertTrue("Lautes darf laut sein", "Tekk" in auf("Hardtek", m.copy(bpm = 170f)) && "Bands" in auf("Metal", m) && "Psycore" in auf("Psycore", m.copy(bpm = 200f)))
        val l = (0..29).map { Titel("a$it", Quelle.LOKAL, "L$it", "K$it", "A$it", "A$it", 1, 240_000, "Ambient") }; val b = Genres.rechnen(l, { listOf(it.genre) }, { if (it.endsWith("7")) m else h }); assertEquals(27, b.titel["Ambient"]!!.size)
        // alte Messung: Verdächtiges wird auch gestreamt nachgemessen, der Rest nicht
        fun alt(a: Angaben) = a.copy(stand = 3, klang = a.klang.copyOf(16))
        assertTrue(veraltet(alt(m)) && Stile.rau(alt(m))); for (a in listOf("hiphop", "techno", "psy", "flaeche")) for (v in 0..2) assertTrue("$a $v", !veraltet(alt(hoeren(stueck(a, v))))); assertTrue(!veraltet(m)) }
    /** Hart und weich mit denselben Zahlen: Dann entscheiden die Schlagworte. */
    @Test fun hartUndWeichGetrennt() { val h = hoeren(stueck("hiphop", 1)).copy(bpm = 88f); val l = (0..39).map { Titel("w$it", Quelle.LOKAL, "L$it", "K$it", "A$it", "A$it", 1, 240_000, "Trip Hop") } + (0..39).map { Titel("h$it", Quelle.LOKAL, "M$it", "Q$it", "B$it", "B$it", 1, 240_000, "Neurofunk") }; val a = Aehnlich(l, { listOf(it.genre) }, { h })
        for (s in 1L..10L) { val o = a.wuerfeln(l, 20, w = java.util.Random(s)).titel; val n = o.count { it.id[0] == 'w' }; assertTrue("$n von ${o.size}", n == 0 || n == o.size) } }
    /** Ein treibendes Stück mit ruhigem Anfang, langem Break genau in der Mitte und ruhigem Schluss klingt in den Angaben trotzdem treibend. */
    @Test fun breakInDerMitteTaeuschtNicht() { val psy = stueck("psy", 1); val ruhe = stueck("flaeche", 1).also { for (i in it.indices) it[i] *= 0.4f }; val teile = listOf(ruhe, ruhe, psy, psy, psy, ruhe, ruhe, ruhe, psy, psy, psy, psy, ruhe); val a = hoeren(FloatArray(teile.sumOf { it.size }).also { o -> var i = 0; for (x in teile) { x.copyInto(o, i); i += x.size } })
        val m = Klangfarbe.Mass(emptyList()); fun weit(b: Angaben) = Klangfarbe.abstand(m.ort(a.klang)!!, m.ort(b.klang)!!)
        val zuPsy = weit(hoeren(psy)); val zuRuhe = weit(hoeren(ruhe)); println("  Break: ${a.bpm} BPM, zu Psy $zuPsy, zu Fläche $zuRuhe"); assertTrue("$zuPsy $zuRuhe", zuPsy * 2.5f < zuRuhe); assertTrue("${a.bpm}", a.bpm > 100)
        assertTrue("alte Messung wird erneuert", veraltet(a.copy(stand = 2))); assertTrue(!veraltet(a)); val glatt = Angaben(bpm = 145f, dauer = 300_000, welle = ByteArray(160) { 100 }, klang = hoeren(psy).klang, stand = 2); assertTrue("Gutes bleibt gültig", !veraltet(glatt)); assertTrue(veraltet(glatt.copy(stand = 1))); assertTrue(veraltet(null)) }

    // ---- Eine Sammlung, in der jedes Genre mehrere Stimmungen hat; die Alben tragen nur das Genre als Schlagwort ----
    private val zu = java.util.Random(7); private val TOENE = arrayOf("Am", "Em", "Bm", "F#m", "C#m", "G#m", "D#m", "A#m", "Fm", "Cm", "Gm", "Dm")
    private class Welt(val titel: List<Titel>, val an: Map<String, Angaben>, val lage: Map<String, Int>)
    private fun welt(n: Int, lagen: Int = 5, genre: String = "Techno"): Welt { val t = ArrayList<Titel>(); val an = HashMap<String, Angaben>(); val lage = HashMap<String, Int>(); val mitte = List(lagen) { FloatArray(Klangfarbe.N) { (zu.nextGaussian() * 18).toFloat() } }
        for (i in 0 until n) { val g = zu.nextInt(lagen); val id = "$genre$i"; t += Titel(id, Quelle.LOKAL, "Lied $genre $i", "K${zu.nextInt(maxOf(3, n / 6))}", "A${i / 6}", "$genre-A${i / 6}", i % 6 + 1, 300_000, genre); lage[id] = g
            an[id] = Angaben(bpm = (110 + g * 9 + zu.nextGaussian() * 3).toFloat(), tonart = TOENE[zu.nextInt(12)], lufs = (-8 - g * 1.2 + zu.nextGaussian()).toFloat(), klang = ByteArray(Klangfarbe.N) { (mitte[g][it] + zu.nextGaussian() * 7).toInt().coerceIn(-127, 127).toByte() }) }
        return Welt(t, an, lage) }
    private fun rein(w: Welt, l: List<Titel>) = l.groupingBy { w.lage[it.id] }.eachCount().values.max() / l.size.toFloat()
    private fun uebergaenge(w: Welt, l: List<Titel>) = l.zipWithNext { a, b -> Mischung.kosten(a, w.an[a.id], b, w.an[b.id]) }.average()

    @Test fun jederWurfStimmt() { val w = welt(400); val a = Aehnlich(w.titel, { listOf(it.genre) }, { w.an[it] }); var alt = 0f; var neu = 0f; var ua = 0.0; var un = 0.0; var schlecht = 1f; val worum = HashSet<Int?>(); var vor = emptyList<Titel>(); val z = java.util.Random(3); var doppelt = 0
        repeat(40) { val x = Mischung.flussOrdnen(w.titel.shuffled(z).take(40), { w.an[it] }); val y = a.wuerfeln(w.titel, 40, kuerzlich = vor.mapTo(HashSet()) { it.id }, w = z).titel; doppelt += y.count { it in vor }; vor = y; val r = rein(w, y); alt += rein(w, x); neu += r; schlecht = minOf(schlecht, r); ua += uebergaenge(w, x); un += uebergaenge(w, y); worum += w.lage[y[0].id]
            assertTrue("${y.size}", y.size >= 25); assertEquals(y.size, y.distinctBy { it.schluessel }.size); assertTrue(y.groupingBy { it.kuenstler }.eachCount().values.max() <= 8); assertTrue(y.zipWithNext { p, q -> p.kuenstler == q.kuenstler }.count { it } <= 1) }
        println("  gleiche Stimmung: früher ${alt / 40}, jetzt ${neu / 40}, schlechtester $schlecht; Übergänge früher ${ua / 40}, jetzt ${un / 40}; Themen ${worum.size}, Wiederholtes ${doppelt / 40}")
        assertTrue(neu / 40 > 0.9f); assertTrue(schlecht > 0.75f); assertTrue(un < ua * 1.1); assertTrue("immer andere Themen", worum.size >= 4); assertTrue(doppelt / 40 < 10) }
    @Test fun kleineUndLueckigeSammlung() { val w = welt(60); val z = java.util.Random(5)
        for (n in listOf(0, 1, 2, 3, 5, 10, 17, 60)) { val l = w.titel.take(n); val a = Aehnlich(l, { listOf(it.genre) }, { w.an[it] }); val o = a.wuerfeln(l, 40, w = z).titel; assertTrue("$n -> ${o.size}", o.size >= minOf(n, 12) && o.distinct().size == o.size) }
        // nichts angehört, halb angehört, alte Fassung ohne Klangfarbe
        for (an in listOf<(String) -> Angaben?>({ null }, { if (it.hashCode() % 2 == 0) w.an[it] else null }, { w.an[it]?.copy(klang = ByteArray(0)) }, { w.an[it]?.copy(klang = Klangfarbe.NICHTS) })) { val o = Aehnlich(w.titel, { listOf(it.genre) }, an).wuerfeln(w.titel, 40, w = z); assertTrue("${o.titel.size}", o.titel.size >= 12) }
        val ein = w.titel.map { Titel(it.id, it.quelle, it.name, "Nur einer", "Ein Album", "eins", it.nr, 300_000, it.genre) }; assertTrue(Aehnlich(ein, { listOf(it.genre) }, { w.an[it] }).wuerfeln(ein, 40, w = z).titel.size >= 12) }
    @Test fun themaUndTempo() { val w = welt(6000); val a = Aehnlich(w.titel, { listOf(it.genre) }, { w.an[it] }); a.wuerfeln(w.titel, 40, w = java.util.Random(1)); val s = System.nanoTime(); val o = a.wuerfeln(w.titel, 40, w = java.util.Random(2)); val ms = (System.nanoTime() - s) / 1_000_000; println("  6000 Titel: $ms ms, ${o.thema}, Güte ${o.guete}"); assertTrue("$ms ms", ms < 4000); assertTrue(o.thema, "BPM" in o.thema) }
    /** Der Spannungsbogen: vorn sanfter als nach zwei Dritteln. */
    @Test fun bogen() { val w = welt(300); val a = Aehnlich(w.titel, { listOf(it.genre) }, { w.an[it] }); var vorn = 0.0; var hoch = 0.0; repeat(10) { val o = a.wuerfeln(w.titel, 40, w = java.util.Random(it.toLong())).titel; val k = o.map { Klangfarbe.kraft(w.an[it.id]!!.klang) + w.an[it.id]!!.lufs * 4 }; vorn += k.take(k.size / 5).average(); hoch += k.subList(k.size * 5 / 10, k.size * 8 / 10).average() }; println("  Kraft vorn ${vorn / 10}, oben ${hoch / 10}"); assertTrue(hoch > vorn + 20) }
}
