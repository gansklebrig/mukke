package de.gansklebrig.mukke

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.util.concurrent.ConcurrentHashMap

/** Verbindet Einstellungen, Online-Quellen und Bibliothek: Abgleich, Stream-Adressen, Songtexte. */
class Zugaenge {
    private val e get() = App.einst
    val bandcamp by lazy { Bandcamp(App.bcWeb) }
    fun server(): Subsonic? = if (e.serverAdresse.isBlank()) null else Subsonic(e.serverAdresse, e.serverName, e.serverWort)
    fun dav(): WebDav? = if (e.davAdresse.isBlank()) null else WebDav(e.davAdresse, e.davName, e.davWort)
    val odAktiv: Boolean get() = e.odKennung.isNotBlank() && e.odErneuern.isNotEmpty()
    fun eingerichtet(q: Quelle) = when (q) { Quelle.LOKAL, Quelle.PODCAST -> true; Quelle.BANDCAMP -> e.bcFan.isNotEmpty(); Quelle.SERVER -> e.serverAdresse.isNotBlank(); Quelle.DRIVE -> e.davAdresse.isNotBlank() || odAktiv }

    private var odZugang: OneDrive.Schluessel? = null
    @Synchronized fun odSchluessel(): String {
        odZugang?.let { if (it.bis > System.currentTimeMillis()) return it.zugang }
        return OneDrive(e.odKennung).erneuern(e.odErneuern).also { odZugang = it; e.odErneuern = it.erneuern }.zugang
    }
    fun odAngemeldet(s: OneDrive.Schluessel) { odZugang = s; e.odErneuern = s.erneuern }

    // ---- Abgleich ----
    /** Gleicht eine Quelle ab. [fertig] bekommt null oder die Fehlermeldung (Haupt-Faden). */
    fun abgleichen(q: Quelle, fertig: (String?) -> Unit = {}) {
        if (App.bib.laeuft.putIfAbsent(q, "wird abgeglichen …") != null) return
        App.bib.melden()
        App.im {
            var f: String? = null
            try {
                when (q) {
                    Quelle.LOKAL -> App.bib.lokalLesen()
                    Quelle.PODCAST -> App.podcasts.auffrischen(true)
                    Quelle.SERVER -> { App.bib.ersetzen(q, server()!!.alles { stand(q, it) }, "srv:"); e.serverStand = jetzt() }
                    Quelle.DRIVE -> {
                        val a = dav()?.alles { stand(q, it) }; val b = if (odAktiv) OneDrive(e.odKennung).alles(e.odOrdner, { odSchluessel() }) { stand(q, it) } else null
                        App.bib.ersetzen(q, Bestand((a?.alben ?: emptyList()) + (b?.alben ?: emptyList()), (a?.titel ?: emptyList()) + (b?.titel ?: emptyList())), "drive:"); e.driveStand = jetzt()
                    }
                    Quelle.BANDCAMP -> {
                        val k = bandcamp.pruefen(); e.bcFan = k.fanId.toString(); e.bcName = k.name
                        App.bib.bandcamp(bandcamp.sammlung(k.fanId)); App.bib.laeuft[q] = "Playlists …"; App.bib.melden()
                        App.bib.bandcampListen(bandcamp.playlists(k.fanId)); e.bcStand = jetzt()
                    }
                }
            } catch (x: Exception) { f = if (x is BcFehler || x is QuellFehler) x.message else "Abgleich ging nicht: ${x.message ?: x.javaClass.simpleName}"; android.util.Log.w("Mukke", "Abgleich $q", x) }
            App.bib.laeuft.remove(q); App.bib.melden(); App.oben { fertig(f) }
            if (q == Quelle.BANDCAMP && f == null) indexAnstossen()
        }
    }
    private fun stand(q: Quelle, n: Int) { App.bib.laeuft[q] = "$n Titel …"; App.bib.melden() }
    private fun jetzt() = (System.currentTimeMillis() / 1000).toInt()

    /** Beim Öffnen der App: was länger als 12 Stunden her ist, leise auffrischen. */
    fun auffrischen() {
        if (!netzDa()) return
        if (wlan()) App.podcasts.auffrischen()
        val alt = jetzt() - 12 * 3600
        if (e.bcFan.isNotEmpty() && e.bcStand < alt) abgleichen(Quelle.BANDCAMP) else indexAnstossen()
        if (eingerichtet(Quelle.SERVER) && e.serverStand < alt) abgleichen(Quelle.SERVER)
        if (eingerichtet(Quelle.DRIVE) && e.driveStand < alt) abgleichen(Quelle.DRIVE)
    }

    // ---- Bandcamp: Titel und Stream-Adressen ----
    private val stroeme = ConcurrentHashMap<String, Pair<Long, String>>()
    private val sperren = ConcurrentHashMap<String, Any>()

    /** Titel eines Bandcamp-Albums von seiner Seite holen (Hintergrund). */
    fun albumLaden(a: Album): List<Titel> = synchronized(sperren.getOrPut(a.id) { Any() }) {
        val s = bandcamp.albumSeite(a.seite); val bis = System.currentTimeMillis() + 3 * 3600_000
        val genre = s.schlagworte.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: ""
        val l = s.titel.mapIndexed { i, t -> val id = "bct:" + (if (t.id > 0) t.id else "${a.id}-$i"); if (t.strom.isNotEmpty()) stroeme[id] = Pair(bis, t.strom)
            Titel(id, Quelle.BANDCAMP, t.titel, t.kuenstler.ifEmpty { a.kuenstler }, a.name, a.id, t.nr, (t.dauerS * 1000).toLong(), genre, s.jahr, a.hinzu, a.seite, a.cover) }
        if (l.isNotEmpty()) App.bib.albumTitel(a.copy(titelDa = true, genre = genre, jahr = s.jahr), l)
        l
    }

    /** Stream-Adresse (Hintergrund). [neu] = die alte ging nicht mehr. */
    fun strom(t: Titel, neu: Boolean = false): Adresse = when (t.quelle) {
        Quelle.LOKAL -> throw QuellFehler("Datei fehlt")
        Quelle.PODCAST -> App.podcasts.strom(t, neu)
        Quelle.SERVER -> (server() ?: throw QuellFehler("Heimserver ist nicht eingerichtet")).strom(t.ort, if (wlan()) 0 else e.serverKbit)
        Quelle.DRIVE -> if (t.id.startsWith("od:")) OneDrive(e.odKennung).datei(t.ort, odSchluessel()) else Adresse(t.ort, (dav() ?: throw QuellFehler("Das Laufwerk ist nicht eingerichtet")).kopf)
        Quelle.BANDCAMP -> {
            var u = stroeme[t.id]?.takeIf { !neu && it.first > System.currentTimeMillis() }?.second
            if (u == null) {
                val a = App.bib.alben[t.albumId] ?: throw QuellFehler("„${t.name}“ gehört zu keinem Kauf")
                val l = albumLaden(a)
                u = stroeme[t.id]?.second ?: l.firstOrNull { it.schluessel == t.schluessel }?.let { stroeme[it.id]?.second } ?: throw QuellFehler("Bandcamp bietet „${t.name}“ nicht zum Streamen an – bitte herunterladen")
            }
            Adresse(u)
        }
    }

    @Volatile private var indexLaeuft = false
    /** Holt nach und nach die Titel aller Bandcamp-Alben, damit Suche und Mischungen alles kennen. Schonend: ein Album alle paar Sekunden. */
    fun indexAnstossen() {
        if (indexLaeuft || !e.bcIndex || e.bcFan.isEmpty()) return
        indexLaeuft = true
        Thread({
            var pech = 0
            try {
                for (a in App.bib.alben.values.filter { it.quelle == Quelle.BANDCAMP && !it.titelDa && it.seite.isNotEmpty() }.sortedByDescending { it.hinzu }) {
                    if (!wlan() || !e.bcIndex || pech >= 4) break
                    try { albumLaden(a); pech = 0 } catch (_: Exception) { pech++ }
                    Thread.sleep(4000L + pech * 20000)
                }
            } catch (_: InterruptedException) { } finally { indexLaeuft = false }
        }, "mukke-index").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }

    // ---- Netz ----
    private fun faehig(was: Int): Boolean { val c = App.ctx.getSystemService(ConnectivityManager::class.java); return c.getNetworkCapabilities(c.activeNetwork ?: return false)?.hasCapability(was) == true }
    fun netzDa() = faehig(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    fun wlan() = faehig(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

    // ---- Songtext: eigene Datei, eingebettet, Server, dann das Netz ----
    fun songtext(t: Titel): Songtext? {
        if (t.quelle == Quelle.PODCAST) return null
        App.db.songtext(t.id)?.let { return it }
        val l = App.bib.zwilling(t)
        val datei = App.bib.offlineDatei(t)?.path ?: l?.pfad ?: ""
        if (datei.isNotEmpty()) {
            try { java.io.File(datei.substringBeforeLast('.') + ".lrc").takeIf { it.canRead() }?.let { f -> lrcLesen(f.readText(), "Datei")?.let { return it } } } catch (_: Exception) { }
            try { val ein = if (l != null) App.ctx.contentResolver.openInputStream(android.net.Uri.parse(l.ort)) else java.io.File(datei).inputStream()
                ein?.buffered()?.use { eingebetteterText(it) }?.let { s -> lrcLesen(s, "in der Datei")?.let { return it } } } catch (_: Exception) { }
        }
        if (t.quelle == Quelle.SERVER) server()?.text(t.ort)?.let { return it }
        if (!e.textNetz || !netzDa()) return null
        return LrcLib().suchen(t)?.also { s -> App.db.songtextSetzen(t.id, s.zeilen.joinToString("\n") { (ms, z) -> if (ms >= 0) "[%02d:%02d.%02d]%s".format(ms / 60000, ms / 1000 % 60, ms / 10 % 100, z) else z }, s.woher) }
    }

    // ---- Zynthian ----
    fun zynthianFinden(): Zynthian? {
        e.zynthian.takeIf { it.isNotEmpty() }?.let { b -> Zynthian(b).let { if (it.istDa()) return it } }
        val ich = eigeneIp() ?: return null; val netz = ich.substringBeforeLast('.')
        val pool = java.util.concurrent.Executors.newFixedThreadPool(32)
        try {
            val f = (listOf("zynthian.local") + (1..254).map { "$netz.$it" }.filter { it != ich }).map { h -> pool.submit<String?> { val b = "http://$h:8091"; if (Zynthian(b).istDa()) b else null } }
            for (x in f) try { x.get(12, java.util.concurrent.TimeUnit.SECONDS)?.let { e.zynthian = it; return Zynthian(it) } } catch (_: Exception) { }
        } finally { pool.shutdownNow() }
        return null
    }
    fun eigeneIp(): String? = try { java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
        .flatMap { it.inetAddresses.toList() }.firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }?.hostAddress } catch (_: Exception) { null }
}
