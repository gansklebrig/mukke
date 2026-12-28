package de.gansklebrig.mukke

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Läden, in denen man Hörbücher als Dateien ohne Kopierschutz kauft. Bezahlt wird immer dort. */
class BuchLaden(val name: String, val info: String, private val start: String, private val suche: String) { fun adresse(frage: String): String = if (frage.isBlank()) start else suche + java.net.URLEncoder.encode(frage.trim(), "UTF-8") }
val BUCHLAEDEN = listOf(
    BuchLaden("Thalia", "MP3 zum Behalten, auch ohne Abo", "https://www.thalia.de/", "https://www.thalia.de/suche?sq="),
    BuchLaden("Libro.fm", "ohne Kopierschutz, Preise in Dollar", "https://libro.fm/", "https://libro.fm/search?q="))

/** Ein gekauftes ZIP zum Hörbuch-Ordner machen. Kein Android, darum testbar. */
object BuchImport {
    val ENDUNGEN = AUDIO_ENDUNGEN + "m4b"
    private const val MAX_DATEIEN = 5000; private const val MAX_BYTES = 20_000_000_000L
    class Inhalt(val ton: Int, val bytes: Long)
    fun istTon(name: String) = name.substringAfterLast('.', "").lowercase() in ENDUNGEN && !name.substringAfterLast('/').startsWith(".")
    private fun istBild(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png")
    /** Ein Datei- oder Ordnername, den Windows und Android nehmen. */
    fun sauber(s: String): String { val t = s.map { if (it.code < 32 || it in "\\/:*?\"<>|") ' ' else it }.joinToString("").replace(Regex("\\s+"), " ").trim(' ', '.').take(90).trim(' ', '.'); return if (t.isEmpty() || Regex("(?i)con|prn|aux|nul|com\\d|lpt\\d").matches(t.substringBefore('.'))) "Hörbuch $t".trim() else t }
    /** Aus dem Namen der geladenen Datei: ohne Endung und ohne „(1)“ vom zweiten Laden. */
    fun nameAus(datei: String): String { val o = datei.substringAfterLast('/').let { if (it.substringAfterLast('.', "").lowercase() in ENDUNGEN + "zip") it.substringBeforeLast('.') else it }; return sauber(o.replace('_', ' ').replace(Regex("\\s*\\(\\d+\\)$"), "")) }
    private fun oeffnen(f: File): ZipFile = try { ZipFile(f, Charsets.UTF_8) } catch (e: IllegalArgumentException) { ZipFile(f, Charsets.ISO_8859_1) } catch (e: java.util.zip.ZipException) { ZipFile(f, Charsets.ISO_8859_1) }
    private fun eintraege(z: ZipFile): List<ZipEntry> = z.entries().asSequence().filter { !it.isDirectory && !it.name.contains("__MACOSX") }.take(MAX_DATEIEN).toList()
    /** Was steckt drin? null = kein lesbares ZIP (auch: noch nicht fertig geladen). */
    fun ansehen(f: File): Inhalt? = try { oeffnen(f).use { z -> val l = eintraege(z).filter { istTon(it.name) }; Inhalt(l.size, l.sumOf { maxOf(0, it.size) }) } } catch (_: Exception) { null }
    /** Wohin im Buchordner: Gemeinsame Oberordner fallen weg, „CD 1“ bleibt. Nie ein Weg nach draußen („..“). */
    fun wege(namen: List<String>): List<String> { val teile = namen.map { n -> n.replace('\\', '/').split('/').filter { it.isNotBlank() && it != "." && it != ".." } }; var weg = 0
        while (teile.all { it.size > weg + 1 } && teile.map { it[weg] }.distinct().size == 1) weg++
        val da = HashSet<String>(); return teile.map { t -> val x = t.drop(weg).ifEmpty { listOf("Datei") }; val ende = x.last().substringAfterLast('.', ""); val o = x.dropLast(1).joinToString("") { sauber(it) + "/" }; val n = sauber(x.last().substringBeforeLast('.')); var w = "$o$n.$ende"; var i = 2; while (!da.add(w.lowercase())) w = "$o$n (${i++}).$ende"; w } }
    /** Packt Ton und Titelbild aus. [ziel] bekommt den Weg im Buchordner; [stand] 0 bis 1. Gibt zurück, wie viele Tondateien es waren. */
    fun auspacken(f: File, mitBild: Boolean = true, stand: (Float) -> Unit = {}, ziel: (String) -> OutputStream): Int = oeffnen(f).use { z ->
        val l = eintraege(z).filter { istTon(it.name) || mitBild && istBild(it.name) }; val ton = l.filter { istTon(it.name) }; if (ton.isEmpty()) throw QuellFehler("Darin ist kein Hörbuch, das Mukke lesen kann")
        val bild = l.filter { istBild(it.name) }.maxByOrNull { it.size }; val alle = ton + listOfNotNull(bild); val ganz = alle.sumOf { maxOf(0, it.size) }.coerceAtLeast(1); var fertig = 0L; val w = wege(ton.map { it.name }) + listOfNotNull(bild).map { "cover." + it.name.substringAfterLast('.').lowercase() }
        for ((i, e) in alle.withIndex()) z.getInputStream(e).use { ein -> ziel(w[i]).use { aus -> val p = ByteArray(128 * 1024); while (true) { val n = ein.read(p); if (n < 0) break; aus.write(p, 0, n); fertig += n; if (fertig > MAX_BYTES) throw QuellFehler("Das ist viel zu groß für ein Hörbuch"); stand((fertig / ganz.toFloat()).coerceAtMost(1f)) } } }
        ton.size }
}
