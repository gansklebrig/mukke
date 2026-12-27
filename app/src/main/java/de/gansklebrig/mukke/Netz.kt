package de.gansklebrig.mukke

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class Antwort(val code: Int, val text: String)
/** Wo eine Datei im Netz liegt, samt nötiger Kopfzeilen (Anmeldung). */
data class Adresse(val url: String, val kopf: Map<String, String> = emptyMap())

interface Web {
    fun ruf(url: String, methode: String = "GET", kopf: Map<String, String> = emptyMap(), koerper: String? = null, wartenMs: Int = 20_000): Antwort
}

fun kodiert(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

/** Einfaches HTTP ohne Zusatz-Bibliothek. Wirft IOException, wenn nichts erreichbar ist. */
object Netz : Web {
    const val AGENT = "Mukke/1.0 (+https://github.com/gansklebrig/mukke)"

    override fun ruf(url: String, methode: String, kopf: Map<String, String>, koerper: String?, wartenMs: Int): Antwort {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = minOf(wartenMs, 15_000); c.readTimeout = wartenMs; c.useCaches = false
        try {
            c.setRequestProperty("User-Agent", AGENT)
            for ((k, v) in kopf) c.setRequestProperty(k, v)
            when (methode) {
                "GET", "POST", "PUT", "DELETE", "HEAD" -> c.requestMethod = methode
                else -> methodeSetzen(c, methode)                     // PROPFIND kennt HttpURLConnection von sich aus nicht
            }
            if (koerper != null) { c.doOutput = true; c.outputStream.use { it.write(koerper.toByteArray()) } }
            val code = c.responseCode
            val s = if (code < 400) c.inputStream else c.errorStream
            return Antwort(code, s?.use { it.readBytes().toString(Charsets.UTF_8) } ?: "")
        } finally { c.disconnect() }
    }

    /** Verbindung, die auch Umleitungen zwischen http und https folgt (das macht Java von sich aus nicht). */
    fun oeffnen(url: String, kopf: Map<String, String> = emptyMap()): HttpURLConnection {
        var u = URL(url)
        repeat(12) {
            if (u.protocol != "http" && u.protocol != "https") throw IOException("Unbekannte Adresse")
            val c = u.openConnection() as HttpURLConnection; c.connectTimeout = 12_000; c.readTimeout = 25_000; c.useCaches = false; c.instanceFollowRedirects = false; c.setRequestProperty("User-Agent", AGENT); for ((k, v) in kopf) c.setRequestProperty(k, v)
            val code = c.responseCode; val z = if (code in 300..399) c.getHeaderField("Location") else null; if (z == null) return c
            c.disconnect(); u = URL(u, z)
        }
        throw IOException("Zu viele Umleitungen")
    }

    private fun methodeSetzen(c: HttpURLConnection, m: String) {
        try { c.requestMethod = m; return } catch (_: java.net.ProtocolException) { }
        var k: Class<*>? = c.javaClass
        val ziele = ArrayList<Any>().apply { add(c) }
        try { val f = c.javaClass.getDeclaredField("delegate"); f.isAccessible = true; f.get(c)?.let { ziele += it } } catch (_: Exception) { }
        for (z in ziele) { k = z.javaClass; while (k != null) { try { val f = k.getDeclaredField("method"); f.isAccessible = true; f.set(z, m) } catch (_: Exception) { }; k = k.superclass } }
        if (c.requestMethod != m) throw IOException("Verfahren $m geht auf diesem Gerät nicht")
    }

    /** Lädt in [ziel]; eine angefangene Datei wird fortgesetzt. [weiter] liefert false = abbrechen. */
    fun laden(a: Adresse, ziel: File, weiter: () -> Boolean = { true }, fortschritt: (Long, Long) -> Unit = { _, _ -> }): Boolean {
        val ab = if (ziel.isFile) ziel.length() else 0L
        val c = URL(a.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 60_000; c.useCaches = false
        c.setRequestProperty("User-Agent", AGENT)
        for ((k, v) in a.kopf) c.setRequestProperty(k, v)
        if (ab > 0) c.setRequestProperty("Range", "bytes=$ab-")
        try {
            val code = c.responseCode
            if (code == 416 && ab > 0) { ziel.delete(); return laden(a, ziel, weiter, fortschritt) }
            if (code != 200 && code != 206) throw IOException("Server meldet $code")
            if ((c.contentType ?: "").startsWith("text/html")) throw IOException("Statt der Datei kam eine Webseite")
            val dran = code == 206 && ab > 0
            val gesamt = c.contentLengthLong.let { if (it > 0) it + (if (dran) ab else 0) else -1 }
            var n = if (dran) ab else 0L
            c.inputStream.use { i -> FileOutputStream(ziel, dran).use { o ->
                val b = ByteArray(1 shl 16)
                while (true) { if (!weiter()) return false; val k = i.read(b); if (k < 0) break; o.write(b, 0, k); n += k; fortschritt(n, gesamt) }
            } }
            return gesamt <= 0 || n == gesamt
        } finally { c.disconnect() }
    }
}
