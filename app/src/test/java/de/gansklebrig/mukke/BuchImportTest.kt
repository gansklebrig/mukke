package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BuchImportTest {
    private fun zip(vararg l: Pair<String, Int>): File { val f = File.createTempFile("buch", ".zip"); f.deleteOnExit(); ZipOutputStream(f.outputStream()).use { z -> for ((n, g) in l) { z.putNextEntry(ZipEntry(n)); z.write(ByteArray(g) { 7 }); z.closeEntry() } }; return f }
    private fun raus(f: File): Map<String, Int> { val m = LinkedHashMap<String, ByteArrayOutputStream>(); BuchImport.auspacken(f) { w -> ByteArrayOutputStream().also { m[w] = it } }; return m.mapValues { it.value.size() } }
    @Test fun gemeinsamerOrdnerFaelltWegCdBleibt() { assertEquals(listOf("CD 1/01.mp3", "CD 2/01.mp3"), BuchImport.wege(listOf("Der Wal/CD 1/01.mp3", "Der Wal/CD 2/01.mp3"))); assertEquals(listOf("01.mp3"), BuchImport.wege(listOf("Der Wal/01.mp3"))) }
    @Test fun nieAusDemOrdnerHinaus() { for (w in BuchImport.wege(listOf("../../boese.mp3", "C:\\Windows\\x.mp3", "/etc/a.mp3", "a/../../b.mp3"))) { assertFalse(w, w.startsWith("/") || ".." in w || ':' in w || '\\' in w) } }
    @Test fun gleicheNamenUeberschreibenSichNicht() { val w = BuchImport.wege(listOf("a?.mp3", "a*.mp3", "A.mp3")); assertEquals(w.toString(), 3, w.map { it.lowercase() }.toSet().size) }
    @Test fun packtTonUndGroesstesBildAus() { val f = zip("Buch/01.mp3" to 500, "Buch/02.mp3" to 300, "Buch/klein.jpg" to 5, "Buch/gross.jpg" to 90, "Buch/lies.txt" to 9, "__MACOSX/Buch/._01.mp3" to 4); assertEquals(mapOf("01.mp3" to 500, "02.mp3" to 300, "cover.jpg" to 90), raus(f)); assertEquals(2, BuchImport.ansehen(f)!!.ton) }
    @Test fun halbGeladenesUndFremdesWirdErkannt() { val f = zip("01.mp3" to 5000); val h = File.createTempFile("halb", ".zip"); h.deleteOnExit(); h.writeBytes(f.readBytes().let { it.copyOf(it.size / 2) }); assertNull(BuchImport.ansehen(h)); assertEquals(0, BuchImport.ansehen(zip("a.txt" to 5))!!.ton); assertTrue(try { raus(zip("a.txt" to 5)); false } catch (e: QuellFehler) { true }) }
    @Test fun ungepacktGespeichertGehtAuch() { val f = File.createTempFile("roh", ".zip"); f.deleteOnExit(); val b = ByteArray(400) { 3 }; ZipOutputStream(f.outputStream()).use { z -> z.putNextEntry(ZipEntry("Käse/ä.mp3").apply { method = ZipEntry.STORED; size = 400; crc = CRC32().apply { update(b) }.value }); z.write(b); z.closeEntry() }; assertEquals(mapOf("ä.mp3" to 400), raus(f)) }
    @Test fun namen() { assertEquals("Der Schwarm", BuchImport.nameAus("Der_Schwarm (1).zip")); assertEquals("Teil 1.5", BuchImport.nameAus("Teil 1.5")); assertEquals("Was - warum", BuchImport.sauber(" Was - warum?. ")); assertEquals("Hörbuch con", BuchImport.sauber("con")) }
    @Test fun laeden() { assertEquals("https://www.thalia.de/suche?sq=der+gro%C3%9Fe", BUCHLAEDEN[0].adresse(" der große ")); assertEquals("https://libro.fm/", BUCHLAEDEN[1].adresse("")) }
}
