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
    /** Eigene Adressen im Heimnetz, eine je Netzwerkkarte. */
    fun eigene(): List<java.net.Inet4Address> = try { java.net.NetworkInterface.getNetworkInterfaces().toList().filter { try { it.isUp && !it.isLoopback && !it.isPointToPoint } catch (_: Exception) { false } }.flatMap { it.inetAddresses.toList() }.filterIsInstance<java.net.Inet4Address>().filter { it.isSiteLocalAddress } } catch (_: Exception) { emptyList() }
    /** [ueberall]: fragt über jede Netzwerkkarte, nicht nur über die, die das System für die erste hält (VPN und virtuelle Netze drängeln sich gern vor). */
    fun suchen(sekunden: Int = 4, web: Web = Netz, ueberall: Boolean = false, fund: (Box) -> Unit) {
        val orte = HashSet<String>(); val dosen = ArrayList<DatagramSocket>()
        try {
            dosen += DatagramSocket(); if (ueberall) for (x in eigene()) try { dosen += DatagramSocket(0, x) } catch (_: IOException) { }
            for (s in dosen) { s.soTimeout = if (dosen.size == 1) 400 else 60; s.broadcast = true
                for (st in listOf("urn:schemas-upnp-org:device:MediaRenderer:1", "urn:schemas-upnp-org:service:AVTransport:1")) {
                    val d = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n".toByteArray()
                    try { repeat(2) { s.send(DatagramPacket(d, d.size, InetAddress.getByName("239.255.255.250"), 1900)) } } catch (e: IOException) { if (dosen.size == 1) throw e } } }
            val bis = System.currentTimeMillis() + sekunden * 1000; val b = ByteArray(4096)
            while (System.currentTimeMillis() < bis) for (s in dosen) {
                val p = DatagramPacket(b, b.size)
                try { s.receive(p) } catch (_: IOException) { continue }
                val ort = Regex("(?im)^LOCATION:\\s*(\\S+)").find(String(b, 0, p.length))?.groupValues?.get(1) ?: continue
                if (orte.add(ort)) box(ort, web)?.let(fund)
            }
        } finally { for (s in dosen) s.close() }
    }
    /** Kommt auf die Rundfrage nichts zurück (manche Router schlucken sie), klopft Mukke im eigenen Netz an, wo WiiM-Anlagen antworten. */
    fun anklopfen(netze: List<java.net.Inet4Address> = eigene(), port: Int = 49152, fund: (Box) -> Unit) { val werk = java.util.concurrent.Executors.newFixedThreadPool(48) { r -> Thread(r, "mukke-klopfen").apply { isDaemon = true } }
        for (n in netze.map { it.hostAddress.substringBeforeLast('.') }.distinct().take(4)) for (i in 1..254) werk.execute { try { Socket().use { it.connect(java.net.InetSocketAddress("$n.$i", port), 350) }; box("http://$n.$i:$port/description.xml")?.let(fund) } catch (_: Exception) { } }
        werk.shutdown(); werk.awaitTermination(15, TimeUnit.SECONDS); werk.shutdownNow() }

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
    fun pause(b: Box, web: Web = Netz) { befehl(b.abspielen, "AVTransport", "Pause", "", web) }
    fun weiter(b: Box, web: Web = Netz) { befehl(b.abspielen, "AVTransport", "Play", "<Speed>1</Speed>", web) }
    /** Wie viele Sekunden des Stroms die Anlage schon gespielt hat; -1 = sagt sie nicht. */
    fun stelle(b: Box, web: Web = Netz): Int = Regex("<RelTime>(\\d+):(\\d\\d):(\\d\\d)").find(befehl(b.abspielen, "AVTransport", "GetPositionInfo", "", web))?.let { it.groupValues[1].toInt() * 3600 + it.groupValues[2].toInt() * 60 + it.groupValues[3].toInt() } ?: -1
    fun anhalten(b: Box, web: Web = Netz) { try { befehl(b.abspielen, "AVTransport", "Stop", "", web) } catch (_: IOException) { } }
    /** Spielt die Anlage gerade? null = keine Antwort. */
    fun spielt(b: Box, web: Web = Netz): Boolean? = try { Regex("<CurrentTransportState>(\\w+)").find(befehl(b.abspielen, "AVTransport", "GetTransportInfo", "", web))?.groupValues?.get(1).let { it == "PLAYING" || it == "TRANSITIONING" } } catch (_: Exception) { null }
    fun lautstaerke(b: Box, web: Web = Netz): Int = Regex("<CurrentVolume>(\\d+)").find(befehl(b.lautstaerke, "RenderingControl", "GetVolume", "<Channel>Master</Channel>", web))?.groupValues?.get(1)?.toInt() ?: 0
    fun lautstaerkeSetzen(b: Box, v: Int, web: Web = Netz) { befehl(b.lautstaerke, "RenderingControl", "SetVolume", "<Channel>Master</Channel><DesiredVolume>${v.coerceIn(0, 100)}</DesiredVolume>", web) }
}

/**
 * Kleiner Sender auf dem Handy: gibt den fertig gemischten Ton als endlose WAV-Datei aus. So kommen Überblenden und
 * gleiche Lautstärke auch auf der Anlage an. Die Adresse enthält ein Zufallswort, damit nicht jeder im Netz mithören kann.
 */
class Sender {
    private val server = ServerSocket(0)
    /** Ein Zuhörer: [weg] 0 = die Hauptanlage, 1 = eine zweite, die getrennt beschickt wird und ihren eigenen Versatz hat. */
    private class Hoerer(val weg: Int) { val q = ArrayBlockingQueue<ByteArray>(200); var versatz = 0 }
    private val hoerer = CopyOnWriteArrayList<Hoerer>()
    private val verlauf = arrayOf(ArrayDeque<ByteArray>(), ArrayDeque<ByteArray>()); private val riegel = Object()
    private val versatz = java.util.concurrent.atomic.AtomicIntegerArray(2)
    /** Verzögert einen Weg um [ms] (nie weniger als 0); wirkt sofort auf den laufenden Strom. */
    fun versatzSetzen(weg: Int, ms: Int) = versatz.set(weg, ms.coerceIn(0, 8000) * (RATE / 1000))
    fun versatzMs(weg: Int) = versatz.get(weg) / (RATE / 1000)
    @Volatile private var zu = false
    val wort: String = java.lang.Long.toHexString(java.security.SecureRandom().nextLong())
    val port: Int get() = server.localPort
    fun adresse(ip: String, weg: Int = 0) = "http://$ip:$port/$wort/${if (weg == 0) "" else "$weg/"}mukke.wav"
    val anzahl: Int get() = hoerer.size
    /** Hat die Anlage den Ton je abgeholt? Sonst sperrt etwas dazwischen, meist die Firewall. */
    @Volatile var geholt = false; private set
    /** Frames, die an die Anlage gingen (seit sie zuhört). */
    @Volatile var gesendet = 0L; private set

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
            geholt = true; if (erste.startsWith("HEAD")) { aus.flush(); return@use }
            aus.write(wavKopf()); aus.flush()
            val h = Hoerer(if (erste.contains("/$wort/1/")) 1 else 0)
            // wer dazukommt (oder nach dem Anklopfen neu verbindet), bekommt denselben Vorrat wie alle – sonst hinge er anders
            synchronized(riegel) { var n = 0L; for (b in verlauf[h.weg]) { h.q.offer(b); n += b.size / 4 }; if (h.weg == 0) gesendet = n; hoerer += h }
            try { while (!zu) { val b = h.q.poll(2, TimeUnit.SECONDS) ?: continue; aus.write(b); if (h.q.isEmpty()) aus.flush() } } finally { hoerer -= h }
        } catch (_: IOException) { }
    }

    private fun wavKopf(): ByteArray {
        val b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(-2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(RATE).putInt(RATE * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(-38)
        return b.array()
    }

    /** [f] an die Hauptanlage, [zweit] an die getrennt beschickte (sonst dasselbe). */
    fun geben(f: FloatArray, frames: Int, zweit: FloatArray? = null) {
        val a = bytes(f, frames); val b = if (zweit == null) a else bytes(zweit, frames)
        synchronized(riegel) {
            for ((w, x) in arrayOf(a, b).withIndex()) { val v = verlauf[w]; v.addLast(x); var n = v.sumOf { it.size }; while (n - v.first().size > RATE * 4 * 9 / 10) n -= v.removeFirst().size }
            for (h in hoerer) {
                val x = if (h.weg == 0) a else b; val soll = versatz.get(h.weg); var um = soll - h.versatz; var stueck = x
                if (um > 0) { h.versatz = soll; raus(h, ByteArray(um * 4)) }                                          // später: Stille davor
                else if (um < 0) { um = minOf(-um, frames); h.versatz -= um; stueck = x.copyOfRange(um * 4, x.size) }    // früher: ein Stück auslassen
                if (stueck.isNotEmpty()) raus(h, stueck)
            }
        }
    }
    private fun raus(h: Hoerer, b: ByteArray) { if (h.weg == 0) gesendet += b.size / 4; if (!h.q.offer(b)) { h.q.poll(); h.q.offer(b) } }
    private fun bytes(f: FloatArray, frames: Int): ByteArray { val b = ByteArray(frames * 4); for (i in 0 until frames * 2) { val v = (f[i] * 32767f).coerceIn(-32768f, 32767f).toInt(); b[2 * i] = v.toByte(); b[2 * i + 1] = (v shr 8).toByte() }; return b }

    fun schliessen() { zu = true; try { server.close() } catch (_: IOException) { } }
}

/**
 * WiiM-Anlagen (und andere mit LinkPlay) zu einer Gruppe koppeln, die im Gleichtakt spielt – über die Schnittstelle der
 * Geräte selbst (httpapi.asp). Die Geräte haben selbst ausgestellte Zertifikate; darum wird hier keins geprüft, dafür
 * gehen die Befehle nur an Adressen im eigenen Netz und enthalten nie etwas Geheimes.
 */
object Wiim {
    private val offen: javax.net.ssl.SSLSocketFactory by lazy {
        val alles = object : javax.net.ssl.X509TrustManager {
            override fun checkClientTrusted(k: Array<java.security.cert.X509Certificate>?, a: String?) {}
            override fun checkServerTrusted(k: Array<java.security.cert.X509Certificate>?, a: String?) {}
            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = arrayOf()
        }
        javax.net.ssl.SSLContext.getInstance("TLS").apply { init(null, arrayOf<javax.net.ssl.TrustManager>(alles), null) }.socketFactory
    }
    fun ip(b: Box): String = java.net.URI(b.ort).host ?: ""
    fun adresse(ip: String, was: String, sicher: Boolean): String {
        if (!Regex("\\d{1,3}(\\.\\d{1,3}){3}").matches(ip) || !imHeimnetz("http://$ip/")) throw IOException("Das geht nur mit Anlagen im eigenen Netz")
        return (if (sicher) "https" else "http") + "://$ip/httpapi.asp?command=$was"
    }
    private fun lesen(c: java.net.HttpURLConnection): String { c.connectTimeout = 3000; c.readTimeout = 6000; try { if (c.responseCode != 200) throw IOException("Anlage meldet ${c.responseCode}"); return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } } finally { c.disconnect() } }
    fun befehl(ip: String, was: String): String = try {
        val c = URL(adresse(ip, was, true)).openConnection() as javax.net.ssl.HttpsURLConnection; c.sslSocketFactory = offen; c.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }; lesen(c)
    } catch (e: javax.net.ssl.SSLException) { lesen(URL(adresse(ip, was, false)).openConnection() as java.net.HttpURLConnection) } catch (e: java.net.ConnectException) { lesen(URL(adresse(ip, was, false)).openConnection() as java.net.HttpURLConnection) }
    /** [mit] spielt ab jetzt, was [haupt] spielt. */
    fun koppeln(mit: Box, haupt: Box) {
        // Beim Koppeln baut die Box ihr Netz um, die Antwort geht dabei gern verloren. Darum zählt nur, was die Hauptanlage danach meldet.
        var f: IOException? = null
        try { val a = befehl(ip(mit), "ConnectMasterAp:JoinGroupMaster:eth${ip(haupt)}:wifi0.0.0.0"); if (a.contains("unknown", true) || a.contains("fail", true)) throw IOException("Die Anlage hat abgelehnt") } catch (x: java.net.ConnectException) { throw x } catch (x: IOException) { if (x.message == "Die Anlage hat abgelehnt") throw x; f = x }
        var gefragt = false
        repeat(8) { val l = mitspielerOderNull(haupt); if (l != null) { gefragt = true; if (ip(mit) in l) return }; Thread.sleep(1000) }
        if (f != null || gefragt) throw f ?: IOException("Die Anlage ist nicht dazugekommen")
    }
    /** Löst [mit] aus der Gruppe: über die Hauptanlage und bei der Box selbst, bis die Hauptanlage sie nicht mehr führt. */
    fun loesen(mit: Box, haupt: Box) {
        repeat(4) {
            try { befehl(ip(haupt), "multiroom:SlaveKickout:${ip(mit)}") } catch (_: IOException) { }
            Thread.sleep(700); var l = mitspielerOderNull(haupt); if (l != null && ip(mit) !in l) return
            try { befehl(ip(mit), "multiroom:Ungroup") } catch (_: IOException) { }
            Thread.sleep(900); l = mitspielerOderNull(haupt); if (l != null && ip(mit) !in l) return
        }
        throw IOException("${mit.name} antwortet nicht")
    }
    /** Schaltet eine Anlage sicher ab: raus aus jeder Gruppe, anhalten, nachsehen, notfalls nochmal. true = ist nachweislich still. */
    fun abschalten(b: Box): Boolean {
        repeat(3) { n ->
            if (n > 0) Thread.sleep(1500)
            try { befehl(ip(b), "multiroom:Ungroup") } catch (_: Exception) { }
            Dlna.anhalten(b); try { befehl(ip(b), "setPlayerCmd:stop") } catch (_: Exception) { }
            Thread.sleep(500); if (Dlna.spielt(b) == false) return true
        }
        return false
    }
    /** Adressen der Anlagen, die bei [haupt] mitspielen. */
    fun mitspieler(haupt: Box): List<String> = mitspielerOderNull(haupt) ?: emptyList()
    fun mitspielerOderNull(haupt: Box): List<String>? = try { ((Json.lesen(befehl(ip(haupt), "multiroom:getSlaveList")) as? Map<*, *>)?.get("slave_list") as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.get("ip") as? String } } catch (_: Exception) { null }
}

/**
 * Lautstärke in einer Gruppe gekoppelter Anlagen: Jede behält ihren eigenen Wert. Eine gekoppelte Anlage direkt zu fragen ist unzuverlässig,
 * sie kann den Wert der Hauptanlage nennen. Darum läuft alles über die Hauptanlage. Sie selbst wird mit WiiMs eigenem Befehl gestellt, der nur sie meint;
 * der allgemeine (UPnP „SetVolume“) reißt die anderen für einen Moment auf ihren Wert mit und ist nur der Ersatz. Springt doch etwas mit, bekommen
 * die anderen ihren Wert sofort hinterher, und kurz danach wird zweimal nachgesehen, ob wirklich jede dort steht, wo sie soll.
 */
class LautGruppe(private val lies: (Box) -> Int = { Dlna.lautstaerke(it) }, private val setze: (Box, Int) -> Unit = { b, v -> Dlna.lautstaerkeSetzen(b, v) }, private val befehl: (String, String) -> String = { ip, was -> Wiim.befehl(ip, was) }, private val ruhe: Long = 400) {
    private val nr = java.util.concurrent.atomic.AtomicInteger(); private var offen = false; private var fuer = ""; private val ziel = LinkedHashMap<String, Int>()
    /** Bei dieser Hauptanlage springen die anderen mit: gleich hinterher stellen, nicht erst beim Nachsehen. */
    private var springt = ""
    private fun name(h: Box, m: List<Box>) = (listOf(h) + m).joinToString(" ") { it.ort }
    /** Adresse → Lautstärke der Mitspieler, wie die Hauptanlage sie führt. */
    private fun liste(h: Box): Map<String, Int> = try { ((Json.lesen(befehl(Wiim.ip(h), "multiroom:getSlaveList")) as? Map<*, *>)?.get("slave_list") as? List<*>).orEmpty().mapNotNull { x -> val z = x as? Map<*, *>; val ip = z?.get("ip") as? String; val v = z?.get("volume")?.toString()?.toDoubleOrNull()?.toInt(); if (ip == null || v == null) null else ip to v }.toMap() } catch (_: Exception) { emptyMap() }
    private fun jetzt(h: Box, m: List<Box>): LinkedHashMap<String, Int> { val o = LinkedHashMap<String, Int>(); try { o[h.ort] = lies(h) } catch (_: Exception) { }; if (m.isNotEmpty()) { val l = liste(h); for (x in m) (l[Wiim.ip(x)] ?: try { lies(x) } catch (_: Exception) { null })?.let { o[x.ort] = it } }; return o }
    /** Lautstärke je Anlage (Ort → 0…100). Wird gerade gestellt, zählt, was gemeint ist. */
    @Synchronized fun lesen(h: Box, m: List<Box>): Map<String, Int> = if (offen && fuer == name(h, m)) LinkedHashMap(ziel) else jetzt(h, m)
    private fun haupt(h: Box, m: List<Box>, v: Int) { val allein = try { befehl(Wiim.ip(h), "setPlayerCmd:vol:$v").trim().trim('"').equals("OK", true) } catch (_: Exception) { false }; if (!allein) setze(h, v)
        if (!allein || springt == h.ort) for (x in m) ziel[x.ort]?.let { try { einer(h, m, x, it) } catch (_: Exception) { } } }
    private fun einer(h: Box, m: List<Box>, b: Box, v: Int) { if (b.ort == h.ort) return haupt(h, m, v); try { val a = befehl(Wiim.ip(h), "multiroom:SlaveVolume:${Wiim.ip(b)}:$v"); if (!a.contains("unknown", true) && !a.contains("fail", true)) return } catch (_: Exception) { }; setze(b, v) }
    /** Stellt nur [b]; alle anderen bleiben, wo sie sind. */
    fun stellen(h: Box, m: List<Box>, b: Box, v: Int) { val n = nr.incrementAndGet(); synchronized(this) { val f = name(h, m); if (!offen || fuer != f) { ziel.clear(); ziel.putAll(jetzt(h, m)); fuer = f; offen = true }; ziel[b.ort] = v.coerceIn(0, 100); try { einer(h, m, b, v.coerceIn(0, 100)) } finally { uhr.schedule({ nachsehen(n, h, m) }, ruhe / 3, java.util.concurrent.TimeUnit.MILLISECONDS) } } }
    @Synchronized private fun nachsehen(n: Int, h: Box, m: List<Box>) { if (n != nr.get()) return
        var vorher: Map<String, Int> = emptyMap()
        try { for (runde in 1..4) { val ist = jetzt(h, m); val falsch = ist.filter { (o, v) -> ziel[o] != null && ziel[o] != v }; if (runde > 1 && (falsch.isEmpty() || falsch == vorher)) break; if (m.any { falsch[it.ort] != null && falsch[it.ort] == ist[h.ort] }) springt = h.ort          // nimmt sie den Wert nicht an, nicht ewig streiten
            vorher = falsch; for (b in listOf(h) + m) if (b.ort in falsch) try { einer(h, m, b, ziel[b.ort]!!) } catch (_: Exception) { }; Thread.sleep(ruhe); if (n != nr.get()) return } } finally { if (n == nr.get()) offen = false } }
    private companion object { val uhr: java.util.concurrent.ScheduledExecutorService = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mukke-laut").apply { isDaemon = true } } }
}

/** Anlagen, die gern zusammen spielen, unter einem Namen. Gemerkt werden Ort und Name: Gibt der Router einer Anlage eine neue Adresse, findet sie sich über den Namen wieder. */
data class BoxGruppe(val name: String, val teile: List<Pair<String, String>>) {
    fun finden(bekannt: List<Box>): List<Box> = teile.mapNotNull { (o, n) -> bekannt.firstOrNull { it.ort == o } ?: bekannt.firstOrNull { it.name == n } }
    /** Spielt genau diese Gruppe? */
    fun laeuft(jetzt: List<Box>) = jetzt.size == teile.size && teile.all { (o, n) -> jetzt.any { it.ort == o || it.name == n } }
    companion object {
        fun von(l: List<Box>) = BoxGruppe(l.joinToString(" + ") { it.name }, l.map { it.ort to it.name })
        fun lesen(s: String) = s.split('\n').mapNotNull { z -> val t = z.split('\t'); if (t.size < 5 || t.size % 2 == 0) null else BoxGruppe(t[0], (1 until t.size step 2).map { t[it] to t[it + 1] }) }
        fun schreiben(l: List<BoxGruppe>) = l.joinToString("\n") { g -> (listOf(g.name) + g.teile.flatMap { listOf(it.first, it.second) }).joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') } }
    }
}
