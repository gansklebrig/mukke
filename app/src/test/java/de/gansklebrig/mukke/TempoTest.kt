package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/** Tempo von sehr langsam bis sehr schnell. Die große Messung mit echten Trommelklängen lief beim Lernen (siehe CLAUDE.md). */
class TempoTest {
    private fun spiel(bpm: Double, art: String, sek: Int = 50): ShortArray { val n = RATE * sek; val z = java.util.Random(5); val b = 60 / bpm; return ShortArray(n) { i -> val t = i / RATE.toDouble(); val nr = (t / b).toInt(); val p = t % b; val r = z.nextDouble() * 2 - 1; var x = 0.0
        val kick = when (art) { "vier" -> true; "psy" -> true; else -> nr % 4 == 0 || nr % 4 == 2 && nr % 8 < 4 }; if (kick) x += sin(2 * PI * (50 * p + 7 * (1 - exp(-p * 40)))) * exp(-p * 14) * 0.8
        if (art == "psy") { val s = b / 4; val q = t % s; if ((t / s).toInt() % 4 != 0) x += tanh(3 * sin(2 * PI * 49 * t)) * exp(-q * 25) * 0.4; if (z.nextInt(9000) == 0) x += r }
        if (art == "langsam") { if (nr % 4 == 1 || nr % 4 == 3) x += r * exp(-p * 18) * 0.5; x += r * exp(-(t % (b / 2)) * 60) * 0.12; x += sin(2 * PI * (if (nr / 4 % 2 == 0) 55 else 41) * t) * exp(-(t % (4 * b)) * 0.8) * 0.3 } else if (art == "vier") x += r * exp(-((t + b / 2) % b) * 50) * 0.2
        ((x + r * 0.004) * 20000).toInt().coerceIn(-32767, 32767).toShort() } }
    private fun messen(m: ShortArray, h: TempoHinweis = TempoHinweis()) = tempoWaehlen(Tempo(m, m.size), emptyList(), h)
    private fun nah(soll: Double, ist: Float) = assertTrue("soll $soll, ist $ist", abs(ist / soll - 1) < 0.012)

    @Test fun vonLangsamBisRasend() { for ((bpm, art) in listOf(46.0 to "langsam", 58.0 to "langsam", 84.0 to "langsam", 128.0 to "vier", 145.0 to "psy", 200.0 to "psy", 210.0 to "psy", 240.0 to "psy", 285.0 to "vier")) { val m = spiel(bpm, art); val t = messen(m, if (bpm < 50) TempoHinweis.aus("x", listOf("Doom")) else TempoHinweis()); println("  $art $bpm: $t"); nah(bpm, t); val s = schlaege(m, m.size, 0, t); if (s.bpm > 0) nah(bpm, s.bpm) } }
    @Test fun ohneBeat() { val z = java.util.Random(1); val m = ShortArray(RATE * 40) { i -> val t = i / RATE.toDouble(); ((sin(2 * PI * 110 * t + sin(t)) * (1 + sin(t * 0.4)) + sin(2 * PI * 165 * t) * (1 + sin(t * 0.23 + 1)) + z.nextGaussian() * 0.02) * 6000).toInt().toShort() }; assertEquals(0f, messen(m), 0f); assertEquals(0f, messen(ShortArray(RATE * 3)), 0f); assertEquals(0f, messen(ShortArray(RATE * 40)), 0f) }
    @Test fun titelVerraetEs() { val m = spiel(210.0, "psy"); nah(210.0, messen(m, TempoHinweis.aus("Belegur - Xmas Invader 210", emptyList()))); nah(105.0, messen(m, TempoHinweis.aus("Halbzeit 105", emptyList()))); nah(210.0, messen(m, TempoHinweis.aus("Route 66", emptyList())))
        fun e(s: String) = TempoHinweis.aus(s, emptyList()).ende
        assertEquals(177f, e("7xion - Data Klaus 177"), 0f); assertEquals(174f, e("Rollin (174 bpm remix)"), 0f); assertEquals(198f, e("Hexe (198)"), 0f); assertEquals(0f, e("Sommer 2024"), 0f); assertEquals(0f, e("Teil 2"), 0f); assertEquals(0f, e("Track 12"), 0f); assertEquals(212.5f, e("Wald 212.5"), 0f) }
    @Test fun schlagworte() { val p = TempoHinweis.aus("x", listOf("Psycore", "Psytrance", "Berlin")); assertTrue(p.bonus(210f) > p.bonus(105f)); val d = TempoHinweis.aus("x", listOf("Drum & Bass")); assertTrue(d.bonus(174f) > d.bonus(87f)); val s = TempoHinweis.aus("x", listOf("Doom Metal")); assertTrue(s.bonus(60f) > s.bonus(120f)); assertEquals(0f, TempoHinweis.aus("x", listOf("Pop")).bonus(100f), 0f) }
    @Test fun vonHand() { val a = Angaben(bpm = 70f, bpmVorn = 70f, bpmHinten = 0f, beatVorn = 120); assertTrue(tempoAuswahl(a).any { Math.round(70 * it.second) == 210 }); assertTrue(tempoAuswahl(a).none { 70 * it.second > 330 }); val b = tempoMal(a, 3f); assertEquals(210f, b.bpm, 0.01f); assertEquals(210f, b.bpmVorn, 0.01f); assertEquals(0f, b.bpmHinten, 0f); assertEquals(120, b.beatVorn); assertTrue(tempoAuswahl(Angaben()).isEmpty()) }
    @org.junit.Test fun mitklopfen() { val z = java.util.Random(4); for (soll in listOf(40, 97, 148, 210, 300)) { val k = Klopfer(); val d = 60_000.0 / soll; for (i in 0 until 3) k.schlag((1000 + i * d).toLong()); org.junit.Assert.assertEquals("erst nach vier Schlägen", 0f, k.bpm, 0f); for (i in 3 until 20) k.schlag((1000 + i * d + z.nextGaussian() * 12).toLong()); org.junit.Assert.assertEquals(soll.toFloat(), k.bpm, soll * 0.02f)
        val ende = (1000 + 19 * d).toLong(); k.schlag(ende + 2500); org.junit.Assert.assertEquals("nach der Pause von vorn", 1, k.schlaege); org.junit.Assert.assertEquals(0f, k.bpm, 0f) } }
}
