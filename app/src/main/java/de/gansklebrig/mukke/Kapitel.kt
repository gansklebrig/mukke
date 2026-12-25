package de.gansklebrig.mukke

/** Ein Kapitel ab [ms]. */
data class Kapitel(val ms: Long, val name: String) { val werbung: Boolean get() = Kapitelwerk.istWerbung(name) }

/** Kapitel lesen und benutzen. Kein Android, darum testbar. Gemerkt werden sie als Zeilen „Millisekunden, Tab, Name“. */
object Kapitelwerk {
    fun schreiben(l: List<Kapitel>) = l.joinToString("\n") { "${it.ms}\t${it.name.replace('\t', ' ').replace('\n', ' ')}" }
    fun lesen(s: String): List<Kapitel> = ordnen(s.split('\n').mapNotNull { z -> val t = z.indexOf('\t'); if (t < 0) null else z.substring(0, t).toLongOrNull()?.let { Kapitel(it, z.substring(t + 1)) } })
    private fun ordnen(l: List<Kapitel>) = l.filter { it.ms >= 0 && it.name.isNotBlank() }.map { it.copy(name = it.name.trim().take(160)) }.sortedBy { it.ms }.distinctBy { it.ms }.take(500)

    /** „01:02:03.500“ (Podlove). */
    fun zeit(s: String): Long = Rss.dauer(s.trim().replace(',', '.')).let { if (it == 0L && s.none { c -> c in '0'..'9' }) -1 else it }
    /** Kapitel-Datei nach „Podcasting 2.0“. */
    fun ausJson(s: String): List<Kapitel> = try { ordnen(((Json.lesen(s) as? Map<*, *>)?.get("chapters") as? List<*>).orEmpty().mapNotNull { x -> val m = x as? Map<*, *> ?: return@mapNotNull null
        if (m["toc"] == false) return@mapNotNull null; val a = m["startTime"] as? Double ?: return@mapNotNull null; Kapitel((a * 1000).toLong(), m["title"] as? String ?: return@mapNotNull null) }) } catch (_: Exception) { emptyList() }
    private val ZEILE = Regex("^\\W*(?:(\\d{1,2}):)?(\\d{1,3}):([0-5]\\d)\\b\\W*(.*\\S)\\s*$")
    /** Zeitangaben in der Beschreibung. Nur wenn es wirklich nach einer Liste aussieht: mindestens drei, aufsteigend, vom Anfang an. */
    fun ausText(s: String, dauerMs: Long): List<Kapitel> { val l = s.split('\n').mapNotNull { z -> ZEILE.find(z)?.let { m -> val (h, min, sek, n) = m.destructured; Kapitel(((h.ifEmpty { "0" }.toLong() * 60 + min.toLong()) * 60 + sek.toLong()) * 1000, n) } }
        return if (l.size >= 3 && l.zipWithNext().all { (a, b) -> b.ms > a.ms } && l[0].ms < 10 * 60_000 && (dauerMs <= 0 || l.last().ms < dauerMs)) ordnen(l) else emptyList() }

    // ---- ID3 (Kapitel in der MP3 selbst) ----
    private fun u(b: ByteArray, i: Int) = b[i].toInt() and 255
    private fun gross(b: ByteArray, i: Int) = (u(b, i).toLong() shl 24) or (u(b, i + 1).toLong() shl 16) or (u(b, i + 2).toLong() shl 8) or u(b, i + 3).toLong()
    private fun sieben(b: ByteArray, i: Int) = (u(b, i) shl 21) or (u(b, i + 1) shl 14) or (u(b, i + 2) shl 7) or u(b, i + 3)
    /** Wie lang der ID3-Kopf ganz ist (aus den ersten 10 Bytes), 0 = keiner. */
    fun id3Laenge(b: ByteArray): Int = if (b.size < 10 || b[0] != 'I'.code.toByte() || b[1] != 'D'.code.toByte() || b[2] != '3'.code.toByte() || (6..9).any { u(b, it) > 127 }) 0 else sieben(b, 6) + 10
    fun ausId3(roh: ByteArray): List<Kapitel> {
        val lang = id3Laenge(roh); if (lang == 0) return emptyList(); val v = u(roh, 3); if (v != 3 && v != 4) return emptyList()
        var b = roh.copyOfRange(10, minOf(lang, roh.size)); val merk = u(roh, 5)
        if (merk and 0x80 != 0 && v == 3) b = ohneFuellung(b)
        var i = 0; if (merk and 0x40 != 0 && b.size > 4) i = if (v == 4) sieben(b, 0) else gross(b, 0).toInt() + 4
        val l = ArrayList<Kapitel>()
        try { rahmen(b, i, b.size, v) { n, ab, bis -> if (n == "CHAP") { var p = ab; while (p < bis && b[p] != 0.toByte()) p++; p++
            if (p + 16 <= bis) { val start = gross(b, p); var name = ""; rahmen(b, p + 16, bis, v) { m, x, y -> if (m == "TIT2") name = text(b, x, y) }; if (name.isNotBlank()) l += Kapitel(start, name) } } } } catch (_: IndexOutOfBoundsException) { }
        return ordnen(l)
    }
    private inline fun rahmen(b: ByteArray, ab: Int, bis: Int, v: Int, f: (String, Int, Int) -> Unit) { var i = ab
        while (i >= 0 && i + 10 <= bis && b[i] != 0.toByte()) { val n = String(b, i, 4, Charsets.ISO_8859_1); val g = if (v == 4) sieben(b, i + 4).toLong() else gross(b, i + 4); if (g <= 0 || i + 10 + g > bis) return; val e = i + 10 + g.toInt(); f(n, i + 10, e); i = e } }
    private fun ohneFuellung(b: ByteArray): ByteArray { val o = java.io.ByteArrayOutputStream(b.size); var i = 0; while (i < b.size) { o.write(u(b, i)); if (u(b, i) == 255 && i + 1 < b.size && b[i + 1] == 0.toByte()) i++; i++ }; return o.toByteArray() }
    private fun text(b: ByteArray, ab: Int, bis: Int): String { if (bis - ab < 2) return ""
        return String(b, ab + 1, bis - ab - 1, when (u(b, ab)) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }).trim('\u0000', ' ', '\uFEFF') }

    // ---- Benutzen ----
    /** Nummer des Kapitels an der Stelle [ms], -1 = noch davor. */
    fun bei(l: List<Kapitel>, ms: Long): Int { var n = -1; for (i in l.indices) if (l[i].ms <= ms) n = i else break; return n }
    private val WERBUNG = Regex("(?i)^\\W*(?:(?:die |kurze |unsere |mehr )?werbung|werbe(?:pause|block|partner|unterbrechung)|anzeige|sponsor(?:ed|ing|en|s)?|unser(?:e)? (?:sponsor(?:en)?|partner)|advert(?:isement|ising|s)?|ads?|ad[- ]?break|commercial|promo)(?:\\W*$|\\s*[:–(\\[|/-].*|\\s+(?:\\d+|von|by|für|mit|break|ende|teil).*)")
    private val KLAMMER = Regex("(?i)[(\\[](?:werbung|anzeige|ad|sponsored?|sponsor)[)\\]]")
    /** Nur eindeutige Namen: „Werbung“, „Anzeige: Firma“ – aber nicht „Anzeige gegen Unbekannt“ oder „Werbung im Wandel der Zeit“. */
    fun istWerbung(name: String) = WERBUNG.containsMatchIn(name) || KLAMMER.containsMatchIn(name)
    /** Steht [ms] in einem Werbe-Kapitel: Ende der Werbung (mehrere hintereinander zählen als eine). null = nichts zu überspringen. */
    fun nachWerbung(l: List<Kapitel>, ms: Long, lassen: Set<Long>): Long? { var i = bei(l, ms); if (i < 0 || !l[i].werbung || l[i].ms in lassen) return null; while (i < l.size && l[i].werbung) i++; return l.getOrNull(i)?.ms?.takeIf { it - ms > 1500 } }
}
