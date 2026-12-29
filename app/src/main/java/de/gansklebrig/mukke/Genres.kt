package de.gansklebrig.mukke

/** Welche Titel zu welchem Genre gehören. [geahnt] = nach Klang und Künstler zugeordnet, weil Schlagworte fehlen; [offen] = noch nirgends. */
class GenreBild(val titel: Map<String, List<Titel>>, val je: Map<String, Set<String>>, val weitere: List<String>, val geahnt: Set<String>, val offen: Int)

/**
 * Ordnet die ganze Sammlung Genres zu. Ohne Android, darum testbar. Reihenfolge: von Hand, Schlagworte, eindeutige Worte in Album und Ordner,
 * andere Alben desselben Künstlers, und zuletzt der Klang: Was so klingt wie die Titel, deren Genre feststeht, gehört dazu.
 * Geraten wird nie für „Sleep“ (da darf nichts Falsches hinein) und nie für „Instrumentals“ (Gesang erkennt die Analyse nicht).
 */
object Genres {
    private const val NACHBARN = 13; private const val VORBILDER = 2500
    /** Schlagworte dieser Stile brauchen keinen zweiten Knopf. */
    private val ENG = listOf("Tekk", "Psycore", "Hi-Tech", "Darkpsy", "Hip-Hop", "Lo-Fi").map { Stile.von(it)!! }
    private val NIE = setOf("Sleep", "Instrumentals")
    /** Worte, die in Album- oder Ordnernamen nur dieses eine bedeuten. */
    private val EINDEUTIG = listOf("psycore", "darkpsy", "dark psy", "hitech psy", "hi tech psy", "psytrance", "goa trance", "forest psy", "hardtek", "hardtekk", "tekk", "drum and bass", "drum n bass", "dnb", "dubstep", "breakcore", "speedcore", "hip hop", "hiphop", "lo fi", "lofi", "techno", "ambient", "deep house", "roots reggae", "psydub", "psybient")
    private fun worteAus(t: Titel): List<String> { val s = Stile.marke(t.album + " / " + t.pfad.removePrefix("datei:").replace('\\', '/').split('/').dropLast(1).takeLast(3).joinToString(" / ")); return EINDEUTIG.filter { " $it " in s } }
    /** Sagt nichts über den Klang. */
    private val LEER = setOf("electronic", "electronica", "experimental", "music", "musik", "other", "alternative", "electronic music", "dance", "various", "compilation", "va", "unknown", "misc", "live", "vinyl", "free", "free download", "dj", "remix", "independent", "underground")

    /**
     * [marken] = Schlagworte des Albums samt Genre der Datei, [hand] = von Hand festgelegt. [ort] macht aus Schlagworten Orte erkennbar.
     * Dauert bei 10.000 Titeln etwa eine Sekunde: nur im Hintergrund.
     */
    fun rechnen(l: List<Titel>, marken: (Titel) -> List<String>, angaben: (String) -> Angaben?, hand: (Titel) -> Map<String, Boolean> = { emptyMap() }, raten: Boolean = true): GenreBild {
        val je = HashMap<String, MutableSet<String>>(); val worte = HashMap<String, List<String>>(); val zahl = HashMap<String, Int>(); val name = HashMap<String, String>()
        for (t in l) { val m = marken(t).filter { it.isNotBlank() }; val w = m.ifEmpty { worteAus(t) }; worte[t.id] = w
            je[t.id] = LinkedHashSet(Stile.zuordnen(StilFrage(w, t.name, angaben(t.id)), hand(t))); for (x in w.map { Stile.marke(it).trim() }.distinct()) if (x.length > 1 && x !in LEER && !Aehnlich.istOrt(x)) { zahl.merge(x, 1, Int::plus) }; for (x in m) name.putIfAbsent(Stile.marke(x).trim(), x.trim()) }
        // eigene Knöpfe für Schlagworte, die oft vorkommen und keiner der festen Stile sind
        val fest = Stile.ALLE.mapTo(HashSet()) { Stile.marke(it.name).trim() } + setOf("hiphop", "hitech", "hi tech", "lofi", "lo fi", "dark psy", "psy trance"); val grenze = if (l.size < 60) 3 else maxOf(8, l.size / 150)
        val weitere = zahl.entries.filter { it.value >= grenze && it.key !in fest && ENG.none { s -> Stile.gehoert(it.key, s) } }.sortedByDescending { it.value }.take(14).map { it.key }; val anzeige = weitere.associateWith { (name[it] ?: it).replaceFirstChar(Char::uppercase) }
        for (t in l) { val w = (worte[t.id] ?: emptyList()).map { Stile.marke(it).trim() }.toSet(); for (x in weitere) if (x in w) je[t.id]!! += anzeige[x]!! }
        val geahnt = HashSet<String>(); if (raten) ahnen(l, je, worte, angaben, geahnt, hand)
        val o = LinkedHashMap<String, ArrayList<Titel>>(); var offen = 0; for (t in l) { val s = je[t.id]!!; if (s.isEmpty() && worte[t.id]!!.none { w -> Stile.marke(w).trim().let { it.length > 1 && it !in LEER && !Aehnlich.istOrt(it) } }) offen++; for (x in s) o.getOrPut(x) { ArrayList() } += t }
        return GenreBild(o, je, weitere.map { anzeige[it]!! }, geahnt, offen) }

    private class P(val t: Titel, val ort: FloatArray, val a: Angaben, val stile: Set<String>)
    private fun ahnen(l: List<Titel>, je: MutableMap<String, MutableSet<String>>, worte: Map<String, List<String>>, angaben: (String) -> Angaben?, geahnt: MutableSet<String>, hand: (Titel) -> Map<String, Boolean>) {
        // nur wer gar nichts über sich weiß: „Techno“ am Album heißt nicht, dass jemand den Rest vergessen hat
        val fehlt = l.filter { je[it.id]!!.isEmpty() && worte[it.id].isNullOrEmpty() && hand(it).isEmpty() }; if (fehlt.isEmpty()) return
        val mass = Klangfarbe.Mass(l.mapNotNull { angaben(it.id)?.klang }); fun punkt(t: Titel): P? { val a = angaben(t.id) ?: return null; return P(t, mass.ort(a.klang) ?: return null, a, je[t.id]!!.filterTo(HashSet()) { it !in NIE }) }
        val sicher = l.filter { x -> je[x.id]!!.any { it !in NIE } }; val vor = (if (sicher.size > VORBILDER) sicher.shuffled(java.util.Random(7)).take(VORBILDER) else sicher).mapNotNull { punkt(it) }
        // derselbe Künstler (nicht „Various Artists“): Was die meisten seiner anderen Titel sind, ist dieser wahrscheinlich auch
        val kuenstler = sicher.groupBy { normName(it.kuenstler) }.filterKeys { it.length > 2 && it !in setOf("va", "various", "various artists", "unknown artist", "verschiedene") }
        val neu = HashMap<String, Set<String>>(); val weit = FloatArray(vor.size); val reihe = FloatArray(vor.size)
        for (t in fehlt) { val p = punkt(t); val von = kuenstler[normName(t.kuenstler)]; val stimmen = HashMap<String, Float>(); var summe = 0f
            if (von != null && von.size >= 2) { for (x in von) for (s in je[x.id]!!) if (s !in NIE) stimmen.merge(s, 1f / von.size, Float::plus); val s = stimmen.filterValues { it >= 0.6f }.keys; if (s.isNotEmpty()) { neu[t.id] = s.filterTo(HashSet()) { p == null || passtTempo(it, p.a) }; if (neu[t.id]!!.isNotEmpty()) continue } }
            if (p == null || vor.size < 12) continue; stimmen.clear()
            for (i in vor.indices) { weit[i] = Klangfarbe.abstand(p.ort, vor[i].ort); reihe[i] = weit[i] }; java.util.Arrays.sort(reihe); val bis = reihe[minOf(79, reihe.size - 1)]          // erst grob die ähnlichsten 80, dann genau
            val nah = vor.indices.filter { weit[it] <= bis }.map { v -> Pair(vor[v], naehe(p, vor[v])) }.sortedByDescending { it.second }.let { n -> val k = HashMap<String, Int>(); n.filter { (v, _) -> k.merge(v.t.albumId, 1, Int::plus)!! <= 3 }.take(NACHBARN) }
            for ((v, w) in nah) { val g = w * w; summe += g; for (s in v.stile) stimmen.merge(s, g, Float::plus) }
            if (nah.isEmpty() || nah.take(5).map { it.second }.average() < 0.42) continue          // klingt nach nichts, was hier schon ein Genre hat
            val s = stimmen.filter { it.value / summe >= 0.55f && passtTempo(it.key, p.a) }.keys; if (s.isNotEmpty()) neu[t.id] = s.toSet() }
        for ((id, s) in neu) { je[id]!! += s; geahnt += id } }
    private fun naehe(a: P, b: P): Float { val k = Klangfarbe.naehe(a.ort, b.ort); val x = a.a.bpm; val y = b.a.bpm; val t = if (x > 0 && y > 0) Aehnlich.tempoNaehe(x, y) else if (x <= 0 && y <= 0) 0.9f else 0.05f; return k * 0.6f + t * 0.4f * minOf(1f, k * 2.5f) }
    /** Auch wer so klingt wie seine Nachbarn, muss die Klangregel des Stils bestehen (Tempo). */
    private fun passtTempo(stil: String, a: Angaben): Boolean { val s = Stile.von(stil) ?: return true; return s.klang(StilFrage(emptyList(), "", a)) }
}
