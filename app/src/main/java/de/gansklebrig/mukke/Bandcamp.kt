package de.gansklebrig.mukke

import java.io.File

/*
 * Bandcamp: eigene Sammlung (gekaufte Alben/Titel) und Playlists holen, Käufe streamen und im Wunschformat laden.
 * Übernommen aus dem Taschen-DJ (dort erprobt), ergänzt um Cover, Kaufdatum, Schlagworte und Stream-Adressen.
 * Bandcamp hat keine offizielle Schnittstelle – benutzt werden dieselben Wege wie die Bandcamp-Seite selbst und wie
 * ZynSimple (dj/bandcamp.py). Ändert Bandcamp seine Seite, kann das brechen. Diese Datei ist ohne Android testbar;
 * die Anfragen selbst macht [BcNetz] (in der App über den eingebauten Browser, mit dessen Anmeldung).
 */

open class BcFehler(text: String) : Exception(text)

/** Antwort eines Datei-Downloads: ok = Datei liegt vollständig in ziel; typ = Content-Type; name = Dateiname laut Server. */
data class BcDatei(val ok: Boolean, val typ: String, val name: String)

interface BcNetz {
    /** GET → Text, null = nicht erreichbar. */
    fun text(url: String): String?
    /** POST mit JSON → Text, null = nicht erreichbar. */
    fun post(url: String, json: String): String?
    /** Datei laden (bcbits.com, ohne Anmeldung). */
    fun datei(url: String, ziel: File, fortschritt: (Float) -> Unit): BcDatei
}

data class BcKonto(val fanId: Long, val name: String)

data class BcKauf(
    val id: Long, val kuenstler: String, val titel: String, val istAlbum: Boolean, val albumId: Long?,
    val seite: String, val laden: String, val versteckt: Boolean, val cover: String = "", val gekauft: Long = 0,
)

data class BcTitel(val id: Long, val titel: String, val kuenstler: String, val albumId: Long?, val album: String)

data class BcPlaylist(val id: Long, val name: String, val titel: List<BcTitel>)

data class BcAlbumTitel(val id: Long, val nr: Int, val titel: String, val kuenstler: String, val dauerS: Double, val strom: String)

data class BcAlbumSeite(val titel: List<BcAlbumTitel>, val schlagworte: List<String>, val jahr: Int)

/** HTML-Zeichen zurückverwandeln (&quot; &amp; &#39; &#xE9; …). */
fun htmlText(s: String): String = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|quot|amp|lt|gt|apos|nbsp);").replace(s) {
    when (val e = it.groupValues[1]) {
        "quot" -> "\""; "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "apos" -> "'"; "nbsp" -> "\u00a0"
        else -> if (e.startsWith("#x")) e.substring(2).toInt(16).toChar().toString() else e.substring(1).toInt().toChar().toString()
    }
}

class Bandcamp(private val netz: BcNetz, private val basis: String = "https://bandcamp.com") {
    companion object {
        val FORMATE = listOf("mp3-320" to "MP3 320", "mp3-v0" to "MP3 V0", "flac" to "FLAC (verlustfrei)", "aac-hi" to "AAC", "vorbis" to "Ogg Vorbis", "aiff-lossless" to "AIFF", "wav" to "WAV")
        private val MONATE = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        /** „03 Feb 2021 14:05:09 GMT“ → Sekunden seit 1970, 0 = unlesbar. */
        fun datum(s: String?): Long {
            val m = Regex("(\\d{1,2}) (\\w{3})\\w* (\\d{4})(?: (\\d\\d):(\\d\\d):(\\d\\d))?").find(s ?: "") ?: return 0
            val mo = MONATE.indexOf(m.groupValues[2].lowercase()); if (mo < 0) return 0
            val tag = java.time.LocalDate.of(m.groupValues[3].toInt(), mo + 1, m.groupValues[1].toInt()).toEpochDay()
            fun z(i: Int) = m.groupValues[i].toIntOrNull() ?: 0
            return tag * 86400 + z(4) * 3600 + z(5) * 60 + z(6)
        }
    }

    private fun hol(url: String) = netz.text(url) ?: throw BcFehler("Kein Internet oder Bandcamp nicht erreichbar")
    private fun schick(url: String, json: String) = netz.post(url, json) ?: throw BcFehler("Kein Internet oder Bandcamp nicht erreichbar")
    private fun objekt(text: String): Map<*, *> = try { Json.lesen(text) as? Map<*, *> } catch (_: Exception) { null }
        ?: throw BcFehler("Bandcamp antwortet unerwartet")

    fun pruefen(): BcKonto {
        val d = try { Json.lesen(hol("$basis/api/fan/2/collection_summary")) as? Map<*, *> } catch (_: Exception) { null }
        val fan = (d?.get("fan_id") as? Double)?.toLong()
        if (fan == null || fan <= 0) throw BcFehler("Nicht bei Bandcamp angemeldet – in den Einstellungen bei „Bandcamp“ anmelden")
        val name = ((d["collection_summary"] as? Map<*, *>)?.get("username") as? String).orEmpty()
        return BcKonto(fan, name)
    }

    private fun kaeufe(fanId: Long, wo: String, versteckt: Boolean, liste: MutableList<BcKauf>, gesehen: MutableSet<Long>) {
        var marke = "${System.currentTimeMillis() / 1000}::a::"
        for (seite in 0 until 200) {
            val d = objekt(schick("$basis/api/fancollection/1/$wo", """{"fan_id": $fanId, "older_than_token": ${Json.text(marke)}, "count": 100}"""))
            val stuecke = (d["items"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            if (stuecke.isEmpty()) break
            val adressen = d["redownload_urls"] as? Map<*, *> ?: emptyMap<String, Any>()
            val vorher = marke
            for (it in stuecke) {
                marke = it["token"] as? String ?: marke
                val id = (it["item_id"] as? Double)?.toLong() ?: continue
                val band = it["band_name"] as? String ?: continue
                val titel = it["item_title"] as? String ?: continue
                if (!gesehen.add(id)) continue
                val art = (it["item_type"] ?: it["tralbum_type"]) as? String
                val schluessel = "${it["sale_item_type"] ?: ""}${(it["sale_item_id"] as? Double)?.toLong() ?: ""}"
                liste += BcKauf(id, band, titel, art != "track" && art != "t", ((it["tralbum_id"] ?: it["album_id"]) as? Double)?.toLong(),
                    it["item_url"] as? String ?: "", adressen[schluessel] as? String ?: "", versteckt,
                    (it["item_art_id"] as? Double)?.toLong()?.takeIf { a -> a > 0 }?.let { a -> "https://f4.bcbits.com/img/a%010d_16.jpg".format(a) } ?: (it["item_art_url"] as? String ?: ""),
                    datum(it["purchased"] as? String ?: it["added"] as? String))
            }
            if (marke == vorher || d["more_available"] == false) break
        }
    }

    /** Alle Käufe (sichtbare und versteckte), neueste zuerst. */
    fun sammlung(fanId: Long): List<BcKauf> {
        val l = mutableListOf<BcKauf>(); val g = HashSet<Long>()
        kaeufe(fanId, "collection_items", false, l, g)
        try { kaeufe(fanId, "hidden_items", true, l, g) } catch (_: BcFehler) { }
        return l
    }

    private fun blob(seite: String, kennung: String): Any? {
        val k = Regex.escape(kennung)
        for (m in listOf(Regex("<[A-Za-z][\\w-]*\\b[^>]*?\\bid=([\"'])$k\\1[^>]*?\\bdata-blob=([\"'])(.*?)\\2", RegexOption.DOT_MATCHES_ALL),
                Regex("<[A-Za-z][\\w-]*\\b[^>]*?\\bdata-blob=([\"'])(.*?)\\1[^>]*?\\bid=([\"'])$k\\3", RegexOption.DOT_MATCHES_ALL))) {
            val r = m.find(seite) ?: continue
            val roh = if (r.groupValues.size > 3 && r.groupValues[3].length > 1) r.groupValues[3] else r.groupValues[2]
            try { return Json.lesen(htmlText(roh)) } catch (_: Exception) { }
        }
        return null
    }

    private fun alsDaten(w: Any?, tiefe: Int = 0): Any? =
        if (w is String && tiefe < 3 && (w.startsWith("{") || w.startsWith("["))) try { alsDaten(Json.lesen(w), tiefe + 1) } catch (_: Exception) { w } else w

    /** Irgendwo in den Seitendaten das Stück mit der Titelliste finden (Bandcamp verschachtelt das wechselnd). */
    private fun suchePlaylist(w0: Any?, tiefe: Int = 0): Map<*, *>? {
        val w = alsDaten(w0)
        if (tiefe > 8) return null
        if (w is Map<*, *>) {
            for (s in listOf("tracks", "trackList", "track_list", "items")) {
                val t = alsDaten(w[s]) as? List<*>
                val erst = t?.firstOrNull() as? Map<*, *>
                if (erst != null && listOf("title", "trackTitle", "trackId").any { it in erst }) return w + (s to t)
            }
            if (w["additionalTrackIds"] != null) return w
            for (v in w.values) if (v is Map<*, *> || v is List<*> || v is String) suchePlaylist(v, tiefe + 1)?.let { return it }
        } else if (w is List<*>) for (v in w.take(200)) suchePlaylist(v, tiefe + 1)?.let { return it }
        return null
    }

    private fun titelAus(m: Map<*, *>): BcTitel? {
        val id = (m["id"] as? Double)?.toLong() ?: return null
        val titel = m["title"] as? String ?: return null
        val album = m["album"] as? Map<*, *>
        val albumId = ((album?.get("id") ?: m["albumId"] ?: m["album_id"]) as? Double)?.toLong()
        return BcTitel(id, titel, m["artistName"] as? String ?: "", albumId, (album?.get("title") ?: m["albumTitle"]) as? String ?: "")
    }

    /** Die Playlists aus der Bandcamp-App, je mit Titelliste. */
    fun playlists(fanId: Long): List<BcPlaylist> {
        val eintraege = mutableListOf<Map<*, *>>()
        var marke: String? = null
        for (i in 0 until 50) {
            val frage = """{"page_fan_id": $fanId, "page_size": 20, "query": ""${if (marke != null) ", \"next_cursor\": ${Json.text(marke)}" else ""}}"""
            val d = objekt(schick("$basis/api/fan_collection/1/playlists", frage))
            val st = (d["items"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            eintraege += st
            marke = d["nextCursor"] as? String
            if (marke == null || st.isEmpty()) break
        }
        return eintraege.map { it ->
            val seite = it["itemUrl"] as? String ?: ""
            val html = if (seite.isNotEmpty()) netz.text(seite) ?: "" else ""
            val b = blob(html, "PlaylistPage")
            var app = (alsDaten((b as? Map<*, *>)?.get("appData")) as? Map<*, *>)?.takeIf { a -> a["tracks"] != null || a["additionalTrackIds"] != null }
            if (app == null) app = suchePlaylist(b) ?: Regex("\\bdata-blob=([\"'])(.*?)\\1", RegexOption.DOT_MATCHES_ALL).findAll(html)
                .mapNotNull { m -> try { suchePlaylist(Json.lesen(htmlText(m.groupValues[2]))) } catch (_: Exception) { null } }.firstOrNull()
            val titel = (alsDaten(app?.get("tracks")) as? List<*>).orEmpty().mapNotNull { t -> (t as? Map<*, *>)?.let { titelAus(it) } }.toMutableList()
            val mehr = (app?.get("additionalTrackIds") as? List<*>).orEmpty().mapNotNull { (it as? Double)?.toLong() }.filter { id -> titel.none { t -> t.id == id } }
            val pid = ((app?.get("playlistId") ?: it["itemId"]) as? Double)?.toLong() ?: 0L
            for (stueck in mehr.chunked(50)) {
                val r = try { Json.lesen(schick("$basis/api/playlist/1/load_web_tracks_async", """{"playlist_id": $pid, "track_ids": [${stueck.joinToString(", ")}]}""")) as? List<*> } catch (_: Exception) { null }
                r.orEmpty().mapNotNull { t -> (t as? Map<*, *>)?.let { titelAus(it) } }.forEach { t -> titel += t }
            }
            BcPlaylist((it["itemId"] as? Double)?.toLong() ?: pid, it["title"] as? String ?: (app?.get("title") as? String ?: "Playlist"), titel)
        }
    }

    /** Titel eines Albums samt Stream-Adressen (Album-Seite: data-tralbum → trackinfo). Die Adressen gelten nur einige Stunden. */
    fun albumSeite(seite: String): BcAlbumSeite {
        if (seite.isEmpty()) throw BcFehler("Zu diesem Kauf gibt es keine Seite")
        val html = hol(seite)
        val roh = Regex("data-tralbum=([\"'])(.*?)\\1", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(2) ?: throw BcFehler("Die Album-Seite ließ sich nicht lesen")
        val d = try { Json.lesen(htmlText(roh)) as? Map<*, *> } catch (_: Exception) { null } ?: throw BcFehler("Die Album-Seite ließ sich nicht lesen")
        val band = d["artist"] as? String ?: ""
        val l = (d["trackinfo"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.mapIndexed { i, t ->
            val f = t["file"] as? Map<*, *>
            BcAlbumTitel(((t["track_id"] ?: t["id"]) as? Double)?.toLong() ?: 0L, (t["track_num"] as? Double)?.toInt() ?: (i + 1),
                t["title"] as? String ?: "Titel ${i + 1}", t["artist"] as? String ?: band, t["duration"] as? Double ?: 0.0,
                (listOf("mp3-v0", "mp3-128").firstNotNullOfOrNull { k -> f?.get(k) as? String } ?: "").let { u -> if (u.startsWith("//")) "https:$u" else u })
        }
        val worte = Regex("<a[^>]*class=\"tag\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL).findAll(html).map { htmlText(it.groupValues[1]).trim() }.filter { it.isNotEmpty() }.toList()
        val jahr = Regex("\\b(19|20)\\d\\d\\b").find((d["album_release_date"] ?: (d["current"] as? Map<*, *>)?.get("release_date")) as? String ?: "")?.value?.toInt() ?: 0
        return BcAlbumSeite(l, worte, jahr)
    }

    /** Von der „Erneut laden“-Seite eines Kaufs zur Adresse der Datei im Wunschformat (sonst MP3 320, V0, FLAC). */
    fun dateiAdresse(ladeSeite: String, kaufId: Long, format: String): String {
        if (ladeSeite.isEmpty()) throw BcFehler("Für diesen Kauf gibt es keinen Download")
        val b = blob(hol(ladeSeite), "pagedata") as? Map<*, *> ?: throw BcFehler("Die Download-Seite ließ sich nicht lesen (Anmeldung abgelaufen?)")
        val stuecke = ((b["digital_items"] ?: b["download_items"]) as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
        val wahl = stuecke.firstOrNull { (it["item_id"] as? Double)?.toLong() == kaufId } ?: stuecke.firstOrNull()
        val formate = wahl?.get("downloads") as? Map<*, *> ?: throw BcFehler("Für diesen Kauf gibt es keinen Download (z. B. nur Platte)")
        var adresse = listOf(format, "mp3-320", "mp3-v0", "flac").firstNotNullOfOrNull { (formate[it] as? Map<*, *>)?.get("url") as? String }
            ?: throw BcFehler("Kein passendes Format im Angebot")
        // Bandcamp bereitet die Datei manchmal erst vor: „statdownload“ sagt, wo sie fertig liegt
        val m = Regex("^(https?://[^/]+)/download/(.*)$").find(adresse)
        if (m != null) {
            val stat = netz.text("${m.groupValues[1]}/statdownload/${m.groupValues[2]}")
            Regex("\"download_url\"\\s*:\\s*\"([^\"]+)\"").find(stat ?: "")?.let { adresse = it.groupValues[1].replace("\\/", "/") }
        }
        return adresse
    }

    /** Alles, was ein Künstler oder Label auf seiner Seite [haus] („https://name.bandcamp.com“) anbietet, neuestes meist vorn. */
    fun angebot(haus: String): List<BcNeu> {
        val html = hol("$haus/music"); val l = LinkedHashMap<String, BcNeu>()
        val band = Regex("<meta[^>]*property=\"og:site_name\"[^>]*content=\"([^\"]*)\"").find(html)?.groupValues?.get(1)?.let { htmlText(it) } ?: ""
        fun voll(u: String) = if (u.startsWith("http")) u else haus + (if (u.startsWith("/")) u else "/$u")
        for (m in Regex("<li[^>]*\\bdata-item-id=\"(album|track)-(\\d+)\"[^>]*>(.*?)</li>", RegexOption.DOT_MATCHES_ALL).findAll(html)) { val (art, nr, x) = m.destructured
            val u = Regex("href=\"([^\"]+)\"").find(x)?.groupValues?.get(1) ?: continue; val t = Regex("<p class=\"title\">(.*?)</p>", RegexOption.DOT_MATCHES_ALL).find(x)?.groupValues?.get(1) ?: continue
            val wer = Regex("<span class=\"artist-override\">(.*?)</span>", RegexOption.DOT_MATCHES_ALL).find(t)?.groupValues?.get(1); val bild = Regex("https://f4\\.bcbits\\.com/img/a(\\d+)_").find(x)?.groupValues?.get(1)
            l["$art-$nr"] = BcNeu("$art-$nr", rein(t.substringBefore("<span class=\"artist-override\"")), rein(wer ?: "").ifEmpty { band }, bild?.let { "https://f4.bcbits.com/img/a${it}_16.jpg" } ?: "", htmlText(voll(u)).substringBefore('?')) }
        // der Rest einer langen Liste steckt als Daten im Gitter
        Regex("\\bdata-client-items=([\"'])(.*?)\\1", RegexOption.DOT_MATCHES_ALL).find(html)?.let { m -> try { (Json.lesen(htmlText(m.groupValues[2])) as? List<*>).orEmpty().forEach { x -> val d = x as? Map<*, *> ?: return@forEach; val nr = (d["id"] as? Double)?.toLong() ?: return@forEach; val art = d["type"] as? String ?: "album"
            l.getOrPut("$art-$nr") { BcNeu("$art-$nr", d["title"] as? String ?: "", (d["artist"] as? String)?.ifEmpty { null } ?: band, bildAdresse(d["art_id"]), voll(d["page_url"] as? String ?: "").substringBefore('?')) } } } catch (_: Exception) { } }
        // nur eine Veröffentlichung: Bandcamp zeigt gleich deren Seite
        if (l.isEmpty()) tralbum(html)?.let { d -> val nr = (d["id"] as? Double)?.toLong(); val u = d["url"] as? String; if (nr != null && u != null) { val art = d["item_type"] as? String ?: "album"; l["$art-$nr"] = BcNeu("$art-$nr", (d["current"] as? Map<*, *>)?.get("title") as? String ?: "", d["artist"] as? String ?: band, bildAdresse(d["art_id"]), voll(u)) } }
        return l.values.filter { it.titel.isNotEmpty() }
    }
    private fun rein(s: String) = htmlText(s.replace(Regex("<[^>]*>"), " ")).replace(Regex("\\s+"), " ").trim()
    private fun bildAdresse(a: Any?) = (a as? Double)?.toLong()?.takeIf { it > 0 }?.let { "https://f4.bcbits.com/img/a%010d_16.jpg".format(it) } ?: ""
    private fun tralbum(html: String) = Regex("data-tralbum=([\"'])(.*?)\\1", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(2)?.let { try { Json.lesen(htmlText(it)) as? Map<*, *> } catch (_: Exception) { null } }
    /** Wie [pruefen], unterscheidet aber: null = nicht angemeldet; kein Netz oder Unlesbares wirft, damit niemand aus Versehen als abgemeldet gilt. */
    fun konto(): BcKonto? { val d = objekt(hol("$basis/api/fan/2/collection_summary")); val fan = (d["fan_id"] as? Double)?.toLong() ?: 0L
        if (fan > 0) return BcKonto(fan, ((d["collection_summary"] as? Map<*, *>)?.get("username") as? String).orEmpty())
        if (d["error"] == true || "fan_id" in d) return null else throw BcFehler("Bandcamp antwortet unerwartet") }
    /**
     * Die Entdecken-Seite von Bandcamp. [worte] = Schlagworte (alle müssen passen), [sorte] = new, top oder rand, [marke] = von der vorigen Seite.
     * Ende 2026 hat Bandcamp die Feldnamen der Antwort umgestellt (item_url → itemUrl); gelesen wird beides, gefragt weiterhin in der alten Schreibweise.
     */
    fun entdecken(worte: List<String>, sorte: String, marke: String? = null, zahl: Int = 40): BcBlatt {
        val d = objekt(schick("$basis/api/discover/1/discover_web", """{"category_id": 0, "tag_norm_names": [${worte.map { bcMarke(it) }.filter { it.isNotEmpty() }.joinToString(", ") { Json.text(it) }}], "geoname_id": 0, "slice": ${Json.text(sorte)}, "time_facet_id": null, "cursor": ${Json.text(marke ?: "*")}, "size": $zahl, "include_result_types": ["a", "s"]}"""))
        val roh = d["results"] as? List<*> ?: throw BcFehler("Bandcamp antwortet unerwartet")
        fun Map<*, *>.f(k: String): Any? = this[k] ?: this[Regex("_(\\w)").replace(k) { it.groupValues[1].uppercase() }]
        val l = roh.mapNotNull { x -> val m = x as? Map<*, *> ?: return@mapNotNull null; val nr = ((m.f("item_id") ?: m["id"]) as? Double)?.toLong() ?: return@mapNotNull null
            val art = when (m.f("result_type")) { "t" -> "track"; "a", null -> "album"; else -> return@mapNotNull null }
            val u = (m.f("item_url") as? String ?: "").substringBefore('?'); val t = m["title"] as? String ?: ""; if (!u.startsWith("http") || t.isEmpty()) return@mapNotNull null
            val wer = (m.f("album_artist") as? String)?.ifBlank { null } ?: m.f("band_name") as? String ?: ""
            BcNeu("$art-$nr", t, wer, bildAdresse((m.f("primary_image") as? Map<*, *>)?.f("image_id")), u, tag(m.f("release_date") as? String)) }
        return BcBlatt(l, (d["cursor"] as? String)?.takeIf { it.isNotEmpty() && it != marke && roh.isNotEmpty() }) }
    private fun tag(s: String?): Long = Regex("^(\\d{4})-(\\d\\d)-(\\d\\d)").find(s ?: "")?.let { try { java.time.LocalDate.parse(it.value).toEpochDay() * 86400 } catch (_: Exception) { null } } ?: datum(s)
    /** Suche auf Bandcamp. Künstler und Labels kommen mit der Kennung „band-…“, ihre Seite ist dann das Haus. */
    fun suchen(frage: String): List<BcNeu> {
        val d = objekt(schick("$basis/api/bcsearch_public_api/1/autocomplete_elastic", """{"search_text": ${Json.text(frage)}, "search_filter": "", "full_page": true, "fan_id": null}"""))
        val roh = (d["auto"] as? Map<*, *>)?.get("results") as? List<*> ?: throw BcFehler("Bandcamp antwortet unerwartet")
        return roh.mapNotNull { x -> val m = x as? Map<*, *> ?: return@mapNotNull null; val nr = (m["id"] as? Double)?.toLong() ?: return@mapNotNull null; val name = m["name"] as? String ?: return@mapNotNull null
            val art = when (m["type"]) { "a" -> "album"; "t" -> "track"; "b" -> "band"; else -> return@mapNotNull null }; val u = ((if (art == "band") m["item_url_root"] else m["item_url_path"]) as? String ?: "").substringBefore('?').trimEnd('/'); if (!u.startsWith("http")) return@mapNotNull null
            val bild = if (art == "band") (m["img_id"] as? Double)?.toLong()?.takeIf { it > 0 }?.let { "https://f4.bcbits.com/img/%010d_16.jpg".format(it) } ?: "" else bildAdresse(m["art_id"])
            BcNeu("$art-$nr", name, if (art == "band") (m["location"] as? String ?: "") else m["band_name"] as? String ?: "", bild, u) } }

    /** Wann eine Veröffentlichung erschienen ist (auch in der Zukunft: Vorbestellung), 0 = steht nicht da. */
    fun erschienen(seite: String): Long = tralbum(hol(seite))?.let { d -> datum(d["album_release_date"] as? String).takeIf { it > 0 } ?: datum((d["current"] as? Map<*, *>)?.get("release_date") as? String) } ?: 0
}
/** Eine Veröffentlichung, die (noch) nicht in der Sammlung ist. [datum] = Sekunden seit 1970. */
data class BcNeu(val id: String, val titel: String, val kuenstler: String, val cover: String, val seite: String, val datum: Long = 0)
/** „https://name.bandcamp.com/album/x“ → „https://name.bandcamp.com“. */
fun bcHaus(seite: String): String? = Regex("^https://[^/]+").find(seite)?.value?.takeIf { it != "https://bandcamp.com" && it != "https://www.bandcamp.com" }
/** Ein Stück aus „Entdecken“; [weiter] = Marke für das nächste, null = Schluss. */
data class BcBlatt(val l: List<BcNeu>, val weiter: String?)
/** Schlagwort in Bandcamps Schreibweise: „Drum & Bass“ → „drum-bass“. */
fun bcMarke(s: String): String = s.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").trim().replace(Regex("\\s+"), "-")
private val BC_ALLERWELT = setOf("electronic", "experimental", "alternative", "electronica", "music", "instrumental", "acoustic", "various-artists", "compilation", "other")
/** Bandcamp hängt an die Schlagworte eines Albums den Ort an. Er fällt weg, wenn das Wort in der ganzen Sammlung immer nur hinten steht. */
fun bcOhneOrte(alben: Map<String, List<String>>): Map<String, List<String>> { val vorn = alben.values.flatMapTo(HashSet()) { l -> (if (l.size > 1) l.dropLast(1) else l).map { bcMarke(it) } }; return alben.mapValues { (_, l) -> if (l.size > 1 && bcMarke(l.last()) !in vorn) l.dropLast(1) else l } }
/**
 * Die häufigsten Schlagworte einer Sammlung in ihrer üblichen Schreibweise, wichtigste zuerst. Jedes Album bringt seine Schlagworte und ein Gewicht mit.
 * Das letzte Schlagwort eines Albums ist bei Bandcamp meist der Ort; es zählt nur, wenn es woanders auch vorne steht. Allerweltsworte kommen ans Ende.
 */
fun bcGeschmack(alben: List<Pair<List<String>, Double>>): List<String> {
    val punkte = HashMap<String, Double>(); val namen = HashMap<String, HashMap<String, Int>>()
    for ((m, g) in alben) { val l = if (m.size > 1) m.dropLast(1) else m; for (w in l.distinctBy { bcMarke(it) }) { val k = bcMarke(w); if (k.length < 2) continue; punkte.merge(k, g, Double::plus); namen.getOrPut(k) { HashMap() }.merge(w.trim(), 1, Int::plus) } }
    return punkte.entries.sortedWith(compareBy({ it.key in BC_ALLERWELT }, { -it.value }, { it.key })).map { e -> namen[e.key]!!.entries.sortedWith(compareBy({ -it.value }, { it.key })).first().key.replaceFirstChar { it.uppercase() } }
}
