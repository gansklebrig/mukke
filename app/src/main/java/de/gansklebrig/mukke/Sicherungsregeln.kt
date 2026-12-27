package de.gansklebrig.mukke

/** Was aus einer Sicherungsdatei übernommen werden darf. Kein Android, darum testbar: Die Datei kann beschädigt oder von jemand anderem sein. */
object Sicherungsregeln {
    /** Geheimes und alles, was nur zu diesem einen Handy oder Augenblick gehört. */
    private val NIE = setOf("bereit", "scName", "analyseWunsch", "boxenAn", "podAuto", "widgetListen", "offenGehoert", "ausgangZuletzt", "scSchlange", "abArt", "abOrt", "abGeraet", "abName", "abVerlaufAb")
    fun darf(k: String) = !k.startsWith("g_") && !k.startsWith("schlange") && !k.endsWith("Stand") && k !in NIE
    /** Zahlen außerhalb davon brächten die App durcheinander (Tempo 0, keine Spalte …). */
    private val GRENZEN = mapOf("blendSekunden" to 1..30, "zielLaut" to -30..-5, "merkenAbMin" to 1..600, "podTempo" to 50..200, "spalten" to 1..6, "limitGb" to 0..10_000, "pufferMb" to 100..100_000, "serverKbit" to 0..320, "podLadenZahl" to 0..50, "albumPreis" to 0..1000, "klangArt" to 0..20)

    /** Der Wert, wie er gespeichert werden darf, oder null. [art] = Typ der Einstellung in dieser Fassung (null = gibt es nicht). */
    fun annehmen(k: String, v: Any?, art: Class<*>?): Any? = if (!darf(k)) null else when {
        art == java.lang.Boolean.TYPE && v is Boolean -> v
        art == Integer.TYPE && v is Int -> GRENZEN[k]?.let { v.coerceIn(it) } ?: v
        art == String::class.java && v is String && v.length < 2_000_000 -> when (k) {
            "zynthian" -> if (v.isEmpty() || imHeimnetz(v)) v else null
            "boxen" -> v.split('\n').filter { z -> z.split('\t').let { it.size == 4 && it.drop(1).all { u -> u.isEmpty() || imHeimnetz(u) } } }.joinToString("\n")
            else -> v }
        else -> null
    }
    /** Zeigt die Sicherung auf einen anderen Server, darf das hier gespeicherte Passwort nicht dorthin gehen: diese Geheimnisse löschen. */
    fun vergessen(neu: Map<String, Any>, alt: (String) -> String): Set<String> { val anders = { k: String -> k in neu && neu[k] != alt(k) }; val o = LinkedHashSet<String>()
        if (anders("serverAdresse") || anders("serverName")) o += "g_serverWort"; if (anders("davAdresse") || anders("davName")) o += "g_davWort"; if (anders("odKennung")) o += "g_odErneuern"; return o }

    /** Kennungen, die auf jedem Handy gleich sind. „lokal:“ gehört nicht dazu: die Nummern vergibt Android, auf einem anderen Handy ist es ein anderes Lied. */
    fun bleibtGleich(id: String) = listOf("bct:", "srv:", "dav:", "od:", "pod:", "buch:").any { id.startsWith(it) }
    /** Hörverlauf für dieses Handy: Unsinniges raus, fremde Nummern dem richtigen Lied zuordnen. [finde] sucht nach Künstler und Name. */
    fun verlauf(l: List<Gehoert>, name: (String) -> String?, finde: (Gehoert) -> String?, jetzt: Long): List<Gehoert> { val schon = HashMap<String, String>()
        return l.filter { it.zeit in 1..jetzt + 86400 && it.sek > 0 && it.name.isNotEmpty() }.map { g ->
            val id = if (!g.id.startsWith("lokal:") && !g.id.startsWith("weg:") || name(g.id) == g.name) g.id else schon.getOrPut(g.id + "|" + g.kuenstler + "|" + g.name) { finde(g) ?: ("weg:" + g.id.removePrefix("weg:")) }
            Gehoert(g.zeit, id, g.sek.coerceAtMost(86400), g.name, g.kuenstler, g.album) } }
}
