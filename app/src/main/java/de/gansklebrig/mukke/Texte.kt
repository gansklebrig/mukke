package de.gansklebrig.mukke

import java.io.InputStream

/** Songtext: Zeilen mit Zeit (ms) oder -1, wenn der Text keine Zeiten hat. */
data class Songtext(val zeilen: List<Pair<Long, String>>, val woher: String) {
    val mitZeiten: Boolean get() = zeilen.any { it.first >= 0 }
    fun zeileBei(ms: Long): Int { var n = -1; for ((i, z) in zeilen.withIndex()) if (z.first in 0..ms) n = i; return n }
}

fun lrcLesen(text: String, woher: String): Songtext? {
    val marke = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    val versatz = Regex("(?i)\\[offset:\\s*([+-]?\\d+)]").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0
    val l = ArrayList<Pair<Long, String>>()
    var zeiten = false
    for (z in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
        val m = marke.findAll(z).toList()
        if (m.isEmpty()) { if (!Regex("^\\[[a-zA-Z]+:.*]$").matches(z.trim())) l += Pair(-1L, z.trim()); continue }
        zeiten = true
        val inhalt = z.substring(m.last().range.last + 1).replace(Regex("<\\d+:\\d+[.:]\\d+>"), "").trim()
        for (e in m) {
            val b = e.groupValues[3]; val ms = if (b.isEmpty()) 0 else b.padEnd(3, '0').take(3).toLong()
            l += Pair(maxOf(0, e.groupValues[1].toLong() * 60000 + e.groupValues[2].toLong() * 1000 + ms - versatz), inhalt)
        }
    }
    val fertig = if (zeiten) l.filter { it.first >= 0 }.sortedBy { it.first } else l.dropWhile { it.second.isEmpty() }.dropLastWhile { it.second.isEmpty() }
    return if (fertig.none { it.second.isNotEmpty() }) null else Songtext(fertig, woher)
}

/** Holt eingebetteten Songtext aus MP3 (ID3v2 USLT) oder FLAC (Vorbis-Kommentar). */
fun eingebetteterText(ein: InputStream): String? = try {
    val kopf = ByteArray(10); if (voll(ein, kopf, 10) < 10) null
    else if (kopf[0] == 'I'.code.toByte() && kopf[1] == 'D'.code.toByte() && kopf[2] == '3'.code.toByte()) id3(ein, kopf)
    else if (String(kopf, 0, 4, Charsets.ISO_8859_1) == "fLaC") flac(ein, kopf)
    else null
} catch (_: Exception) { null }

private fun voll(e: InputStream, b: ByteArray, n: Int): Int { var g = 0; while (g < n) { val k = e.read(b, g, n - g); if (k < 0) break; g += k }; return g }
private fun ueberspringen(e: InputStream, n: Long) { var r = n; val b = ByteArray(8192); while (r > 0) { val k = e.read(b, 0, minOf(r, 8192L).toInt()); if (k < 0) return; r -= k } }
private fun u(b: Byte) = b.toInt() and 255
private fun sync(b: ByteArray, i: Int) = (u(b[i]) shl 21) or (u(b[i + 1]) shl 14) or (u(b[i + 2]) shl 7) or u(b[i + 3])
private fun be(b: ByteArray, i: Int) = (u(b[i]) shl 24) or (u(b[i + 1]) shl 16) or (u(b[i + 2]) shl 8) or u(b[i + 3])

private fun id3(e: InputStream, kopf: ByteArray): String? {
    val v = kopf[3].toInt(); if (v < 3) return null
    var rest = sync(kopf, 6)
    val f = ByteArray(10)
    while (rest > 10) {
        if (voll(e, f, 10) < 10 || f[0].toInt() == 0) return null
        val g = if (v >= 4) sync(f, 4) else be(f, 4)
        rest -= 10 + g
        if (g <= 0 || rest < 0) return null
        if (String(f, 0, 4, Charsets.ISO_8859_1) != "USLT" || g > 400_000) { ueberspringen(e, g.toLong()); continue }
        val d = ByteArray(g); if (voll(e, d, g) < g) return null
        val art = d[0].toInt()
        val satz = when (art) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        var i = 4                                                   // Kodierung + Sprache, dann Beschreibung bis Null
        if (art == 1 || art == 2) { while (i + 1 < g && !(d[i].toInt() == 0 && d[i + 1].toInt() == 0)) i += 2; i += 2 } else { while (i < g && d[i].toInt() != 0) i++; i++ }
        if (i >= g) return null
        return String(d, i, g - i, satz).trim('\u0000', '\uFEFF', ' ', '\n').ifEmpty { null }
    }
    return null
}

private fun flac(e: InputStream, schon: ByteArray): String? {
    var vor = schon.copyOfRange(4, 10)                              // 6 Bytes sind schon gelesen
    fun lies(n: Int): ByteArray { val b = ByteArray(n); val k = minOf(n, vor.size); System.arraycopy(vor, 0, b, 0, k); vor = vor.copyOfRange(k, vor.size)
        if (k < n) { val r = ByteArray(n - k); if (voll(e, r, n - k) < n - k) throw java.io.EOFException(); System.arraycopy(r, 0, b, k, n - k) }; return b }
    while (true) {
        val k = lies(4); val g = (u(k[1]) shl 16) or (u(k[2]) shl 8) or u(k[3])
        if ((k[0].toInt() and 127) == 4) {
            val d = lies(g); fun le(i: Int) = u(d[i]) or (u(d[i + 1]) shl 8) or (u(d[i + 2]) shl 16) or (u(d[i + 3]) shl 24)
            var i = 4 + le(0); val n = le(i); i += 4
            repeat(n) { val l = le(i); val s = String(d, i + 4, l, Charsets.UTF_8); i += 4 + l
                val name = s.substringBefore('=').uppercase(); if (name == "LYRICS" || name == "UNSYNCEDLYRICS" || name == "SYNCEDLYRICS") return s.substringAfter('=').trim().ifEmpty { null } }
            return null
        }
        if (g > 0) { if (g > 20_000_000) return null; lies(g) }
        if (k[0].toInt() and 128 != 0) return null
    }
}

/** M3U8: Playlists mit anderen Programmen tauschen (Mixxx, VLC, Taschen-DJ …). */
object M3u {
    data class Eintrag(val pfad: String, val kuenstler: String, val name: String, val dauerS: Int)
    fun schreiben(name: String, e: List<Eintrag>): String = buildString {
        append("#EXTM3U\n#PLAYLIST:").append(name.replace('\n', ' ')).append('\n')
        for (t in e) { append("#EXTINF:").append(t.dauerS).append(',').append(t.kuenstler.replace('\n', ' ')).append(" - ").append(t.name.replace('\n', ' ')).append('\n').append(t.pfad.replace('\n', ' ')).append('\n') }
    }
    fun lesen(text: String): Pair<String, List<Eintrag>> {
        var name = ""; val l = ArrayList<Eintrag>(); var info = ""; var dauer = 0
        for (z in text.removePrefix("\uFEFF").lines().map { it.trim() }) when {
            z.startsWith("#PLAYLIST:") -> name = z.substring(10).trim()
            z.startsWith("#EXTINF:") -> { dauer = z.substring(8).substringBefore(',').trim().substringBefore(' ').toDoubleOrNull()?.toInt() ?: 0; info = z.substringAfter(',', "") }
            z.isEmpty() || z.startsWith("#") -> {}
            else -> {
                val basis = info.ifEmpty { z.replace('\\', '/').substringAfterLast('/').substringBeforeLast('.').replace(Regex("^\\d{1,3}[ ._-]+"), "") }
                val t = basis.split(" - ", limit = 2)
                l += Eintrag(z, if (t.size == 2) t[0].trim() else "", (if (t.size == 2) t[1] else basis).trim(), dauer); info = ""; dauer = 0
            }
        }
        return Pair(name, l)
    }

    /** Sucht einen Eintrag in der eigenen Musik: erst Künstler + Titel, sonst Titel allein, wenn er eindeutig ist. */
    fun finden(e: Eintrag, nachSchluessel: Map<String, Titel>, nachName: Map<String, List<Titel>>): Titel? =
        nachSchluessel[normName(e.kuenstler) + "|" + normTitel(e.name)] ?: nachName[normTitel(e.name)]?.let { l ->
            l.singleOrNull() ?: l.firstOrNull { e.dauerS > 0 && kotlin.math.abs(it.dauerMs / 1000 - e.dauerS) <= 3 }
        }
}
