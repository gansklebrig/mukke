package de.gansklebrig.mukke

import java.io.RandomAccessFile

/** Angaben und Länge einer Musikdatei. */
class Schild(val name: String, val kuenstler: String, val album: String, val nr: Int, val genre: String, val jahr: Int, val dauerMs: Long)

/**
 * Liest Titelangaben und Länge direkt aus MP3 und FLAC, mit wenigen Zugriffen am Dateianfang. Das Windows-Programm muss so nicht für jede
 * Datei ffprobe starten – bei Tausenden Liedern legte das den ganzen Rechner lahm. Bei allem Ungewöhnlichen null: Dann fragt der Aufrufer ffprobe.
 */
object Schilder {
    fun lesen(pfad: String): Schild? = try { RandomAccessFile(pfad, "r").use { r -> val k = ByteArray(10); if (r.length() < 200) return null; r.readFully(k)
        if (k[0] == 'I'.code.toByte() && k[1] == 'D'.code.toByte() && k[2] == '3'.code.toByte()) mp3(r, k) else if (String(k, 0, 4, Charsets.ISO_8859_1) == "fLaC") flac(r) else null } } catch (_: java.io.IOException) { null } catch (_: IndexOutOfBoundsException) { null }

    private fun u(b: ByteArray, i: Int) = b[i].toInt() and 255
    private fun gross(b: ByteArray, i: Int) = (u(b, i) shl 24) or (u(b, i + 1) shl 16) or (u(b, i + 2) shl 8) or u(b, i + 3)
    private fun sieben(b: ByteArray, i: Int) = (u(b, i) shl 21) or (u(b, i + 1) shl 14) or (u(b, i + 2) shl 7) or u(b, i + 3)
    private fun zahl(s: String) = s.substringBefore('/').trim().toIntOrNull() ?: 0
    private fun jahr(s: String) = Regex("\\d{4}").find(s)?.value?.toInt() ?: 0

    private fun mp3(r: RandomAccessFile, k: ByteArray): Schild? {
        val v = u(k, 3); if (v != 3 && v != 4 || u(k, 5) and 0xF0 != 0 || (6..9).any { u(k, it) > 127 }) return null          // v2.2, Umschreibungen, Zusatzkopf: selten, macht ffprobe
        val lang = sieben(k, 6); val ende = 10L + lang; if (ende >= r.length()) return null
        val f = HashMap<String, String>(); var p = 10L; val h = ByteArray(10)
        while (p + 10 < ende) { r.seek(p); r.readFully(h); if (h[0].toInt() == 0) break; val art = String(h, 0, 4, Charsets.ISO_8859_1); if (!art.all { it in 'A'..'Z' || it in '0'..'9' }) return null
            val n = if (v == 4) { if ((4..7).any { u(h, it) > 127 }) return null; sieben(h, 4) } else gross(h, 4); if (n < 0 || p + 10 + n > ende) return null
            if (art in ARTEN) { if (u(h, 9) != 0 || n > 4000) return null; val b = ByteArray(n); r.readFully(b); f[art] = text(b) }; p += 10 + n }
        if (f["TIT2"].isNullOrBlank()) return null; val g = f["TCON"].orEmpty(); if (g.startsWith("(") || g.toIntOrNull() != null) return null          // alte Nummern-Genres
        return Schild(f["TIT2"]!!, f["TPE1"].orEmpty(), f["TALB"].orEmpty(), zahl(f["TRCK"].orEmpty()), g, jahr(f["TDRC"] ?: f["TYER"].orEmpty()), laenge(r, ende) ?: return null) }
    private val ARTEN = setOf("TIT2", "TPE1", "TALB", "TRCK", "TCON", "TDRC", "TYER")
    /** Mehrere Werte trennt v2.4 mit Null; ffprobe zeigt sie mit Strichpunkt. */
    private fun text(b: ByteArray): String { if (b.isEmpty()) return ""; val n = b.size - 1; val s = when (u(b, 0)) { 0 -> String(b, 1, n, charset("windows-1252")); 1 -> String(b, 1, n, Charsets.UTF_16); 2 -> String(b, 1, n, Charsets.UTF_16BE); 3 -> String(b, 1, n, Charsets.UTF_8); else -> "" }; return s.trim('\u0000', '\uFEFF', ' ').split('\u0000').joinToString(";") { it.trim('\uFEFF') } }

    private val KBIT1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320); private val KBIT2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160); private val HERTZ = intArrayOf(44100, 48000, 32000)
    /** Ein Tonstück (Layer III): Länge in Bytes, Töne darin, Töne je Sekunde, Bitrate; null = keins. */
    private class Stueck(val bytes: Int, val toene: Int, val hertz: Int, val kbit: Int, val eins: Boolean, val mono: Boolean)
    private fun stueck(b: ByteArray, i: Int): Stueck? { if (u(b, i) != 0xFF || u(b, i + 1) and 0xE0 != 0xE0) return null; val v = u(b, i + 1) shr 3 and 3; if (v == 1 || u(b, i + 1) shr 1 and 3 != 1) return null; val k = u(b, i + 2) shr 4; val hz = u(b, i + 2) shr 2 and 3; if (k == 0 || k == 15 || hz == 3) return null
        val eins = v == 3; val kb = if (eins) KBIT1[k] else KBIT2[k]; val h = HERTZ[hz] / (if (eins) 1 else if (v == 2) 2 else 4); val t = if (eins) 1152 else 576; return Stueck(t / 8 * kb * 1000 / h + (u(b, i + 2) shr 1 and 1), t, h, kb, eins, u(b, i + 3) shr 6 == 3) }
    private fun laenge(r: RandomAccessFile, ab: Long): Long? { r.seek(ab); val b = ByteArray(minOf(16384L, r.length() - ab).toInt()); r.readFully(b); var i = 0; while (i < b.size - 4 && stueck(b, i) == null) { i++; if (i > 4096) return null }; val s = stueck(b, i) ?: return null
        val x = i + 4 + (if (s.eins) (if (s.mono) 17 else 32) else if (s.mono) 9 else 17); val wort = String(b, x, 4, Charsets.ISO_8859_1)
        if (wort == "Xing" || wort == "Info") { if (u(b, x + 7) and 1 == 0) return null; val n = gross(b, x + 8).toLong(); if (n <= 0) return null; return n * s.toene * 1000 / s.hertz }
        if (String(b, i + 36, 4, Charsets.ISO_8859_1) == "VBRI") return null
        // gleichbleibende Bitrate? Nur wenn auch die nächsten Stücke dieselbe haben
        var j = i; var n = 0; while (n < 12) { j += stueck(b, j)?.takeIf { it.kbit == s.kbit && it.hertz == s.hertz }?.bytes ?: return null; n++; if (j > b.size - 8) break }; if (n < 5) return null; return (r.length() - ab - i) * 8 / s.kbit }

    private fun flac(r: RandomAccessFile): Schild? { var p = 4L; val h = ByteArray(4); var ms = 0L; val f = HashMap<String, String>(); var n = 0
        while (n++ < 40) { r.seek(p); r.readFully(h); val art = u(h, 0) and 127; val lang = (u(h, 1) shl 16) or (u(h, 2) shl 8) or u(h, 3)
            if (art == 0) { val b = ByteArray(18); r.readFully(b); val hz = (u(b, 10) shl 12) or (u(b, 11) shl 4) or (u(b, 12) shr 4); val toene = ((u(b, 13) and 15).toLong() shl 32) or (gross(b, 14).toLong() and 0xffffffffL); if (hz == 0 || toene == 0L) return null; ms = toene * 1000 / hz }
            if (art == 4) { if (lang > 2_000_000) return null; val b = ByteArray(lang); r.readFully(b); val klein = { i: Int -> (u(b, i + 3) shl 24) or (u(b, i + 2) shl 16) or (u(b, i + 1) shl 8) or u(b, i) }; var i = 4 + klein(0); val zahl = klein(i); if (zahl !in 0..5000) return null; i += 4; repeat(zahl) { val l = klein(i); if (l < 0) return null; val s = String(b, i + 4, l, Charsets.UTF_8); i += 4 + l; val k = s.substringBefore('=').lowercase(); val w = s.substringAfter('=', "").trim(); if (w.isNotEmpty()) f[k] = f[k]?.let { "$it;$w" } ?: w } }
            if (u(h, 0) and 128 != 0) break; p += 4 + lang }
        if (ms == 0L || f["title"].isNullOrBlank()) return null; return Schild(f["title"]!!, f["artist"].orEmpty(), f["album"].orEmpty(), zahl(f["tracknumber"] ?: f["track"].orEmpty()), f["genre"].orEmpty(), jahr(f["date"] ?: f["year"].orEmpty()), ms) }
}
