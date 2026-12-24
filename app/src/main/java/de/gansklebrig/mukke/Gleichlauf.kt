package de.gansklebrig.mukke

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Alles, was mehrere Lautsprecher zusammenhält – reine Rechnung ohne Android, damit es sich prüfen lässt:
 * die Uhr des Netz-Stroms, der verzögerte Nebenweg für Handy/Bluetooth, der Testton und seine Auswertung.
 */

/**
 * Die eine Uhr des Stroms zur Anlage. Gesendet wird immer genau [VORLAUF] ms vor dieser Uhr, auch über Pausen und
 * Titelwechsel hinweg. Finge das Zählen jedes Mal neu an, bekäme die Anlage jedes Mal einen Schwall extra und hinge
 * nach jedem Titelwechsel weiter hinterher.
 */
class NetzUhr {
    companion object { const val VORLAUF = 900L }
    /** System-Zeit (ns), zu der Frame 0 „dran“ war; 0 = läuft noch nicht. */
    @Volatile var start = 0L; private set
    @Volatile var steht = false; private set
    @Volatile var gesamt = 0L; private set
    private var pause = 0L
    val laeuft: Boolean get() = start != 0L
    fun beginnen(jetzt: Long) { if (start == 0L) start = jetzt - gesamt * 1_000_000_000L / RATE }
    fun geben(n: Int) { gesamt += n }
    /** So viele ms ist mehr als nötig gesendet (negativ: es fehlt etwas). */
    fun vorausMs(jetzt: Long): Long {
        val v = gesamt * 1000 / RATE - (jetzt - start) / 1_000_000 - VORLAUF
        if (v < -5000) { start = jetzt - gesamt * 1_000_000_000L / RATE + VORLAUF * 1_000_000; return 0 }          // der Faden stand lange still: nicht alles nachschieben
        return v
    }
    fun anhalten(jetzt: Long) { if (!steht && start != 0L) { pause = jetzt; steht = true } }
    fun weiter(jetzt: Long) { if (steht) { start += jetzt - pause; steht = false } }
    /** Welcher Frame zur System-Zeit [nano] dran ist. */
    fun frame(nano: Long): Double = (nano - start) * (RATE / 1e9)
}

/**
 * Merkt sich die letzten Sekunden des Stroms und gibt sie verzögert für den zweiten Weg (Handy, Kopfhörer, Bluetooth) aus.
 * Kleine Abweichungen der Uhren gleicht er unhörbar aus (höchstens 0,1 % schneller oder langsamer), große mit einer kurzen Blende.
 */
class Nebenweg(@Volatile private var geschrieben: Long) {
    private val laenge = RATE * 14
    private val ring = FloatArray(laenge * 2)
    private val anfang = geschrieben
    private var stelle = -1.0; private var glatt = 0.0; private var daneben = 0
    @Volatile private var sofort = false
    fun schreiben(b: FloatArray, n: Int) { val g = geschrieben; for (i in 0 until n) { val z = ((g + i) % laenge).toInt() * 2; ring[z] = b[2 * i]; ring[z + 1] = b[2 * i + 1] }; geschrieben = g + n }
    /** Der Regler wurde bewegt: gleich an die neue Stelle, nicht langsam hinziehen. */
    fun springen() { sofort = true }
    private fun da(p: Double, n: Int) = p >= anfang && p >= geschrieben - laenge + RATE / 2 && p + n + 2 < geschrieben
    private fun wert(p: Double, k: Int): Float { val g = floor(p).toLong(); val f = (p - g).toFloat(); val a = ring[(g % laenge).toInt() * 2 + k]; return a + (ring[((g + 1) % laenge).toInt() * 2 + k] - a) * f }
    /** Füllt [aus] mit [n] Frames; [soll] ist der Frame des Stroms, der mit dem ersten davon zu hören sein soll. */
    fun lesen(aus: FloatArray, n: Int, soll: Double) {
        if (!da(soll, n)) { java.util.Arrays.fill(aus, 0, n * 2, 0f); stelle = -1.0; return }
        val fehler = soll - stelle
        if (abs(fehler) > RATE * 0.03) daneben++ else daneben = 0
        if (stelle < 0 || sofort || daneben >= 5 || !da(stelle, n + 8)) {
            val alt = stelle; val blende = if (alt >= 0 && da(alt, n)) minOf(n, 480) else 0
            for (i in 0 until n) { val g = if (i < blende) i / blende.toFloat() else 1f; val ein = if (alt < 0 && i < 480) i / 480f else 1f
                for (k in 0..1) aus[2 * i + k] = wert(soll + i, k) * g * ein + (if (g < 1f) wert(alt + i, k) * (1 - g) else 0f) }
            stelle = soll + n; glatt = 0.0; daneben = 0; sofort = false; return
        }
        glatt += (fehler - glatt) * 0.02
        val schritt = 1.0 + (glatt / (3.0 * RATE)).coerceIn(-0.001, 0.001)
        for (i in 0 until n) { val p = stelle + i * schritt; aus[2 * i] = wert(p, 0); aus[2 * i + 1] = wert(p, 1) }
        stelle += n * schritt
    }
}

/**
 * Testton: kurze Zwitscher-Töne in festem Takt. Die beiden Wege bekommen verschiedene (aufwärts und abwärts), damit das
 * Mikrofon sie auseinanderhält, auch wenn sie gleichzeitig ankommen.
 */
object Testton {
    const val LAENGE = 5760
    /** Beide Wege verschieden, alle sechs Sekunden: eindeutig bis drei Sekunden Unterschied. */
    const val TAKT_ZWEI = RATE * 6
    /** Gekoppelte Anlagen: beide spielen dasselbe, alle zwei Sekunden. */
    const val TAKT_GRUPPE = RATE * 2
    private fun ton(von: Double, bis: Double) = FloatArray(LAENGE) { i -> val t = i / RATE.toDouble(); val d = LAENGE / RATE.toDouble(); ((0.5 - 0.5 * cos(2 * PI * i / LAENGE)) * sin(2 * PI * (von * t + (bis - von) * t * t / (2 * d)))).toFloat() }
    val AUF = ton(800.0, 6000.0); val AB = ton(6000.0, 800.0)
    fun fuellen(b: FloatArray, n: Int, ab: Long, takt: Int, ton: FloatArray) { for (i in 0 until n) { val p = ((ab + i) % takt).toInt(); val v = if (p < LAENGE) ton[p] * 0.4f else 0f; b[2 * i] = v; b[2 * i + 1] = v } }
}

/** Findet Testtöne in dem, was das Mikrofon hört. Zeiten in Frames (48 000 je Sekunde), gezählt nach der System-Uhr. */
class Messung(private val takt: Int, private val toene: List<FloatArray>) {
    private val n = 65536; private val nutz = n - Testton.LAENGE
    private val puffer = FloatArray(n); private var voll = 0; private var ersteZeit = 0.0
    private val spektren = toene.map { t -> val re = DoubleArray(n); val im = DoubleArray(n); for (i in t.indices) re[i] = t[i].toDouble(); fft(re, im); Pair(re, im) }
    private val norm = toene.map { t -> sqrt(t.sumOf { (it * it).toDouble() }) }
    private val treffer = toene.map { ArrayList<Double>() }
    /** Wie viele Töne je Weg zusammenpassen. */
    fun anzahl(i: Int): Int = synchronized(this) { haufen(treffer[i]).size }
    @Volatile var pegel = 0f; private set

    /** [zeit] = Zeitpunkt des ersten Samples von [x]. */
    fun dazu(x: FloatArray, m: Int, zeit: Double) {
        var i = 0
        while (i < m) { if (voll == 0) ersteZeit = zeit + i; val k = minOf(m - i, n - voll); System.arraycopy(x, i, puffer, voll, k); voll += k; i += k
            if (voll == n) { val t = zeit + i - n; suchen(if (abs(t - ersteZeit) < RATE) t else ersteZeit); System.arraycopy(puffer, nutz, puffer, 0, n - nutz); voll = n - nutz; ersteZeit = t + nutz } }
    }
    private fun suchen(zeit: Double) {
        val re = DoubleArray(n) { puffer[it].toDouble() }; val im = DoubleArray(n); var s = 0.0; for (v in puffer) s += v * v; pegel = sqrt(s / n).toFloat(); fft(re, im)
        val summe = DoubleArray(n + 1); for (i in 0 until n) summe[i + 1] = summe[i] + puffer[i] * puffer[i]
        for ((j, sp) in spektren.withIndex()) {
            // Vergleich mit dem Muster über den ganzen Block; zurück geht es mit derselben Rechnung auf dem gespiegelten Ergebnis
            val a = DoubleArray(n); val b = DoubleArray(n)
            for (i in 0 until n) { val x = re[i] * sp.first[i] + im[i] * sp.second[i]; val y = im[i] * sp.first[i] - re[i] * sp.second[i]; a[i] = x; b[i] = -y }
            fft(a, b)
            fun guete(i: Int) = abs(a[i]) / n / (norm[j] * sqrt(summe[i + Testton.LAENGE] - summe[i] + 1e-9))
            var best = 0; for (i in 0 until nutz) if (abs(a[i]) > abs(a[best])) best = i
            if (guete(best) < 0.13) continue
            // der direkte Weg kommt zuerst; ein Echo kann lauter sein
            var erst = best; for (i in maxOf(0, best - RATE * 6 / 1000)..best) if (abs(a[i]) > abs(a[best]) * 0.6) { erst = i; break }
            var spitze = erst; for (i in erst..minOf(best, erst + 12)) if (abs(a[i]) > abs(a[spitze])) spitze = i
            val t = zeit + spitze
            synchronized(this) { if (treffer[j].isEmpty() || abs(t - treffer[j].last()) > RATE / 5) treffer[j] += t }
        }
    }
    private fun rund(d: Double): Double { var x = d % takt; if (x > takt / 2) x -= takt; if (x < -takt / 2) x += takt; return x }
    /** Die größte Gruppe von Treffern, die im Takt auf dieselbe Stelle fallen (±3 ms). */
    private fun haufen(l: List<Double>): List<Double> { var b = emptyList<Double>(); for (m in l) { val h = l.filter { abs(rund(it - m)) < RATE * 0.003 }; if (h.size > b.size) b = h }; return b }
    /** Lage im Takt, sobald drei Töne übereinstimmen. */
    fun lage(i: Int): Double? = synchronized(this) { val h = haufen(treffer[i]); if (h.size < 3) null else { val r = h[0]; r % takt + h.map { rund(it - r) }.sorted()[h.size / 2] } }
    /** Um so viele ms ist [b] später zu hören als [a]. */
    fun spaeterMs(a: Double, b: Double): Double = rund(b - a) * 1000 / RATE
}
