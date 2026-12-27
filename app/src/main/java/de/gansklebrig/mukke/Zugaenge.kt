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
    fun eingerichtet(q: Quelle) = when (q) { Quelle.LOKAL, Quelle.PODCAST, Quelle.BUCH -> true; Quelle.BANDCAMP -> e.bcFan.isNotEmpty(); Quelle.SERVER -> e.serverAdresse.isNotBlank(); Quelle.DRIVE -> e.davAdresse.isNotBlank() || odAktiv }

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
        App.bib.melden(); Taetigkeit.setze("quelle:$q", "Sieht nach Neuem: ${q.text}")
        App.lang {
            var f: String? = null
            try {
                when (q) {
                    Quelle.LOKAL, Quelle.BUCH -> App.bib.lokalLesen()
                    Quelle.PODCAST -> App.podcasts.auffrischen(true)
                    Quelle.SERVER -> { App.bib.ersetzen(q, server()!!.alles { stand(q, it) }, "srv:"); e.serverStand = jetzt() }
                    Quelle.DRIVE -> {
                        val a = dav()?.alles { stand(q, it) }; val b = if (odAktiv) OneDrive(e.odKennung).alles(e.odOrdner, { odSchluessel() }) { stand(q, it) } else null
                        App.bib.ersetzen(q, Bestand((a?.alben ?: emptyList()) + (b?.alben ?: emptyList()), (a?.titel ?: emptyList()) + (b?.titel ?: emptyList())), "drive:"); e.driveStand = jetzt()
                    }
                    Quelle.BANDCAMP -> {
                        val k = bandcamp.pruefen(); e.bcFan = k.fanId.toString(); e.bcName = k.name
                        App.bib.bandcamp(bandcamp.sammlung(k.fanId)); App.bib.laeuft[q] = "Playlists …"; Taetigkeit.setze("quelle:$q", "${q.text}: Playlists"); App.bib.melden()
                        App.bib.bandcampListen(bandcamp.playlists(k.fanId)); e.bcStand = jetzt()
                    }
                }
            } catch (x: Exception) { f = if (x is BcFehler || x is QuellFehler) x.message else "Abgleich ging nicht: ${x.message ?: x.javaClass.simpleName}"; android.util.Log.w("Mukke", "Abgleich $q", x) }
            App.bib.laeuft.remove(q); Taetigkeit.weg("quelle:$q"); App.bib.melden(); App.oben { fertig(f) }
            if (q == Quelle.BANDCAMP && f == null) { indexAnstossen(); neuesSuchen() }
        }
    }
    private fun stand(q: Quelle, n: Int) { App.bib.laeuft[q] = "$n Titel …"; Taetigkeit.setze("quelle:$q", "${q.text}: $n Titel gelesen"); App.bib.melden() }
    private fun jetzt() = (System.currentTimeMillis() / 1000).toInt()

    /** Beim Öffnen der App: was länger als 12 Stunden her ist, leise auffrischen. */
    fun auffrischen() {
        if (!netzDa()) return
        if (wlan()) App.podcasts.auffrischen()
        val alt = jetzt() - 12 * 3600
        if (e.bcFan.isNotEmpty() && e.bcStand < alt) abgleichen(Quelle.BANDCAMP) else { indexAnstossen(); neuesSuchen() }
        if (eingerichtet(Quelle.SERVER) && e.serverStand < alt) abgleichen(Quelle.SERVER)
        if (eingerichtet(Quelle.DRIVE) && e.driveStand < alt) abgleichen(Quelle.DRIVE)
    }

    // ---- Bandcamp: Titel und Stream-Adressen ----
    private val stroeme = ConcurrentHashMap<String, Pair<Long, String>>()
    private val sperren = ConcurrentHashMap<String, Any>()

    /** Titel eines Bandcamp-Albums von seiner Seite holen (Hintergrund). */
    fun albumLaden(a: Album): List<Titel> = synchronized(sperren.getOrPut(a.id) { Any() }) {
        val s = bandcamp.albumSeite(a.seite); val bis = System.currentTimeMillis() + 3 * 3600_000
        App.db.marken(a.id, s.schlagworte); App.bib.markenNeu(a.id, s.schlagworte)
        val genre = s.schlagworte.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: ""
        val l = s.titel.mapIndexed { i, t -> val id = "bct:" + (if (t.id > 0) t.id else "${a.id}-$i"); if (t.strom.isNotEmpty()) stroeme[id] = Pair(bis, t.strom)
            Titel(id, Quelle.BANDCAMP, t.titel, t.kuenstler.ifEmpty { a.kuenstler }, a.name, a.id, t.nr, (t.dauerS * 1000).toLong(), genre, s.jahr, a.hinzu, a.seite, a.cover) }
        if (l.isNotEmpty()) App.bib.albumTitel(a.copy(titelDa = true, genre = genre, jahr = s.jahr), l)
        l
    }

    /** Stream-Adresse (Hintergrund). [neu] = die alte ging nicht mehr. */
    fun strom(t: Titel, neu: Boolean = false): Adresse = when (t.quelle) {
        Quelle.LOKAL, Quelle.BUCH -> throw QuellFehler("Datei fehlt")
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
                for (a in App.bib.alben.values.filter { it.quelle == Quelle.BANDCAMP && (!it.titelDa || it.id !in App.bib.marken) && it.seite.isNotEmpty() }.sortedWith(compareBy({ it.titelDa }, { -it.hinzu }))) {
                    if (!wlan() || !e.bcIndex || pech >= 4) break
                    try { albumLaden(a); pech = 0 } catch (_: Exception) { pech++ }
                    Thread.sleep(4000L + pech * 20000)
                }
            } catch (_: InterruptedException) { } finally { indexLaeuft = false }
        }, "mukke-index").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }

    // ---- Neues von Künstlern aus der Sammlung ----
    @Volatile private var neuLaeuft = false
    /** Ändert sich, wenn etwas Neues dazukam. */
    @Volatile var neuStand = 0; private set
    /** Höchstens einmal am halben Tag und schonend: je Lauf nur ein Teil der Künstler, die am längsten nicht angesehenen zuerst. */
    fun neuesSuchen() {
        if (neuLaeuft || !e.bcNeues || e.bcFan.isEmpty() || !wlan() || jetzt() - e.bcNeuesStand < 12 * 3600) return
        neuLaeuft = true
        Thread({
            try {
                val kennt = App.db.bcHaeuser(); val tag = jetzt() - 20 * 3600L; var pech = 0; var zahl = 0
                for (h in App.bib.alben.values.filter { it.quelle == Quelle.BANDCAMP }.mapNotNull { bcHaus(it.seite) }.distinct().filter { (kennt[it]?.first ?: 0) < tag }.sortedBy { kennt[it]?.first ?: 0 }.take(60)) {
                    if (!wlan() || !e.bcNeues || pech >= 3) break
                    try {
                        val l = bandcamp.angebot(h); if (l.isEmpty()) throw BcFehler("leer"); val war = kennt[h]?.second
                        // beim ersten Mal ist alles „neu“: dann zählt nur das oberste, und nur wenn es wirklich frisch ist
                        for (n in if (war == null) l.take(1) else l.filter { it.id !in war }.take(3)) { if (gekauft(n)) continue
                            Thread.sleep(2500); val d = bandcamp.erschienen(n.seite).let { if (it == 0L && war != null) jetzt().toLong() else it }
                            if (d > jetzt() - NEU_TAGE * 86400L) { App.db.bcNeu(n.copy(datum = d)); neuStand++; App.bib.melden() } }
                        App.db.bcHaus(h, l.mapTo(LinkedHashSet()) { it.id } + (war ?: emptySet())); pech = 0; zahl++
                    } catch (x: Exception) { pech++; android.util.Log.w("Mukke", "Neues bei $h", x) }
                    Thread.sleep(5000L + pech * 15000)
                }
                if (pech < 3) e.bcNeuesStand = jetzt(); App.echo("Neues auf Bandcamp: $zahl Künstler angesehen")
            } catch (_: InterruptedException) { } finally { neuLaeuft = false }
        }, "mukke-neues").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }
    private fun gekauft(n: BcNeu): Boolean { if (App.bib.alben.containsKey("bc:${n.id.substringAfter('-')}")) return true; val s = normName(n.kuenstler) + "|" + normTitel(n.titel); return App.bib.alben.values.any { it.schluessel == s } }
    /** Was auf „Start“ steht (Hintergrund). */
    fun neues(): List<BcNeu> = if (!e.bcNeues || e.bcFan.isEmpty()) emptyList() else App.db.bcNeues(jetzt() - NEU_TAGE * 86400L).filter { !gekauft(it) }.take(20)
    fun neuesWeg(n: BcNeu, weg: Boolean) { App.im { App.db.bcNeuWeg(n.id, weg); neuStand++; App.bib.melden() } }

    // ---- Netz ----
    private fun faehig(was: Int): Boolean { val c = App.ctx.getSystemService(ConnectivityManager::class.java); return c.getNetworkCapabilities(c.activeNetwork ?: return false)?.hasCapability(was) == true }
    fun netzDa() = faehig(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    fun wlan() = faehig(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

    // ---- Songtext: eigene Datei, eingebettet, Server, dann das Netz ----
    fun songtext(t: Titel): Songtext? {
        if (t.wort) return null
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
private const val NEU_TAGE = 60
