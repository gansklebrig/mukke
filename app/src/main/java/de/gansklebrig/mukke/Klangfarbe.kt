package de.gansklebrig.mukke

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Wie ein Stück klingt, in 16 Zahlen: Verteilung von tief bis hell, Fläche oder Schläge, Druck im Bass, wie bewegt, Dur oder Moll.
 * Gemessen an Proben aus dem ganzen Stück ([Analyse]), bei kurzen an der Mitte. Reine Rechnung ohne Android. Die Bedeutung der Stellen nie ändern, nur bei neuer Fassung neu messen.
 */
object Klangfarbe {
    const val N = 16
    /** Zu kurz oder still: nachgesehen, aber nichts zu messen. */
    val NICHTS = ByteArray(1)
    private val GRENZEN = doubleArrayOf(30.0, 80.0, 160.0, 400.0, 1000.0, 2500.0, 5000.0, 9000.0, 15000.0)
    private const val B = 8
    const val TONAL = 8; const val ANSCHLAG = 9; const val SCHLAG = 10; const val ZITTERN = 11; const val PUMPEN = 12; const val BOGEN = 13; const val DUR = 14; const val AKKORDE = 15
    /** Wie viel jede Stelle zählt: Klangverteilung und Bewegung etwa gleich viel, dazu die Stimmung. */
    private val GEWICHT = floatArrayOf(0.35f, 0.35f, 0.35f, 0.35f, 0.4f, 0.4f, 0.4f, 0.3f, 0.7f, 0.8f, 0.7f, 0.5f, 0.6f, 0.2f, 0.5f, 0.3f)
    /** Übliche Streuung, solange die Sammlung zu klein ist, um sie selbst zu messen. */
    private val STREUUNG = floatArrayOf(14f, 11f, 10f, 10f, 11f, 12f, 15f, 20f, 14f, 24f, 18f, 14f, 22f, 12f, 22f, 16f)

    fun messen(mono: ShortArray, frames: Int, chroma: DoubleArray?): ByteArray {
        val fenster = 2048; val sprung = 1024; if (frames < RATE * 8) return NICHTS
        val anz = (frames - fenster) / sprung; val re = DoubleArray(fenster); val im = DoubleArray(fenster); val fen = DoubleArray(fenster) { 0.5 - 0.5 * cos(2 * PI * it / fenster) }
        val band = IntArray(fenster / 2) { val f = it * RATE.toDouble() / fenster; GRENZEN.indexOfLast { g -> f >= g }.let { b -> if (b >= B) -1 else b } }
        val summe = DoubleArray(B); val vor = DoubleArray(B); val fluss = FloatArray(anz); val pegel = FloatArray(anz); val bass = FloatArray(anz); var flach = 0.0; var flachN = 0
        for (j in 0 until anz) {
            for (i in 0 until fenster) { re[i] = mono[j * sprung + i] / 32768.0 * fen[i]; im[i] = 0.0 }
            fft(re, im); val e = DoubleArray(B); var lg = 0.0; var li = 0.0; var c = 0
            for (k in 1 until fenster / 2) { val b = band[k]; if (b < 0) continue; val p = re[k] * re[k] + im[k] * im[k]; e[b] += p; if (b in 2..6) { lg += ln(p + 1e-9); li += p + 1e-9; c++ } }
            var fl = 0.0; for (b in 0 until B) { summe[b] += e[b]; val l = ln(1 + e[b] * 200); if (j > 0) fl += max(0.0, l - vor[b]); vor[b] = l }
            fluss[j] = (fl / B).toFloat(); val ganz = e.sum(); pegel[j] = (10 * log10(ganz + 1e-6)).toFloat(); bass[j] = (10 * log10(e[0] + e[1] + 1e-6)).toFloat()
            if (ganz > 1e-3 && c > 0) { flach += 10 * (lg / c - ln(li / c)) / ln(10.0); flachN++ }
        }
        if (summe.sum() / anz < 1e-3 || flachN < anz / 4) return NICHTS
        val db = DoubleArray(B) { 10 * log10(summe[it] / anz + 1e-7) }; val mitte = db.average(); val o = FloatArray(N)
        for (b in 0 until B) o[b] = ((db[b] - mitte) * 2).toFloat()
        o[TONAL] = (flach / flachN * 2.5 + 50).toFloat()
        // Anschläge: Spitzen, die deutlich über ihrer Umgebung liegen
        var an = 0; var hoehe = 0f; var letzter = -9
        for (j in 2 until anz - 2) { val v = fluss[j]; if (v < 0.06f || v < fluss[j - 1] || v < fluss[j + 1] || j - letzter < 3) continue; var s = 0f; var n = 0; for (k in max(0, j - 12)..min(anz - 1, j + 12)) { s += fluss[k]; n++ }; if (v > s / n * 1.5f + 0.03f) { an++; hoehe += v; letzter = j } }
        o[ANSCHLAG] = an * RATE.toFloat() / sprung / anz * 12 - 40; o[SCHLAG] = (if (an > 0) hoehe / an else 0f) * min(1f, an / 30f) * 40 - 40
        o[ZITTERN] = unruhe(pegel) * 12 - 40; o[PUMPEN] = unruhe(bass) * 8 - 40
        val lang = FloatArray(max(1, anz / 140)) { a -> var s = 0f; for (k in a * 140 until min(anz, a * 140 + 140)) s += pegel[k]; s / 140 }; o[BOGEN] = streuung(lang) * 12 - 40
        if (chroma != null) { val (d, m) = durMoll(chroma); o[DUR] = ((d - m) * 160).toFloat(); val s = chroma.sum(); val h = chroma.sumOf { val p = it / s; if (p > 0) -p * ln(p) else 0.0 } / ln(12.0); o[AKKORDE] = ((h - 0.8) * 400).toFloat() }
        return ByteArray(N) { o[it].coerceIn(-127f, 127f).toInt().toByte() }
    }
    private fun streuung(x: FloatArray): Float { val m = x.average(); return sqrt(x.sumOf { (it - m) * (it - m) } / max(1, x.size)).toFloat() }
    /** Mittlerer Sprung zwischen kurz aufeinanderfolgenden Fenstern, in dB. */
    private fun unruhe(x: FloatArray): Float { var s = 0f; for (i in 4 until x.size) s += min(20f, abs(x[i] - x[i - 4])); return s / max(1, x.size - 4) }

    /** Maßstab der Sammlung: Was hier weit auseinanderliegt, zählt nicht mehr als das, worin sich alles ähnelt. */
    class Mass(alle: List<ByteArray>) {
        private val f = FloatArray(N); val mitte = FloatArray(N)
        init { val g = alle.filter { it.size == N }; val teil = sqrt(2 * GEWICHT.sum())
            for (i in 0 until N) { val w = FloatArray(g.size) { g[it][i].toFloat() }.also { it.sort() }; var s = STREUUNG[i]; if (w.size >= 40) { mitte[i] = w[w.size / 2]; s = max(s * 0.5f, (w[w.size * 84 / 100] - w[w.size * 16 / 100]) / 2) }; f[i] = sqrt(GEWICHT[i]) / s / teil } }
        /** Vergleichbar gemacht: Zwei beliebige Stücke der Sammlung liegen im Schnitt etwa 1 auseinander. */
        fun ort(k: ByteArray?): FloatArray? = if (k == null || k.size != N) null else FloatArray(N) { k[it] * f[it] }
    }
    fun abstand(a: FloatArray, b: FloatArray): Float { var s = 0f; for (i in 0 until N) { val d = a[i] - b[i]; s += d * d }; return sqrt(s) }
    /** 1 = klingt gleich, 0 = ganz anders. */
    fun naehe(a: FloatArray, b: FloatArray): Float { val d = abstand(a, b) / 0.75f; return exp(-d * d) }
    /** Größer = heller, kleiner = dunkler. */
    fun hell(k: ByteArray) = (k[4] + k[5] + k[6] - k[0] - k[1] - k[2]) / 3f
    /** Größer = mehr los: Anschläge, Druck, Bewegung im Bass. */
    fun kraft(k: ByteArray) = (k[ANSCHLAG] + k[SCHLAG] + k[PUMPEN]) / 3f
}
