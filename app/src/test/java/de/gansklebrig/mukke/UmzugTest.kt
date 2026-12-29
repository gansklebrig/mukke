package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UmzugTest {
    private fun ordner() = java.nio.file.Files.createTempDirectory("umzug").toFile()
    private fun leg(o: File, p: String, inhalt: String, zeit: Long = 1_600_000_000_000) = File(o, p).apply { parentFile.mkdirs(); writeText(inhalt); setLastModified(zeit) }

    @Test fun allesKommtMit() { for (um in listOf(true, false)) { val w = ordner(); val von = File(w, "alt"); val nach = File(w, "neu"); for (i in 1..30) leg(von, "Band ${i % 4}/Platte/$i.mp3", "ton $i"); leg(von, "Band 1/Platte/cover.jpg", "bild"); leg(von, "Band 2/halb.mp3.teil", "x")
        var letzte = -1L; val b = Umzug.lauf(von, nach, true, umbenennen = um) { n, g, _ -> assertTrue(n in letzte..g); letzte = n }; assertEquals(31, b.bewegt); assertTrue(b.ganz); assertEquals("ton 7", File(nach, "Band 3/Platte/7.mp3").readText()); assertEquals(1_600_000_000_000, File(nach, "Band 3/Platte/7.mp3").lastModified())
        assertFalse(File(von, "Band 1").exists()); assertTrue("Angefangenes bleibt", File(von, "Band 2/halb.mp3.teil").isFile); assertEquals(31, nach.walkTopDown().count { it.isFile }) } }

    @Test fun nieUeberschreiben() { val w = ordner(); val von = File(w, "alt"); val nach = File(w, "neu"); leg(von, "a.mp3", "meins"); leg(nach, "a.mp3", "anders"); leg(von, "b.mp3", "gleich"); leg(nach, "b.mp3", "gleich"); leg(von, "c.mp3", "neu"); val b = Umzug.lauf(von, nach, true)
        assertEquals("anders", File(nach, "a.mp3").readText()); assertEquals("meins", File(von, "a.mp3").readText()); assertEquals(setOf("a.mp3"), b.liegen.keys.map { it.name }.toSet()); assertFalse(File(von, "b.mp3").exists()); assertEquals(2, b.bewegt) }

    @Test fun anhaltenUndWeiter() { val w = ordner(); val von = File(w, "alt"); val nach = File(w, "neu"); for (i in 1..20) leg(von, "$i.mp3", "ton $i".repeat(5000)); var n = 0; val b = Umzug.lauf(von, nach, true, { ++n < 15 }, umbenennen = false); assertEquals("angehalten", b.abbruch); val da = nach.listFiles()!!.size; assertTrue(da in 1..19); assertEquals(20, da + von.listFiles()!!.size); assertTrue(nach.listFiles()!!.none { "-umzug" in it.name })
        assertTrue(Umzug.lauf(von, nach, true).ganz); assertEquals(20, nach.listFiles()!!.size); for (i in 1..20) assertEquals("ton $i".repeat(5000), File(nach, "$i.mp3").readText()) }

    @Test fun waehrenddessenDazu() { val w = ordner(); val von = File(w, "alt"); val nach = File(w, "neu"); leg(von, "1.mp3", "a"); var einmal = true; Umzug.lauf(von, nach, true) { _, _, _ -> if (einmal) { einmal = false; leg(von, "Spät/2.mp3", "b") } }; assertEquals("b", File(nach, "Spät/2.mp3").readText()) }

    @Test fun hindernisse() { val w = ordner(); val von = File(w, "Musik").apply { mkdirs() }; assertNotNull(Umzug.hindernis(von, von, 0)); assertNotNull(Umzug.hindernis(von, File(von, "drin"), 0)); assertNull(Umzug.hindernis(von, File(w, "Musik 2"), 0)); assertNotNull(Umzug.hindernis(File(w, "fehlt"), File(w, "x"), 0)); val datei = leg(w, "datei", "x"); assertNotNull(Umzug.hindernis(von, File(datei, "x"), 0)) }

    @Test fun verknuepfungBleibt() { val w = ordner(); val fremd = File(w, "fremd"); leg(fremd, "wichtig.mp3", "x"); val von = File(w, "alt"); leg(von, "1.mp3", "a"); java.nio.file.Files.createSymbolicLink(File(von, "link").toPath(), fremd.toPath()); Umzug.lauf(von, File(w, "neu"), true); assertTrue(File(fremd, "wichtig.mp3").isFile); assertFalse(File(w, "neu/link").exists()) }

    @Test fun wege() { assertEquals("E:\\Mukke\\Band\\1.mp3", Umzug.neuerOrt("C:\\Musik\\Band\\1.mp3", "C:\\Musik", "E:\\Mukke", false)); assertEquals("E:\\1.mp3", Umzug.neuerOrt("c:\\musik\\1.mp3", "C:\\Musik", "E:\\", false)); assertNull(Umzug.neuerOrt("C:\\Musik 2\\1.mp3", "C:\\Musik", "E:\\Mukke", false)); assertNull(Umzug.neuerOrt("/a/B/1", "/a/b", "/c")); assertEquals("/c", Umzug.neuerOrt("/a/b", "/a/b", "/c")) }

    @Test fun nachraeumenNurGleiches() { val w = ordner(); val a = leg(w, "a", "1"); val a2 = leg(w, "a2", "1"); val b = leg(w, "b", "1"); val b2 = leg(w, "b2", "2"); val r = Umzug.nachraeumen(mapOf(a to a2, b to b2)); assertFalse(a.exists()); assertTrue(b.exists()); assertEquals(setOf(b), r.keys) }
}
