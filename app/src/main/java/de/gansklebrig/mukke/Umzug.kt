package de.gansklebrig.mukke

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32

/**
 * Zieht einen Ordner an einen anderen Ort um, auch auf eine andere Platte. Gilt für Handy und PC.
 * Regeln: Das Original verschwindet erst, wenn die Kopie nachgelesen und gleich ist. Am Ziel wird nie etwas überschrieben.
 * Angehalten oder abgestürzt? Einfach noch einmal starten, Erledigtes wird erkannt.
 */
object Umzug {
    class Bericht { var bewegt = 0; var bytes = 0L
        /** Blieb am alten Ort, mit Grund. */
        val liegen = LinkedHashMap<File, String>()
        /** Am neuen Ort fertig, nur das Original ließ sich noch nicht löschen (es wird gerade abgespielt). */
        val spaeter = LinkedHashMap<File, File>()
        var abbruch = ""; val ganz get() = abbruch.isEmpty() && liegen.isEmpty() }

    private fun fertig(f: File) = !f.name.endsWith(".teil")
    /** Alles, was mitkommt. Verknüpfungen bleiben, wo sie sind: Dahinter liegt etwas, das nicht zu diesem Ordner gehört. */
    fun dateien(von: File): List<File> = von.walkTopDown().onEnter { it == von || !it.name.startsWith(".mukke-") && !Files.isSymbolicLink(it.toPath()) }.onFail { _, _ -> }.filter { it.isFile && fertig(it) && !Files.isSymbolicLink(it.toPath()) }.toList()

    private fun norm(p: String) = p.replace('\\', '/').trimEnd('/')
    fun liegtIn(p: String, ordner: String, gross: Boolean = true) = norm(p).let { a -> val o = norm(ordner); a.equals(o, !gross) || a.startsWith("$o/", !gross) }
    /** Der neue Ort zu [p], oder null, wenn [p] gar nicht im umgezogenen Ordner lag. */
    fun neuerOrt(p: String, von: String, nach: String, gross: Boolean = true): String? { if (!liegtIn(p, von, gross)) return null; val v = von.trimEnd('/', '\\'); return nach.trimEnd('/', '\\') + p.substring(v.length) }

    /** null = geht, sonst der Grund. [braucht] = Größe, falls kopiert werden muss. */
    fun hindernis(von: File, nach: File, braucht: Long, gross: Boolean = true): String? { val v = try { von.canonicalPath } catch (_: IOException) { von.path }; val n = try { nach.canonicalPath } catch (_: IOException) { nach.path }
        if (!von.isDirectory) return "Der bisherige Ordner ist gerade nicht da"
        if (norm(v).equals(norm(n), !gross)) return "Dort liegt schon alles"
        if (liegtIn(n, v, gross)) return "Der neue Ordner liegt im bisherigen. Bitte einen anderen wählen"
        if (!nach.isDirectory && !nach.mkdirs()) return "In „${nach.path}“ lässt sich nichts ablegen"
        if (!gleichePlatte(von, nach) && nach.usableSpace < braucht + 300_000_000) return "Dort ist zu wenig Platz: ${groesse(braucht)} werden gebraucht, ${groesse(nach.usableSpace)} sind frei"
        return null }
    fun gleichePlatte(a: File, b: File) = try { Files.getFileStore(a.toPath()) == Files.getFileStore(b.toPath()) } catch (_: Exception) { false }
    fun groesse(b: Long) = if (b >= 1_000_000_000) "%.1f GB".format(java.util.Locale.GERMANY, b / 1e9) else "${(b + 999_999) / 1_000_000} MB"

    private fun pruefsumme(f: File): Long { val c = CRC32(); val b = ByteArray(1 shl 16); f.inputStream().use { while (true) { val n = it.read(b); if (n < 0) break; c.update(b, 0, n) } }; return c.value }
    private fun gleich(a: File, b: File) = a.length() == b.length() && pruefsumme(a) == pruefsumme(b)

    /**
     * Zieht um (Hintergrund). [spaeterLoeschen]: Ist das Original gesperrt, darf die Kopie trotzdem gelten; sonst bleibt alles beim Alten.
     * [stand] bekommt erledigte und gesamte Bytes; [umbenennen] = false nur in den Tests.
     */
    fun lauf(von: File, nach: File, spaeterLoeschen: Boolean, weiter: () -> Boolean = { true }, umbenennen: Boolean = true, stand: (Long, Long, File) -> Unit = { _, _, _ -> }): Bericht { val b = Bericht(); var getan = 0L; val alleDirs = LinkedHashSet<File>()
        for (runde in 1..3) {          // was währenddessen noch fertig geladen wurde, kommt in der nächsten Runde mit
            val l = dateien(von).filter { it !in b.liegen && it !in b.spaeter }; if (l.isEmpty()) break; val gesamt = getan + l.sumOf { it.length() }
            for (q in l) { if (!weiter()) { b.abbruch = "angehalten"; break }
                val gr = q.length(); stand(getan, gesamt, q); val z = File(nach, q.relativeTo(von).path); alleDirs += q.parentFile
                try { eins(q, z, b, spaeterLoeschen, umbenennen, weiter) { stand(getan + it, gesamt, q) } } catch (_: Halt) { b.abbruch = "angehalten"; break }
                catch (e: Exception) { if (!q.exists()) continue
                    if (!nach.isDirectory || !von.isDirectory) { b.abbruch = "Die Platte ist nicht mehr da"; break }
                    if (nach.usableSpace < gr + 5_000_000 && !gleichePlatte(von, nach)) { b.abbruch = "Am neuen Ort ist kein Platz mehr"; break }
                    b.liegen[q] = "ließ sich nicht bewegen" }
                getan += gr }
            if (b.abbruch.isNotEmpty()) break }
        for (d in alleDirs.sortedByDescending { it.path.length }) { var o: File? = d; while (o != null && o != von && o.list()?.isEmpty() == true) { if (!o.delete()) break; o = o.parentFile } }
        return b }
    private class Halt : Exception()
    private fun eins(q: File, z: File, b: Bericht, spaeterLoeschen: Boolean, umbenennen: Boolean, weiter: () -> Boolean, stand: (Long) -> Unit) { val gr = q.length()
        if (z.exists()) { if (!z.isFile || !gleich(q, z)) { b.liegen[q] = "am neuen Ort liegt schon eine andere Datei mit diesem Namen"; return }; weg(q, z, b, spaeterLoeschen, false); b.bytes += gr; return }
        z.parentFile.let { if (!it.isDirectory && !it.mkdirs()) throw IOException("Ordner") }
        if (umbenennen) try { Files.move(q.toPath(), z.toPath(), StandardCopyOption.ATOMIC_MOVE); b.bewegt++; b.bytes += gr; return } catch (_: AtomicMoveNotSupportedException) { } catch (_: IOException) { }          // andere Platte oder gerade gesperrt: kopieren
        // die Endung bleibt hinten stehen: Android lässt in Musik-Ordnern nur Ton-Dateien zu
        val t = File(z.parentFile, z.nameWithoutExtension.take(100) + "-umzug" + (if (z.extension.isEmpty()) "" else "." + z.extension)); val zeit = q.lastModified()
        try { val c = CRC32(); var n = 0L; q.inputStream().use { e -> t.outputStream().use { a -> val p = ByteArray(1 shl 18); while (true) { if (!weiter()) throw Halt(); val k = e.read(p); if (k < 0) break; a.write(p, 0, k); c.update(p, 0, k); n += k; stand(n) }; a.fd.sync() } }
            if (n != q.length() || t.length() != n || pruefsumme(t) != c.value) throw IOException("Kopie ist nicht gleich"); if (zeit > 0) t.setLastModified(zeit); if (z.exists() || !t.renameTo(z)) throw IOException("Umbenennen") } catch (e: Exception) { t.delete(); throw e }
        weg(q, z, b, spaeterLoeschen, true); if (q !in b.liegen) b.bytes += gr }
    private fun weg(q: File, z: File, b: Bericht, spaeterLoeschen: Boolean, neu: Boolean) { if (q.delete() || !q.exists()) { b.bewegt++; return }
        if (spaeterLoeschen) { b.bewegt++; b.spaeter[q] = z } else { if (neu) z.delete(); b.liegen[q] = "das Handy lässt Mukke die Datei nicht löschen" } }
    /** Originale, die beim Umzug gesperrt waren. Gelöscht wird nur, was am neuen Ort wirklich genauso liegt. Gibt zurück, was noch bleibt. */
    fun nachraeumen(l: Map<File, File>): Map<File, File> = l.filter { (q, z) -> q.isFile && z.isFile && try { !gleich(q, z) || !q.delete().also { ok -> if (ok) q.parentFile?.let { if (it.list()?.isEmpty() == true) it.delete() } } } catch (_: IOException) { true } }
}
