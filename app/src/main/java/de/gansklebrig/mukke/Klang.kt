package de.gansklebrig.mukke

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Der Ton-Kern: Umrechnen auf 48 kHz, Puffer, zwei Stimmen, Überblenden, Begrenzer.
 * Alles Stereo, Float, verschachtelt (L R L R …). Ohne Android – darum hier am Rechner prüfbar.
 */

const val RATE = 48000

/** Liefert fertige 48-kHz-Frames. */
interface PcmStrom {
    /** Kopiert bis zu [frames] Frames nach [ziel] ab Frame [ab]. 0 = gerade nichts da. */
    fun lies(ziel: FloatArray, ab: Int, frames: Int): Int
    /** Alles gelesen und es kommt nichts mehr. */
    val fertig: Boolean
    /** Frames, die sofort lesbar sind. */
    val bereit: Int
    /** Gesamtlänge ab Stückanfang, sobald der Dekoder das Ende gesehen hat (sonst -1). */
    val gesamt: Long
}

/** Ringpuffer zwischen Dekoder-Faden (schreibt) und Ton-Faden (liest). */
class RingStrom(kapazitaet: Int) : PcmStrom {
    private val puffer = FloatArray(kapazitaet * 2)
    private val kap = kapazitaet
    private var lesen = 0
    private var gefuellt = 0
    private var ende = false
    private var zu = false
    private val riegel = Object()
    @Volatile override var gesamt = -1L; private set

    override val bereit: Int get() = synchronized(riegel) { gefuellt }
    override val fertig: Boolean get() = synchronized(riegel) { ende && gefuellt == 0 }
    val endeGesehen: Boolean get() = synchronized(riegel) { ende }

    /** Blockiert, bis Platz ist. false = geschlossen. */
    fun schreiben(quelle: FloatArray, frames: Int): Boolean {
        var ab = 0
        while (ab < frames) synchronized(riegel) {
            while (gefuellt == kap && !zu) riegel.wait(200)
            if (zu) return false
            val n = min(frames - ab, kap - gefuellt)
            var ziel = (lesen + gefuellt) % kap
            val erst = min(n, kap - ziel)
            System.arraycopy(quelle, ab * 2, puffer, ziel * 2, erst * 2)
            if (n > erst) { ziel = 0; System.arraycopy(quelle, (ab + erst) * 2, puffer, 0, (n - erst) * 2) }
            gefuellt += n; ab += n
        }
        return true
    }

    fun beenden(gesamtFrames: Long) = synchronized(riegel) { ende = true; gesamt = gesamtFrames }
    fun schliessen() = synchronized(riegel) { zu = true; riegel.notifyAll() }

    override fun lies(ziel: FloatArray, ab: Int, frames: Int): Int = synchronized(riegel) {
        val n = min(frames, gefuellt)
        val erst = min(n, kap - lesen)
        System.arraycopy(puffer, lesen * 2, ziel, ab * 2, erst * 2)
        if (n > erst) System.arraycopy(puffer, 0, ziel, (ab + erst) * 2, (n - erst) * 2)
        lesen = (lesen + n) % kap; gefuellt -= n
        if (n > 0) riegel.notifyAll()
        n
    }
}

/** Hochwertige Umrechnung der Abtastrate (gefensterter Sinc). Stereo rein, Stereo raus, stückweise. */
class Umrechner(private val von: Int, private val nach: Int = RATE) {
    private val gleich = von == nach
    private val schnitt = min(1.0, nach.toDouble() / von) * 0.94
    private val halb = ceil(16 / min(1.0, nach.toDouble() / von)).toInt()
    private val stuetzen = halb * 2
    private val phasen = 256
    private val tabelle: Array<FloatArray> = if (gleich) emptyArray() else Array(phasen + 1) { p ->
        val f = p.toDouble() / phasen
        val z = DoubleArray(stuetzen) { i ->
            val x = i - halb + 1 - f
            val s = if (abs(x) < 1e-9) schnitt else sin(PI * x * schnitt) / (PI * x)
            val w = 0.42 + 0.5 * cos(PI * x / halb) + 0.08 * cos(2 * PI * x / halb)   // Blackman
            if (abs(x) >= halb) 0.0 else s * w
        }
        val summe = z.sum()
        FloatArray(stuetzen) { (z[it] / summe).toFloat() }
    }
    private var rest = FloatArray(0)      // noch nicht verbrauchte Eingangsframes
    private var pos = 0.0                 // Leseposition in „rest“ (Frames)
    private var angefangen = false
    private val schritt = von.toDouble() / nach
    var aus = FloatArray(8192); private set

    /** Verarbeitet [frames] Eingangsframes, Ergebnis liegt in [aus]; Rückgabe: Anzahl Ausgangsframes. */
    fun rechne(ein: FloatArray, frames: Int, schluss: Boolean = false): Int {
        if (gleich) {
            if (aus.size < frames * 2) aus = FloatArray(frames * 2)
            System.arraycopy(ein, 0, aus, 0, frames * 2)
            return frames
        }
        val vorne = if (!angefangen) halb - 1 else 0         // Vorlauf aus Stille: erster Ton bleibt an seinem Platz
        val hinten = if (schluss) halb else 0
        angefangen = true
        val alt = rest.size / 2
        val neu = FloatArray((vorne + alt + frames + hinten) * 2)
        System.arraycopy(rest, 0, neu, vorne * 2, rest.size)
        System.arraycopy(ein, 0, neu, (vorne + alt) * 2, frames * 2)
        val da = neu.size / 2
        val moeglich = max(0, ((da - stuetzen - pos) / schritt).toInt() + 1)
        if (aus.size < moeglich * 2) aus = FloatArray(moeglich * 2)
        var n = 0
        while (true) {
            val i = pos.toInt()
            if (i + stuetzen > da || n >= moeglich) break
            val f = (pos - i) * phasen
            val p = f.toInt(); val g = (f - p).toFloat()
            val a = tabelle[p]; val b = tabelle[min(p + 1, phasen)]
            var l = 0f; var r = 0f
            var k = i * 2
            for (t in 0 until stuetzen) {
                val w = a[t] + (b[t] - a[t]) * g
                l += neu[k] * w; r += neu[k + 1] * w; k += 2
            }
            aus[n * 2] = l; aus[n * 2 + 1] = r
            n++; pos += schritt
        }
        val weg = min(pos.toInt(), da)
        rest = neu.copyOfRange(weg * 2, neu.size); pos -= weg
        return n
    }
}

/** Tiefen abtrennen (24 dB/Okt. grob, zwei einfache Stufen) – für den Bass-Tausch beim Überblenden. */
private class Tiefpass(hz: Double) {
    private val a = (1 - exp(-2 * PI * hz / RATE)).toFloat()
    private var l1 = 0f; private var l2 = 0f; private var r1 = 0f; private var r2 = 0f
    fun links(x: Float): Float { l1 += a * (x - l1); l2 += a * (l1 - l2); return l2 }
    fun rechts(x: Float): Float { r1 += a * (x - r1); r2 += a * (r1 - r2); return r2 }
}

/**
 * Wie von einem Stück ins nächste gegangen wird. Zeiten in Frames (48 kHz).
 * [startA] Stelle im laufenden Stück, [dauer] Länge der Blende (0 = lückenlos aneinander), [startB] Einstieg ins neue,
 * [tempoB] anfängliche Geschwindigkeit des neuen (1 = unverändert), [bassTausch] Tiefen gegeneinander tauschen,
 * [aKlingtSelbst] das alte Stück blendet schon von allein aus – dann kaum zusätzlich leiser machen,
 * [takt] Schlaglänge: ist [startA] schon vorbei (oder das neue noch nicht bereit), auf einen späteren Schlag warten.
 */
data class Plan(
    val startA: Long, val dauer: Int, val startB: Long = 0, val tempoB: Double = 1.0,
    val bassTausch: Boolean = false, val aKlingtSelbst: Boolean = false, val grund: String = "", val takt: Double = 0.0,
)

/** Ein spielendes Stück: liest aus seinem Strom, kann die Geschwindigkeit leicht ziehen, kennt seine Stelle. */
class Stimme(val strom: PcmStrom, startFrame: Long, var gain: Float, val kennung: Any? = null) {
    /** Stelle im Stück (Frames bei 48 kHz). */
    var pos: Double = startFrame.toDouble(); private set
    var tempo = 1.0
    private var tempoSchritt = 0.0
    private val tief = Tiefpass(170.0)
    private var puf = FloatArray(4096 * 2); private var pufN = 0
    private var bruch = 0.0
    private var gainIst = gain; private var bassIst = 1f

    val fertig: Boolean get() = strom.fertig && pufN < 4

    /** Zieht das Tempo über [frames] Ausgangsframes weich auf 1 zurück. */
    fun tempoLoesen(frames: Int) { if (tempo != 1.0) tempoSchritt = (1.0 - tempo) / frames }

    /** Mischt bis zu [n] Frames nach [ziel] ab [ab]; [kurve] = Lautstärke, [bass] = Anteil der Tiefen, je Frame (Felder, damit im Ton-Faden nichts angelegt wird). */
    fun mischen(ziel: FloatArray, ab: Int, n: Int, zwischen: FloatArray, kurve: FloatArray?, bass: FloatArray?): Int {
        val m = holen(zwischen, n)
        for (i in 0 until m) {
            gainIst += (gain - gainIst) * 0.0005f
            var l = zwischen[2 * i]; var r = zwischen[2 * i + 1]
            val tl = tief.links(l); val tr = tief.rechts(r)
            val bz = if (bass != null) bass[i] else 1f; bassIst += (bz - bassIst) * 0.004f          // auch bei abgebrochener Blende kein Sprung im Bass
            if (bassIst < 0.9999f) { val b = 1 - bassIst; l -= tl * b; r -= tr * b }
            val g = gainIst * (if (kurve != null) kurve[i] else 1f)
            ziel[2 * (ab + i)] += l * g; ziel[2 * (ab + i) + 1] += r * g
        }
        return m
    }

    private fun holen(z: FloatArray, n: Int): Int {
        if (tempo == 1.0 && pufN == 0) { val m = strom.lies(z, 0, n); pos += m; return m }
        if (tempo == 1.0) {                                  // Rest aus der Tempo-Phase aufbrauchen, dann direkt
            val m = min(n, pufN)
            System.arraycopy(puf, 0, z, 0, m * 2)
            System.arraycopy(puf, m * 2, puf, 0, (pufN - m) * 2); pufN -= m; bruch = 0.0
            pos += m
            if (m == n) return n
            val k = strom.lies(z, m, n - m); pos += k
            return m + k
        }
        val brauch = (n * max(tempo, 1.0) + bruch).toInt() + 5
        if (puf.size < brauch * 2) puf = puf.copyOf(brauch * 2)
        if (pufN < brauch) pufN += strom.lies(puf, pufN, brauch - pufN)
        var aus = 0
        while (aus < n) {
            val i = bruch.toInt()
            if (i + 3 >= pufN) break
            val f = (bruch - i).toFloat()
            for (c in 0..1) {
                val a = puf[2 * i + c]; val b = puf[2 * i + 2 + c]; val d = puf[2 * i + 4 + c]; val e = puf[2 * i + 6 + c]
                val m0 = (d - a) * 0.5f; val m1 = (e - b) * 0.5f
                val f2 = f * f; val f3 = f2 * f
                z[2 * aus + c] = (2 * f3 - 3 * f2 + 1) * b + (f3 - 2 * f2 + f) * m0 + (3 * f2 - 2 * f3) * d + (f3 - f2) * m1
            }
            aus++; bruch += tempo; pos += tempo
            if (tempoSchritt != 0.0) {
                tempo += tempoSchritt
                if ((tempoSchritt > 0 && tempo >= 1) || (tempoSchritt < 0 && tempo <= 1)) { tempo = 1.0; tempoSchritt = 0.0; break }
            }
        }
        val weg = min(bruch.toInt(), pufN)
        System.arraycopy(puf, weg * 2, puf, 0, (pufN - weg) * 2); pufN -= weg; bruch -= weg
        if (tempo == 1.0 && aus < n) {                       // mitten im Block fertig gezogen
            val teil = FloatArray((n - aus) * 2)
            val m = holen(teil, n - aus)
            System.arraycopy(teil, 0, z, aus * 2, m * 2); aus += m
        }
        return aus
    }
}

/**
 * Fürs Einschlafen: Nichts wird lauter als eine feste Decke, egal was in der Datei steckt. Sie sinkt über eine Stunde um weitere 6 dB.
 * Zugegriffen wird in Millisekunden, losgelassen über viele Sekunden, darum hört man kein Pumpen. Rechnet nur, solange [an].
 */
class Nachtbremse { @Volatile var an = false; set(v) { if (v && !field) seit = 0L; field = v }
    private var seit = 0L; private var huelle = 0f; private var g = 1f
    private val auf = (1 - exp(-1.0 / (0.004 * RATE))).toFloat(); private val ab = (1 - exp(-1.0 / (0.4 * RATE))).toFloat(); private val zu = (1 - exp(-1.0 / (0.006 * RATE))).toFloat(); private val los = (1 - exp(-1.0 / (6.0 * RATE))).toFloat()
    /** Höchster erlaubter Pegel (Effektivwert) nach so vielen Frames. */
    fun decke(frames: Long): Float = dbZuFaktor(-19f - 6f * (frames / (3600f * RATE)).coerceIn(0f, 1f))
    fun lauf(b: FloatArray, frames: Int) { if (!an && g > 0.999f) { g = 1f; huelle = 0f; return }; val d = decke(seit); if (an) seit += frames
        for (i in 0 until frames) { val l = b[2 * i]; val r = b[2 * i + 1]; val p = maxOf(l * l, r * r); huelle += (p - huelle) * (if (p > huelle) auf else ab); val e = kotlin.math.sqrt(huelle); val z = if (an && e > d) d / e else 1f; g += (z - g) * (if (z < g) zu else los); b[2 * i] = l * g; b[2 * i + 1] = r * g } } }

/** Begrenzer mit 5 ms Vorausschau: nichts übersteuert, auch wenn zwei Stücke zusammenkommen. */
class Begrenzer(private val decke: Float = 0.97f) {
    private val v = 240
    private val halten = FloatArray(v * 2)
    private val spitze = FloatArray(v) { 0f }
    private var i = 0
    private var g = 1f
    private val auf = (1 - exp(-1.0 / (0.12 * RATE))).toFloat()
    private val zu = (1 - exp(-1.0 / (0.0011 * RATE))).toFloat()

    fun lauf(b: FloatArray, frames: Int) {
        var hoch = 0f; for (x in spitze) if (x > hoch) hoch = x
        for (k in 0 until frames) {
            val l = b[2 * k]; val r = b[2 * k + 1]
            val s = max(abs(l), abs(r))
            val altSpitze = spitze[i]
            spitze[i] = s
            if (s >= hoch) hoch = s else if (altSpitze >= hoch) { hoch = 0f; for (x in spitze) if (x > hoch) hoch = x }
            val ziel = if (hoch > decke) decke / hoch else 1f
            g += (ziel - g) * (if (ziel < g) zu else auf)
            val al = halten[2 * i]; val ar = halten[2 * i + 1]
            halten[2 * i] = l; halten[2 * i + 1] = r
            b[2 * k] = (al * g).coerceIn(-1f, 1f); b[2 * k + 1] = (ar * g).coerceIn(-1f, 1f)
            i = (i + 1) % v
        }
    }
}

enum class Ereignis { NICHTS, UEBERGANG_BEGINNT, WECHSEL, UEBERGANG_FERTIG, ENDE, PUFFERT }

/** Hält das laufende und das nächste Stück und mischt den Übergang framegenau. */
/** Klangregelung: Bass, Mitten, Höhen in dB. Wirkt auf alles, was Mukke ausgibt, auch auf WLAN-Anlagen. Im Ton-Faden: legt nichts an. */
class Klangregler {
    @Volatile var bass = 0f; @Volatile var mitte = 0f; @Volatile var hoehen = 0f
    private val ist = FloatArray(3); private val k = DoubleArray(15); private val z = DoubleArray(12)
    fun lauf(aus: FloatArray, n: Int) {
        if (bass == 0f && mitte == 0f && hoehen == 0f && ist[0] == 0f && ist[1] == 0f && ist[2] == 0f) return
        var ab = 0
        while (ab < n) { val stueck = min(240, n - ab)
            // in kleinen Schritten zum neuen Wert: kein Knacken beim Ziehen
            for (b in 0..2) { val ziel = if (b == 0) bass else if (b == 1) mitte else hoehen; if (ist[b] != ziel || k[b * 5] == 0.0) { ist[b] = if (abs(ziel - ist[b]) < 0.3f) ziel else ist[b] + (if (ziel > ist[b]) 0.3f else -0.3f); rechnen(b, ist[b].toDouble()) } }
            for (c in 0..1) for (b in 0..2) { val q = b * 5; val y = (c * 3 + b) * 2; val b0 = k[q]; val b1 = k[q + 1]; val b2 = k[q + 2]; val a1 = k[q + 3]; val a2 = k[q + 4]; var z1 = z[y]; var z2 = z[y + 1]
                var i = ab * 2 + c; val bis = (ab + stueck) * 2; while (i < bis) { val x = aus[i].toDouble(); val o = b0 * x + z1; z1 = b1 * x - a1 * o + z2; z2 = b2 * x - a2 * o; aus[i] = o.toFloat(); i += 2 }
                z[y] = if (abs(z1) < 1e-15) 0.0 else z1; z[y + 1] = if (abs(z2) < 1e-15) 0.0 else z2 }
            ab += stueck }
    }
    private fun rechnen(b: Int, db: Double) {
        val a = Math.pow(10.0, db / 40); val w = 2 * PI * (if (b == 0) 120.0 else if (b == 1) 1000.0 else 6000.0) / RATE; val c = cos(w); val s = sin(w); val q = b * 5
        if (b == 1) { val al = s / 1.4; val a0 = 1 + al / a; k[q] = (1 + al * a) / a0; k[q + 1] = -2 * c / a0; k[q + 2] = (1 - al * a) / a0; k[q + 3] = -2 * c / a0; k[q + 4] = (1 - al / a) / a0; return }
        val v = if (b == 0) 1.0 else -1.0; val r = 2 * sqrt(a) * s / 2 * sqrt(2.0); val a0 = (a + 1) + v * (a - 1) * c + r
        k[q] = a * ((a + 1) - v * (a - 1) * c + r) / a0; k[q + 1] = v * 2 * a * ((a - 1) - v * (a + 1) * c) / a0; k[q + 2] = a * ((a + 1) - v * (a - 1) * c - r) / a0
        k[q + 3] = v * -2 * ((a - 1) + v * (a + 1) * c) / a0; k[q + 4] = ((a + 1) + v * (a - 1) * c - r) / a0
    }
}

class Mischer {
    val klang = Klangregler()
    var laufend: Stimme? = null; private set
    var naechste: Stimme? = null; private set
    var plan: Plan? = null
    private var blende = -1          // Frames seit Beginn der Blende, -1 = keine
    private var blendeLang = 0
    private var gewechselt = false
    private val zwischen = FloatArray(4096 * 2)
    private val kA = FloatArray(1024); private val kB = FloatArray(1024); private val bA = FloatArray(1024); private val bB = FloatArray(1024)
    private val grenze = Begrenzer()
    private var einblenden = 0; private var einblendenLang = 1
    // Umschalten von Hand: sofort = das neue gilt schon und wartet nur noch auf den passenden Schlag
    private var sofort = false; private var startA = 0.0; private var pegelA = 1f
    /** Beim Umschalten mitten in einer Blende: die leisere der beiden Stimmen verschwindet rasch und ohne Knacken. */
    var rest: Stimme? = null; private set
    private var restPegel = 0f; private var restSchritt = 0f

    val inBlende: Boolean get() = blende >= 0
    /** Stimme, die gerade als „das Stück“ gilt (ab der Mitte der Blende das neue). */
    val gilt: Stimme? get() = if (sofort || blende >= 0 && gewechselt) naechste else laufend
    /** Es wurde von Hand umgeschaltet und das neue Stück hat noch nicht begonnen. */
    val wartet: Boolean get() = sofort && blende < 0

    private fun kurveA(x: Float) = cos((if (plan?.aKlingtSelbst == true) x * x * x else x) * PI.toFloat() / 2) * pegelA
    /** Macht Platz fürs Umschalten. Rückgabe: das Stück, aus dem heraus geblendet wird. */
    fun platzMachen(): Stimme? {
        val a = laufend; val b = naechste
        if (blende >= 0 && a != null && b != null) {
            val x = (blende / blendeLang.toFloat()).coerceIn(0f, 1f); val pa = kurveA(x); val pb = sin(x * PI.toFloat() / 2)
            if (pa >= pb) { rest = b; restPegel = pb; pegelA = pa } else { rest = a; restPegel = pa; laufend = b; pegelA = pb }
            restSchritt = restPegel / (RATE * 0.15f)
        }
        naechste = null; plan = null; blende = -1; gewechselt = false; sofort = false
        return laufend
    }
    /** Von Hand umgeschaltet: [s] gilt ab sofort, hörbar wird es mit [p] auf dem nächsten passenden Schlag. */
    fun wechseln(s: Stimme, p: Plan) { naechste = s; plan = p; startA = p.startA.toDouble(); sofort = true
        if (p.takt > 0) startA += ceil(((laufend?.pos ?: 0.0) - startA) / p.takt) * p.takt }          // der nächste Schlag ab hier
    /** Nicht länger warten (z. B. Pause gedrückt): gleich zum neuen Stück. */
    fun abkuerzen() { if (wartet) naechste?.let { weiter(it); einblenden = 0; einblendenLang = 1500 } }

    fun starten(s: Stimme?, einblendFrames: Int = 240) {
        laufend = s; naechste = null; plan = null; blende = -1; gewechselt = false; sofort = false; pegelA = 1f; rest = null
        einblenden = 0; einblendenLang = max(1, einblendFrames)
    }

    fun vormerken(s: Stimme?, p: Plan?) { if (blende < 0 && !sofort) { naechste = s; plan = p } }

    /** Füllt [aus] (wird überschrieben). Rückgabe: erzeugte Frames; [melden] bekommt die Ereignisse. */
    fun rendern(aus: FloatArray, frames: Int, melden: (Ereignis) -> Unit): Int {
        java.util.Arrays.fill(aus, 0, frames * 2, 0f)
        var n = 0
        while (n < frames) {
            val a = laufend ?: break
            val rest = frames - n
            if (blende < 0) {
                val p = plan; val b = naechste
                var stueck = min(rest, 1024)
                if (p != null && b != null) {
                    val da = b.strom.bereit > RATE / 2 || b.strom.fertig || b.strom.gesamt >= 0
                    if (sofort && p.takt > 0) { val zurueck = a.pos - startA - 48; if (zurueck > 0) startA += ceil(zurueck / p.takt) * p.takt; if (!da && startA - a.pos < 48) startA += p.takt }
                    val bis = (if (sofort) startA.toLong() else p.startA) - a.pos.toLong()
                    if (bis <= 0 && p.dauer > 0 && da) {
                        blende = 0; gewechselt = sofort
                        blendeLang = p.dauer
                        val ge = a.strom.gesamt                      // nie über das echte Ende hinaus blenden
                        if (ge > 0) blendeLang = min(blendeLang.toLong(), max(2400L, ge - a.pos.toLong())).toInt()
                        b.tempo = p.tempoB
                        melden(Ereignis.UEBERGANG_BEGINNT)
                        continue
                    }
                    if (bis in 1..stueck) stueck = bis.toInt()
                    if (p.dauer == 0 && bis <= 0 && p.startA > 0) {          // harter Schnitt an fester Stelle (Stille abgeschnitten)
                        weiter(b); melden(Ereignis.WECHSEL); melden(Ereignis.UEBERGANG_FERTIG); continue
                    }
                }
                val kurve = if (einblenden < einblendenLang || pegelA != 1f) kA.also { for (i in 0 until stueck) it[i] = min(1f, (einblenden + i).toFloat() / einblendenLang) * pegelA } else null
                val m = a.mischen(aus, n, stueck, zwischen, kurve, null)
                einblenden += m
                n += m
                if (m < stueck) {
                    if (a.fertig) {
                        if (b != null) { weiter(b); melden(Ereignis.WECHSEL); melden(Ereignis.UEBERGANG_FERTIG) }
                        else { melden(Ereignis.ENDE); laufend = null }
                    } else if (sofort && b != null && (b.strom.bereit > RATE / 2 || b.strom.gesamt >= 0)) { weiter(b); einblenden = 0; einblendenLang = 1500; melden(Ereignis.UEBERGANG_FERTIG) }          // das alte stockt: nicht darauf warten
                    else { melden(Ereignis.PUFFERT); break }
                }
            } else {
                val p = plan!!; val b = naechste!!
                val stueck = min(min(rest, 1024), blendeLang - blende)
                val halb = PI.toFloat() / 2
                if (einblenden < einblendenLang) einblenden = einblendenLang
                for (i in 0 until stueck) {
                    val x = ((blende + i) / blendeLang.toFloat()).coerceIn(0f, 1f)
                    kA[i] = kurveA(x); kB[i] = sin(x * halb)
                    if (p.bassTausch) { val t = weich((x - 0.42f) / 0.16f); bA[i] = 1f - t; bB[i] = t }
                }
                b.mischen(aus, n, stueck, zwischen, kB, if (p.bassTausch) bB else null)
                a.mischen(aus, n, stueck, zwischen, kA, if (p.bassTausch) bA else null)
                blende += stueck; n += stueck
                if (!gewechselt && blende * 2 >= blendeLang) { gewechselt = true; melden(Ereignis.WECHSEL) }
                if (blende >= blendeLang) {
                    if (!gewechselt) melden(Ereignis.WECHSEL)
                    b.tempoLoesen(RATE * 12)
                    weiter(b); melden(Ereignis.UEBERGANG_FERTIG)
                }
            }
        }
        rest?.let { r -> var ab = 0
            while (ab < n) { val k = min(1024, n - ab); for (i in 0 until k) { kA[i] = restPegel; restPegel = max(0f, restPegel - restSchritt) }; r.mischen(aus, ab, k, zwischen, kA, null); ab += k }
            if (restPegel <= 0f) rest = null }
        klang.lauf(aus, n)
        grenze.lauf(aus, n)
        return n
    }

    private fun weiter(b: Stimme) { laufend = b; naechste = null; plan = null; blende = -1; gewechselt = false; sofort = false; pegelA = 1f; einblenden = einblendenLang }
    private fun weich(x: Float): Float { val y = x.coerceIn(0f, 1f); return y * y * (3 - 2 * y) }
}

fun dbZuFaktor(db: Float): Float = Math.pow(10.0, db / 20.0).toFloat()
fun rms(b: FloatArray, ab: Int, frames: Int): Float { var s = 0.0; for (i in ab * 2 until (ab + frames) * 2) s += b[i] * b[i]; return sqrt(s / (frames * 2).coerceAtLeast(1)).toFloat() }
