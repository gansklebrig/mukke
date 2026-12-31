package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * SoundCloud am PC, wie auf dem Handy: ansehen und durchsuchen über die offizielle Schnittstelle, spielen nur in SoundClouds eigenem Player ([ScHoeren]).
 * Listen und Bilder liegen nur im Speicher und sind mit dem Programm weg; das verlangen die Regeln der Schnittstelle. Darum gibt es hier auch keine
 * Stream-Adressen, und nichts davon gerät in [Bib], in Mischungen oder in die Analyse.
 */
object Sc {
    /** Andere Adresse nur im Selbsttest; im Störtest gibt es kein SoundCloud. */
    val PROBE: String? = System.getProperty("mukke.soundcloud") ?: if (System.getProperty("mukke.stoer") != null) "http://127.0.0.1:9" else null
    val WIDGET get() = PROBE ?: "https://w.soundcloud.com"
    init { PROBE?.let { SoundCloud.API = it; SoundCloud.AMT = it } }
    /** Client ID, Secret und Erneuerungs-Schlüssel, unter Windows an das Benutzerkonto gebunden. Nie im Protokoll. */
    private val fach = Tresorfach("soundcloud"); private class Schluessel(val kennung: String, val geheim: String, val erneuern: String)
    @Volatile private var s: Schluessel? = null; @Volatile private var zugang: ScZugang? = null
    @Volatile var verbunden = Einst.an("scAn", false); private set
    val name get() = Einst.text("scName"); val kennung get() = s?.kennung ?: ""
    val listen = ConcurrentHashMap<String, List<ScEintrag>>()
    @Synchronized private fun lesen(): Schluessel { s?.let { return it }; val m = try { Json.lesen(fach.lesen()) as? Map<*, *> } catch (_: Exception) { null }; return Schluessel(m?.get("k") as? String ?: "", m?.get("g") as? String ?: "", m?.get("e") as? String ?: "").also { s = it } }
    @Synchronized private fun sichern(n: Schluessel) { fach.setzen(AbText.wert(mapOf("k" to n.kennung, "g" to n.geheim, "e" to n.erneuern))); s = n }
    /** Schon eingetragene Client ID (Hintergrund). */
    fun kennungHolen() = lesen().kennung
    val hatGeheim get() = s?.geheim?.isNotEmpty() == true
    private fun sc() = lesen().let { SoundCloud(it.kennung, it.geheim) }

    @Synchronized private fun schluessel(): String { zugang?.let { if (it.bis > System.currentTimeMillis()) return it.zugang }; val e = lesen().erneuern; if (e.isEmpty()) { vergessen(); throw ScAbgemeldet("Bitte neu mit SoundCloud verbinden") }
        return try { sc().erneuern(e).also { merken(it) }.zugang } catch (x: ScAbgemeldet) { vergessen(); throw x } }
    private fun merken(z: ScZugang) { zugang = z; if (z.erneuern.isNotEmpty()) sichern(lesen().let { Schluessel(it.kennung, it.geheim, z.erneuern) }) }
    /** Verbindung weg, Client ID und Secret bleiben. */
    private fun vergessen() { zugang = null; val k = lesen(); if (k.erneuern.isNotEmpty()) sichern(Schluessel(k.kennung, k.geheim, "")); verbunden = false; Einst.setzen("scAn", false); listen.clear(); ScBilder.leeren(); Bib.melden() }
    /** Läuft [f] einmal mit gültigem Schlüssel; gilt er doch nicht mehr, wird er genau einmal erneuert. */
    private fun <T> mit(f: (SoundCloud, String) -> T): T = try { f(sc(), schluessel()) } catch (_: ScAbgemeldet) { synchronized(this) { zugang = null }; f(sc(), schluessel()) }

    // ---- Anmelden: im gewohnten Browser, mit PKCE ----
    @Volatile private var stand = ""; @Volatile private var pruef = ""; @Volatile private var abbruch = false; @Volatile private var hier: ((String) -> Unit)? = null
    fun abbrechen() { abbruch = true }
    /** Eine von Hand eingefügte Rückleitung („mukke://soundcloud?…“). false = gehört nicht zu dieser Anmeldung. */
    fun einfuegen(u: String): Boolean { val nein = stand.isNotEmpty() && SoundCloud.istRueck(u.trim()) && "error=" in u && "state=" + kodiert(stand) in u; if (!nein && SoundCloud.codeAus(u.trim(), stand) == null) return false; hier?.invoke(u.trim()); return true }
    /** Dieselbe Anmeldung im gewöhnlichen Browser. */
    fun adresse() = if (stand.isEmpty()) "" else sc().anmeldeAdresse(stand, pruef)
    /**
     * Angemeldet wird im gewohnten Browser: Dort ist der Nutzer oft schon drin, und SoundCloud wie Google lehnen Fenster ab, die ein Programm steuert.
     * Danach öffnet der Browser „mukke://soundcloud?…“; Windows gibt das an Mukke ([Start.adressenAnnehmen]), es kommt über [einfuegen] hier an.
     */
    fun verbinden(kennung: String, geheim: String, fertig: (String?) -> Unit) { abbruch = false; Thread({ val f = try { ScHoeren.zu(); val alt = lesen(); sichern(Schluessel(kennung.ifEmpty { alt.kennung }, geheim.ifEmpty { alt.geheim }, alt.erneuern)); stand = SoundCloud.zufall(); pruef = SoundCloud.zufall(); val u = zustimmen(); val code = SoundCloud.codeAus(u ?: "", stand)
            if (u == null) "Nicht verbunden" else if (code == null) "SoundCloud hat die Verbindung nicht erlaubt" else { val z = sc().tauschen(code, pruef); synchronized(this) { merken(z) }; Einst.setzen("scName", sc().name(z.zugang)); Einst.setzen("scAn", true); verbunden = true; listen.clear(); Ort.echo("SoundCloud verbunden"); null } } catch (e: Exception) { if (e is QuellFehler || e is ScAbgemeldet || e is BcFehler) e.message else "Ging nicht" } finally { stand = ""; pruef = ""; hier = null }
        Bib.melden(); Ort.oben { fertig(f) } }, "mukke-soundcloud").apply { isDaemon = true; start() } }
    /** Nur im Selbsttest ersetzt: ein nachgebauter Browser. */
    var browserAuf: (String) -> Unit = { java.awt.Desktop.getDesktop().browse(java.net.URI(it)) }
    /** Nimmt Windows die Rückleitung an? Sonst bittet der Dialog darum, sie einzufügen. */
    @Volatile var kommtVonAllein = true; private set
    private fun zustimmen(): String? { val da = java.util.concurrent.LinkedBlockingQueue<String>(); hier = { da.offer(it) }; kommtVonAllein = Start.adressenAnnehmen() || PROBE != null; browserAuf(adresse()); Ort.echo("SoundCloud: Anmeldung im Browser offen")
        val bis = System.currentTimeMillis() + 20 * 60_000; while (!abbruch && System.currentTimeMillis() < bis) da.poll(400, java.util.concurrent.TimeUnit.MILLISECONDS)?.let { return it }; return null }
    fun trennen() { Ort.im { try { sc().trennen(schluessel()) } catch (_: Exception) { }; vergessen(); ScHoeren.vergessen() }; verbunden = false; Einst.setzen("scAn", false); Einst.setzen("scName", ""); listen.clear(); Bib.melden() }

    // ---- Lesen (Hintergrund) ----
    fun seite(url: String): ScSeite = mit { s, z -> s.seite(url, z) }
    /** Eine ganze Liste seitenweise; [zwischen] bekommt nach jeder Seite alles bisher Geladene. */
    fun laden(was: String, zwischen: (List<ScEintrag>) -> Unit) { val alle = ArrayList<ScEintrag>(); for (start in when (was) { "likes" -> listOf(SoundCloud.LIKES); "meine" -> listOf(SoundCloud.MEINE); "leute" -> listOf(SoundCloud.LEUTE); else -> listOf(SoundCloud.LISTEN, SoundCloud.LIKE_LISTEN) }) { var u: String? = start; var n = 0; while (u != null && n++ < 25) { val s = seite(u); alle += s.eintraege; u = s.weiter; zwischen(alle.distinctBy { it.seite }) } }; if (verbunden) listen[was] = alle.distinctBy { it.seite } }
    /** Füllt Mukkes private Spielfolge im Konto des Nutzers. Andere Playlists fasst Mukke nie an: geschrieben wird nur in die selbst angelegte. */
    @Synchronized fun schlange(titel: List<String>): ScEintrag = mit { s, z -> (Einst.text("scSchlange").takeIf { it.isNotEmpty() }?.let { s.listeSetzen(it, titel, z) } ?: s.listeAnlegen(titel, z)).also { Einst.setzen("scSchlange", it.urn); listen.remove("listen") } }
}

/** Bilder von SoundCloud: nur im Speicher, nie auf der Platte. */
object ScBilder { private val da = object : LinkedHashMap<String, BufferedImage>(64, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, BufferedImage>?) = size > 160 }; private val unterwegs = HashSet<String>(); private val ohne = HashSet<String>()
    private fun darf(u: String) = try { java.net.URI(u).let { it.scheme == "https" && it.host?.endsWith(".sndcdn.com") == true } } catch (_: Exception) { false } || Sc.PROBE != null && u.startsWith("${Sc.PROBE}/")
    fun holen(url: String, neu: () -> Unit): BufferedImage? { val u = url.replace("-large.", "-t300x300."); if (!darf(u)) return null; synchronized(da) { da[u]?.let { return it }; if (u in ohne || !unterwegs.add(u)) return null }
        Ort.bilder.execute { val b = try { val c = Netz.oeffnen(u); try { if (c.responseCode == 200) javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(c.inputStream.readNBytes(3_000_000))) else null } finally { c.disconnect() } } catch (_: Exception) { null }; synchronized(da) { unterwegs -= u; if (b != null) da[u] = b else ohne += u }; if (b != null) Ort.oben(neu) }; return null }
    fun leeren() = synchronized(da) { da.clear(); ohne.clear() }
}

/**
 * SoundClouds offizieller Einbett-Player in einem eigenen kleinen Fenster. Mukke startet ihn, hält ihn an und liest über die dokumentierte
 * Widget-Schnittstelle, was gerade läuft. Er spielt nie zugleich mit Mukke oder Bandcamps Player.
 */
object ScHoeren : FremdSpieler { override val marke = "SoundCloud"; private val profil = File(Ort.daten, "browser-soundcloud"); val browser = Browser(profil); private val eil = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mukke-sc-player").apply { isDaemon = true } }
    data class Stand(val offen: Boolean = false, val bereit: Boolean = false, val spielt: Boolean = false, val titel: String = "", val von: String = "", val ms: Long = 0, val dauer: Long = 0, val fehler: String = "", val folge: Boolean = false, val zu: Boolean = true, val cover: String = "")
    @Volatile override var stand = Stand(); private set
    private val HEIM = Sc.PROBE?.let { "$it/mukke-player/" } ?: "https://mukke.invalid/"; private var nr = 0; @Volatile private var seite = ""; private var uhr: java.util.concurrent.ScheduledFuture<*>? = null; var adresse = ""; private set
    private fun html(u: String, farbe: String, laut: Int) = """<!doctype html><html><head><meta charset="utf-8"><title>SoundCloud</title><style>html,body{margin:0;height:100%;background:#15120d}iframe{border:0;width:100%;height:100%;display:block}</style></head><body>
<iframe id="p" allow="autoplay; encrypted-media" src="${Sc.WIDGET}/player/?url=${kodiert(u)}&amp;auto_play=true&amp;show_user=true&amp;show_artwork=true&amp;visual=false&amp;color=$farbe"></iframe>
<script src="${Sc.WIDGET}/player/api.js"></script><script>
var s={b:false,p:false,t:'',v:'',m:0,d:0,f:false},L=$laut,T=0;function laut(n){L=n;if(!T&&window.w)w.setVolume(n)}
function stopp(){clearInterval(T);T=0}function leise(){if(T)return;var i=0;T=setInterval(function(){i++;w.setVolume(L*(1-i/8));if(i>=8){stopp();w.pause();setTimeout(function(){w.setVolume(L)},250)}},45)}function weiter(){stopp();w.setVolume(L);w.play()}
if(window.SC){var w=SC.Widget('p'),E=SC.Widget.Events;function wer(){w.getCurrentSound(function(x){if(x){s.t=String(x.title||'');s.v=String((x.user||{}).username||'')}});w.getDuration(function(d){s.d=+d||0})}
w.bind(E.READY,function(){s.b=true;w.setVolume(L);wer()});w.bind(E.PLAY,function(){s.p=true;s.f=false;if(!T)w.setVolume(L);wer()});w.bind(E.PAUSE,function(){s.p=false});w.bind(E.FINISH,function(){s.p=false});w.bind(E.ERROR,function(){s.f=true;s.p=false});w.bind(E.PLAY_PROGRESS,function(e){s.m=e.currentPosition||0;})}else s.f=true;
</script></body></html>"""
    /** Oberflächen-Faden. [sonst] = kein Browser da: dann SoundClouds Seite im üblichen Browser. */
    fun los(u: String, name: String, von: String, folge: Boolean, sonst: () -> Unit) { Spieler.pause(); BcHoeren.still(); NextoryTon.still(); Fremd.vorn = this; adresse = u; stand = Stand(offen = true, titel = name, von = von, folge = folge); val farbe = "%06x".format(C.GOLD.rgb and 0xffffff)
        eil.execute { val n = ++nr; seite = html(u, farbe, laut); try { if (!browser.laeuft) { browser.starten("data:text/html,<title>SoundCloud</title>", java.awt.Dimension(460, 560), listOf("--autoplay-policy=no-user-gesture-required", "--window-position=-30000,0", "--disable-background-timer-throttling", "--disable-backgrounding-occluded-windows", "--disable-renderer-backgrounding")); try { browser.wegruecken(true) } catch (_: BcFehler) { }; Ort.oben { try { Start.fenster.toFront() } catch (_: Exception) { } }; browser.lauscher = { was, p -> if (was == "Fetch.requestPaused") browser.befehl("Fetch.fulfillRequest", mapOf("requestId" to p["requestId"], "responseCode" to 200.0, "responseHeaders" to listOf(mapOf("name" to "Content-Type", "value" to "text/html; charset=utf-8")), "body" to java.util.Base64.getEncoder().encodeToString(seite.toByteArray()))) }
                    browser.befehl("Fetch.enable", mapOf("patterns" to listOf(mapOf("urlPattern" to "$HEIM*")))) }
                browser.gehe("$HEIM?$n"); Ort.echo("SoundCloud-Player offen"); if (uhr == null) uhr = eil.scheduleWithFixedDelay({ fragen() }, 500, 600, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (e: Exception) { stand = Stand(); Ort.oben(sonst) } } }
    private fun fragen() { if (!browser.laeuft) { ende(); return }; val t = try { browser.rechne("typeof s=='object'?JSON.stringify(s):null", 5) as? String } catch (_: Exception) { null } ?: return; val m = try { Json.lesen(t) as Map<*, *> } catch (_: Exception) { return }; val alt = stand; if (!alt.offen) return; val an = m["p"] == true && System.currentTimeMillis() > ruheBis
        val f = if (m["f"] == true) "SoundCloud gibt das hier nicht frei" else ""; stand = Stand(true, m["b"] == true, an, (m["t"] as? String).orEmpty().ifEmpty { alt.titel }, (m["v"] as? String).orEmpty().ifEmpty { alt.von }, (m["m"] as? Double ?: 0.0).toLong(), (m["d"] as? Double ?: 0.0).toLong(), f, alt.folge, alt.zu)
        if (an && !alt.spielt) { Ort.echo("SoundCloud spielt"); Ort.oben { if (Spieler.spielt) Spieler.pause() } } }
    private fun ende() { uhr?.cancel(false); uhr = null; stand = Stand() }
    private fun js(s: String) { if (stand.offen) eil.execute { try { if (browser.laeuft) browser.rechne("typeof w=='object'?($s,1):0", 5) } catch (_: BcFehler) { } } }
    /** Dieselbe Lautstärke wie Mukke; der Regler stellt immer beide. */
    @Volatile var laut = Einst.zahl("laut", 100); private set; private val lautOffen = java.util.concurrent.atomic.AtomicBoolean()
    fun lautSetzen(n: Int) { laut = n; if (stand.offen && lautOffen.compareAndSet(false, true)) eil.schedule({ lautOffen.set(false); js("laut($laut)") }, 40, java.util.concurrent.TimeUnit.MILLISECONDS) }
    /** Holt SoundClouds eigenes Fenster hervor oder legt es wieder weg; nötig nur, wenn dort etwas zu klicken ist. */
    override fun fenster(zeigen: Boolean) { stand = stand.copy(zu = !zeigen); eil.execute { try { if (browser.laeuft) browser.wegruecken(!zeigen) } catch (_: BcFehler) { } } }
    private fun tun(js: String) { if (stand.offen) eil.execute { try { if (browser.laeuft) browser.rechne("typeof w=='object'?(w.$js,1):0", 5) } catch (_: BcFehler) { } } }
    override fun umschalten() { if (stand.spielt) { ruheBis = System.currentTimeMillis() + 1200; stand = stand.copy(spielt = false); js("leise()") } else { ruheBis = 0; Spieler.pause(); BcHoeren.still(); NextoryTon.still(); js("weiter()") } }
    override fun weiter() = tun("next()"); override fun zurueck() = tun("prev()"); override fun springe(ms: Long) = tun("seekTo($ms)")
    /** Mukke oder Bandcamp spielt los: anhalten, das Fenster bleibt. Wird im Takt gerufen und kostet nichts, solange nichts läuft. */
    fun still() { val s = stand; if (!s.offen) return; if (!s.bereit && s.fehler.isEmpty()) { aus(); return }; if (s.spielt) { ruheBis = System.currentTimeMillis() + 2000; stand = s.copy(spielt = false); js("stopp(),w.pause()") } }
    /** So lange darf der Player noch „spielt“ melden, ohne dass Mukke deswegen anhält: Die Pause ist unterwegs. */
    @Volatile private var ruheBis = 0L
    override fun aus() { stand = stand.copy(offen = false); eil.execute { browser.lauscher = null; browser.schliessen(); ende() } }
    /** Wartet, bis das Fenster zu ist (Hintergrund). */
    fun zu() { stand = Stand(); try { eil.submit { browser.lauscher = null; browser.schliessen(); ende() }.get(12, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Exception) { } }
    fun vergessen() { zu(); for (i in 0 until 10) { if (!profil.exists() || profil.deleteRecursively()) return; Thread.sleep(300) } }
}
