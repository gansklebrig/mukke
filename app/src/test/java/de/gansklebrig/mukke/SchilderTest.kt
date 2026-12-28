package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class SchilderTest {
    private fun datei(b: ByteArray) = File.createTempFile("schild", ".mp3").apply { writeBytes(b); deleteOnExit() }.path
    private fun rahmen(art: String, b: ByteArray, v4: Boolean) = art.toByteArray() + (if (v4) byteArrayOf(0, 0, (b.size shr 7).toByte(), (b.size and 127).toByte()) else byteArrayOf(0, 0, (b.size shr 8).toByte(), b.size.toByte())) + byteArrayOf(0, 0) + b
    private fun mp3(v: Int, r: List<ByteArray>, stuecke: Int): ByteArray { val o = ByteArrayOutputStream(); val n = r.sumOf { it.size } + 50; o.write("ID3".toByteArray() + byteArrayOf(v.toByte(), 0, 0, 0, 0, (n shr 7).toByte(), (n and 127).toByte())); r.forEach { o.write(it) }; o.write(ByteArray(50)); repeat(stuecke) { o.write(byteArrayOf(-1, -5, 0x90.toByte(), 0) + ByteArray(413)) }; return o.toByteArray() }          // 128 kbit, 44,1 kHz: 417 Bytes je Stück
    @Test fun id3() { val a = Schilder.lesen(datei(mp3(3, listOf(rahmen("TIT2", byteArrayOf(1) + "Größe ☾".toByteArray(Charsets.UTF_16), false), rahmen("TPE1", byteArrayOf(0) + "Flächenreh".toByteArray(charset("windows-1252")), false), rahmen("TRCK", byteArrayOf(0) + "3/12".toByteArray(), false), rahmen("TYER", byteArrayOf(0) + "2024".toByteArray(), false)), 1000)))!!
        assertEquals("Größe ☾", a.name); assertEquals("Flächenreh", a.kuenstler); assertEquals(3, a.nr); assertEquals(2024, a.jahr); assertTrue("${a.dauerMs}", a.dauerMs in 25_900..26_200)
        val b = Schilder.lesen(datei(mp3(4, listOf(rahmen("TIT2", byteArrayOf(3) + "Tau".toByteArray(), true), rahmen("TCON", byteArrayOf(3) + "Dub\u0000Ambient".toByteArray(), true)), 100)))!!; assertEquals("Dub;Ambient", b.genre) }
    /** Ungewöhnliches und Kaputtes: lieber nichts als etwas Falsches, und nie ein Absturz. */
    @Test fun kaputtes() { val gut = mp3(3, listOf(rahmen("TIT2", byteArrayOf(0) + "X".toByteArray(), false)), 200); val z = java.util.Random(5)
        for (l in listOf(0, 3, 10, 199, 250, 400)) Schilder.lesen(datei(gut.copyOf(l))); repeat(300) { val b = gut.copyOf(6000); repeat(20) { b[z.nextInt(300)] = z.nextInt().toByte() }; Schilder.lesen(datei(b)) }
        repeat(100) { val b = ByteArray(3000).also { x -> z.nextBytes(x) }; "fLaC".toByteArray().copyInto(b); Schilder.lesen(datei(b)) }; assertEquals(null, Schilder.lesen("/gibt/es/nicht")); assertEquals(null, Schilder.lesen(datei(mp3(3, listOf(rahmen("TIT2", byteArrayOf(0) + "X".toByteArray(), false), rahmen("TCON", byteArrayOf(0) + "(17)".toByteArray(), false)), 200)))) }
}
