package de.gansklebrig.mukke

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Takt: bpm 0 = kein Beat erkannt; [beatS] = Zeitpunkt eines Beats in Sekunden ab Stückanfang. */
data class Raster(val bpm: Float, val beatS: Double)

/**
 * Alles, was die App über ein Stück weiß. Zeiten in Millisekunden ab Stückanfang.
 * [anfang]/[ende] = erster/letzter hörbarer Ton, [einklang] = so lange baut es sich auf, [ausklang] = so lange klingt es aus.
 */
data class Angaben(
    val bpm: Float = 0f, val tonart: String = "", val lufs: Float = 0f,
    val anfang: Int = 0, val ende: Int = 0, val einklang: Int = 0, val ausklang: Int = 0,
    val bpmVorn: Float = 0f, val beatVorn: Int = 0, val bpmHinten: Float = 0f, val beatHinten: Int = 0,
    val dauer: Int = 0, val welle: ByteArray = ByteArray(0), val stand: Int = ANALYSE_STAND,
    /** [Klangfarbe]; leer = noch nicht gemessen (ältere Fassung hat das Stück angehört). */ val klang: ByteArray = ByteArray(0),
) {
    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)
}

/** 2 = Tempo von 38 bis 325 BPM und Klangfarbe, 3 = Klangfarbe aus dem ganzen Stück statt nur aus der Mitte, 4 = dazu, wie viel davon rau ist. Ältere Angaben gelten weiter, bis das Stück neu angehört ist. */
const val ANALYSE_STAND = 4
/** Muss das Stück (noch einmal) analysiert werden? Ab Fassung 2 bleibt es gültig, außer sie hat gerade eine ruhige Stelle erwischt. [amOrt]: Die Datei liegt hier, dann lohnt auch das Nachmessen für die neueste Fassung; gestreamt wird dafür nur, was nach Lärm aussieht. */
fun veraltet(a: Angaben?, amOrt: Boolean = false): Boolean = a == null || amOrt && a.stand < ANALYSE_STAND || a.stand < 2 || a.stand == 2 && mitteTaeuscht(a) || Klangfarbe.verdacht(a)
/** Fassung 2 maß den Klang an den 90 Sekunden um die Mitte. Lag dort ein Break oder ein ruhiger Teil, klingt das Stück in den Angaben anders als in Wirklichkeit. */
fun mitteTaeuscht(a: Angaben): Boolean { if (a.klang.size < Klangfarbe.N || a.dauer < 110_000 || a.welle.size < 40) return false; if (a.bpm >= 125f && a.klang[Klangfarbe.ANSCHLAG] < -8) return true          // schnell, und doch kaum Schläge gehört
    val n = a.welle.size; val halb = (45_000L * n / a.dauer).toInt().coerceIn(1, n / 2); val p = a.welle.sorted()[n * 7 / 10]; val m = a.welle.copyOfRange(maxOf(0, n / 2 - halb), minOf(n, n / 2 + halb)); return m.count { it < p * 0.62f } * 5 >= m.size * 2 }
private const val HUELLE_HZ = 1000
private const val SCHRITT = RATE / HUELLE_HZ
private const val KANTE_S = 45
private const val MITTE_S = 90
private const val PROBEN = 6
private const val PROBE = 15 * RATE

/** Nimmt das ganze Stück häppchenweise (48 kHz Stereo) entgegen und wertet es am Schluss aus. */
class Analyse(dauerMs: Long, private val hinweis: TempoHinweis = TempoHinweis()) {
    private val vorn = ShortArray(KANTE_S * RATE); private var vornN = 0
    private val hinten = ShortArray(KANTE_S * RATE); private var hintenN = 0L
    private val mitteAb = max(0L, dauerMs * RATE / 1000 / 2 - MITTE_S * RATE / 2)
    private val mitte = ShortArray(MITTE_S * RATE); private var mitteN = 0
    private var frames = 0L
    /** Proben für die Klangfarbe: sechs mal 15 Sekunden, über das Stück verteilt, ohne Anfang und Schluss. */
    private val proben = if (dauerMs >= 110_000) ShortArray(PROBEN * PROBE) else ShortArray(0); private val probeN = IntArray(PROBEN); private val probeAb = LongArray(PROBEN) { (dauerMs * RATE / 1000 * (0.17 + 0.132 * it)).toLong() - PROBE / 2 }
    private val laut = Lautheit(); private val rau = Rauheit()
    private var pegel = FloatArray(6000); private var pegelN = 0       // RMS je 50 ms
    private var sum = 0.0; private var sumN = 0; private var probe = 0

    fun dazu(b: FloatArray, n: Int) {
        laut.dazu(b, n)
        for (i in 0 until n) {
            val l = b[2 * i]; val r = b[2 * i + 1]
            val s = ((l + r) * 0.5f * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
            if (vornN < vorn.size) vorn[vornN++] = s
            hinten[(hintenN++ % hinten.size).toInt()] = s
            if (frames >= mitteAb && mitteN < mitte.size) mitte[mitteN++] = s
            if (proben.isNotEmpty()) { val j = probe; if (j < PROBEN && frames >= probeAb[j]) { proben[j * PROBE + probeN[j]++] = s; if (probeN[j] == PROBE) probe++ } }
            rau.dazu(s); sum += (l * l + r * r) * 0.5
            if (++sumN == RATE / 20) {
                if (pegelN == pegel.size) pegel = pegel.copyOf(pegel.size * 2)
                pegel[pegelN++] = sqrt(sum / sumN).toFloat(); sum = 0.0; sumN = 0
            }
            frames++
        }
    }

    fun fertig(): Angaben {
        val dauer = (frames * 1000 / RATE).toInt()
        if (pegelN < 4) return Angaben(dauer = dauer, ende = dauer)
        val p = pegel.copyOf(pegelN)
        val (anfang, ende) = hoerbar(p)
        val koerper = p.copyOfRange(anfang, ende + 1).sorted().let { it[(it.size * 0.6).toInt().coerceAtMost(it.size - 1)] }
        val schwelle = koerper * 0.42f                                   // −7,5 dB unter dem Körper des Stücks
        // geglättet (0,5 s), damit einzelne Schläge nicht täuschen
        fun glatt(i: Int): Float { var s = 0f; var c = 0; for (k in max(0, i - 5)..min(p.size - 1, i + 5)) { s += p[k]; c++ }; return s / c }
        var ein = anfang; while (ein < ende && glatt(ein) < schwelle) ein++
        var aus = ende; while (aus > anfang && glatt(aus) < schwelle) aus--
        val h = if (hintenN < hinten.size) hinten.copyOf(hintenN.toInt()) else { val o = (hintenN % hinten.size).toInt(); hinten.copyOfRange(o, hinten.size) + hinten.copyOfRange(0, o) }
        val tm = Tempo(mitte, mitteN); val tv = Tempo(vorn, vornN); val th = Tempo(h, h.size); val bpm = tempoWaehlen(tm, listOf(tv, th), hinweis)
        val ganz = if (bpm > 0) schlaege(mitte, mitteN, mitteAb, bpm).let { if (it.bpm > 0) it else Raster(bpm, 0.0) } else Raster(0f, 0.0)
        // Ohne erkannten Beat fragt noch das strengere alte Verfahren: Zum Einschlafen darf nichts mit Puls durchrutschen (Stile.ruhig)
        fun rand(m: ShortArray, k: Int, ab: Long) = if (ganz.bpm > 0) schlaege(m, k, ab, ganz.bpm) else analysieren(m, k, ab)
        val rv = rand(vorn, vornN, 0); val rh = rand(h, h.size, frames - h.size).let { if (it.bpm > 0 || ganz.bpm > 0) it else analysieren(mitte, mitteN, mitteAb) }
        val cm = chroma(mitte, mitteN)
        return Angaben(
            bpm = ganz.bpm,
            klang = typisch().let { (m, k) -> if (k >= RATE * 30) Klangfarbe.messen(m, k, cm) else Klangfarbe.messen(mitte, mitteN, cm) }.let { k -> if (k.size < Klangfarbe.N) k else rau.fertig().let { (x, y) -> k + x.toByte() + y.toByte() } },
            tonart = tonart(cm).ifEmpty { tonart(vorn, vornN) },
            lufs = laut.lufs(), anfang = anfang * 50, ende = min(dauer, (ende + 1) * 50),
            einklang = (ein - anfang) * 50, ausklang = (ende - aus) * 50,
            bpmVorn = rv.bpm, beatVorn = (rv.beatS * 1000).roundToInt(), bpmHinten = rh.bpm, beatHinten = (rh.beatS * 1000).roundToInt(),
            dauer = dauer, welle = welle(p),
        )
    }

    /** Die Proben, in denen das Stück so ist wie meistens: Breaks und Flächen zwischendurch bleiben weg, solange mindestens die Hälfte übrig ist. */
    private fun typisch(): Pair<ShortArray, Int> { val da = (0 until PROBEN).filter { probeN[it] == PROBE }; if (da.size < 3) return Pair(proben, 0)
        val kraft = da.associateWith { j -> var s = 0.0; for (i in j * PROBE until (j + 1) * PROBE) { val x = proben[i] / 32768.0; s += x * x }; sqrt(s / PROBE) }; val oben = kraft.values.sortedDescending()[da.size / 3]; val gut = da.filter { kraft[it]!! >= oben * 0.6 }.let { g -> if (g.size >= 3) g else da.sortedByDescending { kraft[it]!! }.take(3).sorted() }
        for ((n, j) in gut.withIndex()) if (n != j) System.arraycopy(proben, j * PROBE, proben, n * PROBE, PROBE); return Pair(proben, gut.size * PROBE) }

    private fun hoerbar(p: FloatArray): Pair<Int, Int> {
        val still = max(0.0012f, (p.maxOrNull() ?: 0f) * 0.004f)
        val a = p.indexOfFirst { it > still }; val e = p.indexOfLast { it > still }
        return if (a < 0) Pair(0, p.size - 1) else Pair(a, e)
    }

    /** 160 Balken fürs Wellenbild. */
    private fun welle(p: FloatArray): ByteArray {
        val n = 160; val hoch = (p.maxOrNull() ?: 1f).coerceAtLeast(1e-4f)
        return ByteArray(n) { i ->
            val a = i * p.size / n; val b = max(a + 1, (i + 1) * p.size / n)
            var s = 0f; for (k in a until min(b, p.size)) s = max(s, p[k])
            ((s / hoch).pow(0.8f) * 127).toInt().coerceIn(2, 127).toByte()
        }
    }
}

/** Lautheit nach EBU R128 / BS.1770 (K-Filter, Blöcke von 400 ms, zwei Schwellen). */
class Lautheit {
    private class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        fun lauf(x: Double): Double { val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y; return y }
    }
    private fun hoch() = Biquad(1.53512485958697, -2.69169618940638, 1.19839281085285, -1.69065929318241, 0.73248077421585)
    private fun tief() = Biquad(1.0, -2.0, 1.0, -1.99004745483398, 0.99007225036621)
    private val f = arrayOf(hoch(), tief(), hoch(), tief())
    private var s = 0.0; private var n = 0
    private var viertel = DoubleArray(4096); private var vN = 0       // Leistung je 100 ms

    fun dazu(b: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            val l = f[1].lauf(f[0].lauf(b[2 * i].toDouble())); val r = f[3].lauf(f[2].lauf(b[2 * i + 1].toDouble()))
            s += l * l + r * r
            if (++n == RATE / 10) { if (vN == viertel.size) viertel = viertel.copyOf(vN * 2); viertel[vN++] = s / n; s = 0.0; n = 0 }
        }
    }

    /** 0 = zu leise/zu kurz zum Messen. */
    fun lufs(): Float {
        if (vN < 4) return 0f
        val bl = DoubleArray(vN - 3) { (viertel[it] + viertel[it + 1] + viertel[it + 2] + viertel[it + 3]) / 4 }
        fun l(p: Double) = -0.691 + 10 * log10(max(p, 1e-12))
        val laut = bl.filter { l(it) > -70 }
        if (laut.isEmpty()) return 0f
        val rel = l(laut.average()) - 10
        return l(laut.filter { l(it) > rel }.average()).toFloat()
    }
}

/**
 * Sucht Tempo und Beat (Verfahren aus dem Taschen-DJ, dort erprobt): Tiefen → Hüllkurve → Anstiege → Autokorrelation
 * (70–180 BPM), Feinsuche, dann die Phase. [mono] 48 kHz, beginnt bei Frame [ab] des Stücks.
 */
/** Tempo ist bekannt: genau nachmessen und die Lage der Schläge finden. 0 = hier nicht deutlich genug, um darauf zu mischen. */
fun schlaege(mono: ShortArray, frames: Int, ab: Long, bpm: Float): Raster { for (band in 0..2) analysieren(mono, frames, ab, band, bpm).let { if (it.bpm > 0) return it }; return Raster(0f, 0.0) }
fun analysieren(mono: ShortArray, frames: Int, ab: Long): Raster {
    // Bassdrum im Tiefen zuerst; liegt dort eine Fläche oder ein Dauerbass drüber, helfen die ganz tiefen oder die hellen Schläge
    for (band in 0..2) analysieren(mono, frames, ab, band).let { if (it.bpm > 0) return it }
    return Raster(0f, 0.0)
}

private fun analysieren(mono: ShortArray, frames: Int, ab: Long, band: Int, bekannt: Float = 0f): Raster {
    val keins = Raster(0f, 0.0)
    if (frames < RATE * 6) return keins
    val n = frames / SCHRITT
    val huelle = FloatArray(n)
    val a = (1 - exp(-2 * PI * (when (band) { 0 -> 150.0; 1 -> 70.0; else -> 2500.0 }) / RATE)).toFloat()
    var lp1 = 0f; var lp2 = 0f; var lp3 = 0f; var lp4 = 0f
    for (j in 0 until n) {
        var s = 0f
        for (i in 0 until SCHRITT) { val x = mono[j * SCHRITT + i] / 32768f; lp1 += a * (x - lp1); lp2 += a * (lp1 - lp2)
            s += when (band) { 0 -> abs(lp2); 1 -> { lp3 += a * (lp2 - lp3); lp4 += a * (lp3 - lp4); abs(lp4) }; else -> { val h1 = x - lp1; lp3 += a * (h1 - lp3); abs(h1 - lp3) } } }
        huelle[j] = s / SCHRITT
    }
    val g = (1 - exp(-2 * PI * 25.0 / HUELLE_HZ)).toFloat()
    var gl = huelle[0]
    for (j in 0 until n) { gl += g * (huelle[j] - gl); huelle[j] = gl }
    var lauteste = 0f; for (v in huelle) if (v > lauteste) lauteste = v
    if (lauteste < 1e-4f) return keins
    val boden = lauteste * 1e-3f
    val anstieg = FloatArray(n)
    for (j in 1 until n) anstieg[j] = max(0f, ln((huelle[j] + boden) / (huelle[j - 1] + boden)))
    var summe = 0.0; for (v in anstieg) summe += v
    if (summe / n < 1e-6) return keins
    val mittel = (summe / n).toFloat()
    val o = FloatArray(n) { anstieg[it] - mittel }
    fun korr(lag: Int): Double { var s = 0.0; for (j in 0 until n - lag) s += o[j] * o[j + lag]; return s / (n - lag) }
    val lagMin = if (bekannt > 0) (60.0 * HUELLE_HZ / bekannt * 0.993).toInt() else (60.0 * HUELLE_HZ / 180).toInt()
    val lagMax = if (bekannt > 0) (60.0 * HUELLE_HZ / bekannt * 1.007).toInt() + 1 else (60.0 * HUELLE_HZ / 70).toInt() + 1
    if (lagMax * 4 >= n) return keins
    val werte = DoubleArray(lagMax + 2)
    for (lag in lagMin..lagMax + 1) werte[lag] = korr(lag)
    var bester = lagMin
    for (lag in lagMin..lagMax) if (werte[lag] > werte[bester]) bester = lag
    val halb = (bester / 2.0).roundToInt()
    if (bekannt <= 0 && halb >= lagMin + 2) {
        var h = halb
        for (k in halb - 2..halb + 2) if (werte[k] > werte[h]) h = k
        if (werte[h] >= (if (60.0 * HUELLE_HZ / bester < 90) 0.6 else 0.9) * werte[bester]) bester = h       // unter 90 BPM ist es oft das halbe Tempo
    }
    val sortiert = (lagMin..lagMax).map { werte[it] }.sorted()
    val null0 = korr(0)
    if (null0 <= 0 || bekannt > 0 && werte[bester] / null0 < 0.08 || bekannt <= 0 && (werte[bester] - sortiert[sortiert.size / 2]) / null0 < 0.15) return keins
    var periode = bester.toDouble(); var guete = -1.0
    var p = bester - 1.0
    while (p <= bester + 1.0) { val q = kamm(o, p); if (q > guete) { guete = q; periode = p }; p += 0.02 }
    val stellen = periode.toInt() + 1
    val falte = DoubleArray(stellen)
    var k = 0
    while ((k + 1) * periode + stellen < n) { val b = (k * periode); for (ph in 0 until stellen) falte[ph] += anstieg[(b + ph).toInt()]; k++ }
    var phase = 0
    for (ph in 0 until stellen) if (falte[ph] > falte[phase]) phase = ph
    var amBeat = 0.0
    for (d in -4..8) amBeat += falte[(phase + d + stellen) % stellen]
    if (k == 0 || amBeat / k < 0.8) return keins
    return Raster((60.0 * HUELLE_HZ / periode).toFloat(), ab.toDouble() / RATE + max(0.0, phase - 0.5) / HUELLE_HZ)
}

private fun kamm(o: FloatArray, periode: Double): Double {
    var s = 0.0
    for (m in 1..8) {
        val lag = m * periode; val l0 = lag.toInt(); val fr = (lag - l0).toFloat()
        if (l0 + 1 >= o.size) break
        var t = 0.0
        for (j in 0 until o.size - l0 - 1) t += o[j] * (o[j + l0] * (1 - fr) + o[j + l0 + 1] * fr)
        s += t / (o.size - l0)
    }
    return s
}

private val NOTEN = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
private val DUR = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
private val MOLL = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)

/** Tonart wie „Am“ oder „F#“ (Chroma + Krumhansl-Profile), leer = nicht erkennbar. */
fun tonart(mono: ShortArray, frames: Int): String = tonart(chroma(mono, frames))

/** Wie stark jeder der zwölf Töne vorkommt; null = zu kurz oder nichts Tonales. */
fun chroma(mono: ShortArray, frames: Int): DoubleArray? {
    val teiler = 8; val fein = 8192                               // 6 kHz, 0,73 Hz je Linie
    val m = frames / teiler
    if (m < fein) return null
    val x = FloatArray(m)
    val a = (1 - exp(-2 * PI * 1900.0 / RATE)).toFloat()
    var l1 = 0f; var l2 = 0f; var l3 = 0f
    for (i in 0 until m * teiler) { val s = mono[i] / 32768f; l1 += a * (s - l1); l2 += a * (l1 - l2); l3 += a * (l2 - l3); if (i % teiler == 0) x[i / teiler] = l3 }
    val hz = RATE.toDouble() / teiler / fein
    val zu = IntArray(fein / 2) { b -> val f = b * hz; if (f < 65 || f > 1600) -1 else ((12 * ln(f / 440.0) / ln(2.0)).roundToInt() + 57 + 120) % 12 }
    val chroma = DoubleArray(12)
    val re = DoubleArray(fein); val im = DoubleArray(fein)
    var ab = 0
    while (ab + fein <= m) {
        for (i in 0 until fein) { re[i] = x[ab + i] * (0.5 - 0.5 * cos(2 * PI * i / fein)); im[i] = 0.0 }
        fft(re, im)
        val c = DoubleArray(12)
        for (b in 1 until fein / 2 - 1) { val t = zu[b]; if (t < 0) continue
            val e = re[b] * re[b] + im[b] * im[b]
            val ev = re[b - 1] * re[b - 1] + im[b - 1] * im[b - 1]; val en = re[b + 1] * re[b + 1] + im[b + 1] * im[b + 1]
            if (e > ev && e > en) c[t] += sqrt(e)                  // nur echte Spitzen, Rauschen und Trommeln stören weniger
        }
        val s = c.sum(); if (s > 1e-3) for (t in 0..11) chroma[t] += c[t] / s
        ab += fein / 2
    }
    return if (chroma.sum() < 1e-9) null else chroma
}
private fun gleich(chroma: DoubleArray, profil: DoubleArray, grund: Int): Double {
    val mc = chroma.average(); val mp = profil.average(); var z = 0.0; var n1 = 0.0; var n2 = 0.0
    for (i in 0..11) { val u = chroma[(i + grund) % 12] - mc; val v = profil[i] - mp; z += u * v; n1 += u * u; n2 += v * v }
    return if (n1 <= 0) 0.0 else z / sqrt(n1 * n2)
}
/** Wie gut das Stück zu irgendeiner Dur- und zu irgendeiner Moll-Tonart passt. */
fun durMoll(chroma: DoubleArray): Pair<Double, Double> = Pair((0..11).maxOf { gleich(chroma, DUR, it) }, (0..11).maxOf { gleich(chroma, MOLL, it) })
private fun tonart(chroma: DoubleArray?): String {
    if (chroma == null) return ""
    var best = ""; var wert = 0.45
    for (t in 0..11) {
        gleich(chroma, DUR, t).let { if (it > wert) { wert = it; best = NOTEN[t] } }
        gleich(chroma, MOLL, t).let { if (it > wert) { wert = it; best = NOTEN[t] + "m" } }
    }
    return best
}

fun fft(re: DoubleArray, im: DoubleArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) { var b = n shr 1; while (j and b != 0) { j = j xor b; b = b shr 1 }; j = j xor b
        if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t } }
    var len = 2
    while (len <= n) {
        val w = -2 * PI / len; val wr = cos(w); val wi = sin(w); val h = len / 2
        var i = 0
        while (i < n) {
            var cr = 1.0; var ci = 0.0
            for (k in i until i + h) {
                val xr = re[k + h] * cr - im[k + h] * ci; val xi = re[k + h] * ci + im[k + h] * cr
                re[k + h] = re[k] - xr; im[k + h] = im[k] - xi; re[k] += xr; im[k] += xi
                val t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t
            }
            i += len
        }
        len = len shl 1
    }
}

/** Camelot-Zahl („8A“) zu einer Tonart, leer = unbekannt. */
fun camelot(t: String): String {
    val moll = t.endsWith("m"); val i = NOTEN.indexOf(t.removeSuffix("m")); if (i < 0) return ""
    val dur = if (moll) (i + 3) % 12 else i                        // Paralleltonart
    return "${((dur * 7 + 7) % 12) + 1}${if (moll) "A" else "B"}"
}

/** Deutsch geschrieben: „A-Moll“, „Fis-Dur“, „B-Dur“. */
fun tonartText(t: String): String {
    if (t.isEmpty()) return ""
    val n = mapOf("C" to "C", "C#" to "Cis", "D" to "D", "D#" to "Es", "E" to "E", "F" to "F", "F#" to "Fis", "G" to "G", "G#" to "Gis", "A" to "A", "A#" to "B", "B" to "H")[t.removeSuffix("m")] ?: return t
    return n + if (t.endsWith("m")) "-Moll" else "-Dur"
}

/** Passen zwei Tonarten zusammen? 0 = gleich, 1 = Nachbar im Quintenzirkel, 9 = nicht/unbekannt. */
fun tonAbstand(a: String, b: String): Int {
    val x = camelot(a); val y = camelot(b); if (x.isEmpty() || y.isEmpty()) return 9
    if (x == y) return 0
    val zx = x.dropLast(1).toInt(); val zy = y.dropLast(1).toInt(); val d = min((zx - zy + 12) % 12, (zy - zx + 12) % 12)
    return if (x.last() == y.last()) (if (d <= 1) 1 else 9) else (if (d == 0) 1 else 9)
}

enum class BlendArt(val text: String) { AUS("Lückenlos"), FEST("Feste Zeit"), KLUG("Klug") }

data class BlendWunsch(val art: BlendArt, val sekunden: Int, val albumLassen: Boolean = true, val tempoZiehen: Boolean = true)

/**
 * Plant den Übergang. Ohne Angaben ([a]/[b] = null) wird nach der Uhr geblendet ([dauerA] = Länge des laufenden Stücks in ms).
 * „Klug“ schaut, wie das alte Stück endet und wie das neue beginnt: ausklingende Enden laufen unter dem Neuen aus, lange
 * Intros werden untergelegt, zwei Stücke mit ähnlichem Tempo treffen sich auf dem Beat (mit Bass-Tausch), harte Enden kurz.
 */
fun planen(w: BlendWunsch, a: Angaben?, b: Angaben?, dauerA: Long, gleichesAlbumInFolge: Boolean): Plan? {
    fun f(ms: Number) = ms.toLong() * RATE / 1000
    val endeA = (if (a != null && a.ende > 0) a.ende else dauerA.toInt())
    val startB = b?.anfang ?: 0
    if (endeA <= 0) return null
    if (w.art == BlendArt.AUS) return Plan(0, 0, grund = "lückenlos")
    val lautBisZuletzt = a == null || a.ausklang < 1500 && a.dauer - a.ende < 400
    if (gleichesAlbumInFolge && w.albumLassen && lautBisZuletzt) return Plan(0, 0, grund = "Album am Stück")
    val maxMs = min(w.sekunden * 1000, endeA * 2 / 5)
    if (maxMs < 300) return Plan(0, 0, grund = "zu kurz")
    if (w.art == BlendArt.FEST || a == null || b == null) return Plan(f(endeA - maxMs), f(maxMs).toInt(), f(startB), grund = "fest")

    // beide haben einen Beat und fast das gleiche Tempo → auf dem Beat zusammenführen
    val ba = a.bpmHinten; var bb = b.bpmVorn
    if (ba > 0 && bb > 0) { if (bb * 1.8 < ba) bb *= 2 else if (bb > ba * 1.8) bb /= 2 }
    val ratio = if (ba > 0 && bb > 0) ba.toDouble() / bb else 0.0
    val nah = ratio > 0 && abs(ratio - 1) < (if (w.tempoZiehen) 0.045 else 0.006)
    if (nah && a.ausklang < maxMs && b.einklang < 20000) {
        val beatMs = 60000.0 / ba
        var beats = (maxMs / beatMs).toInt(); beats = when { beats >= 32 -> 32; beats >= 16 -> 16; beats >= 8 -> 8; else -> max(2, beats) }
        val lang = beats * beatMs
        // letzter Beat, bei dem die Blende noch vor dem Ausklang fertig wird
        val spaet = a.ende - a.ausklang * 0.5 - lang
        val startA = a.beatHinten + floor((spaet - a.beatHinten) / beatMs) * beatMs
        val beatB = 60000.0 / b.bpmVorn
        val ersterB = b.beatVorn - floor((b.beatVorn - b.anfang + 30) / beatB) * beatB       // erster Beat nach dem Anfang
        if (startA > 0) return Plan(f(startA), f(lang).toInt(), max(0L, f(ersterB)), if (w.tempoZiehen) ratio else 1.0, bassTausch = true, grund = "auf dem Beat, $beats Schläge")
    }
    if (a.ausklang >= 2500) {                                      // blendet selbst aus: Neues kommt unter dem Ausklang hoch
        val lang = a.ausklang.coerceIn(2000, max(2000, maxMs))
        return Plan(f(a.ende - lang), f(lang).toInt(), f(startB), aKlingtSelbst = true, grund = "klingt aus")
    }
    if (b.einklang >= 2500) {                                      // langes, leises Intro: früh darunterlegen
        val lang = b.einklang.coerceIn(2000, max(2000, maxMs))
        return Plan(f(a.ende - lang), f(lang).toInt(), f(startB), aKlingtSelbst = true, grund = "Intro daruntergelegt")
    }
    val lang = max(1200, maxMs * 6 / 10)
    return Plan(f(a.ende - lang), f(lang).toInt(), f(startB), bassTausch = true, grund = "kurz und rund")
}

/**
 * Plant das Umschalten von Hand, während [a] an der Stelle [hierMs] läuft: kürzer als am Titelende, aber passend zu beiden.
 * Ähnliches Tempo → auf dem nächsten Schlag mit Bass-Tausch; ruhiges Intro → das alte bleibt länger stehen; Tempi, die sich
 * beißen → kurz; sonst weich. [vonVorn] = das neue beginnt an seinem Anfang (nicht an einer gemerkten Stelle).
 */
fun planenUmschalten(w: BlendWunsch, a: Angaben?, b: Angaben?, hierMs: Long, startB: Long, vonVorn: Boolean): Plan {
    fun f(ms: Number) = (ms.toDouble() * RATE / 1000).toInt()
    val grenze = w.sekunden * 1000
    if (a == null || b == null) return Plan(0, f(min(2500, grenze)), startB, bassTausch = true, grund = "weich")
    val hinten = a.bpmHinten > 0 && hierMs > a.dauer / 2 || a.bpmVorn <= 0
    val ba = if (hinten) a.bpmHinten else a.bpmVorn; val schlagA = if (hinten) a.beatHinten else a.beatVorn
    var bb = b.bpmVorn
    if (ba > 0 && bb > 0) { if (bb * 1.8 < ba) bb *= 2 else if (bb > ba * 1.8) bb /= 2 }
    val ratio = if (ba > 0 && bb > 0) ba.toDouble() / bb else 0.0
    if (vonVorn && ratio > 0 && abs(ratio - 1) < (if (w.tempoZiehen) 0.045 else 0.006) && b.einklang < 2500) {
        val beatMs = 60000.0 / ba; val beats = if (8 * beatMs <= grenze) 8 else 4
        val zieh = if (w.tempoZiehen) ratio else 1.0
        // das neue ist schon ab [startB] geöffnet: so versetzt beginnen, dass sein erster Schlag auf einen des alten fällt
        val beatB = 60000.0 / b.bpmVorn; val abB = startB * 1000.0 / RATE; val bisSchlag = b.beatVorn - abB - floor((b.beatVorn - abB) / beatB) * beatB
        return Plan(((schlagA - bisSchlag / zieh) * RATE / 1000).toLong(), f(beats * beatMs), startB, zieh, bassTausch = true, grund = "auf dem Beat, $beats Schläge", takt = beatMs * RATE / 1000)
    }
    if (vonVorn && b.einklang >= 2500) return Plan(0, f(min(4500, max(3000, grenze))), startB, aKlingtSelbst = true, grund = "ruhiges Intro")
    if (ratio > 0) return Plan(0, f(min(1800, grenze)), startB, bassTausch = true, grund = "kurz")
    return Plan(0, f(min(3000, grenze)), startB, bassTausch = true, grund = "weich")
}
