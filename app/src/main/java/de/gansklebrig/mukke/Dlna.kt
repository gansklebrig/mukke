package de.gansklebrig.mukke

import java.io.BufferedOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** Ein Lautsprecher im Heimnetz (WiiM, Sonos, Fernseher …), der sich per DLNA/UPnP steuern lässt. */
data class Box(val name: String, val abspielen: String, val lautstaerke: String, val ort: String)

object Dlna {
    /** Sucht im Netz (einige Sekunden, Hintergrund-Faden). [fund] kommt sofort bei jedem Gerät. */
    fun suchen(sekunden: Int = 4, web: Web = Netz, fund: (Box) -> Unit) {
        val orte = HashSet<String>()
        DatagramSocket().use { s ->
            s.soTimeout = 400; s.broadcast = true
            for (st in listOf("urn:schemas-upnp-org:device:MediaRenderer:1", "urn:schemas-upnp-org:service:AVTransport:1")) {
                val d = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n".toByteArray()
                repeat(2) { s.send(DatagramPacket(d, d.size, InetAddress.getByName("239.255.255.250"), 1900)) }
            }
            val bis = System.currentTimeMillis() + sekunden * 1000; val b = ByteArray(4096)
            while (System.currentTimeMillis() < bis) {
                val p = DatagramPacket(b, b.size)
                try { s.receive(p) } catch (_: SocketTimeoutException) { continue }
                val ort = Regex("(?im)^LOCATION:\\s*(\\S+)").find(String(b, 0, p.length))?.groupValues?.get(1) ?: continue
                if (orte.add(ort)) box(ort, web)?.let(fund)
            }
        }
    }

    fun box(ort: String, web: Web = Netz): Box? = try { beschreibung(ort, web.ruf(ort, wartenMs = 3000).text) } catch (_: Exception) { null }

    fun beschreibung(ort: String, xml: String): Box? {
        fun feld(s: String, n: String) = Regex("<$n>\\s*(.*?)\\s*</$n>", RegexOption.DOT_MATCHES_ALL).find(s)?.groupValues?.get(1)?.let { htmlText(it) } ?: ""
        val basis = feld(xml, "URLBase").ifEmpty { ort }
        fun steuer(art: String) = Regex("<service>(.*?)</service>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { it.groupValues[1] }.firstOrNull { it.contains(":service:$art:") }
            ?.let { URL(URL(basis), feld(it, "controlURL")).toString() }
        return Box(feld(xml, "friendlyName").ifEmpty { "Lautsprecher" }, steuer("AVTransport") ?: return null, steuer("RenderingControl") ?: "", ort)
    }

    private fun x(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun befehl(url: String, dienst: String, was: String, felder: String, web: Web = Netz): String {
        val a = web.ruf(url, "POST", mapOf("Content-Type" to "text/xml; charset=\"utf-8\"", "SOAPACTION" to "\"urn:schemas-upnp-org:service:$dienst:1#$was\""),
            """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:$was xmlns:u="urn:schemas-upnp-org:service:$dienst:1"><InstanceID>0</InstanceID>$felder</u:$was></s:Body></s:Envelope>""", 8000)
        if (a.code != 200) throw IOException("Lautsprecher meldet ${a.code}")
        return a.text
    }

    fun starten(b: Box, url: String, web: Web = Netz) {
        val info = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="1" parentID="0" restricted="1"><dc:title>Mukke</dc:title><upnp:class>object.item.audioItem.musicTrack</upnp:class><res protocolInfo="http-get:*:audio/wav:*">${x(url)}</res></item></DIDL-Lite>"""
        try { befehl(b.abspielen, "AVTransport", "Stop", "", web) } catch (_: IOException) { }
        befehl(b.abspielen, "AVTransport", "SetAVTransportURI", "<CurrentURI>${x(url)}</CurrentURI><CurrentURIMetaData>${x(info)}</CurrentURIMetaData>", web)
        befehl(b.abspielen, "AVTransport", "Play", "<Speed>1</Speed>", web)
    }
    fun anhalten(b: Box, web: Web = Netz) { try { befehl(b.abspielen, "AVTransport", "Stop", "", web) } catch (_: IOException) { } }
    fun lautstaerke(b: Box, web: Web = Netz): Int = Regex("<CurrentVolume>(\\d+)").find(befehl(b.lautstaerke, "RenderingControl", "GetVolume", "<Channel>Master</Channel>", web))?.groupValues?.get(1)?.toInt() ?: 0
    fun lautstaerkeSetzen(b: Box, v: Int, web: Web = Netz) { befehl(b.lautstaerke, "RenderingControl", "SetVolume", "<Channel>Master</Channel><DesiredVolume>${v.coerceIn(0, 100)}</DesiredVolume>", web) }
}

/**
 * Kleiner Sender auf dem Handy: gibt den fertig gemischten Ton als endlose WAV-Datei aus. So kommen Überblenden und
 * gleiche Lautstärke auch auf der Anlage an. Die Adresse enthält ein Zufallswort, damit nicht jeder im Netz mithören kann.
 */
class Sender {
    private val server = ServerSocket(0)
    private val hoerer = CopyOnWriteArrayList<ArrayBlockingQueue<ByteArray>>()
    @Volatile private var zu = false
    val wort: String = java.lang.Long.toHexString(java.security.SecureRandom().nextLong())
    val port: Int get() = server.localPort
    fun adresse(ip: String) = "http://$ip:$port/$wort/mukke.wav"
    val anzahl: Int get() = hoerer.size

    init { Thread({ while (!zu) try { val s = server.accept(); if (hoerer.size >= 4 || !s.inetAddress.let { it.isSiteLocalAddress || it.isLoopbackAddress }) { s.close(); continue }; Thread({ bedienen(s) }, "mukke-hoerer").apply { isDaemon = true; start() } } catch (_: IOException) { if (zu) break } }, "mukke-sender").apply { isDaemon = true; start() } }

    private fun bedienen(s: Socket) = s.use { k ->
        try {
            k.soTimeout = 10_000; k.tcpNoDelay = true
            val ein = k.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            val erste = ein.readLine() ?: return@use
            while (true) { val z = ein.readLine() ?: break; if (z.isEmpty()) break }
            val aus = BufferedOutputStream(k.getOutputStream(), 1 shl 15)
            if (!erste.contains("/$wort/")) { aus.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); aus.flush(); return@use }
            aus.write(("HTTP/1.1 200 OK\r\nContent-Type: audio/wav\r\nContent-Length: 4294967294\r\nAccept-Ranges: none\r\nConnection: close\r\nCache-Control: no-cache\r\n" +
                "transferMode.dlna.org: Streaming\r\ncontentFeatures.dlna.org: DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n\r\n").toByteArray())
            if (erste.startsWith("HEAD")) { aus.flush(); return@use }
            aus.write(wavKopf()); aus.flush()
            val q = ArrayBlockingQueue<ByteArray>(200); hoerer += q
            try { while (!zu) { val b = q.poll(2, TimeUnit.SECONDS) ?: continue; aus.write(b); if (q.isEmpty()) aus.flush() } } finally { hoerer -= q }
        } catch (_: IOException) { }
    }

    private fun wavKopf(): ByteArray {
        val b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(-2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(RATE).putInt(RATE * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(-38)
        return b.array()
    }

    fun geben(f: FloatArray, frames: Int) {
        if (hoerer.isEmpty()) return
        val b = ByteArray(frames * 4)
        for (i in 0 until frames * 2) { val v = (f[i] * 32767f).coerceIn(-32768f, 32767f).toInt(); b[2 * i] = v.toByte(); b[2 * i + 1] = (v shr 8).toByte() }
        for (h in hoerer) if (!h.offer(b)) { h.poll(); h.offer(b) }
    }

    fun schliessen() { zu = true; try { server.close() } catch (_: IOException) { } }
}
