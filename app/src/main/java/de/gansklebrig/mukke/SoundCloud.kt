package de.gansklebrig.mukke

import java.security.MessageDigest
import java.security.SecureRandom

/*
 * SoundCloud: ansehen und durchsuchen; abgespielt wird nur mit dem offiziellen Einbett-Player (ScPlayer.kt). Das ist Absicht: Die Nutzungsregeln der
 * Schnittstelle verbieten, SoundCloud mit anderen Diensten zusammen abzuspielen, offline zu speichern oder zu verändern.
 * Darum gibt es hier keine Stream-Adressen, und nichts davon landet in der Datenbank oder auf dem Speicher.
 */

data class ScEintrag(val name: String, val von: String, val cover: String, val seite: String, val dauerMs: Long, val anzahl: Int, val liste: Boolean)
data class ScSeite(val eintraege: List<ScEintrag>, val weiter: String?)
data class ScZugang(val zugang: String, val erneuern: String, val bis: Long)

class SoundCloud(private val kennung: String, private val geheim: String, private val web: Web = Netz) {
    companion object {
        const val RUECK = "mukke://soundcloud"
        private const val AMT = "https://secure.soundcloud.com"
        private const val API = "https://api.soundcloud.com"
        const val LIKES = "$API/me/likes/tracks?limit=200&linked_partitioning=true&access=playable,preview,blocked"
        const val LISTEN = "$API/me/playlists?limit=50&linked_partitioning=true&show_tracks=false"
        const val LIKE_LISTEN = "$API/me/likes/playlists?limit=50&linked_partitioning=true"
        private val b64 = java.util.Base64.getUrlEncoder().withoutPadding()
        fun zufall(): String = b64.encodeToString(ByteArray(48).also { SecureRandom().nextBytes(it) })
        fun suche(s: String) = "https://soundcloud.com/search?q=" + kodiert(s)
        /** Seite mit dem offiziellen Einbett-Player und seiner Steuerung (developers.soundcloud.com/docs/api/html5-widget). */
        fun html(adresse: String) = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;background:#15120d}iframe{border:0;width:100%;height:100%;display:block}</style></head><body>
<iframe id="p" allow="autoplay; encrypted-media" src="https://w.soundcloud.com/player/?url=${kodiert(adresse)}&amp;auto_play=true&amp;show_user=true&amp;show_artwork=true&amp;visual=false&amp;color=c9a961"></iframe>
<script src="https://w.soundcloud.com/player/api.js"></script><script>
var w=SC.Widget('p'),E=SC.Widget.Events,z=0;function m(s){Mukke.melden(s)}
w.bind(E.READY,function(){m('bereit')});w.bind(E.PLAY,function(){m('spielt')});w.bind(E.PAUSE,function(){m('pause')});w.bind(E.FINISH,function(){m('ende')});w.bind(E.ERROR,function(){m('fehler')});
w.bind(E.PLAY_PROGRESS,function(e){var t=Math.floor(e.currentPosition/10000);if(t!=z){z=t;m('laeuft')}});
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

    private fun hol(url: String, zugang: String): Map<*, *> {
        if (host(url) != "api.soundcloud.com") throw QuellFehler("SoundCloud antwortet unerwartet")       // der Schlüssel geht nur an SoundCloud
        val a = try { web.ruf(url, kopf = mapOf("Authorization" to "OAuth $zugang", "Accept" to "application/json; charset=utf-8"), wartenMs = 30_000) } catch (_: java.io.IOException) { throw QuellFehler("SoundCloud nicht erreichbar") }
        when (a.code) { 200 -> {}; 401 -> throw ScAbgemeldet("Bitte neu mit SoundCloud verbinden"); 429 -> throw QuellFehler("SoundCloud bremst gerade – später nochmal"); else -> throw QuellFehler("SoundCloud meldet ${a.code}") }
        return lesen(a.text) ?: throw QuellFehler("SoundCloud antwortet unerwartet")
    }

    fun name(zugang: String) = hol("$API/me", zugang)["username"] as? String ?: "SoundCloud"

    fun seite(url: String, zugang: String): ScSeite {
        val m = hol(url, zugang)
        val l = (m["collection"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.mapNotNull { e ->
            val nutzer = e["user"] as? Map<*, *>; val s = (e["permalink_url"] as? String).orEmpty()
            if (!echteSeite(s)) return@mapNotNull null
            ScEintrag(e["title"] as? String ?: "Ohne Namen", (e["metadata_artist"] as? String)?.ifBlank { null } ?: nutzer?.get("username") as? String ?: "",
                (e["artwork_url"] ?: nutzer?.get("avatar_url")) as? String ?: "", s, (e["duration"] as? Double ?: 0.0).toLong(), (e["track_count"] as? Double ?: 0.0).toInt(), e["kind"] == "playlist")
        }
        return ScSeite(l, (m["next_href"] as? String)?.ifEmpty { null })
    }
    fun trennen(zugang: String) { try { web.ruf("$API/disconnect", "POST", mapOf("Authorization" to "OAuth $zugang"), "") } catch (_: Exception) { } }
}
class ScAbgemeldet(s: String) : Exception(s)
