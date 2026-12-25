package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class Fest(private val d: FloatArray) : PcmStrom {
    var p = 0
    override fun lies(ziel: FloatArray, ab: Int, frames: Int): Int { val n = minOf(frames, d.size / 2 - p); System.arraycopy(d, p * 2, ziel, ab * 2, n * 2); p += n; return n }
    override val fertig get() = p >= d.size / 2
    override val bereit get() = d.size / 2 - p
    override val gesamt get() = d.size / 2L
}

fun sinus(hz: Double, s: Double, rate: Int = RATE, a: Float = 0.3f) = FloatArray((s * rate).toInt() * 2) { (a * sin(2 * PI * hz * (it / 2) / rate)).toFloat() }

/** Klicks (60-Hz-Kick) im Tempo, dazu optional ein Akkord. */
fun beat(bpm: Double, s: Double, versatz: Double = 0.0): FloatArray {
    val d = FloatArray((s * RATE).toInt() * 2); var t = versatz
    while (t < s) { val a = (t * RATE).toInt(); for (i in 0 until 6000) if (a + i < d.size / 2) { val v = (0.7 * sin(2 * PI * 60 * i / RATE) * Math.exp(-i / 900.0)).toFloat(); d[2 * (a + i)] += v; d[2 * (a + i) + 1] += v }; t += 60 / bpm }
    return d
}

fun analysiere(d: FloatArray): Angaben { val a = Analyse(d.size / 2 * 1000L / RATE); var p = 0; while (p < d.size) { val n = minOf(8192, d.size - p); a.dazu(d.copyOfRange(p, p + n), n / 2); p += n }; return a.fertig() }

class KlangTest {
    // ---- Gleichlauf ----
    @Test fun netzUhrHaeltDenVorratKonstant() {
        val u = NetzUhr(); var t = 5_000_000_000L; u.beginnen(t)
        fun vorrat() = u.gesamt * 1000 / RATE - (t - u.start) / 1_000_000
        fun laufen(ms: Long) { val bis = t + ms * 1_000_000; while (t < bis) { u.geben(960); val v = u.vorausMs(t); if (v > 0) t += v * 1_000_000 else t += 200_000 } }
        laufen(5000); assertTrue("Vorrat ${vorrat()}", vorrat() in 860..950)
        repeat(8) { u.anhalten(t); t += 7_000_000_000L; u.weiter(t); laufen(2000) }        // acht Pausen: früher +0,9 s je Pause
        assertTrue("Vorrat ${vorrat()}", vorrat() in 860..950)
    }

    @Test fun nebenwegFolgtDerUhrOhneZuSpringen() {
        val w = Nebenweg(0); val b = FloatArray(1920); var g = 0L; val aus = FloatArray(1920)
        fun fuellen(bis: Long) { while (g < bis) { for (i in 0 until 960) { val v = Math.sin((g + i) * 2 * Math.PI * 100 / RATE).toFloat() * 0.5f; b[2 * i] = v; b[2 * i + 1] = v }; w.schreiben(b, 960); g += 960 } }
        val z = java.util.Random(3); var soll = 0.0; var alt = 0f; var ruck = 0f; var ab = 0.0; val drift = 1.00008       // 80 ppm Uhren-Unterschied, ±4 ms Zittern
        for (k in 0 until 9000) { fuellen((soll + 48000 * 4).toLong()); w.lesen(aus, 960, soll + z.nextGaussian() * 60)
            for (i in 0 until 960) { val v = aus[2 * i]; if (k > 0) ruck = maxOf(ruck, Math.abs(v - alt)); alt = v }
            if (k > 1000) { val s = Math.sin(soll * 2 * Math.PI * 100 / RATE) * 0.5; ab = maxOf(ab, Math.abs(aus[0] - s)) }
            soll += 960 * drift }
        assertTrue("Ruck $ruck", ruck < 0.02f); assertTrue("Abweichung $ab", ab < 0.18)              // 0,18 am 100-Hz-Ton sind rund 0,6 ms
        w.lesen(aus, 960, g + 100.0); assertTrue(aus.all { it == 0f })                                // noch nicht da: Stille statt Müll
    }

    private fun raum(laut: FloatArray, versatz: Double, weg: Float, echo: Boolean, aus: FloatArray) {
        for ((d, v) in if (echo) listOf(0 to 1f, 700 to 0.8f, 1500 to -0.5f, 2900 to 0.35f) else listOf(0 to 1f)) { val s = versatz + d; val g = Math.floor(s).toInt(); for (i in aus.indices) if (i - g in laut.indices) aus[i] += laut[i - g] * v * weg }
    }
    @Test fun messungFindetDenVersatzImLautenRaum() {
        val n = RATE * 26; val a = FloatArray(n * 2); val b = FloatArray(n * 2); Testton.fuellen(a, n, 0, Testton.TAKT_ZWEI, Testton.AUF); Testton.fuellen(b, n, 0, Testton.TAKT_ZWEI, Testton.AB)
        val ma = FloatArray(n) { a[2 * it] }; val mb = FloatArray(n) { b[2 * it] }
        for ((va, vb) in listOf(4000.0 to 9000.0, 30000.0 to 1200.0, 500.0 to 120500.0)) {
            val x = FloatArray(n); raum(ma, va, 0.25f, true, x); raum(mb, vb, 0.08f, true, x); val z = java.util.Random(1); for (i in x.indices) x[i] += (z.nextGaussian() * 0.03).toFloat()
            val m = Messung(Testton.TAKT_ZWEI, listOf(Testton.AUF, Testton.AB)); var i = 0; while (i < n) { val k = minOf(1237, n - i); m.dazu(x.copyOfRange(i, i + k), k, 7e9 + i); i += k }
            val ms = m.spaeterMs(m.lage(0)!!, m.lage(1)!!); assertEquals((vb - va) * 1000 / RATE, ms, 0.5)
        }
        val still = Messung(Testton.TAKT_ZWEI, listOf(Testton.AUF, Testton.AB)); val z = java.util.Random(5); still.dazu(FloatArray(n) { (z.nextGaussian() * 0.1).toFloat() }, n, 0.0); assertTrue(still.lage(0) == null && still.lage(1) == null)
    }
    @Test fun gekoppelteAnlagenNacheinanderMessen() {
        val n = RATE * 12; val a = FloatArray(n * 2); Testton.fuellen(a, n, 0, Testton.TAKT_GRUPPE, Testton.AUF); val ma = FloatArray(n) { a[2 * it] }
        fun stelle(nahA: Float, nahB: Float): Double { val x = FloatArray(n); raum(ma, 5000.0, nahA, true, x); raum(ma, 5000.0 + 62 * 48, nahB, true, x); val m = Messung(Testton.TAKT_GRUPPE, listOf(Testton.AUF)); m.dazu(x, n, 0.0); return m.lage(0)!! }
        val m = Messung(Testton.TAKT_GRUPPE, listOf(Testton.AUF)); assertEquals(62.0, m.spaeterMs(stelle(0.3f, 0.05f), stelle(0.04f, 0.3f)), 0.5)
    }

    private fun alles(m: Mischer, block: Int = 960): Pair<FloatArray, List<Pair<Int, Ereignis>>> {
        val aus = ArrayList<Float>(); val e = ArrayList<Pair<Int, Ereignis>>(); val b = FloatArray(block * 2)
        for (i in 0 until 100000) { val n = m.rendern(b, block) { e += Pair(aus.size / 2, it) }; for (k in 0 until n * 2) aus.add(b[k]); if (m.laufend == null) break }
        return Pair(aus.toFloatArray(), e)
    }

    @Test fun umrechnerHaeltTonUndLaenge() {
        val ein = sinus(1000.0, 2.0, 44100); val u = Umrechner(44100); val aus = ArrayList<Float>()
        var p = 0
        while (p < ein.size) { val n = minOf(1777 * 2, ein.size - p); val m = u.rechne(ein.copyOfRange(p, p + n), n / 2, p + n >= ein.size); for (i in 0 until m * 2) aus.add(u.aus[i]); p += n }
        assertEquals("Länge", 96000.0, aus.size / 2.0, 3.0)
        var fehler = 0f
        for (i in 2000 until 90000) fehler = maxOf(fehler, abs(aus[2 * i] - (0.3 * sin(2 * PI * 1000 * i / RATE)).toFloat()))
        assertTrue("Abweichung $fehler", fehler < 0.002f)
    }

    @Test fun lueckenlosIstWirklichLueckenlos() {
        val ganz = sinus(220.0, 4.0); val t = 100001 * 2
        val m = Mischer(); m.starten(Stimme(Fest(ganz.copyOfRange(0, t)), 0, 1f), 1); m.vormerken(Stimme(Fest(ganz.copyOfRange(t, ganz.size)), 0, 1f), Plan(0, 0))
        val (a, e) = alles(m)
        assertEquals(ganz.size, a.size)
        var sprung = 0f; for (i in 99000..101000) sprung = maxOf(sprung, abs(a[2 * i + 2] - a[2 * i]))
        assertTrue("Knacken $sprung", sprung < 0.0092f)
        assertTrue(e.any { it.second == Ereignis.WECHSEL })
    }

    @Test fun ueberblendenHaeltDieLautstaerke() {
        val r = java.util.Random(1); fun rausch(s: Int) = FloatArray(s * RATE * 2) { (r.nextGaussian() * 0.1).toFloat() }
        val m = Mischer(); m.starten(Stimme(Fest(rausch(10)), 0, 1f)); m.vormerken(Stimme(Fest(rausch(10)), 0, 1f), Plan(6L * RATE, 4 * RATE))
        val (a, e) = alles(m)
        assertEquals(16.0, a.size / 2.0 / RATE, 0.02)
        for (s in 1..14) assertEquals("Sekunde $s", 0.1, rms(a, s * RATE, RATE).toDouble(), 0.012)
        assertEquals(8.0, e.first { it.second == Ereignis.WECHSEL }.first.toDouble() / RATE, 0.05)
    }

    @Test fun nieUebersteuert() {
        val m = Mischer(); m.starten(Stimme(Fest(sinus(100.0, 4.0, a = 0.95f)), 0, 2f)); m.vormerken(Stimme(Fest(sinus(100.0, 4.0, a = 0.95f)), 0, 2f), Plan(1L * RATE, 3 * RATE))
        val (a, _) = alles(m); assertTrue(a.all { abs(it) <= 1f }); assertTrue(a.count { abs(it) >= 0.9999f } < a.size / 200)
    }

    @Test fun tempoZiehenTrifftDenBeat() {
        // altes Stück 124, neues 120 BPM: während der Blende müssen die Schläge zusammenfallen, danach läuft das neue wieder normal
        val a = analysiere(beat(124.0, 60.0, 0.1)); val bd = beat(120.0, 60.0, 0.37); val b = analysiere(bd)
        assertEquals(124.0, a.bpmHinten.toDouble(), 0.3); assertEquals(120.0, b.bpmVorn.toDouble(), 0.3)
        val p = planen(BlendWunsch(BlendArt.KLUG, 8), a, b, 60000, false)!!
        assertTrue(p.grund, p.bassTausch && p.grund.contains("Beat")); assertEquals(124.0 / 120, p.tempoB, 0.003)
        val pa = ((p.startA / RATE.toDouble() - 0.1) * 124 / 60); assertEquals("A auf Beat", 0.0, abs(pa - Math.rint(pa)), 0.05)
        val pb = ((p.startB / RATE.toDouble() - 0.37) * 120 / 60); assertEquals("B auf Beat", 0.0, abs(pb - Math.rint(pb)), 0.05)
        val m = Mischer(); m.starten(Stimme(Fest(beat(124.0, 60.0, 0.1)), 0, 1f)); m.vormerken(Stimme(Fest(bd.copyOfRange((p.startB * 2).toInt(), bd.size)), p.startB, 1f), p)
        val (aus, _) = alles(m)
        assertTrue("Länge ${aus.size / 2 / RATE}", aus.size / 2 > 100 * RATE)
        assertEquals(1.0, m.laufend?.tempo ?: 1.0, 0.0)
    }

    @Test fun umschaltenTrifftDenSchlag() {
        val a = analysiere(beat(124.0, 60.0, 0.1)); val bd = beat(120.0, 60.0, 0.37); val b = analysiere(bd)
        for (hier in listOf(7.13, 23.4, 51.9)) {
            val m = Mischer(); val ad = beat(124.0, 60.0, 0.1); val ab = (hier * RATE).toLong()
            m.starten(Stimme(Fest(ad.copyOfRange((ab * 2).toInt(), ad.size)), ab, 1f))
            val p = planenUmschalten(BlendWunsch(BlendArt.KLUG, 6), a, b, (hier * 1000).toLong(), 0, true); assertTrue(p.grund, p.takt > 0 && p.bassTausch)
            val neu = Stimme(Fest(bd), 0, 1f); m.wechseln(neu, p); assertTrue("neues gilt sofort", m.gilt === neu)
            val aus = FloatArray(480 * 2); var stelle = -1.0; val alt = m.laufend!!; var n = 0
            while (n < 200 && stelle < 0) { m.rendern(aus, 480) { }; if (m.inBlende) stelle = alt.pos / RATE - neu.pos / RATE / p.tempoB; n++ }
            assertTrue("wartet höchstens einen Schlag: $n", n in 0..52)
            val s = (stelle + 0.37 / p.tempoB - 0.1) * 124 / 60; assertEquals("Schlag auf Schlag bei $hier", 0.0, abs(s - Math.rint(s)), 0.06)
        }
    }

    @Test fun umschaltenImmerWiederOhneKnacken() {
        // drei Mal mitten in der Blende umschalten: keine Sprünge, keine Lücke, am Ende spielt das letzte allein
        val m = Mischer(); m.starten(Stimme(Fest(sinus(220.0, 20.0)), 0, 1f), 1); val aus = FloatArray(960); val l = ArrayList<Float>()
        fun lauf(n: Int) = repeat(n) { val k = m.rendern(aus, 480) { }; for (i in 0 until k) l += aus[2 * i] }
        lauf(100); var letzte: Stimme? = null
        for (hz in listOf(222.0, 224.0, 226.0)) { m.platzMachen(); letzte = Stimme(Fest(sinus(hz, 20.0)), 0, 1f); m.wechseln(letzte, Plan(0, 2 * RATE, bassTausch = true)); lauf(if (hz < 226) 60 else 300) }
        assertTrue(m.laufend === letzte && m.rest == null && !m.inBlende)
        var sprung = 0f; for (i in 1000 until l.size) sprung = maxOf(sprung, abs(l[i] - l[i - 1])); assertTrue("Knacken $sprung", sprung < 0.03f)
        for (s in 20 until l.size / 4800 - 1) { var e = 0.0; for (i in s * 4800 until (s + 1) * 4800) e += l[i] * l[i]; assertTrue("Loch bei $s: $e", e / 4800 > 0.0004) }
    }

    @Test fun umschaltenWartetNichtAufStockendes() {
        val leer = RingStrom(RATE); val m = Mischer(); m.starten(Stimme(leer, 0, 1f)); val neu = Stimme(Fest(sinus(300.0, 5.0)), 0, 1f)
        m.wechseln(neu, Plan(40L * RATE, RATE, takt = 0.0)); val aus = FloatArray(960); var fertig = false
        repeat(3) { m.rendern(aus, 480) { e -> if (e == Ereignis.UEBERGANG_FERTIG) fertig = true } }
        assertTrue(fertig && m.laufend === neu)
    }

    @Test fun lautheitStimmt() {   // 1 kHz, −20 dBFS Spitze, beide Kanäle → −20 LUFS (BS.1770)
        val l = Lautheit(); val d = sinus(997.0, 5.0, a = 0.1f); l.dazu(d, d.size / 2); assertEquals(-20.0, l.lufs().toDouble(), 0.15)
    }

    @Test fun erkenntAusklangUndStille() {
        val r = java.util.Random(2); val d = FloatArray(40 * RATE * 2) { i -> val s = i / 2.0 / RATE; val g = when { s < 2 -> 0.0; s < 30 -> 1.0; s < 38 -> (38 - s) / 8; else -> 0.0 }; (r.nextGaussian() * 0.15 * g).toFloat() }
        val a = analysiere(d); assertEquals(2000.0, a.anfang.toDouble(), 100.0); assertEquals(38000.0, a.ende.toDouble(), 400.0)
        assertTrue("Ausklang ${a.ausklang}", a.ausklang in 2500..5500); assertEquals(0.0, a.bpm.toDouble(), 0.0); assertEquals(160, a.welle.size)
        val p = planen(BlendWunsch(BlendArt.KLUG, 6), a, a, 40000, false)!!; assertTrue(p.aKlingtSelbst); assertEquals("Stille vorn übersprungen", 2.0, p.startB / 48000.0, 0.1)
    }

    @Test fun tonartenUndCamelot() {
        fun akkorde(vararg hz: Double): ShortArray { val n = 20 * RATE; return ShortArray(n) { i -> var s = 0.0; for (h in hz) s += sin(2 * PI * h * i / RATE); (s / hz.size * 9000).toInt().toShort() } }
        val am = akkorde(220.0, 261.63, 329.63, 110.0, 440.0, 293.66 , 246.94); assertEquals("Am", tonart(am, am.size))
        val g = akkorde(196.0, 246.94, 293.66, 98.0, 392.0, 369.99); assertEquals("G", tonart(g, g.size))
        assertEquals("8A", camelot("Am")); assertEquals("8B", camelot("C")); assertEquals("11A", camelot("F#m")); assertEquals("9B", camelot("G"))
        assertEquals(1, tonAbstand("Am", "C")); assertEquals(1, tonAbstand("Am", "Em")); assertEquals(9, tonAbstand("Am", "C#m")); assertEquals("Fis-Moll", tonartText("F#m"))
    }

    @Test fun albumBleibtAmStueck() {
        val a = Angaben(dauer = 200000, ende = 200000); assertEquals(0, planen(BlendWunsch(BlendArt.KLUG, 8), a, a, 200000, true)!!.dauer)
        assertTrue(planen(BlendWunsch(BlendArt.KLUG, 8, albumLassen = false), a, a, 200000, true)!!.dauer > 0)
        assertEquals(5 * RATE, planen(BlendWunsch(BlendArt.FEST, 5), null, null, 100000, false)!!.dauer)
    }

    /** Beat unter Flächen, Dauerbass und Rauschen – und kein Beat, wo keiner ist. */
    @Test fun beatAuchUnterBass() {
        val r = java.util.Random(5)
        fun misch(bpm: Double, bass: Double, laut: Double, hut: Boolean) = beat(bpm, 45.0, 0.2).also { d -> for (i in 0 until d.size / 2) { val t = i / RATE.toDouble(); var x = laut * sin(2 * PI * bass * t) + laut * 0.6 * sin(2 * PI * bass * 3 * t) + r.nextGaussian() * 0.004; if (hut) { val p = (t - 0.2 + 30.0 / bpm).mod(60 / bpm); x += r.nextGaussian() * 0.12 * Math.exp(-p * 60) }; d[2 * i] = (d[2 * i] * 0.7 + x).toFloat(); d[2 * i + 1] = d[2 * i] } }
        for ((bpm, bass, laut, hut) in listOf(listOf(126.0, 164.8, 0.12, 0.0), listOf(145.0, 110.0, 0.12, 1.0), listOf(172.0, 55.0, 0.1, 1.0), listOf(98.0, 82.0, 0.15, 1.0))) { val a = analysiere(misch(bpm, bass, laut, hut > 0)); println("  $bpm über $bass Hz: ${a.bpm}"); assertEquals(bpm, a.bpm.toDouble(), 0.4) }
        val flaeche = FloatArray(45 * RATE * 2) { val t = it / 2 / RATE.toDouble(); (0.2 * sin(2 * PI * 110 * t) * (1 + 0.4 * sin(2 * PI * 0.13 * t)) + 0.15 * sin(2 * PI * 164.9 * t) + 0.01 * r.nextGaussian()).toFloat() }
        assertEquals(0.0, analysiere(flaeche).bpm.toDouble(), 0.0)
    }

    @Test fun ringGibtAllesWeiter() {
        val r = RingStrom(1000); val d = FloatArray(20000) { it.toFloat() }
        val t = Thread { var p = 0; while (p < 10000) { r.schreiben(d.copyOfRange(p * 2, p * 2 + 740), 370); p += 370; if (p + 370 > 10000) { val rest = 10000 - p; r.schreiben(d.copyOfRange(p * 2, 20000), rest); p = 10000 } }; r.beenden(10000) }; t.start()
        val aus = FloatArray(20000); var n = 0; while (!r.fertig) { val m = r.lies(aus, n, minOf(333, 10000 - n)); n += m; if (m == 0) Thread.sleep(1) }
        assertEquals(10000, n); assertTrue(aus.contentEquals(d)); assertEquals(10000L, r.gesamt)
    }
}
