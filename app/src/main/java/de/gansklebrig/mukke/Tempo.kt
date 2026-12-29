package de.gansklebrig.mukke

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Sucht das Tempo zwischen [TIEF] und [HOCH] BPM. Sechs Frequenzbereiche getrennt: Nur wenn sich an einer Stelle dasselbe wiederholt
 * (Bassdrum auf Bassdrum, nicht Bassdrum auf Hi-Hat), zählt es als Wiederholung. Daraus kommen Kandidaten, und für jeden wird
 * gefragt, ob er der Schlag ist oder nur seine Hälfte, sein Doppeltes oder ein Drittel.
 */
class Tempo(mono: ShortArray, frames: Int) {
    class Kandidat(val periode: Double, val merkmale: FloatArray) { var wert = 0f; val bpm get() = (60 * HZ / periode).toFloat() }
    private val n = max(0, (frames - FENSTER) / SPRUNG); private val lagMax = min(n / 2, (HZ * 8).toInt())
    private var ganz = FloatArray(0); private var tief = FloatArray(0); private var hoch = FloatArray(0); private var spitze = 0f
    val kandidaten: List<Kandidat>
    /** Wie deutlich sich überhaupt etwas wiederholt. */
    val puls: FloatArray
    /** Größer 0 = da ist ein Beat, nicht nur etwas, das zufällig wiederkehrt. */
    val beat: Float

    init {
        val o = ArrayList<Kandidat>(); var p = FloatArray(4)
        if (n > HZ * 5) { val an = anschlaege(mono); val je = an.map { korr(it) }
            fun misch(vararg g: Float) = FloatArray(lagMax + 2) { l -> var s = 0f; var w = 0f; for (b in g.indices) { s += g[b] * je[b][l]; w += g[b] }; s / w }
            // Bereiche ohne Schläge sagen nichts und sollen nicht verwässern
            val kraft = FloatArray(BAENDER) { b -> var m = 0f; for (l in MINLAG..lagMax) m = max(m, je[b][l]); m }
            ganz = misch(*FloatArray(BAENDER) { 0.15f + kraft[it] }); tief = misch(1f, 0.6f, 0f, 0f, 0f, 0f); hoch = misch(0f, 0f, 0.3f, 0.7f, 1f, 1f)
            for (l in MINLAG..min(lagMax, (HZ * 4).toInt())) spitze = max(spitze, ganz[l]); spitze = max(spitze, 1e-4f)
            suchen().forEach { o += Kandidat(it, merkmale(it)) }
            p = floatArrayOf(spitze, kraft.max(), kraft.average().toFloat(), kraft.sortedDescending()[1]) }
        for (k in o) k.wert = netz(k.merkmale)
        kandidaten = o.sortedByDescending { it.wert }; puls = p; val b = kandidaten.firstOrNull()
        beat = if (b == null) -9f else { var s = PULS.last(); for (i in 0..3) s += PULS[i] * min(p[i], 1f); PULSSTELLEN.forEachIndexed { i, m -> s += PULS[4 + i] * b.merkmale[m] * p[0] }; s + PULS[4 + PULSSTELLEN.size] * b.wert / 10 }
    }

    /** Je Bereich, wie stark es in jedem Zeitschritt lauter wird, gemessen an der Umgebung. */
    private fun anschlaege(mono: ShortArray): Array<FloatArray> {
        val re = DoubleArray(FENSTER); val im = DoubleArray(FENSTER); val fen = DoubleArray(FENSTER) { 0.5 - 0.5 * cos(2 * PI * it / FENSTER) }
        val e = Array(BAENDER) { FloatArray(n) }
        // zwei reelle Fenster auf einmal rechnen: halbe Arbeit
        var j = 0; while (j < n) { val zwei = j + 1 < n; for (i in 0 until FENSTER) { re[i] = mono[j * SPRUNG + i] / 32768.0 * fen[i]; im[i] = if (zwei) mono[(j + 1) * SPRUNG + i] / 32768.0 * fen[i] else 0.0 }
            fft(re, im); for (b in 0 until BAENDER) { var x = 0.0; var y = 0.0; for (k in GRENZEN[b] until GRENZEN[b + 1]) { val r = FENSTER - k; val ar = re[k] + re[r]; val ai = im[k] - im[r]; val br = im[k] + im[r]; val bi = re[r] - re[k]; x += ar * ar + ai * ai; y += br * br + bi * bi }
                e[b][j] = x.toFloat() / 4; if (zwei) e[b][j + 1] = y.toFloat() / 4 }
            j += 2 }
        // erst glätten: Zwei stehende Töne schweben schnell gegeneinander, das sähe sonst wie lauter kleine Schläge aus
        return Array(BAENDER) { b -> val y = e[b]; val x = FloatArray(n) { i -> (y[max(0, i - 1)] + 2 * y[i] + y[min(n - 1, i + 1)]) / 4 }; val laut = x.sorted().let { it[it.size * 9 / 10] }; val f = FloatArray(n); val boden = laut * 0.003f + 1e-7f
            var v = ln(x[0] + boden); for (i in 0 until n) { val l = ln(x[i] + boden); f[i] = max(0f, l - v - 0.1f); v = l }          // unter 10 % ist es kein Anschlag, nur das Schweben stehender Töne
            // sanft über drei Schritte, dann gegen die Umgebung von zwei Sekunden
            val g = FloatArray(n) { i -> (f[max(0, i - 1)] + 2 * f[i] + f[min(n - 1, i + 1)]) / 4 }; val w = HZ.toInt(); val s = DoubleArray(n + 1); for (i in 0 until n) s[i + 1] = s[i] + g[i]
            FloatArray(n) { i -> val a = max(0, i - w); val z = min(n, i + w); val m = ((s[z] - s[a]) / (z - a)).toFloat(); val d = g[i] - m; if (d > 0) min(d / (m + 0.08f), 6f) else 0f } }
    }
    /** Selbstähnlichkeit je Verschiebung, 1 = genau dasselbe. */
    private fun korr(x: FloatArray): FloatArray { val m = x.average().toFloat(); val y = FloatArray(n) { x[it] - m }; var laenge = 1; while (laenge < n + lagMax + 2) laenge = laenge shl 1
        val re = DoubleArray(laenge); val im = DoubleArray(laenge); for (i in 0 until n) re[i] = y[i].toDouble(); fft(re, im); for (i in 0 until laenge) { re[i] = re[i] * re[i] + im[i] * im[i]; im[i] = 0.0 }; fft(re, im)
        val o = re[0] / n; return FloatArray(lagMax + 2) { if (o < 1e-6) 0f else (re[it] / (n - it) / o).toFloat() } }

    private fun an(r: FloatArray, lag: Double): Float { val i = lag.toInt(); if (i < 1 || i + 1 >= r.size) return 0f; val f = (lag - i).toFloat(); val a = r[i] * (1 - f) + r[i + 1] * f; return a }
    /** Höchster Wert dicht um [lag]: Bei großen Abständen verschmiert menschliches Spiel die Spitze. */
    private fun um(r: FloatArray, lag: Double): Float { var m = an(r, lag); for (d in 1..2) m = max(m, max(an(r, lag - d * 0.7), an(r, lag + d * 0.7))); return m }
    private fun kamm(p: Double): Float { var s = 0f; var g = 0f; for (k in 1..8) { val l = k * p; if (l >= lagMax) break; val w = if (k == 1 || k == 2 || k == 4 || k == 8) 1f else 0.6f; s += w * an(ganz, l); g += w }; return if (g > 0) s / g else 0f }
    private fun fein(p0: Double): Double { var best = p0; var w = -9f; var p = p0 * 0.985; while (p <= p0 * 1.015) { val k = kamm(p); if (k > w) { w = k; best = p }; p += p0 * 0.0004 }; return best }

    private fun suchen(): List<Double> { val von = 60 * HZ / HOCH; val bis = 60 * HZ / TIEF; val g = ArrayList<Pair<Double, Float>>(); var p = von * 0.97; while (p < bis * 1.03) { g += Pair(p, kamm(p)); p *= 1.004 }
        val spitzen = (1 until g.size - 1).filter { g[it].second >= g[it - 1].second && g[it].second > g[it + 1].second }.sortedByDescending { g[it].second }.take(7).map { g[it].first }
        val o = ArrayList<Double>(); fun dazu(x: Double) { if (x < von * 0.98 || x > bis * 1.02) return; val f = fein(x); if (o.none { abs(it / f - 1) < 0.015 }) o += f }
        spitzen.forEach { dazu(it) }; for (s in spitzen.take(4)) for (v in VERHAELTNIS) dazu(s * v); return o }

    private fun merkmale(p: Double): FloatArray { val x = (ln(60 * HZ / p / 120) / ln(2.0)).toFloat(); fun g(r: FloatArray, v: Double) = um(r, p * v) / spitze
        return floatArrayOf(g(ganz, 1.0), g(ganz, 2.0), g(ganz, 4.0), g(ganz, 3.0), g(ganz, 0.5), g(ganz, 1.5), g(ganz, 1 / 3.0), g(ganz, 0.25), g(ganz, 0.75), g(ganz, 8.0),
            g(tief, 1.0), g(tief, 2.0), g(tief, 0.5), g(tief, 1.5), g(tief, 1 / 3.0), g(tief, 0.25), g(tief, 4.0), g(hoch, 1.0), g(hoch, 2.0), g(hoch, 0.5), g(hoch, 1 / 3.0), g(hoch, 4.0), x, x * x, kamm(p) / spitze, g(ganz, 2 / 3.0), g(tief, 2 / 3.0)) }

    companion object {
        /** Was der Schlag ist und was nur seine Hälfte oder sein Doppeltes, ist an über 1000 Stücken mit bekanntem Tempo (42 bis 300 BPM) gelernt: drei kleine Netze, gemittelt. Neu lernen heißt: Merkmale und Gewichte zusammen tauschen. */
        private const val STELLEN = 27; private const val KNOTEN = 14
        private val GEWICHTE: FloatArray by lazy { val b = java.nio.ByteBuffer.wrap(java.util.Base64.getDecoder().decode(NETZ)).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); FloatArray(b.remaining()).also { b.get(it) } }
        private fun netz(x: FloatArray): Float { val g = GEWICHTE; var o = 0f; var ab = 0; while (ab < g.size) { val b = ab + STELLEN * KNOTEN; val v = b + KNOTEN; val l = v + KNOTEN
            for (k in 0 until KNOTEN) { var s = g[b + k]; for (i in 0 until STELLEN) s += g[ab + k * STELLEN + i] * x[i]; o += kotlin.math.tanh(s) * g[v + k] }; for (i in 0 until STELLEN) o += g[l + i] * x[i]; ab = l + STELLEN }; return o / 3 }
        private val PULS = floatArrayOf(3.1179f, -2.9059f, 4.0814f, -1.4807f, -1.1740f, 1.8038f, 1.5839f, 2.5382f, 6.6308f, 3.5899f, -1.0332f, 5.4122f, -3.1867f, 3.0599f, 3.5179f, -6.9604f); private val PULSSTELLEN = intArrayOf(0, 1, 2, 3, 9, 24, 16, 21, 10, 17)
        private const val NETZ = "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"
        const val TIEF = 38.0; const val HOCH = 325.0; const val SPRUNG = 480; const val HZ = RATE / SPRUNG.toDouble(); private const val FENSTER = 1024; private const val BAENDER = 6; private const val MINLAG = 17
        private val GRENZEN = intArrayOf(1, 3, 6, 14, 43, 128, 320); private val VERHAELTNIS = doubleArrayOf(0.5, 2.0, 1 / 3.0, 3.0, 2 / 3.0, 1.5, 0.75, 4 / 3.0, 0.25, 4.0) }
}

/**
 * Was außer dem Klang für ein Tempo spricht. [ende] = Zahl am Schluss des Titels oder neben „BPM“ („Xmas Invader 210“), [zahlen] = andere
 * Zahlen darin, [von]..[bis] = übliches Tempo der Schlagworte. Entscheidet nur zwischen Tempi, die auch zu hören sind.
 */
class TempoHinweis(val ende: Float = 0f, val zahlen: List<Float> = emptyList(), val von: Float = 0f, val bis: Float = 0f) {
    fun bonus(bpm: Float): Float { var b = 0f; if (trifft(ende, bpm)) b += 14f else if (zahlen.any { trifft(it, bpm) }) b += 2f; if (von > 0) b += if (bpm in von..bis) 6f else if (bpm > bis * 1.4f || bpm < von / 1.4f) -4f else 0f; return b }
    private fun trifft(z: Float, bpm: Float) = z > 0 && abs(bpm / z - 1) < 0.015f
    companion object {
        private val BPM = Regex("(?i)(\\d{2,3}(?:[.,]\\d+)?)\\s*bpm|bpm\\s*:?\\s*(\\d{2,3})"); private val SCHLUSS = Regex("(?<![\\d.,:/-])(\\d{2,3}(?:[.,]\\d)?)\\s*[)\\]]?\\s*$"); private val JEDE = Regex("(?<!\\d)\\d{2,3}(?!\\d)")
        private fun w(s: String) = s.split(',').map { Stile.marke(it).trim() }
        /** Enges zuerst: „Psycore“ sagt mehr als „Psytrance“. */
        private val UEBLICH = listOf(Triple(w("speedcore,extratone,splittercore"), 210f, 325f), Triple(w("psycore,psy core,horrordelic,speedcore psy,core psy"), 180f, 320f), Triple(w("hi tech,hitech,hi tek,hitek,hi tech psytrance"), 170f, 230f), Triple(w("darkpsy,dark psy,forest psy,forest psytrance,dark psytrance,twilight psy"), 143f, 185f),
            Triple(w("drum and bass,drum n bass,dnb,neurofunk,liquid funk,jungle"), 155f, 185f), Triple(w("gabber,gabba,frenchcore,terrorcore,hardtek,tribecore,hardtekk,tekk,tek,uptempo"), 145f, 260f), Triple(w("breakcore,mashcore"), 160f, 290f), Triple(w("footwork,juke"), 150f, 170f), Triple(w("psytrance,goa,goa trance,full on"), 132f, 158f), Triple(w("dubstep,riddim"), 130f, 150f),
            Triple(w("techno,hard techno,trance,progressive trance,acid techno"), 118f, 160f), Triple(w("house,deep house,tech house,organic house,dub techno,minimal"), 105f, 132f), Triple(w("doom,doom metal,sludge,funeral doom,drone metal"), 38f, 85f), Triple(w("boom bap,lofi,lo fi,chillhop,trip hop,triphop,hip hop,hiphop,downtempo,psychill,psydub,roots dub,dub,reggae"), 58f, 112f))
        fun aus(name: String, marken: List<String>): TempoHinweis { val taugt = { s: String? -> s?.replace(',', '.')?.toFloatOrNull()?.takeIf { it in 40f..320f } ?: 0f }; val m = BPM.find(name); val e = if (m != null) taugt(m.groupValues[1].ifEmpty { m.groupValues[2] }) else taugt(SCHLUSS.find(name)?.groupValues?.get(1))
            val k = marken.map { Stile.marke(it).trim() }; val u = UEBLICH.firstOrNull { (l, _, _) -> l.any { it in k } }; return TempoHinweis(e, JEDE.findAll(name).map { taugt(it.value) }.filter { it > 0 && it != e }.toList(), u?.second ?: 0f, u?.third ?: 0f) }
    }
}

/** Von Hand berichtigt: „doppelt“, „halb“ … Was dabei in Frage kommt, das Naheliegende zuerst. */
fun tempoAuswahl(a: Angaben): List<Pair<String, Float>> = if (a.bpm <= 0) emptyList() else listOf("Doppelt" to 2f, "Halb" to 0.5f, "Dreifach" to 3f, "Ein Drittel" to 1 / 3f, "Anderthalbfach" to 1.5f, "Zwei Drittel" to 2 / 3f).filter { a.bpm * it.second in 35f..330f }
/** Die Lage der Schläge bleibt: Der gefundene ist bei jedem dieser Verhältnisse weiter einer. */
fun tempoMal(a: Angaben, f: Float) = a.copy(bpm = a.bpm * f, bpmVorn = a.bpmVorn * f, bpmHinten = a.bpmHinten * f, stand = ANALYSE_STAND)

/** Das Tempo eines Stücks aus Mitte, Anfang und Ende. Die Mitte entscheidet, die Ränder stimmen mit. 0 = kein Beat. */
fun tempoWaehlen(mitte: Tempo, rand: List<Tempo>, h: TempoHinweis): Float {
    val alle = (listOf(mitte) + rand).filter { it.beat > 0 }; val haupt = (if (mitte.beat > (if (alle.isEmpty()) 0f else -2f)) mitte else alle.maxByOrNull { it.beat }) ?: return 0f
    fun wert(t: Tempo, b: Float) = (t.kandidaten.filter { abs(it.bpm / b - 1) < 0.02f }.maxOfOrNull { it.wert } ?: (t.kandidaten.minOf { it.wert } - 1f)) - t.kandidaten[0].wert
    val k = haupt.kandidaten.map { it.bpm }; val best = k.maxByOrNull { b -> var s = wert(haupt, b); for (t in alle) if (t !== haupt) s += 0.25f * max(-6f, wert(t, b)); s + h.bonus(b) } ?: return 0f
    // „210“ steht dran, gehört wurden 70 oder 105: einfaches Verhältnis, also gilt die Zahl
    if (h.ende > 0 && k.none { abs(it / h.ende - 1) < 0.015f }) for (v in floatArrayOf(2f, 3f, 4f, 0.5f, 1.5f)) if (abs(best * v / h.ende - 1) < 0.012f) return best * v
    return best }

/** Tempo mitklopfen. Ab dem vierten Schlag gibt es einen Wert; er bleibt stehen, bis nach zwei Sekunden Pause neu geklopft wird. */
class Klopfer { private val z = ArrayDeque<Long>(); var schlaege = 0; private set; var bpm = 0f; private set
    fun schlag(ms: Long) { if (z.isNotEmpty() && ms - z.last() > 2000) { z.clear(); schlaege = 0; bpm = 0f }; if (z.isNotEmpty() && ms - z.last() < 60) return          // Prellen
        z.addLast(ms); schlaege++; if (z.size > 24) z.removeFirst(); if (z.size < 4) return
        // Ausgleichsgerade statt nur erster und letzter Schlag: Ein einzelner wackeliger Schlag fällt kaum ins Gewicht
        val n = z.size; val mx = (n - 1) / 2.0; val my = z.sumOf { (it - z.first()).toDouble() } / n; var a = 0.0; var b = 0.0; for (i in 0 until n) { a += (i - mx) * ((z[i] - z.first()) - my); b += (i - mx) * (i - mx) }; bpm = (60_000 * b / a).toFloat() } }
