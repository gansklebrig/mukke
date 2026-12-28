package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaarungTest {
    private fun a(id: String, wer: String, name: String) = Album(id, if (id.startsWith("bc")) Quelle.BANDCAMP else Quelle.LOKAL, name, wer)
    private fun t(id: String, wer: String, name: String, nr: Int = 0, s: Int = 0) = Titel(id, Quelle.LOKAL, name, wer, "", "", nr, s * 1000L)
    private fun paar(e: Album, k: List<Album>, titel: Map<String, List<Titel>> = emptyMap()) = Paarung.alben(listOf(e), k) { titel[it.id] ?: emptyList() }[e.id]
    @Test fun schreibweisen() { val k = listOf(a("bc:1", "Flächenreh", "Nebel & Tau (Remastered) EP"))
        assertEquals("bc:1", paar(a("l", "Flachenreh", "Nebel and Tau"), k)); assertEquals("bc:1", paar(a("l", "Flächenreh", "Flächenreh - Nebel & Tau"), k)); assertEquals("bc:1", paar(a("l", "Flächenreh & Ente", "Nebel & Tau EP"), k)); assertEquals(null, paar(a("l", "Flächenreh", "Nebel"), k)) }
    @Test fun labelAlsKuenstler() { val k = listOf(a("bc:1", "Waldfunk Records", "Unterholz")); val l = listOf(t("1", "Reh", "Moos", 1, 200), t("2", "Igel", "Farn", 2, 300)); val b = listOf(t("b1", "Waldfunk Records", "Reh - Moos", 1, 201), t("b2", "Waldfunk Records", "Igel - Farn", 2, 300))
        assertEquals("bc:1", paar(a("l", "Reh", "Unterholz"), k, mapOf("l" to l, "bc:1" to l.map { it.copy(id = "b" + it.id) }))); assertEquals("ohne Beleg nie", null, paar(a("l", "Reh", "Unterholz"), k)); assertEquals("viele Künstler, langer Name", "bc:2", paar(a("l", "Reh", "Unterholz Vol. 3"), listOf(a("bc:2", "Waldfunk", "Unterholz Vol. 3")), mapOf("l" to l)))
        assertEquals(mapOf("b1" to "1", "b2" to "2"), Paarung.titel(l, b.map { it.copy(name = it.name, kuenstler = it.name.substringBefore(" - ")) }).mapValues { it.value.id }) }
    @Test fun gleicherNameAnderesAlbum() { val k = listOf(a("bc:1", "Reh", "Live"), a("bc:2", "Igel", "Live")); val x = listOf(t("1", "Igel", "A", 1), t("2", "Igel", "B", 2)); assertEquals("bc:2", paar(a("l", "Igel", "Live"), k, mapOf("l" to x))); assertEquals("Lieder widersprechen", null, paar(a("l", "Reh", "Live"), k.take(1), mapOf("l" to x, "bc:1" to listOf(t("9", "Reh", "Q"), t("8", "Reh", "R"))))) }
    @Test fun titelEinzeln() { val e = listOf(t("1", "Reh", "01 - Tau", 1, 100), t("2", "Reh", "Tau (Edit)", 2, 60), t("3", "Reh", "ganz anders", 3, 222)); val k = listOf(t("b1", "Reh", "Tau", 1, 100), t("b2", "Reh", "Tau (Edit)", 2, 61), t("b3", "Reh", "Umbenannt", 3, 222), t("b4", "Reh", "Bonus", 4, 90)); assertEquals(mapOf("b1" to "1", "b2" to "2", "b3" to "3"), Paarung.titel(e, k).mapValues { it.value.id }) }
    @Test fun grossGehtSchnell() { val k = (1..3000).map { a("bc:$it", "K${it % 400}", "Platte $it") }; val e = (1..3000).map { a("l$it", "K${it % 400}", "Platte $it EP") }; val j = System.nanoTime(); val m = Paarung.alben(e, k) { emptyList() }; assertEquals(3000, m.size); assertTrue((System.nanoTime() - j) / 1_000_000 < 3000) }
}
