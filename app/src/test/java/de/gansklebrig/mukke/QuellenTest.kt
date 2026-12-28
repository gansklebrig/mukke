package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URL

class Attrappe(val f: (String, String, String?) -> Antwort) : Web {
    val log = ArrayList<String>()
    override fun ruf(url: String, methode: String, kopf: Map<String, String>, koerper: String?, wartenMs: Int): Antwort { log += "$methode $url ${koerper ?: ""}"; return f(methode, url, koerper) }
}

class FalschesBandcamp : BcNetz {
    private fun esc(s: String) = s.replace("&", "&amp;").replace("\"", "&quot;")
    override fun post(url: String, json: String): String? = when {
        url.endsWith("collection_items") -> if (json.contains("::a::")) """{"items": [
            {"item_id": 11, "band_name": "Gans", "item_title": "Nachtflug", "tralbum_type": "a", "tralbum_id": 11, "sale_item_type": "a", "sale_item_id": 9011, "item_art_id": 123, "purchased": "03 Feb 2021 14:05:09 GMT", "item_url": "https://gans.bandcamp.com/album/nachtflug", "token": "t1"},
            {"item_id": 12, "band_name": "Ente", "item_title": "Einzel", "tralbum_type": "t", "tralbum_id": 12, "sale_item_type": "t", "sale_item_id": 9012, "item_url": "https://ente.bandcamp.com/track/einzel", "token": "t2"}],
            "more_available": true, "redownload_urls": {"a9011": "https://bandcamp.com/download?id=11&sig=x"}}""" else """{"items": [], "more_available": false}"""
        url.endsWith("hidden_items") -> """{"items": []}"""
        url.endsWith("fan_collection/1/playlists") -> """{"items": [{"itemId": 77, "title": "Feuerinsel", "itemUrl": "https://bandcamp.com/gans/playlist/77"}]}"""
        else -> null
    }
    override fun text(url: String): String? = when {
        url.endsWith("collection_summary") -> """{"fan_id": 4242, "collection_summary": {"username": "gans"}}"""
        url.endsWith("playlist/77") -> """<div id="PlaylistPage" data-blob="${esc("""{"appData": {"playlistId": 77, "tracks": [{"id": 501, "title": "Zwei", "artistName": "Gans", "album": {"id": 11, "title": "Nachtflug"}}]}}""")}"></div>"""
        url.endsWith("album/nachtflug") -> """<script data-tralbum="${esc("""{"artist": "Gans", "album_release_date": "01 Jan 2020 00:00:00 GMT", "trackinfo": [{"track_id": 500, "track_num": 1, "title": "Eins & mehr", "duration": 301.5, "file": {"mp3-128": "//t4.bcbits.com/stream/a"}}, {"track_id": 501, "track_num": 2, "title": "Zwei", "duration": 200.0, "file": null}]}""")}"></script><a class="tag" href="x">dark psy</a>"""
        url.contains("/download?") -> """<div id="pagedata" data-blob="${esc("""{"digital_items": [{"item_id": 11, "downloads": {"flac": {"url": "https://p4.bcbits.com/download/album/flac/11"}, "mp3-320": {"url": "https://p4.bcbits.com/download/album/mp3-320/11"}}}]}""")}"></div>"""
        url.contains("/statdownload/") -> """{"download_url":"https:\/\/p4.bcbits.com\/fertig\/${if (url.contains("flac")) "flac" else "mp3"}"}"""
        else -> null
    }
    override fun datei(url: String, ziel: File, fortschritt: (Float) -> Unit) = BcDatei(false, "", "")
}

class QuellenTest {
    @Test fun bandcamp() {
        val bc = Bandcamp(FalschesBandcamp()); assertEquals(4242L, bc.pruefen().fanId)
        val s = bc.sammlung(4242); assertEquals(2, s.size); assertEquals("https://f4.bcbits.com/img/a0000000123_16.jpg", s[0].cover); assertEquals(1612361109L, s[0].gekauft)
        val a = bc.albumSeite(s[0].seite); assertEquals("https://t4.bcbits.com/stream/a", a.titel[0].strom); assertEquals("", a.titel[1].strom); assertEquals(501L, a.titel[1].id); assertEquals(listOf("dark psy"), a.schlagworte); assertEquals(2020, a.jahr)
        assertEquals("Eins & mehr", a.titel[0].titel); assertEquals("Zwei", bc.playlists(4242)[0].titel[0].titel)
        assertEquals("https://p4.bcbits.com/fertig/flac", bc.dateiAdresse(s[0].laden, 11, "flac")); assertEquals("https://p4.bcbits.com/fertig/mp3", bc.dateiAdresse(s[0].laden, 11, "vorbis"))
    }

    private class Fest(val a: (String, String?) -> String?) : BcNetz { override fun text(url: String) = a(url, null); override fun post(url: String, json: String) = a(url, json); override fun datei(url: String, ziel: File, fortschritt: (Float) -> Unit) = BcDatei(false, "", "") }
    @Test fun bandcampEntdecken() { var frage = ""
        // neue und alte Schreibweise der Felder, dazu Merch ohne Adresse und eine unbekannte Art
        val neu = Bandcamp(Fest { u, j -> assertTrue(u.endsWith("/api/discover/1/discover_web")); frage = j!!; """{"results": [{"itemId": 1735317199, "resultType": "a", "title": "FUCHI", "itemUrl": "https://riii.bandcamp.com/album/fuchi?from=discover_page", "primaryImage": {"imageId": 2224596059, "isArt": true}, "albumArtist": null, "bandName": "RIII", "releaseDate": "2026-12-27 00:00:00 UTC"}, {"itemId": 5, "resultType": "a", "title": "Ohne"}, {"itemId": 6, "resultType": "x", "title": "Fremd", "itemUrl": "https://a.bandcamp.com"}, 7], "cursor": "m2"}""" }).entdecken(listOf("Drum & Bass"), "new")
        assertEquals(1, neu.l.size); assertEquals("m2", neu.weiter); assertEquals(BcNeu("album-1735317199", "FUCHI", "RIII", "https://f4.bcbits.com/img/a2224596059_16.jpg", "https://riii.bandcamp.com/album/fuchi", 1798329600L), neu.l[0]); assertTrue(frage.contains("\"drum-bass\"") && frage.contains("\"cursor\": \"*\"")); Json.lesen(frage)
        val alt = Bandcamp(Fest { _, _ -> """{"results": [{"id": 9, "result_type": "t", "title": "T", "item_url": "https://x.bandcamp.com/track/t", "primary_image": {"image_id": 3}, "album_artist": "Wer", "band_name": "Label"}], "cursor": "m2"}""" }).entdecken(listOf("dub"), "top", "m2"); assertEquals("track-9", alt.l[0].id); assertEquals("Wer", alt.l[0].kuenstler); assertEquals("dieselbe Marke noch einmal heißt Schluss", null, alt.weiter)
        for (k in listOf("<html>Fehler</html>", "{}", "{\"error\":true}")) try { Bandcamp(Fest { _, _ -> k }).entdecken(listOf("dub"), "new"); assertTrue(k, false) } catch (e: BcFehler) { assertEquals("Bandcamp antwortet unerwartet", e.message) }
        val s = Bandcamp(Fest { _, j -> Json.lesen(j!!); """{"auto": {"results": [{"type": "a", "id": 1, "art_id": 2, "name": "Handpan", "band_name": "Ente", "item_url_path": "https://ente.bandcamp.com/album/h"}, {"type": "b", "id": 3, "img_id": 4, "name": "Ente", "item_url_root": "https://ente.bandcamp.com/"}, {"type": "f", "id": 5, "name": "Fan"}]}}""" }).suchen("a\"b"); assertEquals(listOf("album-1", "band-3"), s.map { it.id }); assertEquals("https://ente.bandcamp.com", s[1].seite) }
    @Test fun bandcampKonto() { assertEquals(null, Bandcamp(Fest { _, _ -> """{"error":true,"error_message":"must be logged in"}""" }).konto()); assertEquals(4242L, Bandcamp(FalschesBandcamp()).konto()!!.fanId)
        for (k in listOf(null, "<html>", "{\"x\":1}")) try { Bandcamp(Fest { _, _ -> k }).konto(); assertTrue("darf nicht als abgemeldet gelten: $k", false) } catch (_: BcFehler) { } }
    @Test fun bandcampGeschmack() { assertEquals("drum-bass", bcMarke(" Drum & Bass ")); assertEquals("hip-hop-rap", bcMarke("Hip-Hop/Rap"))
        val g = bcGeschmack(listOf(Pair(listOf("Electronic", "dub", "München"), 1.0), Pair(listOf("electronic", "Dub", "ambient", "Berlin"), 1.0), Pair(listOf("electronic", "psytrance", "München"), 3.0), Pair(listOf("Folk"), 0.5))); assertEquals(listOf("Psytrance", "Dub", "Ambient", "Folk", "Electronic"), g)
        assertEquals(mapOf("a" to listOf("Dub", "Ambient"), "b" to listOf("Ambient"), "c" to listOf("Köln")), bcOhneOrte(mapOf("a" to listOf("Dub", "Ambient"), "b" to listOf("Ambient", "Berlin"), "c" to listOf("Köln")))) }

    @Test fun subsonic() {
        fun r(s: String) = Antwort(200, """{"subsonic-response": {"status": "ok", $s}}""")
        val w = Attrappe { _, u, _ -> when {
            u.contains("getAlbumList2") -> r(""""albumList2": {"album": [{"id": "a1", "name": "Nebel", "artist": "Reh", "coverArt": "al-1", "created": "2024-05-01T10:00:00Z", "genre": "Ambient"}]}""")
            u.contains("search3") -> r(""""searchResult3": {"song": [{"id": "s1", "title": "Tau", "artist": "Reh", "album": "Nebel", "albumId": "a1", "track": 3, "duration": 240, "suffix": "flac"}]}""")
            u.contains("getPlaylists") -> r(""""playlists": {"playlist": [{"id": "p1", "name": "Abend"}]}""")
            u.contains("getPlaylist") -> r(""""playlist": {"entry": [{"id": "s1"}]}""")
            u.contains("ping") && u.contains("u=falsch") -> Antwort(200, """{"subsonic-response": {"status": "failed", "error": {"code": 40, "message": "x"}}}""")
            else -> r(""""x": 1""") } }
        val b = Subsonic("192.168.0.42:4533/", "ich", "geheim", w).alles()
        assertEquals("srv:s1", b.titel[0].id); assertEquals(240000L, b.titel[0].dauerMs); assertEquals("srv:a1", b.alben[0].id); assertEquals(listOf("srv:s1"), b.listen[0].titel); assertEquals(1714557600L, b.alben[0].hinzu)
        assertTrue(w.log[0].startsWith("GET http://192.168.0.42:4533/rest/")); assertTrue("Passwort nie im Klartext", w.log.none { it.contains("geheim") })
        try { Subsonic("x", "falsch", "y", w).pruefen(); assertTrue(false) } catch (e: QuellFehler) { assertEquals("Name oder Passwort stimmt nicht", e.message) }
    }

    @Test fun webdav() {
        fun e(h: String, o: Boolean) = "<d:response><d:href>$h</d:href><d:propstat><d:prop><d:resourcetype>${if (o) "<d:collection/>" else ""}</d:resourcetype><d:getcontentlength>5</d:getcontentlength><d:getlastmodified>Wed, 01 May 2024 10:00:00 GMT</d:getlastmodified></d:prop></d:propstat></d:response>"
        fun m(vararg s: String) = Antwort(207, "<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\">${s.joinToString("")}</d:multistatus>")
        val w = Attrappe { v, u, _ -> assertEquals("PROPFIND", v); when (u) {
            "https://nc.de/dav/Musik/" -> m(e("/dav/Musik/", true), e("/dav/Musik/Fr%C3%B6sche/", true), e("/dav/Musik/Solo%20-%20Lied+1.mp3", false))
            "https://nc.de/dav/Musik/Fr%C3%B6sche/" -> m(e("/dav/Musik/Fr%C3%B6sche/", true), e("/dav/Musik/Fr%C3%B6sche/Teich/", true))
            "https://nc.de/dav/Musik/Fr%C3%B6sche/Teich/" -> m(e("/dav/Musik/Fr%C3%B6sche/Teich/", true), e("/dav/Musik/Fr%C3%B6sche/Teich/02%20Quak.flac", false), e("/dav/Musik/Fr%C3%B6sche/Teich/cover.jpg", false))
            else -> Antwort(404, "") } }
        val b = WebDav("https://nc.de/dav/Musik", "a", "b", w).alles(); assertEquals(2, b.titel.size)
        val q = b.titel.first { it.name == "Quak" }; assertEquals("Frösche", q.kuenstler); assertEquals("Teich", q.album); assertEquals(2, q.nr); assertEquals("dav:https://nc.de/dav/Musik/Fr%C3%B6sche/Teich/cover.jpg", q.cover)
        val s = b.titel.first { it !== q }; assertEquals("Lied+1", s.name); assertEquals("Solo", s.kuenstler)
    }

    @Test fun onedrive() {
        val w = Attrappe { _, u, k -> when {
            u.endsWith("/devicecode") -> Antwort(200, """{"device_code": "g", "user_code": "ABC", "verification_uri": "https://microsoft.com/link", "interval": 5}""")
            u.endsWith("/token") -> if (k!!.contains("refresh_token=r1")) Antwort(200, """{"access_token": "z2", "expires_in": 3600}""") else Antwort(400, """{"error": "authorization_pending"}""")
            u.contains("root:/Meine%20Musik:/children") -> Antwort(200, """{"value": [{"id": "O1", "name": "Album", "folder": {}}]}""")
            u.contains("items/O1/children") -> Antwort(200, """{"value": [{"id": "D1", "name": "01 x.mp3", "size": 9, "file": {}, "audio": {"title": "Echt", "artist": "Wer", "album": "Was", "duration": 1000, "track": 1}}, {"id": "B1", "name": "Folder.JPG", "file": {}}]}""")
            else -> Antwort(500, "") } }
        val o = OneDrive("id", w); val c = o.anmeldenBeginnen(); assertEquals("ABC", c.nutzerCode); assertNull(o.anmeldenFragen(c)); val s = o.erneuern("r1"); assertEquals("z2", s.zugang); assertEquals("r1", s.erneuern)
        val b = o.alles("Meine Musik", { "z" }); assertEquals("Echt", b.titel[0].name); assertEquals("od:D1", b.titel[0].id); assertEquals("od:B1", b.alben[0].cover)
    }

    @Test fun soundcloud() {
        val w = Attrappe { _, u, k -> when {
            u.endsWith("/oauth/token") -> if (k!!.contains("code=gut") || k.contains("refresh_token=r1")) Antwort(200, """{"access_token": "z", "refresh_token": "r2", "expires_in": 3599}""") else Antwort(400, """{"error": "invalid_grant"}""")
            u.contains("/me/likes/tracks") && !u.contains("cursor") -> Antwort(200, """{"collection": [{"kind": "track", "title": "Lied", "duration": 65000, "artwork_url": "https://i1.sndcdn.com/a-large.jpg", "permalink_url": "https://soundcloud.com/x/lied", "user": {"username": "X"}}, {"title": "Falsch", "permalink_url": "https://soundcloud.com.boese.de/x"}], "next_href": "https://api.soundcloud.com/me/likes/tracks?cursor=2"}""")
            u.contains("cursor=2") -> Antwort(200, """{"collection": [], "next_href": null}""")
            else -> Antwort(401, "") } }
        val s = SoundCloud("id&1", "geheim", w); val u = s.anmeldeAdresse("st", "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
        assertTrue(u, u.contains("code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM") && u.contains("client_id=id%261") && !u.contains("geheim"))       // Beispiel aus RFC 7636
        assertEquals("r2", s.tauschen("gut", "p").erneuern); assertEquals("z", s.erneuern("r1").zugang)
        try { s.erneuern("alt"); assertTrue(false) } catch (e: ScAbgemeldet) { }
        val a = s.seite(SoundCloud.LIKES, "z"); assertEquals(listOf("Lied"), a.eintraege.map { it.name }); assertEquals("X", a.eintraege[0].von); assertEquals(65000L, a.eintraege[0].dauerMs); assertNull(s.seite(a.weiter!!, "z").weiter)
        assertTrue(SoundCloud.html("https://soundcloud.com/x/\"><script>").let { !it.contains("x/\"><script>") && it.contains("url=https%3A%2F%2Fsoundcloud.com%2Fx%2F%22%3E%3Cscript%3E") })
        try { s.seite("https://boese.de/x", "z"); assertTrue(false) } catch (e: QuellFehler) { }; assertTrue(w.log.none { it.contains("boese") })
    }

    @Test fun soundcloudRueckleitung() { assertEquals("a b", SoundCloud.codeAus("mukke://soundcloud?code=a%20b&state=st", "st"))
        for ((u, s) in listOf("mukke://soundcloud?code=a&state=x" to "st", "mukke://soundcloud?state=st" to "st", "mukke://soundcloud?error=access_denied&state=st" to "st", "mukke://soundcloudx?code=a&state=st" to "st", "https://evil.example/?code=a&state=st" to "st", "mukke://soundcloud?code=a&state=" to "")) assertNull(u, SoundCloud.codeAus(u, s))
        val w = Attrappe { _, _, _ -> Antwort(200, """{"collection": [{"type": "track:repost", "created_at": "2026/10/12 12:03:00 +0000", "origin": {"kind": "track", "urn": "soundcloud:tracks:7", "title": "Neu", "permalink_url": "https://soundcloud.com/reh/neu", "user": {"username": "Reh"}}}, {"type": "x", "origin": null}]}""") }
        assertEquals(listOf("Neu"), SoundCloud("i", "g", w).seite(SoundCloud.NEUES, "z").eintraege.map { it.name }); assertTrue(SoundCloud.genre("drum & bass", "2026-01-02").endsWith("genres=drum%20%26%20bass&limit=50&linked_partitioning=true&access=playable,preview&created_at%5Bfrom%5D=2026-01-02%2000%3A00%3A00"))
        for (u in listOf("../me", "soundcloud:users:3")) try { SoundCloud.aehnlich(u); assertTrue(false) } catch (_: QuellFehler) { } }

    @Test fun soundcloudSucheUndFolge() {
        val w = Attrappe { m, u, k -> when {
            u.contains("/tracks?q=") -> Antwort(200, """{"collection": [{"kind": "track", "urn": "soundcloud:tracks:7", "title": "Tau", "permalink_url": "https://soundcloud.com/reh/tau", "duration": 1000, "access": "preview", "user": {"username": "Reh", "urn": "soundcloud:users:3", "permalink_url": "https://soundcloud.com/reh"}}, {"kind": "track", "title": "Falsch", "permalink_url": "https://boese.de/x"}], "next_href": null}""")
            u.contains("/me/tracks") -> Antwort(200, """{"collection": [{"kind": "track", "id": 8, "title": "Geheim", "sharing": "private", "permalink_url": "https://soundcloud.com/ich/geheim", "secret_uri": "https://api.soundcloud.com/tracks/8?secret_token=s-abc"}, {"kind": "track", "id": 9, "title": "Verschlossen", "sharing": "private", "permalink_url": "https://soundcloud.com/ich/zu"}]}""")
            u.contains("/me/followings") -> Antwort(200, """{"collection": [{"kind": "user", "urn": "soundcloud:users:3", "username": "Reh", "track_count": 12, "permalink_url": "https://soundcloud.com/reh"}]}""")
            m == "PUT" && u.endsWith("soundcloud:playlists:1") -> Antwort(404, "")
            m == "PUT" || m == "POST" -> { assertTrue(k!!, k.contains("\"sharing\":\"private\"") && k.contains("[{\"urn\":\"soundcloud:tracks:7\"},{\"urn\":\"soundcloud:tracks:8\"}]")); Antwort(201, """{"kind": "playlist", "urn": "soundcloud:playlists:5", "title": "Mukke Warteschlange", "sharing": "private", "secret_token": "s-xyz", "permalink_url": "https://soundcloud.com/ich/sets/m"}""") }
            else -> Antwort(404, "") } }
        val s = SoundCloud("i", "g", w); assertTrue(SoundCloud.finden("tracks", "über & quer").contains("q=%C3%BCber%20%26%20quer"))
        val t = s.seite(SoundCloud.finden("tracks", "tau"), "z").eintraege; assertEquals(1, t.size); assertEquals("soundcloud:users:3", t[0].vonUrn); assertTrue(t[0].ausschnitt && !t[0].privat && t[0].spiel == t[0].seite)
        val m = s.seite(SoundCloud.MEINE, "z").eintraege; assertEquals("https://api.soundcloud.com/tracks/8?secret_token=s-abc", m[0].spiel); assertEquals("soundcloud:tracks:8", m[0].urn); assertTrue(m[1].privat && m[1].spiel.isEmpty())
        val p = s.seite(SoundCloud.LEUTE, "z").eintraege[0]; assertTrue(p.person && p.anzahl == 12); assertTrue(SoundCloud.titelVon(p.urn).contains("/users/soundcloud:users:3/tracks"))
        try { SoundCloud.titelVon("../me"); assertTrue(false) } catch (e: QuellFehler) { }
        val folge = listOf("soundcloud:tracks:7", "\"}boese", "soundcloud:tracks:8"); assertNull(s.listeSetzen("soundcloud:playlists:1", folge, "z"))
        assertEquals("https://api.soundcloud.com/playlists/5?secret_token=s-xyz", s.listeAnlegen(folge, "z").spiel); assertEquals("soundcloud:playlists:5", s.listeSetzen("soundcloud:playlists:5", folge, "z")!!.urn)
    }

    @Test fun songtexte() {
        val t = lrcLesen("[ar:x]\n[00:12.50][00:40.00]Refrain\n[00:01.2]Los\n", "t")!!; assertTrue(t.mitZeiten); assertEquals(listOf(1200L, 12500L, 40000L), t.zeilen.map { it.first }); assertEquals("Refrain", t.zeilen[t.zeileBei(13000)].second); assertEquals(-1, t.zeileBei(0))
        assertTrue(!lrcLesen("nur\ntext", "t")!!.mitZeiten); assertNull(lrcLesen("\n\n", "t"))
        val text = "Zeile ä\nzwei"; val inhalt = byteArrayOf(3) + "deu".toByteArray() + byteArrayOf(0) + text.toByteArray(); val g = inhalt.size
        val uslt = "USLT".toByteArray() + byteArrayOf(0, 0, 0, g.toByte(), 0, 0) + inhalt; val tit = "TIT2".toByteArray() + byteArrayOf(0, 0, 0, 2, 0, 0, 0, 65)
        val id3 = "ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 0, (uslt.size + tit.size + 20).toByte()) + tit + uslt + ByteArray(20)
        assertEquals(text, eingebetteterText(id3.inputStream()))
        fun le(n: Int) = byteArrayOf(n.toByte(), 0, 0, 0)
        val v = "LYRICS=la la".toByteArray(); val vc = le(1) + "x".toByteArray() + le(1) + le(v.size) + v
        assertEquals("la la", eingebetteterText(("fLaC".toByteArray() + byteArrayOf(0, 0, 0, 34) + ByteArray(34) + byteArrayOf(0x84.toByte()) + byteArrayOf(0, 0, vc.size.toByte()) + vc).inputStream()))
    }

    @Test fun zynthianHinUndZurueck() {
        val w = Attrappe { m, u, k -> when {
            u.contains("listen") -> Antwort(200, """{"playlists": [{"name": "Set", "titel": [2]}], "alben": [{"name": "A", "titel": [1, 2]}]}""")
            u.contains("titel?ids") -> Antwort(200, """{"titel": [{"id": 1, "name": "Quak (Remastered)", "kuenstler": "Frösche", "bpm": 120.5}, {"id": 2, "name": "Tau", "kuenstler": "Reh"}]}""")
            m == "POST" -> { assertTrue(k!!.contains("\"ids\": [1]")); Antwort(200, """{"ok": true}""") }
            else -> Antwort(404, "") } }
        val z = Zynthian("http://z", w); assertEquals(listOf(2), z.listen().first[0].ids)
        assertEquals(1, z.senden("Neu", listOf(Titel("lokal:1", Quelle.LOKAL, "Quak", "Frösche", "Teich", ""), Titel("lokal:2", Quelle.LOKAL, "Fehlt", "Wer", "", ""))))
    }

    @Test fun zweiWegeMitEigenemVersatz() {
        val s = Sender()
        try {
            fun auf(weg: Int): java.io.DataInputStream { val war = s.anzahl; val e = java.io.DataInputStream(URL(s.adresse("127.0.0.1", weg)).openStream()); e.readFully(ByteArray(44)); while (s.anzahl == war) Thread.sleep(5); return e }
            val a = auf(0); val b = auf(1); var z = 0
            fun gib(n: Int) { val f = FloatArray(n * 2) { (z + it / 2) / 32767f }; z += n; s.geben(f, n) }
            fun lies(e: java.io.DataInputStream, n: Int): IntArray { val d = ByteArray(n * 4); e.readFully(d); return IntArray(n) { ((d[4 * it].toInt() and 255) or (d[4 * it + 1].toInt() shl 8)) } }
            gib(480); assertEquals(100, lies(a, 480)[100]); assertEquals(100, lies(b, 480)[100])
            s.versatzSetzen(1, 5); gib(480)                                    // 5 ms später: 240 Frames Stille davor
            assertEquals(480, lies(a, 480)[0]); val x = lies(b, 720); assertEquals(0, x[0]); assertEquals(0, x[239]); assertEquals(480, x[240])
            s.versatzSetzen(1, 2); gib(480); assertEquals(960, lies(a, 480)[0]); assertEquals(960 + 144, lies(b, 336)[0])      // 3 ms zurück: 144 Frames ausgelassen
            val c = auf(1); assertEquals(0, lies(c, 480)[0])                   // wer neu verbindet, bekommt den Vorrat nochmal
        } finally { s.schliessen() }
    }

    @Test fun dlnaBeschreibungUndSender() {
        val x = """<root><device><friendlyName>WiiM &amp; Co</friendlyName><serviceList><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/upnp/control/rendertransport1</controlURL></service><service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/upnp/control/rendercontrol1</controlURL></service></serviceList></device></root>"""
        val b = Dlna.beschreibung("http://192.168.0.9:49152/description.xml", x)!!; assertEquals("WiiM & Co", b.name); assertEquals("http://192.168.0.9:49152/upnp/control/rendertransport1", b.abspielen)
        val w = Attrappe { _, _, _ -> Antwort(200, "<CurrentVolume>31</CurrentVolume>") }; Dlna.starten(b, "http://h/a?b&c", w); assertTrue(w.log[1].contains("SetAVTransportURI") && w.log[1].contains("http://h/a?b&amp;c")); assertEquals(31, Dlna.lautstaerke(b, w))
        val s = Sender()
        try {
            URL(s.adresse("127.0.0.1").replace(s.wort, "falsch")).openConnection().let { assertEquals(404, (it as java.net.HttpURLConnection).responseCode) }
            val e = URL(s.adresse("127.0.0.1")).openStream(); val kopf = ByteArray(44); java.io.DataInputStream(e).readFully(kopf); assertEquals("RIFF", String(kopf, 0, 4))
            while (s.anzahl == 0) Thread.sleep(5)
            s.geben(floatArrayOf(0.5f, -0.5f, 2f, 0f), 2); val d = ByteArray(8); java.io.DataInputStream(e).readFully(d); assertEquals(16383, (d[0].toInt() and 255) or (d[1].toInt() shl 8)); assertEquals(32767, (d[4].toInt() and 255) or (d[5].toInt() shl 8))
        } finally { s.schliessen() }
    }
}
