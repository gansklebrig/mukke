package de.gansklebrig.mukke

import java.security.MessageDigest

/* Die Online-Quellen: eigener Musikserver (Subsonic/Navidrome), WebDAV-Drive, OneDrive. Ohne Android, mit Attrappe prüfbar. */

class QuellFehler(text: String) : Exception(text)

data class Bestand(val alben: List<Album>, val titel: List<Titel>, val listen: List<Playliste> = emptyList())

private fun map(o: Any?) = o as? Map<*, *>
private fun liste(o: Any?): List<Map<*, *>> = when (o) { is List<*> -> o.mapNotNull { it as? Map<*, *> }; is Map<*, *> -> listOf(o); else -> emptyList() }
private fun txt(m: Map<*, *>, k: String) = when (val v = m[k]) { null -> ""; is Double -> if (v == Math.floor(v)) v.toLong().toString() else v.toString(); else -> v.toString() }
private fun zahl(m: Map<*, *>, k: String) = (m[k] as? Double)?.toLong() ?: 0L
private fun zeit(s: String): Long = try { java.time.OffsetDateTime.parse(s).toEpochSecond() } catch (_: Exception) { try { java.time.LocalDateTime.parse(s.take(19)).toEpochSecond(java.time.ZoneOffset.UTC) } catch (_: Exception) { 0L } }

/** Subsonic-Schnittstelle: Navidrome, Gonic, Airsonic, Jellyfin (mit Zusatz) … */
class Subsonic(adresse: String, private val nutzer: String, private val wort: String, private val web: Web = Netz) {
    val basis = adresse.trim().trimEnd('/').let { if (it.startsWith("http://") || it.startsWith("https://")) it else "http://$it" }
    private val salz = java.lang.Long.toHexString(java.security.SecureRandom().nextLong())
    private val zeichen = MessageDigest.getInstance("MD5").digest((wort + salz).toByteArray()).joinToString("") { "%02x".format(it) }

    fun url(weg: String, vararg p: Pair<String, Any>) = "$basis/rest/$weg?u=${kodiert(nutzer)}&t=$zeichen&s=$salz&v=1.16.1&c=Mukke&f=json" + p.joinToString("") { "&${it.first}=${kodiert(it.second.toString())}" }

    private fun ruf(weg: String, vararg p: Pair<String, Any>): Map<*, *> {
        nurSicher(basis)
        val a = try { web.ruf(url(weg, *p), wartenMs = 60_000) } catch (_: Exception) { throw QuellFehler("Heimserver nicht erreichbar") }
        if (a.code != 200) throw QuellFehler("Heimserver meldet ${a.code}")
        val r = try { map(map(Json.lesen(a.text))?.get("subsonic-response")) } catch (_: Exception) { null } ?: throw QuellFehler("Unter der Adresse antwortet kein Musikserver")
        if (r["status"] != "ok") throw QuellFehler(when ((map(r["error"])?.get("code") as? Double)?.toInt()) { 40, 41 -> "Name oder Passwort stimmt nicht"; else -> "Heimserver: " + (map(r["error"])?.get("message") ?: "Fehler") })
        return r
    }

    fun pruefen() { ruf("ping") }

    private fun titel(s: Map<*, *>): Titel = Titel("srv:" + txt(s, "id"), Quelle.SERVER, txt(s, "title"), txt(s, "artist"), txt(s, "album"), "srv:" + txt(s, "albumId"),
        (zahl(s, "discNumber").coerceAtLeast(1) - 1).toInt() * 1000 + zahl(s, "track").toInt(), zahl(s, "duration") * 1000, txt(s, "genre"), zahl(s, "year").toInt(), zeit(txt(s, "created")),
        txt(s, "id"), if (s["coverArt"] != null) "srv:" + txt(s, "coverArt") else "", txt(s, "suffix"))

    fun alles(fortschritt: (Int) -> Unit = {}): Bestand {
        val alben = ArrayList<Album>(); val titel = ArrayList<Titel>()
        var ab = 0
        while (true) {
            val l = liste(map(ruf("getAlbumList2", "type" to "alphabeticalByName", "size" to 500, "offset" to ab)["albumList2"])?.get("album"))
            alben += l.map { a -> Album("srv:" + txt(a, "id"), Quelle.SERVER, txt(a, "name").ifEmpty { txt(a, "title") }, txt(a, "artist"), if (a["coverArt"] != null) "srv:" + txt(a, "coverArt") else "", zahl(a, "year").toInt(), zeit(txt(a, "created")), txt(a, "genre")) }
            if (l.size < 500) break; ab += 500
        }
        ab = 0
        while (true) {                                            // eine leere Suche liefert bei Navidrome alles
            val l = liste(map(ruf("search3", "query" to "", "songCount" to 500, "songOffset" to ab, "albumCount" to 0, "artistCount" to 0)["searchResult3"])?.get("song"))
            titel += l.map { titel(it) }; fortschritt(titel.size)
            if (l.size < 500) break; ab += 500
        }
        val da = titel.mapTo(HashSet()) { it.albumId }
        for (a in alben) if (a.id !in da) { titel += liste(map(ruf("getAlbum", "id" to a.id.removePrefix("srv:"))["album"])?.get("song")).map { titel(it) }; fortschritt(titel.size) }
        val listen = liste(map(ruf("getPlaylists")["playlists"])?.get("playlist")).map { p ->
            val e = liste(map(ruf("getPlaylist", "id" to txt(p, "id"))["playlist"])?.get("entry"))
            Playliste(0, txt(p, "name"), "srv:" + txt(p, "id"), e.map { "srv:" + txt(it, "id") })
        }
        return Bestand(alben, titel.distinctBy { it.id }, listen)
    }

    /** [kbit] 0 = Original. */
    fun strom(id: String, kbit: Int) = Adresse(if (kbit > 0) url("stream", "id" to id, "maxBitRate" to kbit, "format" to "mp3") else url("stream", "id" to id, "format" to "raw"))
    fun original(id: String) = Adresse(url("download", "id" to id))
    fun bild(id: String, groesse: Int) = Adresse(url("getCoverArt", "id" to id, "size" to groesse))
    fun gehoert(id: String) { try { ruf("scrobble", "id" to id) } catch (_: QuellFehler) { } }
    fun text(id: String): Songtext? = try {
        val s = liste(map(ruf("getLyricsBySongId", "id" to id)["lyricsList"])?.get("structuredLyrics")).sortedByDescending { it["synced"] == true }.firstOrNull()
        val z = liste(s?.get("line")).map { Pair((it["start"] as? Double)?.toLong() ?: -1L, txt(it, "value")) }
        if (z.any { it.second.isNotBlank() }) Songtext(z, "Heimserver") else null
    } catch (_: QuellFehler) { null }
}

/** Titel und Album aus dem Pfad ableiten: „Künstler/Album/03 Name.mp3“ oder „Künstler - Name.mp3“. */
fun ausPfad(quelle: Quelle, vorsatz: String, pfad: String, groesse: Long, geaendert: Long, ort: String): Titel {
    val teile = pfad.trim('/').split('/')
    val stamm = teile.last().substringBeforeLast('.')
    val nr = Regex("^(\\d{1,3})[ ._-]+").find(stamm)
    var name = if (nr != null && nr.range.last + 1 < stamm.length) stamm.substring(nr.range.last + 1) else stamm
    var kuenstler = if (teile.size >= 3) teile[teile.size - 3] else ""; val album = if (teile.size >= 2) teile[teile.size - 2] else "Einzelne Titel"
    var nummer = nr?.groupValues?.get(1)?.toInt() ?: 0
    val s = name.split(" - ")
    if (s.size >= 3) {                                            // Bandcamp-Muster „Künstler - Album - 03 Name“
        kuenstler = s[0].trim(); name = s.drop(2).joinToString(" - ").trim()
        Regex("^(\\d{1,3})[ ._-]+(.+)").find(name)?.let { nummer = it.groupValues[1].toInt(); name = it.groupValues[2] }
    } else if (s.size == 2) { if (kuenstler.isEmpty() || nr == null) kuenstler = s[0].trim(); name = s[1].trim() }
    return Titel(vorsatz + pfad, quelle, name, kuenstler, album, vorsatz + pfad.substringBeforeLast('/', ""), nummer, 0, "", 0, geaendert, ort, "", pfad.substringAfterLast('.').lowercase())
}

/** Aus einer Titelliste die Alben bilden (für Laufwerke, die nur Ordner kennen). */
fun albenAus(titel: List<Titel>, cover: Map<String, String>): List<Album> = titel.groupBy { it.albumId }.map { (id, l) ->
    val k = l.groupingBy { it.kuenstler }.eachCount().maxByOrNull { it.value }!!
    Album(id, l[0].quelle, l[0].album, if (k.value * 2 > l.size) k.key else "Verschiedene", cover[id] ?: l.firstOrNull { it.cover.isNotEmpty() }?.cover ?: "", l.maxOf { it.jahr }, l.maxOf { it.hinzu }, l.firstOrNull { it.genre.isNotEmpty() }?.genre ?: "")
}

private val BILDNAMEN = Regex("(?i)(cover|folder|front|album(art)?)\\.(jpe?g|png|webp)")

/** Laufwerk über WebDAV: Nextcloud, ownCloud, Koofr, pCloud, HiDrive, Magenta, NAS … */
class WebDav(adresse: String, private val nutzer: String, private val wort: String, private val web: Web = Netz) {
    private val start = adresse.trim().trimEnd('/').let { if (it.startsWith("http")) it else "https://$it" } + "/"
    private val wurzel = start.substringBefore("/", "").let { Regex("^(https?://[^/]+)").find(start)!!.value }
    val kopf = mapOf("Authorization" to "Basic " + java.util.Base64.getEncoder().encodeToString("$nutzer:$wort".toByteArray()))

    private class Stueck(val href: String, val ordner: Boolean, val groesse: Long, val zeit: Long)

    private fun ordner(url: String): List<Stueck> {
        nurSicher(url)
        val a = try { web.ruf(url, "PROPFIND", kopf + mapOf("Depth" to "1", "Content-Type" to "application/xml"), """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>""", 60_000) }
            catch (e: java.io.IOException) { throw QuellFehler("Laufwerk nicht erreichbar") }
        when (a.code) { 207, 200 -> {}; 401, 403 -> throw QuellFehler("Name oder Passwort stimmt nicht"); 404 -> throw QuellFehler("Den Ordner gibt es auf dem Laufwerk nicht"); else -> throw QuellFehler("Laufwerk meldet ${a.code}") }
        return lesen(a.text)
    }

    private fun lesen(xml: String): List<Stueck> {
        val f = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        if (xml.contains("<!DOCTYPE", true)) throw QuellFehler("Unerwartete Antwort vom Laufwerk")
        val d = try { f.newDocumentBuilder().parse(xml.byteInputStream()) } catch (_: Exception) { throw QuellFehler("Unter der Adresse antwortet kein WebDAV-Laufwerk") }
        val l = d.getElementsByTagNameNS("DAV:", "response")
        return (0 until l.length).map { l.item(it) as org.w3c.dom.Element }.map { e ->
            fun t(n: String) = e.getElementsByTagNameNS("DAV:", n).let { if (it.length > 0) it.item(0).textContent.trim() else "" }
            Stueck(t("href"), e.getElementsByTagNameNS("DAV:", "collection").length > 0, t("getcontentlength").toLongOrNull() ?: 0,
                try { java.time.ZonedDateTime.parse(t("getlastmodified"), java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond() } catch (_: Exception) { 0 })
        }
    }

    /** Nennt der Server eine fremde Adresse, bleibt es trotzdem beim eigenen: sonst ginge das Passwort dorthin. */
    private fun ganz(href: String) = if (href.startsWith("http")) wurzel + href.substringAfter("://").let { "/" + it.substringAfter("/", "") } else wurzel + href
    private fun klar(href: String): String = java.net.URLDecoder.decode(href.replace("+", "%2B"), "UTF-8")

    fun pruefen() { ordner(start) }

    fun alles(fortschritt: (Int) -> Unit = {}): Bestand {
        val offen = ArrayDeque<String>().apply { add(start) }; val war = HashSet<String>()
        val titel = ArrayList<Titel>(); val cover = HashMap<String, String>()
        val basisPfad = klar(start.removePrefix(wurzel)).trimEnd('/')
        while (offen.isNotEmpty() && war.size < 20_000) {
            val u = offen.removeFirst(); if (!war.add(klar(u).trimEnd('/'))) continue
            for (s in ordner(u)) {
                val url = ganz(s.href); val pfad = klar(url.removePrefix(wurzel)).removePrefix(basisPfad)
                if (s.ordner) { if (klar(url).trimEnd('/') !in war && !pfad.trimEnd('/').substringAfterLast('/').startsWith(".")) offen += url.trimEnd('/') + "/" }
                else if (pfad.substringAfterLast('.').lowercase() in AUDIO_ENDUNGEN) titel += ausPfad(Quelle.DRIVE, "dav:", pfad, s.groesse, s.zeit, url)
                else if (BILDNAMEN.matches(pfad.substringAfterLast('/'))) cover["dav:" + pfad.substringBeforeLast('/', "")] = "dav:$url"
            }
            fortschritt(titel.size)
        }
        val mit = titel.map { it.copy(cover = cover[it.albumId] ?: "") }
        return Bestand(albenAus(mit, cover), mit)
    }
}

/**
 * Microsoft OneDrive (privates Konto) über Graph. Die Anmeldung läuft über einen Code auf microsoft.com/link – die App
 * sieht nie ein Passwort. Nötig ist eine einmal kostenlos angelegte App-Kennung ([kennung]).
 */
class OneDrive(private val kennung: String, private val web: Web = Netz) {
    data class Code(val geraet: String, val nutzerCode: String, val seite: String, val pauseS: Int)
    data class Schluessel(val zugang: String, val erneuern: String, val bis: Long)
    private val amt = "https://login.microsoftonline.com/consumers/oauth2/v2.0"
    private val form = mapOf("Content-Type" to "application/x-www-form-urlencoded")

    fun anmeldenBeginnen(): Code {
        val a = ruf("$amt/devicecode", "client_id=${kodiert(kennung)}&scope=${kodiert("Files.Read offline_access")}")
        val m = objekt(a.text)
        if (a.code != 200) throw QuellFehler("Microsoft lehnt die App-Kennung ab" + (txt(m, "error").let { if (it.isEmpty()) "" else " ($it)" }))
        return Code(txt(m, "device_code"), txt(m, "user_code"), txt(m, "verification_uri"), zahl(m, "interval").toInt().coerceAtLeast(3))
    }

    /** null = noch nicht bestätigt. */
    fun anmeldenFragen(c: Code): Schluessel? {
        val a = ruf("$amt/token", "grant_type=urn:ietf:params:oauth:grant-type:device_code&client_id=${kodiert(kennung)}&device_code=${kodiert(c.geraet)}")
        val m = objekt(a.text)
        if (a.code == 200) return schluessel(m, "")
        return when (txt(m, "error")) { "authorization_pending", "slow_down" -> null; "expired_token" -> throw QuellFehler("Der Code ist abgelaufen – nochmal anmelden"); "authorization_declined", "access_denied" -> throw QuellFehler("Die Anmeldung wurde abgelehnt"); else -> throw QuellFehler("Anmeldung ging nicht (${txt(m, "error")})") }
    }

    fun erneuern(alt: String): Schluessel {
        val a = ruf("$amt/token", "grant_type=refresh_token&client_id=${kodiert(kennung)}&refresh_token=${kodiert(alt)}&scope=${kodiert("Files.Read offline_access")}")
        if (a.code != 200) throw QuellFehler("OneDrive: bitte neu anmelden")
        return schluessel(objekt(a.text), alt)
    }

    private fun schluessel(m: Map<*, *>, alt: String) = Schluessel(txt(m, "access_token"), txt(m, "refresh_token").ifEmpty { alt }, System.currentTimeMillis() + (zahl(m, "expires_in") - 120) * 1000)
    private fun objekt(t: String) = try { map(Json.lesen(t)) } catch (_: Exception) { null } ?: throw QuellFehler("OneDrive antwortet unerwartet")
    private fun ruf(url: String, koerper: String) = try { web.ruf(url, "POST", form, koerper) } catch (_: java.io.IOException) { throw QuellFehler("Kein Internet") }

    private fun hol(url: String, zugang: String): Map<*, *> {
        val a = try { web.ruf(url, kopf = mapOf("Authorization" to "Bearer $zugang"), wartenMs = 60_000) } catch (_: java.io.IOException) { throw QuellFehler("OneDrive nicht erreichbar") }
        if (a.code == 404) throw QuellFehler("Den Ordner gibt es in OneDrive nicht")
        if (a.code != 200) throw QuellFehler("OneDrive meldet ${a.code}")
        return objekt(a.text)
    }

    /** [ordner] z. B. „Musik“ (leer = alles). */
    fun alles(ordner: String, zugang: () -> String, fortschritt: (Int) -> Unit = {}): Bestand {
        val g = "https://graph.microsoft.com/v1.0/me/drive"; val was = "\$top=200&\$select=id,name,size,folder,file,audio,createdDateTime"
        val o = ordner.trim('/', ' ')
        val offen = ArrayDeque<Pair<String, String>>()
        offen += Pair(if (o.isEmpty()) "$g/root/children?$was" else "$g/root:/${o.split('/').joinToString("/") { kodiert(it) }}:/children?$was", "")
        val titel = ArrayList<Titel>(); val cover = HashMap<String, String>()
        while (offen.isNotEmpty()) {
            val (url, pfad) = offen.removeFirst()
            val m = hol(url, zugang())
            for (e in liste(m["value"])) {
                val name = txt(e, "name"); val p = "$pfad/$name"
                if (e["folder"] != null) { offen += Pair("$g/items/${txt(e, "id")}/children?$was", p); continue }
                if (BILDNAMEN.matches(name)) { cover["od:$pfad"] = "od:" + txt(e, "id"); continue }
                if (name.substringAfterLast('.').lowercase() !in AUDIO_ENDUNGEN) continue
                var t = ausPfad(Quelle.DRIVE, "od:", p, zahl(e, "size"), zeit(txt(e, "createdDateTime")), txt(e, "id")).copy(id = "od:" + txt(e, "id"))
                map(e["audio"])?.let { a -> t = t.copy(name = txt(a, "title").ifEmpty { t.name }, kuenstler = txt(a, "artist").ifEmpty { t.kuenstler }, album = txt(a, "album").ifEmpty { t.album },
                    nr = zahl(a, "track").toInt().let { if (it > 0) it else t.nr }, dauerMs = zahl(a, "duration"), genre = txt(a, "genre"), jahr = zahl(a, "year").toInt()) }
                titel += t
            }
            (m["@odata.nextLink"] as? String)?.let { offen.addFirst(Pair(it, pfad)) }
            fortschritt(titel.size)
        }
        val mit = titel.map { it.copy(cover = cover[it.albumId] ?: "") }
        return Bestand(albenAus(mit, cover), mit)
    }

    fun datei(id: String, zugang: String) = Adresse("https://graph.microsoft.com/v1.0/me/drive/items/$id/content", mapOf("Authorization" to "Bearer $zugang"))
}

/** Freie Songtext-Sammlung lrclib.net (ohne Anmeldung). */
class LrcLib(private val web: Web = Netz, private val basis: String = "https://lrclib.net") {
    fun suchen(t: Titel): Songtext? = try {
        val a = web.ruf("$basis/api/get?artist_name=${kodiert(t.kuenstler)}&track_name=${kodiert(t.name)}&album_name=${kodiert(t.album)}&duration=${t.dauerMs / 1000}", wartenMs = 12_000)
        aus(if (a.code == 200) map(Json.lesen(a.text)) else null) ?: run {
            val s = web.ruf("$basis/api/search?artist_name=${kodiert(t.kuenstler)}&track_name=${kodiert(t.name)}", wartenMs = 12_000)
            if (s.code == 200) liste(Json.lesen(s.text)).filter { t.dauerMs == 0L || kotlin.math.abs(zahl(it, "duration") - t.dauerMs / 1000) <= 4 }.firstNotNullOfOrNull { aus(it) } else null
        }
    } catch (_: Exception) { null }
    private fun aus(m: Map<*, *>?): Songtext? = m?.let { lrcLesen(txt(it, "syncedLyrics").ifEmpty { txt(it, "plainLyrics") }, "lrclib.net") }
}

/** Austausch mit dem Zynthian (Zentrale, Port 8091) – und über ihn mit dem Taschen-DJ. */
class Zynthian(private val basis: String, private val web: Web = Netz) {
    data class Liste(val name: String, val ids: List<Int>)
    data class ZTitel(val id: Int, val name: String, val kuenstler: String, val album: String, val dauerS: Int, val bpm: Float, val tonart: String, val datei: String, val groesse: Long)

    private fun hol(weg: String) = try { web.ruf("$basis$weg").let { if (it.code == 200) map(Json.lesen(it.text)) else null } } catch (_: Exception) { null } ?: throw QuellFehler("Zynthian antwortet nicht")
    fun istDa(): Boolean = try { web.ruf("$basis/api/handheld/hallo", wartenMs = 900).text.contains("\"zynthian\"") } catch (_: Exception) { false }
    private fun ids(o: Any?) = (o as? List<*>).orEmpty().mapNotNull { (it as? Double)?.toInt() }

    /** Playlists und (zweiter Teil) alle bekannten Titel-Nummern. */
    fun listen(): Pair<List<Liste>, List<Int>> { val m = hol("/api/handheld/listen"); val p = liste(m["playlists"]).map { Liste(txt(it, "name"), ids(it["titel"])) }
        return Pair(p, (p.flatMap { it.ids } + liste(m["alben"]).flatMap { ids(it["titel"]) }).distinct()) }
    fun titel(ids: List<Int>): List<ZTitel> = ids.chunked(200).flatMap { c -> liste(hol("/api/handheld/titel?ids=" + c.joinToString(","))["titel"]) }.map {
        ZTitel(zahl(it, "id").toInt(), txt(it, "name"), txt(it, "kuenstler"), txt(it, "album"), zahl(it, "dauer_s").toInt(), (it["bpm"] as? Double ?: 0.0).toFloat(), txt(it, "tonart"), txt(it, "datei"), zahl(it, "groesse")) }
    fun datei(id: Int) = Adresse("$basis/api/handheld/datei/$id")

    /** Legt dort eine Playlist an. Rückgabe: wie viele Titel der Zynthian kennt. */
    fun senden(name: String, titel: List<Titel>): Int {
        val z = titel(listen().second); val nach = HashMap<String, Int>(); for (t in z) nach.putIfAbsent(normName(t.kuenstler) + "|" + normTitel(t.name), t.id)
        val ids = titel.mapNotNull { nach[it.schluessel] }
        if (ids.isEmpty()) throw QuellFehler("Keinen dieser Titel gibt es auf dem Zynthian")
        val a = try { web.ruf("$basis/api/playlist", "POST", mapOf("Content-Type" to "application/json"), """{"was": "neu", "name": ${Json.text(name)}, "ids": [${ids.joinToString(", ")}]}""") } catch (_: java.io.IOException) { throw QuellFehler("Zynthian antwortet nicht") }
        if (a.code == 401) throw QuellFehler("Der Zynthian verlangt eine PIN – Playlist bitte als Datei teilen")
        if (a.code != 200) throw QuellFehler("Zynthian: " + (try { txt(map(Json.lesen(a.text))!!, "fehler") } catch (_: Exception) { "Fehler ${a.code}" }))
        return ids.size
    }
}
