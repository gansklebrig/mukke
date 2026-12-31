package de.gansklebrig.mukke

/** Welche Titel zu welchem Genre gehören. [geahnt] = nach Klang und Künstler zugeordnet, weil Schlagworte fehlen; [offen] = noch nirgends. */
class GenreBild(val titel: Map<String, List<Titel>>, val je: Map<String, Set<String>>, val weitere: List<String>, val geahnt: Set<String>, val offen: Int)

/**
 * Ordnet die ganze Sammlung Genres zu. Ohne Android, darum testbar. Reihenfolge: von Hand, Schlagworte, eindeutige Worte in Album und Ordner,
 * der Rest des Albums, andere Alben desselben Künstlers oder Labels, und zuletzt der Klang: Was so klingt wie die Titel, deren Genre feststeht, gehört dazu.
 * Geraten wird nie für „Sleep“ (da darf nichts Falsches hinein) und nie für „Instrumentals“ (Gesang erkennt die Analyse nicht).
 */
object Genres {
    private const val NACHBARN = 13; private const val VORBILDER = 2500
    /** Schlagworte dieser Stile brauchen keinen zweiten Knopf. */
    private val ENG = listOf("Tekk", "Psycore", "Hi-Tech", "Darkpsy", "Hip-Hop", "Lo-Fi").map { Stile.von(it)!! }
    private val NIE = setOf("Sleep", "Instrumentals")
    /** Worte, die in Album- oder Ordnernamen nur dieses eine bedeuten. */
    private val EINDEUTIG = listOf("psycore", "darkpsy", "dark psy", "hitech psy", "hi tech psy", "psytrance", "goa trance", "forest psy", "hardtek", "hardtekk", "tekk", "drum and bass", "drum n bass", "dnb", "dubstep", "breakcore", "speedcore", "hip hop", "hiphop", "lo fi", "lofi", "techno", "ambient", "deep house", "roots reggae", "psydub", "psybient").map { Stile.marke(it).trim() }.distinct()
    private fun worteAus(t: Titel): List<String> { val s = Stile.marke(t.album + " / " + t.pfad.removePrefix("datei:").replace('\\', '/').split('/').dropLast(1).takeLast(3).joinToString(" / ")); return EINDEUTIG.filter { " $it " in s } }
    /** Sagt nichts über den Klang. */
    private val LEER = setOf("electronic", "electronica", "experimental", "music", "musik", "other", "alternative", "electronic music", "dance", "various", "compilation", "va", "unknown", "misc", "live", "vinyl", "free", "free download", "dj", "remix", "independent", "underground", "electro acoustic", "album", "ep", "single", "soundcloud", "bandcamp", "producer", "netlabel", "label", "beat", "genre", "none", "default", "new", "diy", "instrumental music", "sonstige", "andere", "unbekannt", "elektronisch", "elektronik", "elektronische musik", "electronique", "dj mix", "mix", "club")
    /** Ein Schlagwort, das kein Genre nennt: „Electronic“, ein Ort, eine Jahreszahl. */
    fun sagtNichts(wort: String): Boolean = Stile.marke(wort).trim().let { it.length < 2 || it in LEER || Aehnlich.istOrt(it) || it.all { c -> c.isDigit() || c == ' ' } }
    /** Oberbegriffe: „Melodic Techno“ ist auch Techno. Dahinter, was trotz des Wortes nicht dazugehört. */
    private val OBER = mapOf("techno" to emptyList(), "house" to emptyList(), "ambient" to emptyList(), "electro" to listOf("electro swing"), "jazz" to emptyList(), "metal" to emptyList(), "rock" to emptyList(), "punk" to emptyList(), "industrial" to emptyList(), "noise" to emptyList(), "disco" to emptyList())
    /** Unter welchen Knöpfen ein Titel mit diesen Schlagworten zu finden ist. */
    private fun namen(w: List<String>): Set<String> { val o = HashSet<String>(); for (x in w) { if (sagtNichts(x)) continue; val m = Stile.marke(x); o += m.trim(); for ((k, nicht) in OBER) if (" $k " in m && nicht.none { " $it " in m }) o += k }; return o }

    /**
     * [marken] = Schlagworte des Albums samt Genre der Datei, [hand] = von Hand festgelegt. [ort] macht aus Schlagworten Orte erkennbar.
     * Dauert bei 10.000 Titeln etwa eine Sekunde: nur im Hintergrund.
     */
    fun rechnen(l: List<Titel>, marken: (Titel) -> List<String>, angaben: (String) -> Angaben?, hand: (Titel) -> Map<String, Boolean> = { emptyMap() }, raten: Boolean = true): GenreBild {
        val je = HashMap<String, MutableSet<String>>(); val worte = HashMap<String, List<String>>(); val zahl = HashMap<String, Int>(); val name = HashMap<String, String>()
        for (t in l) { val m = marken(t).flatMap { it.split(',', ';', '/', '|') }.map { it.trim() }.filter { it.isNotEmpty() }; val w = if (m.all { sagtNichts(it) }) m + worteAus(t) else m; val a = angaben(t.id); worte[t.id] = Stile.passende(w.filter { !sagtNichts(it) }, a)
            je[t.id] = LinkedHashSet(Stile.zuordnen(StilFrage(w, t.name, a), hand(t))); for (x in namen(worte[t.id]!!)) zahl.merge(x, 1, Int::plus); for (x in m) name.putIfAbsent(Stile.marke(x).trim(), x) }
        // eigene Knöpfe für Schlagworte, die oft vorkommen und keiner der festen Stile sind
        val fest = Stile.ALLE.mapTo(HashSet()) { Stile.marke(it.name).trim() } + setOf("hiphop", "hitech", "hi tech", "lofi", "lo fi", "dark psy", "psy trance"); val grenze = if (l.size < 60) 3 else maxOf(8, l.size / 150)
        val weitere = zahl.entries.filter { it.value >= grenze && it.key !in fest && ENG.none { s -> Stile.gehoert(it.key, s) } }.sortedByDescending { it.value }.take(14).map { it.key }; val anzeige = weitere.associateWith { (name[it] ?: it).replaceFirstChar(Char::uppercase) }
        for (t in l) { val w = namen(worte[t.id]!!); val a = angaben(t.id); for (x in weitere) if (x in w && !Stile.verfehlt(x, a)) je[t.id]!! += anzeige[x]!! }
        val geahnt = HashSet<String>(); if (raten) ahnen(l, je, worte, angaben, geahnt, hand)
        val o = LinkedHashMap<String, ArrayList<Titel>>(); var offen = 0; for (t in l) { val s = je[t.id]!!; if (s.isEmpty() && worte[t.id]!!.isEmpty()) offen++; for (x in s) o.getOrPut(x) { ArrayList() } += t }
        return GenreBild(o, je, weitere.map { anzeige[it]!! }, geahnt, offen) }

    private class P(val t: Titel, val ort: FloatArray, val a: Angaben, val stile: Set<String>)
    private fun ahnen(l: List<Titel>, je: MutableMap<String, MutableSet<String>>, worte: Map<String, List<String>>, angaben: (String) -> Angaben?, geahnt: MutableSet<String>, hand: (Titel) -> Map<String, Boolean>) {
        // nur wer nichts Brauchbares über sich weiß: „Techno“ am Album heißt nicht, dass jemand den Rest vergessen hat
        val fehlt = l.filter { x -> je[x.id]!!.none { it !in NIE } && worte[x.id].isNullOrEmpty() && hand(x).isEmpty() }; if (fehlt.isEmpty()) return
        val mass = Klangfarbe.Mass(l.mapNotNull { angaben(it.id)?.klang }); fun punkt(t: Titel): P? { val a = angaben(t.id) ?: return null; return P(t, mass.ort(a.klang) ?: return null, a, je[t.id]!!.filterTo(HashSet()) { it !in NIE }) }
        val sicher = l.filter { x -> je[x.id]!!.any { it !in NIE } }; val vor = (if (sicher.size > VORBILDER) sicher.shuffled(java.util.Random(7)).take(VORBILDER) else sicher).mapNotNull { punkt(it) }
        // Wer sonst etwas darüber verrät, vom Sichersten zum Vagsten: dasselbe Album, derselbe Künstler (nicht „Various Artists“), dasselbe Label auf Bandcamp
        val jeAlbum = l.groupBy { it.albumId }; val alben = sicher.filter { it.album.length > 1 && it.album != "Einzelne Titel" }.groupBy { it.albumId }; val kuenstler = HashMap<String, ArrayList<Titel>>(); for (x in sicher) for (n in leute(x)) kuenstler.getOrPut(n) { ArrayList() } += x
        val haeuser = sicher.filter { haus(it) != null }.groupBy { haus(it)!! }.filterValues { h -> h.distinctBy { it.albumId }.size >= 3 }
        fun stimmen(von: List<Titel>, ab: Float): Set<String> { val st = HashMap<String, Float>(); for (x in von) for (s in je[x.id]!!) if (s !in NIE) st.merge(s, 1f / von.size, Float::plus); return st.filterValues { it >= ab }.keys }
        val neu = HashMap<String, Set<String>>(); val weit = FloatArray(vor.size); val reihe = FloatArray(vor.size)
        for (t in fehlt) { val p = punkt(t); val a = angaben(t.id); val stimmen = HashMap<String, Float>(); var summe = 0f
            val sagt = sequence { alben[t.albumId]?.let { if (it.size * 3 >= jeAlbum[t.albumId]!!.size) yield(stimmen(it, 0.6f)) }; for (n in leute(t)) kuenstler[n]?.let { if (it.size >= 2) yield(stimmen(it, 0.6f)) }; haeuser[haus(t)]?.let { yield(stimmen(it, 0.7f)) } }
                .map { s -> s.filterTo(HashSet()) { a == null || passtTempo(it, a) } }.firstOrNull { it.isNotEmpty() }; if (sagt != null) { neu[t.id] = sagt; continue }
            if (p == null || vor.size < 12) continue; stimmen.clear()
            for (i in vor.indices) { weit[i] = Klangfarbe.abstand(p.ort, vor[i].ort); reihe[i] = weit[i] }; java.util.Arrays.sort(reihe); val bis = reihe[minOf(79, reihe.size - 1)]          // erst grob die ähnlichsten 80, dann genau
            val nah = vor.indices.filter { weit[it] <= bis }.map { v -> Pair(vor[v], naehe(p, vor[v])) }.sortedByDescending { it.second }.let { n -> val k = HashMap<String, Int>(); n.filter { (v, _) -> k.merge(v.t.albumId, 1, Int::plus)!! <= 3 }.take(NACHBARN) }
            for ((v, w) in nah) { val g = w * w; summe += g; for (s in v.stile) stimmen.merge(s, g, Float::plus) }
            if (nah.isEmpty() || nah.take(5).map { it.second }.average() < 0.42) continue          // klingt nach nichts, was hier schon ein Genre hat
            val s = stimmen.filter { it.value / summe >= 0.55f && passtTempo(it.key, p.a) }.keys; if (s.isNotEmpty()) neu[t.id] = s.toSet() }
        for ((id, s) in neu) { je[id]!! += s; geahnt += id }
        // Ein Album ist meist aus einem Guss: Steht der größere Teil fest, gilt das auch für die Lücken
        for ((alb, luecken) in fehlt.filter { it.id !in neu && it.album.length > 1 && it.album != "Einzelne Titel" }.groupBy { it.albumId }) { val rest = jeAlbum[alb]!!.filter { x -> je[x.id]!!.any { it !in NIE } }; if (rest.size < 2 || rest.size * 2 < jeAlbum[alb]!!.size) continue; val s = stimmen(rest, 0.65f)
            for (t in luecken) { val a = angaben(t.id); val x = s.filter { a == null || passtTempo(it, a) }; if (x.isNotEmpty()) { je[t.id]!! += x; geahnt += t.id } } } }
    private val VIELE = setOf("va", "various", "variousartists", "unknownartist", "unknown", "verschiedene", "verschiedeneinterpreten", "unbekannt", "unbekannterkünstler", "diverse")
    private val UND = Regex("(?i)\\s+(?:feat\\.?|ft\\.?|vs\\.?|x|and|und|&)\\s+|\\s*[,;/]\\s*")
    /** Wer an dem Titel beteiligt ist. Auf Samplern steht der Künstler oft im Namen des Lieds: „Künstler - Lied“. */
    private fun leute(t: Titel): Set<String> { val o = LinkedHashSet<String>(); o += normName(t.kuenstler); for (x in t.kuenstler.split(UND)) o += normName(x); val i = t.name.indexOf(" - "); if (i > 1) { val v = t.name.substring(0, i); o += normName(v); for (x in v.split(UND)) o += normName(x) }; return o.filterTo(LinkedHashSet()) { it.length > 2 && it !in VIELE } }
    /** Auf Bandcamp: wessen Seite es ist (Künstler oder Label). */
    private fun haus(t: Titel): String? = if (t.quelle != Quelle.BANDCAMP || !t.ort.startsWith("http")) null else t.ort.substringAfter("://").substringBefore('/').lowercase().takeIf { it.isNotEmpty() && it != "bandcamp.com" }
    private fun naehe(a: P, b: P): Float { val k = Klangfarbe.naehe(a.ort, b.ort); val x = a.a.bpm; val y = b.a.bpm; val t = if (x > 0 && y > 0) Aehnlich.tempoNaehe(a.a, b.a) else if (x <= 0 && y <= 0) 0.9f else 0.05f; return k * 0.6f + t * 0.4f * minOf(1f, k * 2.5f) }
    /** Auch wer so klingt wie seine Nachbarn, muss die Klangregel des Stils bestehen (Tempo). */
    private fun passtTempo(stil: String, a: Angaben): Boolean { if (Stile.tempoPasst(stil, a.bpm) == false || Stile.verfehlt(stil, a)) return false; val s = Stile.von(stil) ?: return true; return s.klang(StilFrage(emptyList(), "", a)) }
}
