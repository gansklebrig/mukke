package de.gansklebrig.mukke

import java.util.concurrent.ConcurrentHashMap

/** Eine Arbeit im Hintergrund. [anteil] 0 bis 1; kleiner 0 = Ende nicht absehbar. */
data class Arbeit(val art: String, val text: String, val anteil: Float) { val prozent: Int get() = (anteil * 100).toInt().coerceIn(0, 100); val zeile: String get() = if (anteil < 0) text else "$text · $prozent %" }

/**
 * Was gerade im Hintergrund läuft, für die Anzeige auf Handy und PC. Ohne Android und ohne Sperre: Gemeldet wird aus beliebigen Fäden,
 * und die Oberfläche darf nie auf einen davon warten.
 */
object Taetigkeit {
    /** Reihenfolge = Wichtigkeit für die kurze Anzeige. */
    val ARTEN = listOf("abgleich", "einlesen", "quelle", "laden", "analyse")
    private val da = ConcurrentHashMap<String, Arbeit>()
    /** Wird nach jeder Änderung gerufen, auf irgendeinem Faden. */
    @Volatile var hoerer: () -> Unit = {}
    /** [art] ist einer aus [ARTEN], bei mehreren gleichzeitig mit Zusatz: „quelle:BANDCAMP“. */
    fun setze(art: String, text: String, anteil: Float = -1f) { val n = Arbeit(art, text, if (anteil < 0) -1f else anteil.coerceAtMost(1f)); val alt = da.put(art, n); if (alt == null || alt.zeile != n.zeile) hoerer() }
    fun weg(art: String) { if (da.remove(art) != null) hoerer() }
    val alle: List<Arbeit> get() = da.values.sortedWith(compareBy({ a -> ARTEN.indexOf(a.art.substringBefore(':')).let { if (it < 0) 99 else it } }, { it.art }))
    val oben: Arbeit? get() = alle.firstOrNull()
}
