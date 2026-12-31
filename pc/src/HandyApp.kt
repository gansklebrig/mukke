package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.awt.*
import java.io.File
import java.security.MessageDigest
import javax.swing.*

/**
 * Nextory vom Handy in einem eigenen Fenster am PC, Ton inbegriffen. Dafür sorgt scrcpy (frei, Apache-Lizenz, spricht über Androids eigene Schnittstelle).
 * Es läuft immer die echte App mit dem Konto auf dem Handy: Mukke liest weder Bücher noch Zugang und umgeht keinen Kopierschutz.
 */
object HandyApp {
    const val PAKET = "com.gtl.nextory"; private const val FASSUNG = "v4.1"; private const val PRUEFSUMME = "5b12172b3264b2889f4583ee64752ce832e29bc8b1089dca81093459697165db"
    private val ordner = File(Ort.daten, "scrcpy-$FASSUNG"); private fun datei(n: String) = File(System.getProperty("mukke.scrcpy")?.let { File(it) } ?: ordner, if (Ort.windows) "$n.exe" else n)
    val da get() = datei("scrcpy").isFile && datei("adb").isFile
    @Volatile private var geraet: Geraet? = null; private var amEnde: (String) -> Unit = { }; @Volatile private var fenster: Process? = null; val offen get() = fenster?.isAlive == true

    /** Ein Gerät, wie `adb devices` es meldet. */
    class Geraet(val nr: String, val stand: String) { val bereit get() = stand == "device"; val funk get() = ':' in nr || "._tcp" in nr }
    fun geraete(text: String): List<Geraet> = text.lines().filter { '\t' in it && !it.startsWith("*") }.map { Geraet(it.substringBefore('\t').trim(), it.substringAfter('\t').trim().substringBefore(' ')) }.filter { !it.nr.startsWith("emulator-") }
    /** Welches genommen wird: bereite zuerst, Kabel vor Funk. */
    fun wahl(l: List<Geraet>) = l.sortedWith(compareBy({ !it.bereit }, { it.funk })).firstOrNull()

    /** Einmal holen, nur genau diese geprüfte Fassung (Hintergrund). */
    fun holen(stand: (Float) -> Unit) { if (da) return; for (o in Ort.daten.listFiles().orEmpty()) if (o.name.startsWith("scrcpy-") && o != ordner) o.deleteRecursively()
        val z = File(Ort.daten, "scrcpy.zip.teil"); if (!Netz.laden(Adresse("https://github.com/Genymobile/scrcpy/releases/download/$FASSUNG/scrcpy-win64-$FASSUNG.zip"), z) { n, von -> if (von > 0) stand(n / von.toFloat()) }) throw QuellFehler("Der Download brach ab")
        val s = z.inputStream().use { e -> val d = MessageDigest.getInstance("SHA-256"); val p = ByteArray(65536); while (true) { val n = e.read(p); if (n < 0) break; d.update(p, 0, n) }; d.digest().joinToString("") { "%02x".format(it) } }; if (s != PRUEFSUMME) { z.delete(); throw QuellFehler("Der Download ist beschädigt. Bitte noch einmal versuchen") }
        val t = File(Ort.daten, "scrcpy-neu"); t.deleteRecursively(); t.mkdirs(); java.util.zip.ZipFile(z).use { q -> for (e in q.entries()) if (!e.isDirectory) { val f = File(t, e.name.substringAfterLast('/')); q.getInputStream(e).use { i -> f.outputStream().use { i.copyTo(it) } } } }; ordner.deleteRecursively(); if (!t.renameTo(ordner)) throw QuellFehler("scrcpy ließ sich nicht ablegen"); z.delete() }

    /** Eigener Anschluss, damit andere Programme mit adb ungestört bleiben. */
    private fun los(vararg b: String): ProcessBuilder = ProcessBuilder(*b).apply { environment()["ANDROID_ADB_SERVER_PORT"] = "5047"; environment()["ADB"] = datei("adb").path; directory(datei("adb").parentFile); redirectErrorStream(true) }
    private fun adb(vararg b: String, sek: Long = 12): String { val p = los(datei("adb").path, *b).start(); p.outputStream.close(); val w = Ort.spaeter.schedule({ p.destroyForcibly() }, sek, java.util.concurrent.TimeUnit.SECONDS); val t = p.inputStream.readBytes().toString(Charsets.UTF_8); p.waitFor(); w.cancel(false); return t }
    fun fassung(): String = los(datei("scrcpy").path, "--version").start().let { p -> p.outputStream.close(); val t = p.inputStream.readBytes().toString(Charsets.UTF_8); p.waitFor(); t.lines().first { it.startsWith("scrcpy") } }
    fun suchen(): Geraet? { val l = geraete(adb("devices")); if (l.none { it.bereit }) Einst.text("handyFunk").let { if (it.isNotEmpty()) { adb("connect", it, sek = 4); return wahl(geraete(adb("devices"))) } }; return wahl(l) }
    fun hatNextory(g: Geraet) = "package:" in adb("-s", g.nr, "shell", "pm", "path", PAKET)
    /** Ab jetzt auch ohne Kabel, bis das Handy neu startet. */
    fun ohneKabel(g: Geraet): Boolean { val ip = Regex("wlan\\d .*?src (\\d+\\.\\d+\\.\\d+\\.\\d+)").find(adb("-s", g.nr, "shell", "ip", "route"))?.groupValues?.get(1) ?: return false; adb("-s", g.nr, "tcpip", "5555"); Thread.sleep(1500); val o = "$ip:5555"; val ok = "connected to" in adb("connect", o, sek = 8); if (ok) Einst.setzen("handyFunk", o); return ok }
    fun beenden() { fenster?.destroy(); fenster = null; if (da) try { los(datei("adb").path, "kill-server").start() } catch (_: Exception) { } }
    /** Öffnet das Fenster; [ende] bekommt einen Fehlertext oder "" (Oberflächen-Faden). */
    /** scrcpy leitet den ganzen Handy-Ton um, nicht nur Nextory: Alles andere am Handy verstummt dann. Darum abschaltbar. */
    val tonHier get() = !Einst.an("nextoryTonHandy", false)
    /** Ein Befehl in der Schale des Handys. */
    fun schale(b: String): String = adb("-s", (geraet ?: throw QuellFehler("Kein Handy")).nr, "shell", b, sek = 6)
    /** Nur noch der Ton, ohne Bild, oder wieder mit Fenster. Das alte endet erst, wenn das neue läuft. */
    fun umschalten(nurTon: Boolean) { val alt = fenster ?: return; starten(geraet ?: return, nurTon); Thread.sleep(1500); alt.destroy() }
    fun zeigen(g: Geraet, ende: (String) -> Unit) { if (offen) return; geraet = g; amEnde = ende; starten(g, false) }
    private fun starten(g: Geraet, nurTon: Boolean) { val ende = amEnde; val p = los(datei("scrcpy").path, "-s", g.nr, *(if (nurTon) arrayOf("--no-video", "--no-window") else arrayOf("--new-display=1080x1920/400", "--no-vd-system-decorations", "--no-vd-destroy-content", "--start-app=$PAKET", "--window-title=Nextory")), *(if (tonHier) arrayOf("--audio-bit-rate=192K") else arrayOf("--no-audio")), "--stay-awake").start(); p.outputStream.close(); fenster = p; val ab = System.currentTimeMillis()
        Thread({ val t = p.inputStream.readBytes().toString(Charsets.UTF_8); p.waitFor(); if (fenster !== p) return@Thread; val lief = NextoryTon.stand.spielt; if (lief) try { schale("cmd media_session dispatch pause") } catch (_: Exception) { }; fenster = null; val kurz = System.currentTimeMillis() - ab < 6000; if (p.exitValue() != 0) Ort.echo("scrcpy ${p.exitValue()}: ${t.takeLast(600)}"); Ort.im { beenden() }; Ort.oben { ende(if (p.exitValue() != 0 && kurz) (t.lines().lastOrNull { it.startsWith("ERROR") }?.substringAfter("ERROR: ") ?: "Das Fenster ging gleich wieder zu") else "") } }, "mukke-handy").apply { isDaemon = true; start() } }
}

/** Nextory gibt es nicht für Windows. Zwei Wege: die App vom eigenen Handy im Fenster, oder ein Android-Emulator (z. B. GameLoop). */
object Nextory {
    fun oeffnen(f: Fenster) { if (HandyApp.offen) { f.hinweis("Nextory ist schon offen"); return }; if (Einst.text("nextoryArt") == "programm") programm(f) else handy(f) }
    fun wahl(f: Fenster) = menue((if (HandyApp.tonHier) "Ton am Handy lassen (Musik dort läuft weiter)" else "Ton zum PC holen") to { val n = HandyApp.tonHier; Einst.setzen("nextoryTonHandy", n); f.hinweis((if (n) "Nextory klingt ab jetzt am Handy, Musik dort läuft beim Öffnen weiter" else "Nextory klingt ab jetzt am PC") + if (HandyApp.offen) ". Gilt nach erneutem Öffnen" else "") }, "-" to null,
        "Vom Handy, in einem Fenster am PC" to { Einst.setzen("nextoryArt", "handy"); oeffnen(f) }, "Aus GameLoop oder einem anderen Programm" to { Einst.setzen("nextoryArt", "programm"); Einst.setzen("nextory", ""); oeffnen(f) })
    private const val ANLEITUNG = "Nextory läuft auf deinem Handy und erscheint hier in einem Fenster, mit Ton am PC. Einmal einrichten:\n\n1. Handy: Einstellungen › Über das Telefon, dort siebenmal auf „Build-Nummer“ tippen.\n2. Handy: Einstellungen › System › Entwickleroptionen, „USB-Debugging“ einschalten.\n3. Handy mit einem USB-Kabel an den PC stecken.\n4. Am Handy die Frage „USB-Debugging zulassen?“ bestätigen.\n\nSobald das Handy da ist, geht es hier von allein weiter."
    private fun handy(f: Fenster) { val st = text("Sucht dein Handy …", Schrift.mittel(14), C.GOLD).apply { alignmentX = 0f }; val balken = Balken().apply { isVisible = false; alignmentX = 0f; preferredSize = Dimension(420, 6); maximumSize = preferredSize }; val inhalt = spalte(absatz(ANLEITUNG, C.TEXT, 420), st, balken, luecke = 12); var zu = false; var fertig = false
        fun sagen(s: String) = Ort.oben { st.text = s }
        fun schliessen() { fertig = true; Ort.oben { SwingUtilities.getWindowAncestor(inhalt)?.dispose() } }
        // erst still nachsehen: Ist das Handy schon da, braucht es gar kein Blatt
        Ort.im { try { if (HandyApp.da) { val g = HandyApp.suchen(); if (g?.bereit == true && HandyApp.hatNextory(g)) { fertig = true; Ort.oben { starten(f, g) }; return@im } } } catch (e: Exception) { Ort.echo("Handy: $e") }
            Ort.oben { Thread({ try { if (!HandyApp.da) { sagen("Holt das Hilfsprogramm scrcpy (einmalig, 12 MB) …"); Ort.oben { balken.isVisible = true }; HandyApp.holen { a -> Ort.oben { balken.anteil = a } }; Ort.oben { balken.isVisible = false } }
                while (!zu && !fertig) { val g = HandyApp.suchen(); if (g == null) sagen("Noch kein Handy gefunden") else if (g.stand == "unauthorized") sagen("Gefunden. Bitte am Handy „Zulassen“ tippen") else if (!g.bereit) sagen("Handy gefunden, antwortet noch nicht") else if (!HandyApp.hatNextory(g)) sagen("Auf dem Handy fehlt Nextory. Bitte dort installieren und anmelden") else { schliessen(); Ort.oben { starten(f, g) }; break }; Thread.sleep(1500) }
                if (zu && !fertig) HandyApp.beenden() } catch (e: Exception) { sagen(e.message ?: "Das ging nicht") } }, "mukke-handysuche").apply { isDaemon = true; start() }
                dialog(f, "Nextory vom Handy", inhalt, "Schließen" to { true }, "Lieber GameLoop" to { SwingUtilities.invokeLater { Einst.setzen("nextoryArt", "programm"); programm(f) }; true }); zu = true } } }
    private fun starten(f: Fenster, g: HandyApp.Geraet) { if (HandyApp.tonHier && Spieler.spielt) Spieler.pause(); f.hinweis("Nextory öffnet sich gleich"); HandyApp.zeigen(g) { if (it.isNotEmpty()) f.hinweis("Nextory: $it") }; NextoryTon.an()
        if (!g.funk && !Einst.an("funkGefragt", false)) { Einst.setzen("funkGefragt", true); Timer(6000) { dialog(f, "Nächstes Mal ohne Kabel?", absatz("Mukke kann sich das Handy im WLAN merken. Das gilt, bis das Handy neu startet; dann einmal kurz anstecken.\n\nMach das nur in deinem eigenen WLAN. Neue Computer muss das Handy weiterhin erst zulassen.", C.TEXT, 400), "Nein" to { true }, "Ohne Kabel" to { Ort.im { val ok = try { HandyApp.ohneKabel(g) } catch (_: Exception) { false }; Ort.oben { f.hinweis(if (ok) "Gemerkt. Das Kabel darf beim nächsten Mal weg" else "Das ging nicht. Ist das Handy im selben WLAN?") } }; true }) }.apply { isRepeats = false; start() } } }

    // ---- GameLoop und andere Programme ----
    private fun suchen(): File? { val o = listOfNotNull(File(System.getProperty("user.home"), "Desktop"), File(System.getProperty("user.home"), "OneDrive/Desktop"), System.getenv("PUBLIC")?.let { File(it, "Desktop") }, System.getenv("APPDATA")?.let { File(it, "Microsoft/Windows/Start Menu/Programs") }, System.getenv("ProgramData")?.let { File(it, "Microsoft/Windows/Start Menu/Programs") })
        val l = o.flatMap { d -> d.walkTopDown().maxDepth(3).onFail { _, _ -> }.filter { it.isFile && it.extension.lowercase() in setOf("lnk", "url") }.toList() }; return l.firstOrNull { it.name.contains("nextory", true) } ?: l.firstOrNull { it.name.contains("gameloop", true) && !it.name.contains("uninstall", true) } }
    private fun programm(f: Fenster) { Ort.im { val z = File(Einst.text("nextory")).takeIf { it.isFile } ?: suchen(); Ort.oben { if (z == null) fragen(f) else oeffnen(f, z) } } }
    private fun oeffnen(f: Fenster, z: File) { try { if (Spieler.spielt) Spieler.pause(); Desktop.getDesktop().open(z); f.hinweis("${z.nameWithoutExtension} wird gestartet") } catch (_: Exception) { Einst.setzen("nextory", ""); f.hinweis("${z.nameWithoutExtension} ließ sich nicht starten") } }
    private fun fragen(f: Fenster) = dialog(f, "Nextory mit GameLoop", absatz("GameLoop ist ein Android-Emulator: dort nach Nextory suchen, installieren und anmelden.\n\nLiegt danach eine Verknüpfung auf dem Desktop, findet Mukke sie von allein. Sonst wählst du sie hier aus.", C.TEXT, 420), "Schließen" to { true }, "GameLoop-Seite" to { f.oeffnen("https://www.gameloop.com/game/books-reference/nextory-audiobooks-&-e-books-on-pc"); true },
        "Verknüpfung wählen" to { val c = waehler(); c.currentDirectory = File(System.getProperty("user.home"), "Desktop"); c.dialogTitle = "Nextory oder GameLoop wählen"; if (c.showOpenDialog(f) == JFileChooser.APPROVE_OPTION) { val z = c.selectedFile; if (z.extension.lowercase() in setOf("lnk", "url", "exe")) { Einst.setzen("nextory", z.path); oeffnen(f, z); true } else { f.hinweis("Das ist keine Verknüpfung"); false } } else false })
}
