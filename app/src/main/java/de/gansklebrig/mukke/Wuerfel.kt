package de.gansklebrig.mukke

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Ein gewürfelter Mix. [thema] beschreibt ihn kurz („dunkel und ruhig, 70–76 BPM“), [guete] 0…1 sagt, wie eng die Titel zusammengehören. */
class Wurf(val titel: List<Titel>, val thema: String, val guete: Float)

/**
 * Würfelt aus einem Genre einen Mix, der in sich stimmt. Zufällig ist nur, *worum* es geht: Ein paar Titel werden als Mittelpunkt ausprobiert,
 * um jeden sammelt sich, was ähnlich klingt (Klangfarbe, Tempo, Lautheit, Tonart, Schlagworte). Die Versuche werden bewertet, einer der
 * besten gewinnt. Lieber ein kürzerer Mix als einer mit Fremdkörpern. Ohne Android, darum testbar.
 */
class Wuerfel(titel: List<Titel>, private val angaben: (String) -> Angaben?, private val markenNaehe: (Titel, Titel) -> Float, private val mass: Klangfarbe.Mass, private val teil: ((Titel) -> List<Int>)? = null, private val teile: Int = 0, /** Einschlafen: Da sind lange Stücke gerade recht. */ langes: Boolean = false, /** Siehe [Stile.lager]. */ private val lager: (Titel) -> Int = { 0 }) {
    private inner class P(val t: Titel, val a: Angaben?, val ort: FloatArray?, val wer: String) { val lager by lazy(LazyThreadSafetyMode.NONE) { lager(t) } }
    private val p: List<P>

    init {
        val l = titel.map { P(it, angaben(it.id), mass.ort(angaben(it.id)?.klang), normName(it.kuenstler)) }
        // Zwischenspiele und stundenlange Sets sprengen den Fluss, Unangehörtes ist ein Glücksspiel: nur wenn es ohne sie nicht reicht
        fun ohne(x: List<P>, mindestens: Int, taugt: (P) -> Boolean) = x.filter(taugt).let { if (it.size >= min(mindestens, x.size)) it else x }
        p = ohne(ohne(ohne(l, 12) { it.t.dauerMs !in 1..74_999 && (langes || it.t.dauerMs < 1_500_000) }, 24) { it.a != null }, 40) { it.ort != null }
    }

    /** Wie gut passen zwei Titel in denselben Mix? 0…1; Unbekanntes zählt halb. */
    private fun paar(x: P, y: P): Float { var s = 0f; var g = 0f
        if (x.ort != null && y.ort != null) { s += 3f * Klangfarbe.naehe(x.ort, y.ort); g += 3f } else { s += 0.5f; g += 1f }
        val a = x.a; val b = y.a
        if (a != null && b != null) {
            if (a.bpm > 0 && b.bpm > 0) { s += 1.8f * Aehnlich.tempoNaehe(a, b); g += 1.8f } else if (a.bpm <= 0 && b.bpm <= 0) { s += 1.4f; g += 1.8f } else { s += 0.1f; g += 1.8f }
            if (a.lufs < 0 && b.lufs < 0) { val d = abs(a.lufs - b.lufs) / 6f; s += 0.7f * exp(-d * d); g += 0.7f }
            val d = tonAbstand(a.tonart, b.tonart); if (a.tonart.isNotEmpty() && b.tonart.isNotEmpty()) { s += 0.6f * (if (d == 0) 1f else if (d == 1) 0.85f else 0.3f); g += 0.6f }
        } else { s += 0.8f; g += 2f }
        if (teil == null) { val m = markenNaehe(x.t, y.t); if (m >= 0) { s += 0.9f * m; g += 0.9f } }
        var w = s / g
        // Ein Fremdkörper bleibt einer, auch wenn Tempo, Lautheit und Tonart passen
        if (x.ort != null && y.ort != null) w *= min(1f, 0.6f + 1.6f * Klangfarbe.naehe(x.ort, y.ort))
        val r = Klangfarbe.rauteil(a?.klang); val q = Klangfarbe.rauteil(b?.klang); if (r >= 0 && q >= 0) w *= 1f - 0.6f * min(1f, abs(r - q) / 50f)
        if (x.lager * y.lager < 0) w *= 0.5f          // Hartes neben Weichem, egal wie gut die Zahlen passen
        return w }

    /**
     * [n] = Wunschlänge. [kuerzlich] = Titel der letzten Würfe, sie rücken nach hinten, damit jeder Wurf anders wird.
     * [ordnen] = false überlässt die Reihenfolge dem Aufrufer (Einschlafen: immer leiser).
     */
    fun werfen(n: Int, w: java.util.Random = java.util.Random(), herzen: Set<String> = emptySet(), kuerzlich: Set<String> = emptySet(), ordnen: Boolean = true): Wurf {
        if (p.size < 3) return Wurf(p.map { it.t }, "", 0f)
        val l = if (p.size > HOECHSTENS) p.shuffled(w).take(HOECHSTENS) else p
        // aus wenig Auswahl nicht alles nehmen, sonst wäre jeder Wurf derselbe Topf
        val ziel = min(n, if (l.size <= 16) l.size else max(16, l.size * 6 / 10))
        val wurf = ArrayList<Triple<List<P>, Float, P>>(); val kern = HashSet<String>()
        for (v in 0 until VERSUCHE) { val x = (0 until 4).map { l[w.nextInt(l.size)] }.filter { it.t.id !in kern }.maxByOrNull { (if (it.ort != null) 1f else 0f) + (if (it.t.id in herzen) 0.6f else 0f) - (if (it.t.id in kuerzlich) 0.7f else 0f) + w.nextFloat() } ?: continue
            kern += x.t.id; val m = sammeln(x, l, ziel, w, herzen, kuerzlich); wurf += Triple(m, guete(m, w) - 0.25f * (1 - m.size / ziel.toFloat()) - 0.12f * m.count { it.t.id in kuerzlich } / m.size, x) }
        // einer der besten, der beste am ehesten
        val gut = wurf.sortedByDescending { it.second }.let { g -> g.takeWhile { it.second >= g[0].second - 0.05f }.take(4) }; val wahl = gut[min(gut.size - 1, (w.nextFloat() * w.nextFloat() * gut.size).toInt())]
        val m = wahl.first; return Wurf((if (ordnen) reihe(m, w) else m).map { it.t }, thema(m), wahl.second.coerceIn(0f, 1f))
    }

    private fun sammeln(kern: P, l: List<P>, ziel: Int, w: java.util.Random, herzen: Set<String>, kuerzlich: Set<String>): List<P> {
        // nicht nur am einen Titel messen, der könnte selbst ein Sonderling sein: Er und seine nächsten Nachbarn geben die Richtung vor
        val nah = FloatArray(l.size) { if (l[it] === kern) 2f else paar(kern, l[it]) }; val mitte = nah.indices.sortedByDescending { nah[it] }.take(7).map { l[it] }
        val wert = FloatArray(l.size) { i -> val x = l[i]; if (x === kern) 9f else { var s = 0f; for (k in mitte) if (k !== x) s += paar(k, x); 0.4f * nah[i] + 0.6f * s / (if (x in mitte) mitte.size - 1 else mitte.size) } }
        val rang = FloatArray(l.size) { wert[it] + w.nextFloat() * 0.05f + (if (l[it].t.id in herzen) 0.025f else 0f) - (if (l[it].t.id in kuerzlich) 0.08f else 0f) }; val folge = l.indices.sortedByDescending { rang[it] }
        val vorn = folge.drop(1).take(10).map { wert[it] }.sorted(); val latte = (if (vorn.isEmpty()) 0f else vorn[vorn.size / 2]) - (if (teil != null) 0.3f else 0.2f)
        val o = ArrayList<P>(); val lieder = HashSet<String>()
        fun nehmen(jeK: Int, jeA: Int, streng: Boolean, platz: (P) -> Boolean) { val k = HashMap<String, Int>(); val a = HashMap<String, Int>(); for (x in o) { k.merge(x.wer, 1, Int::plus); a.merge(x.t.albumId, 1, Int::plus) }
            for (i in folge) { if (o.size >= ziel) return; val x = l[i]; if (x.t.schluessel in lieder || x.wer.isNotEmpty() && (k[x.wer] ?: 0) >= jeK || (a[x.t.albumId] ?: 0) >= jeA || streng && wert[i] < latte || !platz(x)) continue
                o += x; lieder += x.t.schluessel; k.merge(x.wer, 1, Int::plus); a.merge(x.t.albumId, 1, Int::plus) } }
        if (teil != null && teile > 0) { // mehrere Richtungen: von jeder etwa gleich viel, aber jeweils das, was zur Stimmung passt
            val je = IntArray(teile + 1); var deckel = max(1, (ziel + teile - 1) / teile)
            while (deckel <= ziel) { val war = o.size; nehmen(max(2, ziel / 8), 2 + deckel / 8, true) { x -> val r = teil.invoke(x.t).minByOrNull { je[it] } ?: teile; if (je[r] < deckel) { je[r]++; true } else false }; if (o.size >= ziel) break; deckel = if (o.size == war) deckel * 2 else deckel + 1 }
            if (o.size < min(ziel, 12)) nehmen(99, 99, false) { true }
            return o }
        nehmen(max(2, ziel / 10), 2, true) { true }; if (o.size < ziel * 2 / 3) nehmen(max(3, ziel / 5), 4, true) { true }; if (o.size < min(ziel, 12)) nehmen(99, 99, false) { true }
        return o }

    /** Mittlere Nähe aller zu allen (Stichprobe), der schlechteste Teil zählt doppelt: Ein Fremdkörper stört mehr, als zehn gute Titel wettmachen. */
    private fun guete(m: List<P>, w: java.util.Random): Float { if (m.size < 2) return 0f; val x = FloatArray(min(240, m.size * 8)) { val i = w.nextInt(m.size); val j = (i + 1 + w.nextInt(m.size - 1)) % m.size; paar(m[i], m[j]) }; x.sort(); return (x.average().toFloat() * 2 + x.take(max(1, x.size / 5)).average().toFloat()) / 3 }

    // ---- Reihenfolge: jeder Übergang soll passen, und das Ganze einen Bogen haben ----
    private fun schritt(x: P, y: P): Float { var k = Mischung.kosten(x.t, x.a, y.t, y.a).toFloat(); if (x.ort != null && y.ort != null) k += min(3f, Klangfarbe.abstand(x.ort, y.ort) * 3f); if (x.wer.isNotEmpty() && x.wer == y.wer) k += 2.5f; return k }
    private fun kraft(m: List<P>): FloatArray { fun rang(f: (P) -> Float?): FloatArray { val da = m.mapNotNull(f).sorted(); return FloatArray(m.size) { i -> val v = f(m[i]); if (v == null || da.size < 2) 0.5f else da.indexOfFirst { it >= v } / (da.size - 1f) } }
        val a = rang { it.a?.lufs?.takeIf { x -> x < 0 } }; val b = rang { x -> x.a?.klang?.takeIf { it.size >= Klangfarbe.N }?.let { Klangfarbe.kraft(it) } }; val c = rang { x -> x.a?.bpm }
        val s = FloatArray(m.size) { a[it] * 0.35f + b[it] * 0.4f + c[it] * 0.25f }; val f = s.sorted(); return FloatArray(m.size) { f.indexOf(s[it]) / max(1f, m.size - 1f) } }
    private fun reihe(m: List<P>, w: java.util.Random): List<P> { val n = m.size; if (n < 4) return m
        val k = Array(n) { i -> FloatArray(n) { j -> if (i == j) 0f else schritt(m[i], m[j]) } }; val e = kraft(m)
        // sanft hinein, nach zwei Dritteln am stärksten, ruhiger hinaus
        val soll = FloatArray(n) { val x = it / (n - 1f); if (x < 0.65f) 0.2f + 0.7f * (x / 0.65f) else 0.9f - 0.5f * ((x - 0.65f) / 0.35f) }
        fun ort(i: Int, t: Int): Float { val d = e[t] - soll[i]; return 5f * d * d }
        val los = FloatArray(n) { e[it] + w.nextFloat() * 0.3f }; val o = m.indices.sortedBy { los[it] }.toIntArray()
        fun ganz(): Float { var s = 0f; for (i in 0 until n) { s += ort(i, o[i]); if (i > 0) s += k[o[i - 1]][o[i]] }; return s }
        var ist = ganz(); val runden = min(60_000, 1500 * n); var best = o.copyOf(); var bw = ist
        for (r in 0 until runden) { val hitze = 1.5f * (1 - r / runden.toFloat()); var i = w.nextInt(n); var j = w.nextInt(n); if (i == j) continue; if (i > j) { val t = i; i = j; j = t }; val art = w.nextInt(3); val alt = o.copyOfRange(i, j + 1)
            when (art) { 0 -> { o[i] = alt[j - i]; o[j] = alt[0] }; 1 -> for (x in i..j) o[x] = alt[j - x]; else -> { for (x in i until j) o[x] = alt[x - i + 1]; o[j] = alt[0] } }
            val neu = ganz(); if (neu <= ist || hitze > 0.02f && w.nextFloat() < exp((ist - neu) / hitze)) { ist = neu; if (ist < bw) { bw = ist; best = o.copyOf() } } else System.arraycopy(alt, 0, o, i, alt.size) }
        return best.map { m[it] } }

    private fun thema(m: List<P>): String { val wort = ArrayList<String>(); val alle = p.mapNotNull { it.a?.klang?.takeIf { k -> k.size >= Klangfarbe.N } }; val da = m.mapNotNull { it.a?.klang?.takeIf { k -> k.size >= Klangfarbe.N } }
        // im Vergleich zum Rest des Genres, sonst wäre Darkpsy immer „dunkel“
        if (da.size >= 4 && alle.size >= 12) { fun lage(f: (ByteArray) -> Float): Float { val s = alle.map(f).sorted(); val d = da.map(f).sorted()[da.size / 2]; return s.count { it < d } / s.size.toFloat() }
            lage { Klangfarbe.hell(it) }.let { if (it < 0.36f) wort += "dunkel" else if (it > 0.64f) wort += "hell" }; lage { Klangfarbe.kraft(it) }.let { if (it < 0.36f) wort += "ruhig" else if (it > 0.64f) wort += "treibend" } }
        val b = m.mapNotNull { it.a?.bpm?.takeIf { x -> x > 0 } }.sorted(); val o = ArrayList<String>(); if (wort.isNotEmpty()) o += wort.joinToString(" und ")
        if (b.size > m.size / 2) { val mi = b[b.size / 2]; val f = b.map { if (it > mi * 1.42f) it / 2 else if (it < mi * 0.71f) it * 2 else it }.sorted(); val x = f[f.size / 10].roundToInt(); val y = f[f.size * 9 / 10].roundToInt(); o += if (y - x < 3) "um $mi BPM".replace("$mi", "${mi.roundToInt()}") else "$x–$y BPM" } else if (m.count { it.a != null && it.a.bpm <= 0 } > m.size * 2 / 3) o += "ohne Beat"
        return o.joinToString(", ") }

    companion object { /** Titel je Mix: gut drei Stunden. */ const val LANG = 45
        private const val VERSUCHE = 14; private const val HOECHSTENS = 1200 }
}

/** Merkt sich bis zum Beenden, was zuletzt gewürfelt wurde: damit der nächste Wurf anders wird und man sagen kann, was gerade kam. */
object Becher {
    private val war = HashMap<String, ArrayDeque<List<String>>>(); private val themen = HashMap<String, String>()
    @Synchronized fun kuerzlich(name: String): Set<String> = war[name]?.flatten()?.toHashSet() ?: emptySet()
    @Synchronized fun merken(name: String, w: Wurf): List<Titel> { val q = war.getOrPut(name) { ArrayDeque() }; q.addFirst(w.titel.map { it.id }); while (q.size > 2) q.removeLast(); themen[name] = w.thema; return w.titel }
    /** „dunkel und ruhig, 70–76 BPM“; leer, solange zu wenig bekannt ist. */
    @Synchronized fun thema(name: String): String = themen[name] ?: ""
}
