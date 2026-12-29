package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.awt.Toolkit
import java.awt.datatransfer.*
import java.io.File
import javax.swing.JMenu

/** Lieder weitergeben. Ein Java-Programm kommt nicht an Windows' Teilen-Fenster; dafür liegt alles so in der Zwischenablage, dass Strg + V im Messenger genügt. */
private class Dateien(private val l: List<File>) : Transferable { override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor); override fun isDataFlavorSupported(f: DataFlavor) = f == DataFlavor.javaFileListFlavor; override fun getTransferData(f: DataFlavor): Any = if (isDataFlavorSupported(f)) l else throw UnsupportedFlavorException(f) }
/** Untermenü „Teilen“, oder null, wenn es zu diesen Liedern weder Link noch Datei gibt. */
internal fun Fenster.teilMenue(l: List<Titel>): JMenu? { val m = l.filter { !it.wort }; val li = m.mapNotNull { t -> bandcampLink(t, Bib.platteVon(t))?.let { t to it } }; val da = m.mapNotNull { Bib.zwilling(it) }.map { File(Umziehen.hier(it.ort)) }.distinct(); if (li.isEmpty() && da.isEmpty()) return null
    fun ablegen(t: Transferable, s: String) = try { Toolkit.getDefaultToolkit().systemClipboard.setContents(t, null); hinweis(s) } catch (_: IllegalStateException) { hinweis("Die Zwischenablage ist gerade belegt, bitte nochmal") }
    fun wie(n: Int) = if (n == m.size || m.size == 1) "" else " ($n von ${m.size})"
    val p = ArrayList<Pair<String, () -> Unit>>()
    if (li.isNotEmpty()) { val s = linkText(li); val u = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20"); p += (if (li.size == 1) "Bandcamp-Link kopieren" else "Bandcamp-Links kopieren" + wie(li.size)) to { ablegen(StringSelection(s), "Link kopiert. Mit Strg + V einfügen") }; if (u.length < 1800) { p += "Link per WhatsApp" to { oeffnen("https://wa.me/?text=$u") }; p += "Link per E-Mail" to { try { java.awt.Desktop.getDesktop().mail(java.net.URI("mailto:?subject=" + java.net.URLEncoder.encode(li[0].first.name, "UTF-8").replace("+", "%20") + "&body=" + u)) } catch (_: Exception) { hinweis("Kein Mail-Programm gefunden") } } } }
    if (da.isNotEmpty()) p += (if (da.size == 1) "Datei kopieren" else "${da.size} Dateien kopieren" + wie(da.size)) to { val x = da.filter { it.isFile }; if (x.isEmpty()) hinweis("Die Datei ist gerade nicht da") else ablegen(Dateien(x), (if (x.size == 1) "Datei kopiert" else "${x.size} Dateien kopiert") + ". Im Messenger mit Strg + V einfügen") }
    return untermenue("Teilen", p) }
