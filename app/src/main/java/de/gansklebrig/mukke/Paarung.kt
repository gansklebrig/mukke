package de.gansklebrig.mukke

/**
 * Welche eigenen Dateien stammen aus welchem Bandcamp-Kauf? Die Namen stimmen selten genau: Labels stehen als Künstler da,
 * „EP“ fehlt, im Titel steckt noch einmal der Künstler. Darum zählt zuerst der Albumname in loser Schreibweise, dann ein Beleg:
 * verwandter Künstler oder genug gleiche Lieder. Kein Android, darum testbar.
 */
object Paarung {
    private val KLAMMER = Regex("[(\\[{][^)\\]}]*[)\\]}]"); private val ENDE = Regex("(?i)[\\s\\-–,:]+(ep|e\\.p\\.|lp|album|single|va|v/a|compilation)\\s*$"); private val NUMMER = Regex("^\\s*\\d{1,3}\\s*[-.–)]\\s*")
    private fun glatt(s: String) = java.text.Normalizer.normalize(s.lowercase().replace("ß", "ss").replace("&", "and").replace("ø", "o").replace("æ", "ae"), java.text.Normalizer.Form.NFD).filter { it.isLetterOrDigit() }
    /** „Nebel (Remastered) EP“ → „nebel“; bleibt nichts übrig, zählt der ganze Name. */
    fun lose(s: String): String { val k = s.replace(KLAMMER, " ").replace(ENDE, ""); return glatt(k).ifEmpty { glatt(s).ifEmpty { s.trim() } } }
    /** Album- oder Titelname ohne vorangestellten Künstler („Reh - Nebel“). */
    private fun ohneWer(name: String, wer: Collection<String>): Set<String> { val o = linkedSetOf(lose(name)); val i = name.indexOf(" - "); if (i > 0) { val vorn = glatt(name.substring(0, i)); if (wer.any { val w = glatt(it); w.length > 1 && (w == vorn || w in vorn || vorn in w && vorn.length > 3) }) o += lose(name.substring(i + 3)) }; return o }
    private fun verwandt(a: String, b: String): Boolean { val x = glatt(a); val y = glatt(b); if (x.isEmpty() || y.isEmpty()) return false; return x == y || minOf(x.length, y.length) >= 4 && (x in y || y in x) }
    private fun titelNamen(t: Titel) = ohneWer(t.name.replace(NUMMER, ""), listOf(t.kuenstler))
    private fun laengeGut(a: Titel, b: Titel) = a.dauerMs == 0L || b.dauerMs == 0L || Math.abs(a.dauerMs - b.dauerMs) < 4000
    private fun gleich(a: List<Titel>, b: List<Titel>): Int { val n = b.map { Pair(it, titelNamen(it)) }; return a.count { x -> val m = titelNamen(x); n.any { (y, k) -> laengeGut(x, y) && k.any { it in m } } } }

    /** Eigenes Album → Kauf. [titel] liefert, was bekannt ist; bei Käufen kann das noch leer sein. */
    fun alben(eigene: List<Album>, kaeufe: List<Album>, titel: (Album) -> List<Titel>): Map<String, String> {
        val nach = HashMap<String, ArrayList<Album>>(); for (k in kaeufe) for (n in ohneWer(k.name, listOf(k.kuenstler))) nach.getOrPut(n) { ArrayList() } += k
        val o = HashMap<String, String>()
        for (e in eigene) { val t by lazy(LazyThreadSafetyMode.NONE) { titel(e) }; val wer = (listOf(e.kuenstler)); val moeglich = ohneWer(e.name, wer).flatMap { nach[it] ?: emptyList() }.distinctBy { it.id }; if (moeglich.isEmpty()) continue
            val bewertet = moeglich.mapNotNull { k -> val kt = titel(k); val w = verwandt(e.kuenstler, k.kuenstler) || ohneWer(e.name, listOf(k.kuenstler)).size > 1; val g = if (kt.isEmpty() || t.isEmpty()) -1f else gleich(t, kt) / minOf(t.size, kt.size).toFloat()
                // Lieder widersprechen: ein anderes Album mit gleichem Namen
                if (g in 0f..0.34f) null else if (g >= 0.5f) Pair(k, 2 + g + if (w) 1 else 0) else if (w) Pair(k, 1.5f) else if (g < 0 && moeglich.size == 1 && lose(k.name).length >= 9 && t.map { it.kuenstler }.distinct().size > 1) Pair(k, 1f) else null }
            bewertet.maxByOrNull { it.second }?.let { o[e.id] = it.first.id } }
        return o }
    /** Gekaufter Titel → eigene Datei, innerhalb schon gepaarter Alben. */
    fun titel(eigene: List<Titel>, kauf: List<Titel>): Map<String, Titel> { val frei = eigene.toMutableList(); val o = HashMap<String, Titel>()
        for (k in kauf) { val n = titelNamen(k); val x = frei.filter { e -> laengeGut(e, k) && titelNamen(e).any { it in n } }.minByOrNull { if (it.nr == k.nr) 0 else 1 } ?: continue; o[k.id] = x; frei -= x }
        // Rest über die Nummer, wenn auch die Länge sekundengenau passt
        for (k in kauf) if (k.id !in o && k.nr > 0 && k.dauerMs > 0) frei.firstOrNull { it.nr == k.nr && it.dauerMs > 0 && Math.abs(it.dauerMs - k.dauerMs) < 1500 }?.let { o[k.id] = it; frei -= it }
        return o }
}
