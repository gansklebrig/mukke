package de.gansklebrig.mukke

import java.security.MessageDigest
import java.security.SecureRandom

/*
 * SoundCloud: ansehen und durchsuchen; abgespielt wird nur mit dem offiziellen Einbett-Player (ScPlayer.kt). Das ist Absicht: Die Nutzungsregeln der
 * Schnittstelle verbieten, SoundCloud mit anderen Diensten zusammen abzuspielen, offline zu speichern oder zu verändern.
 * Darum gibt es hier keine Stream-Adressen, und nichts davon landet in der Datenbank oder auf dem Speicher.
 * Nacheinander hören heißt: Mukke füllt eine private Playlist im Konto des Nutzers, das Weiterspielen macht SoundClouds Player selbst.
 */

data class ScEintrag(val name: String, val von: String, val cover: String, val seite: String, val dauerMs: Long, val anzahl: Int, val liste: Boolean,
    val urn: String = "", val person: Boolean = false, val privat: Boolean = false, /** Adresse für den Player; bei Privatem mit Geheimschlüssel, leer = lässt sich nur in SoundCloud selbst hören. */ val spiel: String = seite,
    val ausschnitt: Boolean = false, val vonUrn: String = "", val vonSeite: String = "")
data class ScSeite(val eintraege: List<ScEintrag>, val weiter: String?)
data class ScZugang(val zugang: String, val erneuern: String, val bis: Long)

class SoundCloud(private val kennung: String, private val geheim: String, private val web: Web = Netz) {
    companion object {
        const val RUECK = "mukke://soundcloud"
        private const val ECHT = "https://api.soundcloud.com"
        /** Nur der Emulator-Test stellt das auf seinen nachgebauten Dienst um. */
        @Volatile var AMT = "https://secure.soundcloud.com"
        @Volatile var API = ECHT
        val LIKES get() = "$API/me/likes/tracks?limit=200&linked_partitioning=true&access=playable,preview,blocked"
        val LISTEN get() = "$API/me/playlists?limit=50&linked_partitioning=true&show_tracks=false"
        val LIKE_LISTEN get() = "$API/me/likes/playlists?limit=50&linked_partitioning=true"
        /** Eigene Uploads, auch private. */
        val MEINE get() = "$API/me/tracks?limit=200&linked_partitioning=true"
        val LEUTE get() = "$API/me/followings?limit=200&linked_partitioning=true"
        /** Suche in ganz SoundCloud; [art] = tracks, playlists oder users. */
        fun finden(art: String, s: String) = "$API/$art?q=${kodiert(s)}&limit=50&linked_partitioning=true" + (if (art == "playlists") "&show_tracks=false" else "")
        fun titelVon(urn: String) = "$API/users/${urn.takeIf { Regex("soundcloud:users:\\d+").matches(it) } ?: throw QuellFehler("Unbekannter Nutzer")}/tracks?limit=50&linked_partitioning=true"
        /** Neues der Leute, denen der Nutzer folgt; zuletzt Gehörtes (höchstens 25). */
        val NEUES get() = "$API/me/feed/tracks?limit=50&access=playable,preview"
        val ZULETZT get() = "$API/me/recently-played/tracks?access=playable,preview"
        private fun sicher(urn: String, art: String) = urn.takeIf { Regex("soundcloud:$art:\\d+").matches(it) } ?: throw QuellFehler("Das kennt SoundCloud nicht")
        fun aehnlich(urn: String) = "$API/tracks/${sicher(urn, "tracks")}/related?limit=50&linked_partitioning=true&access=playable,preview"
        fun titelDerListe(urn: String) = "$API/playlists/${sicher(urn, "playlists")}/tracks?linked_partitioning=true&access=playable,preview"
        /** Titel eines Genres, seit [ab] („yyyy-MM-dd“) hochgeladen; leer = egal. */
        fun genre(g: String, ab: String = "") = "$API/tracks?genres=${kodiert(g)}&limit=50&linked_partitioning=true&access=playable,preview" + if (ab.isEmpty()) "" else "&created_at%5Bfrom%5D=${kodiert("$ab 00:00:00")}"
        /** Die Rückleitung der Anmeldung: Code, wenn sie zu [stand] gehört; null = fremd oder abgebrochen. */
        fun codeAus(adresse: String, stand: String): String? { if (stand.isEmpty() || !istRueck(adresse)) return null; val q = adresse.substringAfter('?', "").substringBefore('#').split('&').associate { it.substringBefore('=') to try { java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") } catch (_: Exception) { "" } }; return q["code"]?.takeIf { q["state"] == stand && it.isNotEmpty() } }
        fun istRueck(adresse: String) = adresse == RUECK || adresse.startsWith("$RUECK?") || adresse.startsWith("$RUECK/?")
        const val SCHLANGE = "Mukke Warteschlange"
        private val b64 = java.util.Base64.getUrlEncoder().withoutPadding()
        fun zufall(): String = b64.encodeToString(ByteArray(48).also { SecureRandom().nextBytes(it) })
        fun suche(s: String) = "https://soundcloud.com/search?q=" + kodiert(s)
        /** Seite mit dem offiziellen Einbett-Player und seiner Steuerung (developers.soundcloud.com/docs/api/html5-widget). */
        fun html(adresse: String) = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;background:#15120d}iframe{border:0;width:100%;height:100%;display:block}</style></head><body>
<iframe id="p" allow="autoplay; encrypted-media" src="https://w.soundcloud.com/player/?url=${kodiert(adresse)}&amp;auto_play=true&amp;show_user=true&amp;show_artwork=true&amp;visual=false&amp;show_teaser=false&amp;color=c9a961"></iframe>
<script src="https://w.soundcloud.com/player/api.js"></script><script>
var w=SC.Widget('p'),E=SC.Widget.Events,z=0,s={t:'',v:'',m:0,d:0},T=0;function m(s){Mukke.melden(s)}
function wer(){w.getCurrentSound(function(x){if(x){s.t=String(x.title||'');s.v=String((x.user||{}).username||'')}});w.getDuration(function(d){s.d=+d||0})}
function stopp(){clearInterval(T);T=0}function leise(){if(T)return;var i=0;T=setInterval(function(){i++;w.setVolume(100-i*12);if(i>=8){stopp();w.pause();setTimeout(function(){w.setVolume(100)},250)}},45)}function weiter(){stopp();w.setVolume(100);w.play()}
w.bind(E.READY,function(){wer();m('bereit')});w.bind(E.PLAY,function(){wer();m('spielt')});w.bind(E.PAUSE,function(){m('pause')});w.bind(E.FINISH,function(){m('ende')});w.bind(E.ERROR,function(){m('fehler')});
w.bind(E.PLAY_PROGRESS,function(e){s.m=e.currentPosition||0;var t=Math.floor(e.currentPosition/10000);if(t!=z){z=t;m('laeuft')}});
</script></body></html>"""
        private fun host(u: String) = try { java.net.URI(u).let { if (it.scheme == "https") it.host else null } } catch (_: Exception) { null }
        fun echteSeite(u: String) = host(u).let { it == "soundcloud.com" || it?.endsWith(".soundcloud.com") == true }
    }

    fun anmeldeAdresse(stand: String, pruef: String): String {
        val c = b64.encodeToString(MessageDigest.getInstance("SHA-256").digest(pruef.toByteArray(Charsets.US_ASCII)))
        return "$AMT/authorize?client_id=${kodiert(kennung)}&redirect_uri=${kodiert(RUECK)}&response_type=code&code_challenge=$c&code_challenge_method=S256&state=${kodiert(stand)}&display=popup"
    }

    fun tauschen(code: String, pruef: String) = schluessel("grant_type=authorization_code&redirect_uri=${kodiert(RUECK)}&code_verifier=${kodiert(pruef)}&code=${kodiert(code)}")
    /** Der alte Erneuerungs-Schlüssel gilt danach nicht mehr – den neuen sofort sichern. */
    fun erneuern(alt: String) = schluessel("grant_type=refresh_token&refresh_token=${kodiert(alt)}")

    private fun schluessel(k: String): ScZugang {
        val a = try { web.ruf("$AMT/oauth/token", "POST", mapOf("Content-Type" to "application/x-www-form-urlencoded", "Accept" to "application/json; charset=utf-8"), "$k&client_id=${kodiert(kennung)}&client_secret=${kodiert(geheim)}") }
            catch (_: java.io.IOException) { throw QuellFehler("SoundCloud nicht erreichbar") }
        if (a.code >= 500) throw QuellFehler("SoundCloud hat gerade ein Problem (${a.code})")
        val m = lesen(a.text); val z = m?.get("access_token") as? String
        if (a.code != 200 || z == null) throw ScAbgemeldet("SoundCloud lehnt die Anmeldung ab – Client ID, Secret und Redirect URI prüfen und neu verbinden")
        return ScZugang(z, m["refresh_token"] as? String ?: "", System.currentTimeMillis() + ((m["expires_in"] as? Double ?: 3600.0).toLong() - 60) * 1000)
    }

    private fun lesen(t: String) = try { Json.lesen(t) as? Map<*, *> } catch (_: Exception) { null }

    /** Spielfolge = eine private Playlist im eigenen Konto; SoundClouds Player spielt sie selbst der Reihe nach. null = es gibt sie nicht mehr. */
    fun listeSetzen(urn: String, titel: List<String>, zugang: String) = schreiben("PUT", "$API/playlists/$urn", titel, zugang)
    fun listeAnlegen(titel: List<String>, zugang: String) = schreiben("POST", "$API/playlists", titel, zugang) ?: throw QuellFehler("SoundCloud legt die Playlist nicht an")
    private fun schreiben(wie: String, url: String, titel: List<String>, zugang: String): ScEintrag? {
        val t = titel.filter { Regex("soundcloud:tracks:\\d+").matches(it) }.joinToString(",") { "{\"urn\":\"$it\"}" }
        val a = try { web.ruf(url, wie, mapOf("Authorization" to "OAuth $zugang", "Accept" to "application/json; charset=utf-8", "Content-Type" to "application/json"), "{\"playlist\":{\"title\":\"$SCHLANGE\",\"sharing\":\"private\",\"tracks\":[$t]}}", 30_000) } catch (_: java.io.IOException) { throw QuellFehler("SoundCloud nicht erreichbar") }
        when (a.code) { 200, 201 -> {}; 401 -> throw ScAbgemeldet("Bitte neu mit SoundCloud verbinden"); 403, 404 -> return null; 429 -> throw QuellFehler("SoundCloud bremst gerade – später nochmal"); else -> throw QuellFehler("SoundCloud meldet ${a.code}") }
        val e = lesen(a.text)?.let { eintrag(it) } ?: throw QuellFehler("SoundCloud antwortet unerwartet")
        return if (e.spiel.isNotEmpty()) e else try { eintrag(hol("$API/playlists/${e.urn}?show_tracks=false", zugang)) ?: e } catch (_: QuellFehler) { e }
    }

    private fun hol(url: String, zugang: String): Map<*, *> {
        if (!url.startsWith("$API/")) throw QuellFehler("SoundCloud antwortet unerwartet")       // der Schlüssel geht nur an SoundCloud
        val a = try { web.ruf(url, kopf = mapOf("Authorization" to "OAuth $zugang", "Accept" to "application/json; charset=utf-8"), wartenMs = 30_000) } catch (_: java.io.IOException) { throw QuellFehler("SoundCloud nicht erreichbar") }
        when (a.code) { 200 -> {}; 401 -> throw ScAbgemeldet("Bitte neu mit SoundCloud verbinden"); 429 -> throw QuellFehler("SoundCloud bremst gerade – später nochmal"); else -> throw QuellFehler("SoundCloud meldet ${a.code}") }
        return lesen(a.text) ?: throw QuellFehler("SoundCloud antwortet unerwartet")
    }

    fun name(zugang: String) = hol("$API/me", zugang)["username"] as? String ?: "SoundCloud"

    private fun eintrag(e: Map<*, *>): ScEintrag? {
        fun w(m: Map<*, *>?, k: String) = (m?.get(k) as? String).orEmpty()
        fun z(k: String) = e[k] as? Double ?: 0.0
        val art = w(e, "kind"); val s = w(e, "permalink_url"); if (!echteSeite(s)) return null
        val urn = w(e, "urn").ifEmpty { (e["id"] as? Double)?.let { "soundcloud:${if (art == "playlist") "playlists" else if (art == "user") "users" else "tracks"}:${it.toLong()}" } ?: "" }
        if (art == "user") return ScEintrag(w(e, "username").ifEmpty { "Ohne Namen" }, w(e, "full_name").ifEmpty { w(e, "city") }, w(e, "avatar_url"), s, 0, z("track_count").toInt(), false, urn, person = true)
        val n = e["user"] as? Map<*, *>; val liste = art == "playlist"; val privat = w(e, "sharing") == "private"
        // Privates spielt der Einbett-Player nur mit Geheimschlüssel
        val geheim = w(e, "secret_uri").takeIf { it.startsWith("$ECHT/") } ?: w(e, "secret_token").takeIf { it.isNotEmpty() && urn.isNotEmpty() }?.let { "$ECHT/${if (liste) "playlists" else "tracks"}/${urn.substringAfterLast(':')}?secret_token=${kodiert(it)}" } ?: s.takeIf { it.contains("/s-") } ?: ""
        return ScEintrag(w(e, "title").ifEmpty { "Ohne Namen" }, w(e, "metadata_artist").ifBlank { w(n, "username") }, w(e, "artwork_url").ifEmpty { w(n, "avatar_url") }, s, z("duration").toLong(), z("track_count").toInt(), liste, urn,
            privat = privat, spiel = if (privat) geheim else s, ausschnitt = w(e, "access") == "preview", vonUrn = w(n, "urn").ifEmpty { (n?.get("id") as? Double)?.let { "soundcloud:users:${it.toLong()}" } ?: "" }, vonSeite = w(n, "permalink_url"))
    }

    fun seite(url: String, zugang: String): ScSeite {
        val m = hol(url, zugang)
        val l = (m["collection"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.mapNotNull { eintrag(it["origin"] as? Map<*, *> ?: it) }          // im Neuigkeiten-Strom steckt der Titel eine Ebene tiefer
        return ScSeite(l, (m["next_href"] as? String)?.ifEmpty { null })
    }
    fun trennen(zugang: String) { try { web.ruf("$API/disconnect", "POST", mapOf("Authorization" to "OAuth $zugang"), "") } catch (_: Exception) { } }
}
class ScAbgemeldet(s: String) : Exception(s)
