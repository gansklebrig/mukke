package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/*
 * Zwei Wege zu Bandcamp:
 *  - [BcDirekt]: alles Öffentliche (Stöbern, Suche, Seiten von Alben und Künstlern) ganz einfach über HTTP, mit ehrlichem Namen.
 *  - [BcKontoNetz]: alles, wofür man angemeldet sein muss, über Microsoft Edge (sonst Chrome) mit eigenem Profil. Der Nutzer meldet sich in einem
 *    sichtbaren Fenster auf der echten Seite an; danach arbeitet derselbe Browser ohne Fenster. Mukke liest weder Passwort noch Cookies.
 */

/** Bandcamp will prüfen, ob ein Mensch fragt. Das löst nur der Nutzer selbst, im sichtbaren Fenster. */
class BcPruefung(val seite: String) : Exception("Bandcamp möchte kurz prüfen, ob du ein Mensch bist")
private fun istPruefung(t: String) = t.contains("Client Challenge") && t.contains("_fs-ch-")
/** Gemeinsam für beide Wege: Sagt Bandcamp „zu viel“, ist eine Viertelstunde Ruhe. */
private object Bremse { @Volatile private var bis = 0L
    fun pruefen() { if (System.currentTimeMillis() < bis) throw BcFehler("Bandcamp bremst gerade. In einer Viertelstunde geht es weiter") }
    fun ziehen(): Nothing { bis = System.currentTimeMillis() + 15 * 60_000; throw BcFehler("Bandcamp bremst gerade. In einer Viertelstunde geht es weiter") } }
/** Übersetzt die Antwort: Text, oder ein Fehler mit verständlichem Satz. */
private fun werten(code: Int, t: String, seite: String): String = when { istPruefung(t) -> throw BcPruefung(seite); code == 429 -> Bremse.ziehen(); code == 404 || code == 410 -> throw BcFehler("Das gibt es auf Bandcamp nicht mehr"); code == 403 -> throw BcFehler("Bandcamp weist die Anfrage ab (403)"); code >= 500 -> throw BcFehler("Bandcamp hat gerade selbst ein Problem ($code)"); else -> t }

/** Nur https oder die Adresse des nachgebauten Bandcamp im Selbsttest. */
fun bcErlaubt(u: String) = u.startsWith("https://") || Bc.BASIS.startsWith("http://127.0.0.1") && Regex("http://(127\\.0\\.0\\.1|localhost)[:/].*").matches(u)

object BcDirekt : BcNetz {
    private fun hole(url: String, json: String?): String? { if (!bcErlaubt(url)) throw BcFehler("Diese Adresse öffnet Mukke nicht"); Bremse.pruefen()
        val c = try { val c = URI(url).toURL().openConnection() as java.net.HttpURLConnection; c.connectTimeout = 12_000; c.readTimeout = 25_000; c.useCaches = false; c.setRequestProperty("User-Agent", Netz.AGENT); c.setRequestProperty("Accept-Encoding", "gzip")
            if (json != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(json.toByteArray()) } }; c } catch (_: java.io.IOException) { return null }
        try { val code = c.responseCode; val roh = (if (code < 400) c.inputStream else c.errorStream)?.let { if (c.contentEncoding == "gzip") java.util.zip.GZIPInputStream(it) else it }; return werten(code, roh?.use { it.readNBytes(12_000_000).toString(Charsets.UTF_8) } ?: "", url) } catch (_: java.io.IOException) { return null } finally { c.disconnect() } }
    override fun text(url: String) = hole(url, null)
    override fun post(url: String, json: String) = hole(url, json)
    override fun datei(url: String, ziel: File, fortschritt: (Float) -> Unit) = BcDatei(false, "", "")          // lädt der [BcLader]
}

/** Ein eigener Browser mit eigenem Profil, gesteuert über das DevTools-Protokoll an 127.0.0.1. Alle Aufrufe nur aus Hintergrund-Fäden. */
class Browser(private val profil: File) {
    companion object {
        /** Edge gehört zu Windows; fehlt es, tut es auch Chrome. */
        val programm: File? by lazy { val n = System.getProperty("mukke.browser"); if (n != null) File(n).takeIf { it.isFile } else if (Ort.windows) listOf("Microsoft\\Edge\\Application\\msedge.exe", "Google\\Chrome\\Application\\chrome.exe").firstNotNullOfOrNull { p -> listOf("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA").mapNotNull { System.getenv(it) }.map { File(it, p) }.firstOrNull { it.isFile } }
            else listOf("microsoft-edge", "google-chrome", "chromium", "chromium-browser").firstNotNullOfOrNull { x -> (System.getenv("PATH") ?: "").split(':').map { File(it, x) }.firstOrNull { it.canExecute() } } }
        private val http by lazy { HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build() }
        private val offene = ConcurrentHashMap.newKeySet<Browser>()
        init { Runtime.getRuntime().addShutdownHook(Thread { alleZu() }) }
        fun alleZu() { offene.toList().map { b -> Thread { b.schliessen() }.apply { start() } }.forEach { it.join(4000) } }
    }
    private var p: Process? = null; private var wache: Process? = null; private var pid = 0L; private var draht: WebSocket? = null; private var sitz = ""; private var ziel = ""
    private val nr = java.util.concurrent.atomic.AtomicInteger(); private val offen = ConcurrentHashMap<Int, CompletableFuture<Map<*, *>>>()
    @Volatile var sichtbar = false; private set
    val laeuft: Boolean get() = draht != null && ProcessHandle.of(pid).map { it.isAlive }.orElse(false)

    /** Startet neu; ein offener wird vorher geschlossen. [fenster] = sichtbar mit dieser Größe, null = ohne Fenster. */
    @Synchronized fun starten(url: String, fenster: java.awt.Dimension? = null, dazu: List<String> = emptyList()) { for (i in 1..3) try { einmal(url, fenster, dazu); return } catch (e: Startfehler) { if (i == 3) throw e; Ort.echo("Browser kam nicht hoch, Versuch ${i + 1}"); Thread.sleep(1500L * i) } }
    private class Startfehler : BcFehler("Der Browser für Bandcamp startet nicht")
    /** Gibt ein noch schließender Browser mit demselben Profil den Start an sich weiter, endet der neue sofort und meldet nie einen Anschluss. */
    private fun einmal(url: String, fenster: java.awt.Dimension?, dazu: List<String>) { schliessen(); val exe = programm ?: throw BcFehler("Dafür braucht Mukke Microsoft Edge oder Google Chrome"); profil.mkdirs(); val merk = File(profil, "DevToolsActivePort"); merk.delete()
        val b = arrayListOf(exe.path, "--user-data-dir=${profil.path}", "--remote-debugging-port=0", "--no-first-run", "--no-default-browser-check", "--disable-extensions", "--disable-sync", "--disable-background-networking", "--disable-background-mode", "--disable-component-update", "--disable-features=msImplicitSignin,Translate")
        if (fenster == null) { b += "--headless=new"; b += "--mute-audio"; b += "about:blank" } else { b += "--window-size=${fenster.width},${fenster.height}"; b += "--app=$url" }; b += dazu
        if (System.getProperty("user.name") == "root" && !Ort.windows) b += "--no-sandbox"          // nur im Selbsttest unter Linux
        val q = ProcessBuilder(b).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start(); q.outputStream.close(); p = q; pid = q.pid(); offene += this; bewachen()
        try { val ab = System.nanoTime(); var z: List<String>; while (true) { z = try { merk.readText().split('\n') } catch (_: java.io.IOException) { emptyList() }; if (z.size >= 2) break; val ns = System.nanoTime() - ab; if (ns > 20_000_000_000 || !q.isAlive && ns > 6_000_000_000) throw Startfehler(); Thread.sleep(40) }
            // ohne Origin-Kopf: Der Browser nimmt Verbindungen von Webseiten gar nicht erst an, und so muss nichts dafür geöffnet werden
            draht = http.newWebSocketBuilder().connectTimeout(java.time.Duration.ofSeconds(8)).buildAsync(URI("ws://127.0.0.1:${z[0].trim()}${z[1].trim()}"), Ohr()).get(10, TimeUnit.SECONDS)
            // Edge startet sich mitunter selbst neu (etwa ohne Adminrechte): die echte Nummer erfragen
            ((ruf("SystemInfo.getProcessInfo", sitz = null)["processInfo"] as? List<*>)?.firstOrNull { (it as? Map<*, *>)?.get("type") == "browser" } as? Map<*, *>)?.get("id")?.let { x -> val n = (x as Double).toLong(); if (n != pid) { pid = n; bewachen() } }
            var t = ""; for (i in 0 until 50) { t = seiten().firstOrNull() ?: ""; if (t.isNotEmpty()) break; Thread.sleep(100) }; anheften(t); sichtbar = fenster != null; if (fenster == null) gehe(url) } catch (e: Exception) { schliessen(); throw if (e is BcFehler) e else Startfehler() } }
    /** Ein winziges Programm, das am Ende von Mukke hängt: Reißt die Verbindung ab (auch bei Absturz), beendet es den Browser. */
    private fun bewachen() { wache?.destroyForcibly(); wache = ProcessBuilder(if (Ort.windows) listOf("cmd.exe", "/d", "/c", "set /p x= & taskkill /F /T /PID $pid") else listOf("sh", "-c", "read x; kill $pid")).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() }

    @Synchronized fun schliessen() { val h = ProcessHandle.of(pid).orElse(null); if (p == null) return
        if (draht != null && h?.isAlive == true) try { ruf("Browser.close", sitz = null, sek = 3) } catch (_: Exception) { }          // ordentlich, damit die Anmeldung gespeichert wird
        try { h?.onExit()?.get(3, TimeUnit.SECONDS) } catch (_: Exception) { }
        if (h?.isAlive == true) { h.descendants().forEach { it.destroyForcibly() }; h.destroyForcibly() }; p?.destroyForcibly(); wache?.destroyForcibly(); wache = null
        draht?.abort(); draht = null; p = null; pid = 0; sitz = ""; sichtbar = false; offen.values.forEach { it.completeExceptionally(BcFehler("Der Browser für Bandcamp ist zu")) }; offen.clear(); offene -= this }
    /** Wird gerufen, sobald der Nutzer das Fenster schließt. */
    fun wennZu(f: () -> Unit) { val h = ProcessHandle.of(pid).orElse(null); if (h == null) f() else h.onExit().thenRun { f() } }

    /** Ereignisse der Seite, nacheinander auf einem eigenen Faden (dort darf auch [befehl] gerufen werden). */
    @Volatile var lauscher: ((String, Map<*, *>) -> Unit)? = null; private val ereignisse by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "mukke-browser").apply { isDaemon = true } } }
    fun befehl(was: String, mit: Map<String, Any?> = emptyMap()): Map<*, *> = ruf(was, mit)
    private inner class Ohr : WebSocket.Listener { private val b = StringBuilder()
        override fun onText(w: WebSocket, d: CharSequence, ende: Boolean): CompletionStage<*>? { b.append(d); if (ende) { val t = b.toString(); b.setLength(0); try { val m = Json.lesen(t) as Map<*, *>; val n = m["id"] as? Double; if (n != null) offen.remove(n.toInt())?.complete(m) else lauscher?.let { h -> val was = m["method"] as? String; if (was != null) ereignisse.execute { try { h(was, m["params"] as? Map<*, *> ?: emptyMap<String, Any>()) } catch (_: Exception) { } } } } catch (_: Exception) { } }; w.request(1); return null }
        private fun aus() { offen.values.forEach { it.completeExceptionally(BcFehler("Der Browser für Bandcamp ist zu")) } }
        override fun onClose(w: WebSocket, c: Int, g: String): CompletionStage<*>? { aus(); return null }; override fun onError(w: WebSocket, e: Throwable) = aus() }
    private val schreibt = Any()
    private fun ruf(was: String, mit: Map<String, Any?> = emptyMap(), sitz: String? = this.sitz, sek: Long = 40): Map<*, *> { val d = draht ?: throw BcFehler("Der Browser für Bandcamp ist zu"); val n = nr.incrementAndGet(); val f = CompletableFuture<Map<*, *>>(); offen[n] = f
        try { synchronized(schreibt) { d.sendText(AbText.wert(mapOf("id" to n.toDouble(), "method" to was, "params" to mit) + (if (sitz.isNullOrEmpty()) emptyMap() else mapOf("sessionId" to sitz))), true).get(10, TimeUnit.SECONDS) }; val a = f.get(sek, TimeUnit.SECONDS)
            return a["result"] as? Map<*, *> ?: throw BcFehler("Der Browser für Bandcamp antwortet nicht richtig") } catch (e: BcFehler) { throw e } catch (e: Exception) { throw e.cause as? BcFehler ?: BcFehler("Der Browser für Bandcamp antwortet nicht") } finally { offen.remove(n) } }
    private fun seiten() = (ruf("Target.getTargets", sitz = null)["targetInfos"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.filter { it["type"] == "page" && !(it["url"] as? String ?: "").startsWith("devtools") }.mapNotNull { it["targetId"] as? String }
    private fun anheften(t: String) { ziel = t; sitz = ruf("Target.attachToTarget", mapOf("targetId" to t, "flatten" to true), null)["sessionId"] as? String ?: throw BcFehler("Der Browser für Bandcamp antwortet nicht richtig") }
    /** Rechnet [js] in der Seite aus; null = ging nicht (etwa mitten im Seitenwechsel). */
    fun rechne(js: String, sek: Long = 60): Any? { val r = ruf("Runtime.evaluate", mapOf("expression" to js, "awaitPromise" to true, "returnByValue" to true), sek = sek); return if (r["exceptionDetails"] != null) null else (r["result"] as? Map<*, *>)?.get("value") }
    val adresse: String get() = try { rechne("location.href", 5) as? String ?: "" } catch (_: BcFehler) { "" }
    fun gehe(url: String): Boolean { val r = ruf("Page.navigate", mapOf("url" to url)); if (r["errorText"] != null) return false; for (i in 0 until 200) { if (try { rechne("document.readyState!='loading' && location.href!='about:blank'", 5) == true } catch (_: BcFehler) { if (!laeuft) throw BcFehler("Der Browser für Bandcamp ist zu"); false }) return true; Thread.sleep(100) }; return false }
    /** Rückt das Fenster aus dem Bild oder holt es zurück. Es bleibt ein ganz normales Fenster, nur eben nicht im Weg. */
    fun wegruecken(weg: Boolean, breit: Int = 460, hoch: Int = 560) { val id = ruf("Browser.getWindowForTarget")["windowId"] ?: return; fun setze(b: Map<String, Any?>) { ruf("Browser.setWindowBounds", mapOf("windowId" to id, "bounds" to b)) }; fun links() = ((ruf("Browser.getWindowBounds", mapOf("windowId" to id))["bounds"] as? Map<*, *>)?.get("left") as? Double) ?: 0.0
        setze(mapOf("windowState" to "normal")); if (!weg) { setze(mapOf("left" to 200.0, "top" to 140.0, "width" to breit.toDouble(), "height" to hoch.toDouble())); ruf("Page.bringToFront"); return }
        setze(mapOf("left" to -30000.0, "top" to 0.0)); if (links() > -10000) setze(mapOf("windowState" to "minimized")) }          // manche Systeme holen Fenster zurück ins Bild: dann eben verkleinert
    fun html(): String = rechne("document.documentElement.outerHTML") as? String ?: ""

    /** Anfrage aus der Seite heraus (gleiche Herkunft wie die offene Seite); null = kein Netz. */
    fun fetch(url: String, json: String?): Pair<Int, String>? { val o = if (json != null) "{method:'POST',credentials:'include',headers:{'Content-Type':'application/json'},body:${Json.text(json)}}" else "{credentials:'include'}"
        val t = rechne("fetch(${Json.text(url)},$o).then(r=>r.text().then(t=>r.status+'\\n'+t)).catch(()=>null)") as? String ?: return null; return Pair(t.substringBefore('\n').toIntOrNull() ?: 0, t.substringAfter('\n')) }
    /** Eine Seite eines anderen Bandcamp-Namens (name.bandcamp.com) holen, ohne sie mit allen Bildern zu öffnen. */
    fun ressource(url: String): Pair<Int, String>? { val rahmen = ((ruf("Page.getFrameTree")["frameTree"] as? Map<*, *>)?.get("frame") as? Map<*, *>)?.get("id") ?: return null
        val r = ruf("Network.loadNetworkResource", mapOf("frameId" to rahmen, "url" to url, "options" to mapOf("disableCache" to false, "includeCredentials" to true)), sek = 60)["resource"] as? Map<*, *> ?: return null; val code = (r["httpStatusCode"] as? Double)?.toInt() ?: 0; val h = r["stream"] as? String ?: return if (code > 0) Pair(code, "") else null
        val aus = java.io.ByteArrayOutputStream(); try { while (aus.size() < 12_000_000) { val x = ruf("IO.read", mapOf("handle" to h, "size" to 1_000_000.0)); val d = x["data"] as? String ?: ""; aus.write(if (x["base64Encoded"] == true) java.util.Base64.getDecoder().decode(d) else d.toByteArray()); if (x["eof"] == true) break } } finally { try { ruf("IO.close", mapOf("handle" to h)) } catch (_: BcFehler) { } }
        return Pair(code, aus.toString(Charsets.UTF_8)) }
}

/** Anfragen mit der Anmeldung des Nutzers. Der Browser läuft nur, solange etwas zu tun ist, und ein paar Minuten danach. */
object BcKontoNetz : BcNetz {
    private val profil = File(Ort.daten, "browser"); private val b = Browser(profil); private var ruhe: java.util.concurrent.ScheduledFuture<*>? = null
    private val RUHE = System.getProperty("mukke.browserruhe")?.toLong() ?: 180L
    val laeuft get() = b.laeuft
    @Volatile var meldetAn = false; private set
    @Synchronized private fun <T> mit(f: (Browser) -> T): T { if (meldetAn) throw BcFehler("Du meldest dich gerade bei Bandcamp an"); Bremse.pruefen(); ruhe?.cancel(false); try { if (!b.laeuft || b.sichtbar) { b.starten("${Bc.BASIS}/robots.txt"); if (!b.adresse.startsWith(Bc.BASIS)) { b.schliessen(); throw BcFehler("Kein Internet oder Bandcamp nicht erreichbar") } }; return f(b) } finally { ruhe = Ort.spaeter.schedule({ Ort.im { zu() } }, RUHE, TimeUnit.SECONDS) } }
    @Synchronized fun zu() { ruhe?.cancel(false); b.schliessen() }
    private fun hole(url: String, json: String?): String? { if (!bcErlaubt(url)) throw BcFehler("Diese Adresse öffnet Mukke nicht")
        return mit { b -> val a = (if (url.startsWith(Bc.BASIS + "/")) b.fetch(url, json) else b.ressource(url)) ?: return@mit null
            if (!istPruefung(a.second)) return@mit werten(a.first, a.second, url)
            // Bandcamps Vorprüfung läuft in einem Browser oft von allein durch; kommt danach noch etwas, ist der Mensch dran
            b.gehe(if (json == null) url else Bc.BASIS); var h = ""; for (i in 0 until 30) { Thread.sleep(500); h = try { b.html() } catch (_: BcFehler) { "" }; if (h.isNotEmpty() && !istPruefung(h)) break }; b.gehe("${Bc.BASIS}/robots.txt")
            if (h.isEmpty() || istPruefung(h)) { zu(); throw BcPruefung(url) }; if (json != null) b.fetch(url, json)?.let { werten(it.first, it.second, url) } else h } }
    override fun text(url: String): String? = if (url.contains("/statdownload/")) BcDirekt.text(url) else hole(url, null)
    override fun post(url: String, json: String) = hole(url, json)
    override fun datei(url: String, ziel: File, fortschritt: (Float) -> Unit) = BcDatei(false, "", "")

    /**
     * Sichtbares Fenster auf der echten Bandcamp-Seite. Mukke schaut nur auf die Adresse und fragt danach einmal „wer bin ich“; was im Fenster getippt
     * wird, liest es nicht. [fertig] bekommt das Konto oder null (Fenster zu, abgebrochen).
     */
    fun anmelden(start: String = "${Bc.BASIS}/login", pruefung: Boolean = false, abbruch: () -> Boolean, link: () -> String?): BcKonto? { synchronized(this) { if (meldetAn) return null; meldetAn = true; ruhe?.cancel(false); try { b.starten(start, java.awt.Dimension(520, 780)) } catch (e: Exception) { meldetAn = false; throw e } }; val bc = Bandcamp(object : BcNetz { override fun text(url: String) = b.fetch(url, null)?.second; override fun post(url: String, json: String): String? = null; override fun datei(url: String, ziel: File, fortschritt: (Float) -> Unit) = BcDatei(false, "", "") }, Bc.BASIS)
        var zuletzt = ""; var wann = 0L
        try { while (b.laeuft && !abbruch()) { Thread.sleep(700); link()?.let { if (bcErlaubt(it)) b.gehe(it) }; val a = b.adresse; if (a.isEmpty()) continue; val j = System.currentTimeMillis(); if (a == zuletzt && j - wann < 8000) continue; zuletzt = a; wann = j
                if (!a.startsWith(Bc.BASIS + "/") || !pruefung && a.startsWith("${Bc.BASIS}/login")) continue
                val k = try { bc.konto() } catch (_: BcFehler) { null } ?: continue; return k }; return null } finally { zu(); meldetAn = false } }
    /** Vergisst die Anmeldung: Das ganze Profil verschwindet. */
    @Synchronized fun abmelden() { zu(); for (i in 0 until 10) { if (!profil.exists() || profil.deleteRecursively()) return; Thread.sleep(300) } }
}

/**
 * Reinhören in Bandcamps eigenem Player. Er läuft im Hintergrund und wird in Mukke bedient (Karte im Spieler). Mukke holt den Ton nie selbst ab:
 * Bandcamps Regeln verbieten das automatische Abholen von Musik. Auf Anlagen kommt er über das Streamen des Browsers (Google Cast), wie von Hand.
 * Spielt nie zugleich mit Mukke.
 */
object BcHoeren : FremdSpieler { private val b = Browser(File(Ort.daten, "browser-hoeren")); private val eil = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mukke-hoeren").apply { isDaemon = true } }
    override val marke = "Bandcamp"; @Volatile override var stand = ScHoeren.Stand(); private set
    val offen get() = stand.offen; val laeuft get() = b.laeuft; @Volatile var album: BcNeu? = null; private set
    private var uhr: java.util.concurrent.ScheduledFuture<*>? = null; private var seit = 0L; private var geklickt = 0; @Volatile private var ruheBis = 0L; private var stelle = -1; private var zahl = 0
    /** Anlagen, die der Browser im WLAN sieht. */
    @Volatile var anlagen: List<String> = emptyList(); private set
    /** Dorthin streamt der Browser gerade, leer = dieser PC. */
    @Volatile var spieltAuf = ""; private set
    fun adresse(n: BcNeu) = "${Bc.BASIS}/EmbeddedPlayer/${n.id.substringBefore('-')}=${n.id.substringAfter('-')}/size=large/bgcol=0b0a08/linkcol=c9a961/tracklist=true/artwork=large/"
    /** Welches Lied dran ist, sagt die Titelliste des Players; Zeit und Pause sein Abspieler. */
    private const val LISTE = "var a=document.querySelector('audio'),L=[].slice.call(document.querySelectorAll('li')).filter(function(x){return x.querySelector('a')}),i=L.findIndex(function(x){return /current|playing/i.test(x.className)});"
    private const val FRAGE = "(function(){${LISTE}var x=i>=0?L[i].querySelector('a'):null;return JSON.stringify({a:!!(a&&(a.currentSrc||a.src)),p:!!a&&!a.paused&&!a.ended,m:a?a.currentTime*1000:0,d:a&&isFinite(a.duration)?a.duration*1000:0,f:!!(a&&a.error),i:i,n:L.length,t:x?(x.innerText||x.textContent).trim():'',w:/not available|nicht verf/i.test(document.body.innerText.slice(0,200)),h:!document.querySelector('#player,audio,#big_play_button,li a')&&/characters|human|captcha|challenge|robot/i.test(document.title+' '+document.body.innerText.slice(0,400))})})()"
    private const val START = "(function(){${LISTE}var k=document.querySelector('#big_play_button')||document.querySelector('#play');var z=k||(L.length?L[0].querySelector('a'):null);if(z)z.click();return !!z})()"
    private const val ERSTES = "(function(){${LISTE}if(L.length)L[0].querySelector('a').click();else if(a)a.play()})()"

    /** Oberflächen-Faden. [sonst] = kein Browser zum Steuern da: dann Bandcamps Seite im üblichen Browser. */
    fun los(n: BcNeu, sonst: () -> Unit) { Spieler.pause(); ScHoeren.still(); NextoryTon.still(); Fremd.vorn = this; album = n; ruheBis = 0; stand = ScHoeren.Stand(offen = true, titel = n.titel, von = n.kuenstler, folge = n.id.startsWith("album"), cover = n.cover); val hin = spieltAuf.ifEmpty { Anlage.box?.name ?: "" }
        eil.execute { try { if (!b.laeuft) { spieltAuf = ""; anlagen = emptyList(); b.starten("data:text/html,<title>Bandcamp</title>", java.awt.Dimension(420, 760), listOf("--autoplay-policy=no-user-gesture-required", "--window-position=-30000,0", "--disable-background-timer-throttling", "--disable-backgrounding-occluded-windows", "--disable-renderer-backgrounding")); try { b.wegruecken(true) } catch (_: BcFehler) { }; Ort.oben { try { Start.fenster.toFront() } catch (_: Exception) { } }
                    b.lauscher = { was, p -> if (was == "Cast.sinksUpdated") anlagen = (p["sinks"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.get("name") as? String }.distinct() }; try { b.befehl("Cast.enable") } catch (e: BcFehler) { Ort.echo("Browser kann nicht streamen") } }
                b.gehe(adresse(n)); seit = System.currentTimeMillis(); geklickt = 0; stelle = -1; zahl = 0; Ort.echo("Reinhören ${n.id}"); if (uhr == null) uhr = eil.scheduleWithFixedDelay({ fragen() }, 200, 500, java.util.concurrent.TimeUnit.MILLISECONDS)
                // Mukke spielt gerade auf einer Anlage: Dort soll auch das Reinhören hin, wenn der Browser sie kennt
                if (hin.isNotEmpty() && spieltAuf != hin) { for (i in 1..30) { if (gleich(hin) != null) break; Thread.sleep(100) }; gleich(hin)?.let { streamen(it) } } } catch (e: BcFehler) { stand = ScHoeren.Stand(); Ort.oben(sonst) } } }
    private fun gleich(n: String) = anlagen.firstOrNull { it.equals(n, true) }
    private fun fragen() { if (!b.laeuft) { ende(); return }; if (!stand.offen) return; val m = try { Json.lesen(b.rechne(FRAGE, 5) as? String ?: return) as Map<*, *> } catch (_: Exception) { return }; val alt = stand; if (!alt.offen) return; val j = System.currentTimeMillis()
        val da = m["a"] == true; val laeuft = m["p"] == true; val an = laeuft && j > ruheBis;  val ms = (m["m"] as? Double ?: 0.0).toLong(); stelle = (m["i"] as? Double ?: -1.0).toInt(); zahl = (m["n"] as? Double ?: 0.0).toInt()
        if (!laeuft && (!alt.bereit || alt.fehler.startsWith("Bandcamp fragt")) && m["h"] != true && ruheBis == 0L && geklickt < 3 && j - seit > 300 + geklickt * 2500) { geklickt++; try { b.rechne(if (geklickt == 1) START else ERSTES, 5) } catch (_: BcFehler) { } }          // der Player fängt nicht von allein an
        // Bandcamp fragt, ob ein Mensch davorsitzt: Das beantwortet nur er selbst, im sichtbaren Fenster
        val mensch = m["h"] == true; if (mensch && j - seit > 15_000) { seit = j - 5000; geklickt = 0 }
        val f = if (mensch) "Bandcamp fragt, ob du ein Mensch bist: ⋮ › Fenster zeigen" else if (m["w"] == true || !alt.bereit && !laeuft && geklickt >= 3 && j - seit > 11_000) "Bandcamp gibt das nicht zum Reinhören frei" else if (m["f"] == true) "Das Lied lässt sich gerade nicht abspielen" else ""
        val t = (m["t"] as? String).orEmpty().replace(Regex("^\\d+\\.\\s*"), "").ifEmpty { alt.titel }; stand = alt.copy(bereit = alt.bereit || laeuft || f.isNotEmpty(), spielt = an, titel = t, ms = ms, dauer = (m["d"] as? Double ?: 0.0).toLong(), fehler = f, folge = zahl > 1)
        if (da) js("a.volume=${laut / 100.0}"); if (an && !alt.spielt) { Ort.echo("Bandcamp spielt $t"); Ort.oben { if (Spieler.spielt) Spieler.pause() } } }
    private fun js(s: String) { try { if (b.laeuft) b.rechne("(function(){$LISTE$s})()", 5) } catch (_: BcFehler) { } }
    private fun tun(s: String) { if (stand.offen) eil.execute { js(s) } }
    @Volatile private var laut = Einst.zahl("laut", 100)
    fun lautSetzen(n: Int) { laut = n; tun("if(a)a.volume=${n / 100.0}") }
    override fun umschalten() { if (stand.spielt) { ruheBis = System.currentTimeMillis() + 1200; stand = stand.copy(spielt = false); tun("if(a)a.pause()") } else { ruheBis = 0; Spieler.pause(); ScHoeren.still(); NextoryTon.still(); tun("if(a)a.play()") } }
    private fun gehe(um: Int) { ruheBis = 0; Spieler.pause(); tun("var z=L[Math.max(0,i)+($um)];if(z)z.querySelector('a').click()") }
    override fun weiter() = gehe(1); override fun zurueck() { if (stand.ms > 4000 || stelle <= 0) springe(0) else gehe(-1) }
    override fun springe(ms: Long) = tun("if(a)a.currentTime=${ms / 1000.0}")
    override fun fenster(zeigen: Boolean) { stand = stand.copy(zu = !zeigen); eil.execute { try { if (b.laeuft) b.wegruecken(!zeigen, 420, 760) } catch (_: BcFehler) { } } }
    /** Mukke spielt los: anhalten, die Karte bleibt. Wird im Takt gerufen und kostet nichts, solange nichts läuft. */
    fun still() { val s = stand; if (!s.offen) return; if (!s.bereit) { aus(); return }; if (s.spielt) { ruheBis = System.currentTimeMillis() + 2000; stand = s.copy(spielt = false); tun("if(a)a.pause()") }; if (spieltAuf.isNotEmpty()) { val war = spieltAuf; spieltAuf = ""; eil.execute { loslassen(war); Ort.oben { if (Spieler.spielt) Anlage.neuAnsetzen() } } } }

    // ---- Anlagen: das eingebaute Streamen des Browsers ----
    private fun loslassen(n: String) { try { if (b.laeuft) b.befehl("Cast.stopCasting", mapOf("sinkName" to n)) } catch (_: BcFehler) { } }
    private fun streamen(n: String) { try { if (spieltAuf.isNotEmpty()) loslassen(spieltAuf); b.befehl("Cast.startTabMirroring", mapOf("sinkName" to n)); spieltAuf = n; Ort.echo("Bandcamp streamt auf $n"); Ort.oben { Start.fenster.hinweis("Bandcamp spielt auf „$n“") } } catch (e: BcFehler) { spieltAuf = ""; Ort.echo("Streamen auf $n: ${e.message}"); Ort.oben { Start.fenster.hinweis("„$n“ nimmt den Ton vom Browser nicht an") } } }
    /** Auf eine Anlage oder mit "" zurück auf diesen PC. */
    fun auf(n: String) { eil.execute { if (n.isNotEmpty()) streamen(n) else if (spieltAuf.isNotEmpty()) { loslassen(spieltAuf); spieltAuf = "" } } }

    /** Für den Selbsttest: So ist der Player gebaut. */
    fun bau() = try { b.rechne("[].slice.call(document.querySelectorAll('[id*=play],[class*=play],li')).slice(0,14).map(function(x){return x.tagName+'#'+x.id+'.'+x.className}).join(' ')", 5) } catch (_: Exception) { null }
    private fun ende() { uhr?.cancel(false); uhr = null; stand = ScHoeren.Stand(); spieltAuf = ""; anlagen = emptyList() }
    override fun aus() { if (!stand.offen && !b.laeuft) return; stand = stand.copy(offen = false, spielt = false); val war = spieltAuf; eil.execute { if (war.isNotEmpty()) { loslassen(war); if (Spieler.spielt) Ort.oben { Anlage.neuAnsetzen() } }; b.lauscher = null; b.schliessen(); ende() } }
}
