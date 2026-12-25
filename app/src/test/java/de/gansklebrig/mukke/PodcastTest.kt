package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastTest {
    private fun feed(mitte: String, ende: String = "</channel></rss>") = """<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE rss SYSTEM "http://boese.example/x.dtd"><rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" version="2.0"><channel><title>Gänse &amp; Funk</title><itunes:author>Gans</itunes:author><description><![CDATA[<p>Über Gänse.<br/>Und <b>mehr</b></p>]]></description><image><url>https://a.example/bild.jpg</url><title>Bildname</title></image>$mitte$ende"""
    private fun folge(n: Int, datum: String, mehr: String = "") = """<item><title>Folge $n</title><guid>g$n</guid><pubDate>$datum</pubDate><enclosure url="https://z.example/r/$n.mp3?x=1" type="audio/mpeg" length="9"/>$mehr</item>"""
    private fun lies(s: String, u: String = "https://a.example/feed") = Rss.lesen(s.byteInputStream(), u)

    @Test fun verzeichnisLesen() {
        val v = lies(feed(folge(1, "Tue, 01 Dec 2026 10:00:00 GMT", "<itunes:duration>1:02:03</itunes:duration><description>Tom &amp;amp; Jerry &lt;b&gt;fett&lt;/b&gt;</description>") + folge(2, "Thu, 3 Dec 2026 10:00:00 +0100", """<itunes:image href="https://a.example/2.jpg"/><itunes:duration>95</itunes:duration>""") + "<item><title>Nur Text</title></item>" + """<item><title>Film</title><enclosure url="https://z.example/f.mp4" type="video/mp4"/></item>"""))
        assertEquals("Gänse & Funk", v.podcast.name); assertEquals("Gans", v.podcast.autor); assertEquals("https://a.example/bild.jpg", v.podcast.cover); assertEquals("Über Gänse.\nUnd mehr", v.podcast.info)
        assertEquals(listOf("Folge 2", "Folge 1"), v.folgen.map { it.name }); val (b, a) = v.folgen
        assertEquals(3723_000L, a.dauerMs); assertEquals(95_000L, b.dauerMs); assertEquals("https://a.example/2.jpg", b.cover); assertEquals("https://a.example/bild.jpg", a.cover)
        assertEquals("Tom & Jerry fett", a.beschreibung); assertEquals("mp3", a.pfad.substringBefore('\n')); assertEquals("Gänse & Funk", a.kuenstler); assertTrue(a.id.startsWith(v.podcast.id + ":") && gesprochen(a))
        assertEquals("dieselben Kennungen beim nächsten Mal", v.folgen.map { it.id }, lies(feed(folge(1, "x") + folge(2, "x")), "http://a.example/feed/").folgen.map { it.id }.reversed().let { if (it[0] == b.id) it else it.reversed() })
    }
    @Test fun kaputtesVerzeichnis() {
        assertEquals("was lesbar war, zählt", 2, lies(feed(folge(1, "Tue, 01 Dec 2026 10:00:00 GMT") + folge(2, "Wed, 02 Dec 2026 10:00:00 GMT"), "<item><title>ab &kaputt; <b>")).folgen.size)
        for (s in listOf("<html><body>Hallo</body></html>", "gar kein XML", "")) assertTrue(s, try { lies(s); false } catch (_: QuellFehler) { true })
        assertEquals(Rss.HOECHSTENS, lies(feed((1..400).joinToString("") { folge(it, "Tue, 01 Dec 2026 10:00:00 GMT") })).folgen.size)
    }
    @Test fun zeitUndDauer() {
        assertEquals(1796119200L, Rss.zeit("Tue, 01 Dec 2026 10:00:00 GMT")); assertEquals(1796119200L, Rss.zeit("Tue, 1 Dec 2026 05:00:00 EST")); assertEquals(0L, Rss.zeit("irgendwann"))
        assertEquals(0L, Rss.dauer("")); assertEquals(0L, Rss.dauer("a:b")); assertEquals(3723_000L, Rss.dauer("62:03"))
    }
    @Test fun sucheUndAdresse() {
        val l = Rss.suche("""{"resultCount":3,"results":[{"collectionName":"Eins","artistName":"A","feedUrl":"https://e.example/f","artworkUrl600":"https://e.example/b.jpg"},{"collectionName":"Ohne Adresse"},{"collectionName":"Doppelt","feedUrl":"http://e.example/f/"}]}""")
        assertEquals(listOf("Eins"), l.map { it.name }); assertEquals("https://e.example/b.jpg", l[0].cover)
        assertEquals("https://x.example/feed", Rss.alsAdresse(" feed://x.example/feed ")); assertEquals(null, Rss.alsAdresse("Gänse Funk")); assertTrue(Rss.suchAdresse("a&b ü", "de-DE").endsWith("country=de&term=a%26b%20%C3%BC"))
    }
    @Test fun reihenfolgeUndFertig() {
        fun t(n: Int) = Titel("pod:x:$n", Quelle.PODCAST, "F$n", "P", "P", "pod:x", hinzu = n.toLong())
        assertEquals(listOf(2, 3, 5), folgenAb(t(2), (5 downTo 1).map { t(it) }, setOf("pod:x:4")).map { it.hinzu.toInt() })
        assertEquals(3600_000L - 90_000, folgeFertigAb(3600_000)); assertEquals(570_000L, folgeFertigAb(600_000)); assertEquals(Long.MAX_VALUE, folgeFertigAb(0)); assertTrue(Quelle.PODCAST !in MUSIKQUELLEN)
    }
}
