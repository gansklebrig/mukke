package de.gansklebrig.mukke

/** Der zuletzt gewürfelte Schlaf-Mix. Wer ihn startet, bekommt leise Wiedergabe: nie angehoben, jede Stelle begrenzt ([Nachtbremse]). */
object Nacht {
    @Volatile private var mix: List<String> = emptyList()
    fun merken(l: List<Titel>): List<Titel> { mix = l.map { it.id }; return l }
    /** Genau dieser Mix? Ein Album, dessen Lieder zufällig alle darin vorkommen, spielt ganz normal. */
    fun ist(l: List<Titel>): Boolean { val m = mix; return m.isNotEmpty() && l.size == m.size && l.indices.all { l[it].id == m[it] } }
    /** Sonst hebt Mukke leise Lieder an; zum Einschlafen wird nur abgesenkt. */
    fun gain(a: Angaben?): Float = if (a == null || a.lufs >= 0f) dbZuFaktor(-6f) else dbZuFaktor((-24f - a.lufs).coerceIn(-20f, 0f))
}
