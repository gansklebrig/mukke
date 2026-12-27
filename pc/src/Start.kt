package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.awt.*
import java.awt.geom.*
import java.io.File
import java.net.URI
import java.security.MessageDigest

/** Holt neue Fassungen als kleine Programmdatei. Gestartet wird sie beim nächsten Mal von [Start.main]; ein neues Installieren ist nicht nötig. */
object Update {
    private val ORT = System.getProperty("mukke.update") ?: "https://github.com/gansklebrig/mukke/releases/latest/download/"          // andere Adresse nur im Selbsttest
    val ordner = File(Ort.daten, "programm").apply { mkdirs() }
    private fun summe(f: File): String { val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { e -> val b = ByteArray(65536); while (true) { val n = e.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) } }
    /** Neueste vollständig geladene und unversehrte Fassung, die jünger ist als [als]. Ältere und kaputte verschwinden. */
    fun bereit(als: Int): File? { val l = ordner.listFiles()?.mapNotNull { f -> Regex("mukke-(\\d+)-([0-9a-f]{64})\\.jar").matchEntire(f.name)?.let { Triple(it.groupValues[1].toInt(), it.groupValues[2], f) } }?.sortedByDescending { it.first } ?: return null; val gut = l.firstOrNull { it.first > als && summe(it.third) == it.second }; for (x in l) if (x !== gut) x.third.delete(); return gut?.third }
    fun suchen(vonHand: Boolean): String { try { val a = Netz.ruf(ORT + "version-pc.json").let { if (it.code in 300..399) null else it } ?: return "Gerade nicht erreichbar"; val t = if (a.code == 200) a.text else return if (vonHand) "Gerade nicht erreichbar (${a.code})" else ""
            val m = Json.lesen(t) as Map<*, *>; val nr = (m["versionCode"] as Double).toInt(); val soll = m["sha256"] as String; if (nr <= Start.NUMMER || !Regex("[0-9a-f]{64}").matches(soll)) return "Mukke ist aktuell"; val fertig = File(ordner, "mukke-$nr-$soll.jar"); if (fertig.isFile) return "Version ${m["versionName"]} ist geladen und gilt ab dem nächsten Start"
            val teil = File(ordner, "$soll.teil"); ordner.listFiles()?.filter { it.name.endsWith(".teil") && it != teil }?.forEach { it.delete() }          // abgebrochene Downloads anderer Fassungen
            laden(ORT + "Mukke-PC.jar", teil); if (summe(teil) != soll) { teil.delete(); return "Der Download war beschädigt, nächster Versuch später" }; if (!teil.renameTo(fertig)) return "Konnte die neue Fassung nicht ablegen"; Ort.echo("Update $nr geladen"); return "Version ${m["versionName"]} ist geladen und gilt ab dem nächsten Start"
        } catch (e: Exception) { return if (vonHand) "Ging nicht: ${e.message}" else "" } }
    /** Setzt einen abgebrochenen Download fort. */
    private fun laden(url: String, ziel: File) { val da = ziel.length(); val c = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build(); val b = java.net.http.HttpRequest.newBuilder(URI(url)).header("User-Agent", Netz.AGENT); if (da > 0) b.header("Range", "bytes=$da-"); val a = c.send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofInputStream()); a.body().use { e -> when (a.statusCode()) { 206 -> java.io.FileOutputStream(ziel, true).use { e.copyTo(it) }; 200 -> ziel.outputStream().use { e.copyTo(it) }; 416 -> { }; else -> throw QuellFehler("Antwort ${a.statusCode()}") } } }
}

object Start {
    val VERSION: String; val NUMMER: Int
    init { val p = java.util.Properties(); Start::class.java.getResourceAsStream("/fassung.properties")?.use { p.load(it) }; VERSION = p.getProperty("name", "Entwicklung"); NUMMER = p.getProperty("nummer", "0").toInt() }
    lateinit var fenster: Fenster; private var riegel: java.nio.channels.FileLock? = null

    @JvmStatic fun main(a: Array<String>) {
        System.getProperty("mukke.pruefung")?.let { File(it).mkdirs(); System.setOut(java.io.PrintStream(java.io.FileOutputStream(File(it, "protokoll.txt"), true), true, "UTF-8")); System.setErr(System.out) }          // das installierte Programm hat kein Textfenster
        // Liegt eine neuere Fassung bereit, übernimmt sie – die installierte bleibt als Rückhalt
        if ("--neu" !in a) Update.bereit(NUMMER)?.let { f -> try { val l = java.net.URLClassLoader(arrayOf(f.toURI().toURL()), ClassLoader.getPlatformClassLoader()); l.loadClass("de.gansklebrig.mukke.pc.Start").getMethod("main", Array<String>::class.java).invoke(null, a + "--neu"); return } catch (e: Throwable) { e.printStackTrace(); f.delete() } }
        // Nur einmal: Ein zweiter Start holt das offene Fenster nach vorn
        val sperre = java.nio.channels.FileChannel.open(File(Ort.daten, "laeuft").toPath(), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE); riegel = try { sperre.tryLock() } catch (_: Exception) { null }; val ruf = File(Ort.daten, "ruf"); if (riegel == null) { ruf.writeText("x"); return }
        System.setProperty("sun.java2d.uiScale.enabled", "true"); System.setProperty("sun.awt.noerasebackground", "true"); System.setProperty("awt.useSystemAAFontSettings", "on"); System.setProperty("swing.aatext", "true"); Bib.laden()
        java.awt.EventQueue.invokeLater { javax.swing.UIManager.put("ToolTip.background", C.FLAECHE2); javax.swing.UIManager.put("ToolTip.foreground", C.TEXT); javax.swing.UIManager.put("ToolTip.border", javax.swing.BorderFactory.createCompoundBorder(javax.swing.BorderFactory.createLineBorder(C.LINIE), javax.swing.BorderFactory.createEmptyBorder(5, 8, 5, 8))); for (k in listOf("MenuItem", "Menu")) { javax.swing.UIManager.put("$k.selectionBackground", C.FLAECHE2); javax.swing.UIManager.put("$k.selectionForeground", C.GOLD) }; javax.swing.UIManager.put("ToolTip.font", Schrift.n(12))
            Spieler.beginnen(); fenster = Fenster(); fenster.isVisible = true; if (Einst.ordner.isEmpty()) { val m = File(System.getProperty("user.home"), "Music"); if (m.isDirectory && !Einst.an("gefragt", false)) { Einst.ordner = listOf(m.path); Einst.setzen("gefragt", true) } }; Bib.einlesen(); Abgleichen.anstossen(1500); Ansehen.anstossen() }
        Ort.spaeter.scheduleWithFixedDelay({ if (ruf.isFile) { ruf.delete(); Ort.oben { fenster.extendedState = fenster.extendedState and Frame.ICONIFIED.inv(); fenster.toFront(); fenster.requestFocus() } } }, 1, 1, java.util.concurrent.TimeUnit.SECONDS)
        if (NUMMER > 0) Ort.spaeter.scheduleWithFixedDelay({ if (Einst.an("updateAuto", true)) { val s = Update.suchen(false); if (s.contains("geladen")) Ort.oben { fenster.hinweis(s) } } }, 8, 6 * 3600, java.util.concurrent.TimeUnit.SECONDS)
        if (System.getProperty("mukke.pruefung") != null) Pruefung.los()
    }
    fun ende() { try { val f = fenster; if (f.extendedState and Frame.MAXIMIZED_BOTH == 0) { Einst.setzen("breite", f.width); Einst.setzen("hoehe", f.height) }; Einst.setzen("gross", f.extendedState and Frame.MAXIMIZED_BOTH != 0); Spieler.sichern(); Bib.sofortSichern() } catch (e: Exception) { e.printStackTrace() }
        fenster.isVisible = false; val t = Thread { Abgleichen.lauf(); System.exit(0) }.apply { isDaemon = true; start() }; Thread { t.join(6000); Runtime.getRuntime().halt(0) }.start() }
    /** Das Zeichen der App, gezeichnet statt mitgeliefert. */
    fun symbol(k: Int): java.awt.image.BufferedImage { val b = java.awt.image.BufferedImage(k, k, java.awt.image.BufferedImage.TYPE_INT_ARGB); val g = b.graphics.fein(); g.scale(k / 72.0, k / 72.0); g.translate(-18, -18); val kreis = { r: Double -> Ellipse2D.Double(54 - r, 54 - r, 2 * r, 2 * r) }; g.color = C.GRUND; g.fill(kreis(35.5)); g.color = Color(0x1B160E); g.fill(kreis(29.0)); g.color = C.GOLD; g.stroke = BasicStroke(if (k < 40) 2.6f else 1.6f); g.draw(kreis(31.0)); if (k >= 40) { g.color = Color(0x55C9A961, true); g.stroke = BasicStroke(0.9f); for (r in listOf(26.0, 22.0, 18.0)) g.draw(kreis(r)) }; g.color = C.GOLD; g.fill(kreis(13.0)); g.color = C.GRUND; g.stroke = BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g.draw(Zeichen.lesen("M48.6,58.6V50l5.4,5.6L59.4,50v8.6")); g.dispose(); return b }
}

/** Selbsttest: bedient das echte Fenster und schreibt Bilder. Läuft nur mit -Dmukke.pruefung=Ordner. */
object Pruefung { private val aus = File(System.getProperty("mukke.pruefung") ?: "."); private var gut = 0; private var schlecht = 0
    private fun <T> auf(f: () -> T): T { var r: T? = null; javax.swing.SwingUtilities.invokeAndWait { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun pruefe(n: String, ok: Boolean, i: Any? = "") { if (ok) gut++ else schlecht++; println((if (ok) "OK     " else "FEHLER ") + n + (if ("$i".isEmpty()) "" else " – $i")) }
    private fun bild(n: String) { Thread.sleep(500); auf { val f = Start.fenster; val b = java.awt.image.BufferedImage(f.contentPane.width, f.contentPane.height, java.awt.image.BufferedImage.TYPE_INT_RGB); val g = b.createGraphics(); f.layeredPane.paint(g); g.dispose(); javax.imageio.ImageIO.write(b, "png", File(aus, "$n.png")) } }
    private fun bis(sek: Int, f: () -> Boolean): Boolean { val e = System.currentTimeMillis() + sek * 1000; while (System.currentTimeMillis() < e) { if (auf(f)) return true; Thread.sleep(100) }; return false }
    fun los() = Thread({ try { lauf() } catch (e: Throwable) { e.printStackTrace(); schlecht++ }; println("$gut von ${gut + schlecht} bestanden"); System.out.flush(); Runtime.getRuntime().halt(if (schlecht == 0) 0 else 1) }, "pruefung").start()
    private fun lauf() { aus.mkdirs(); if (System.getProperty("mukke.nurfassung") != null) { pruefe("Neustart läuft mit der neuen Fassung", Start.NUMMER == 999999 && bis(20) { Bib.playlists.any { it.name == "Feuerabend" } }, Start.VERSION); return }; val f = { Start.fenster }; pruefe("Musik eingelesen", bis(60) { Bib.titel.size >= 8 && Bib.laeuft.isEmpty() }, "${Bib.titel.size} Titel, ${Bib.alben.size} Alben"); pruefe("Beim Start wartet nicht das Suchfeld auf Tasten", auf { KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner !is javax.swing.text.JTextComponent }); Thread.sleep(1500); bild("01_start")
        auf { f().zeige("alben") }; Thread.sleep(1200); bild("02_alben"); pruefe("Umlaute und Angaben aus der Datei", Bib.titel.values.any { it.kuenstler == "Flächenreh" && it.album == "Nebelplatte" && it.nr == 2 }); auf { f().album(Bib.alben.first { it.haupt.name == "Nebelplatte" }) }; Thread.sleep(700); bild("03_album"); auf { f().zeige("titel") }; bild("04_titel"); auf { f().zeige("kuenstler") }; bild("05_kuenstler")
        val l = auf { Bib.titelVon(Bib.alben.first { it.haupt.name == "Nebelplatte" }) }; auf { Spieler.spiele(l) }; pruefe("Spielt und die Zeit läuft", bis(8) { Spieler.positionMs > 1200 }, Spieler.positionMs); val p = l[0]; pruefe("Analyse kommt von allein", bis(40) { Bib.angaben(p.id) != null }, Bib.angaben(p.id)?.let { "${it.bpm} BPM ${it.tonart} ${it.lufs} LUFS" })
        auf { Spieler.springe(p.dauerMs - 9000) }; pruefe("Geht von allein weich ins nächste Lied", bis(16) { Spieler.titel?.id == l[1].id }, Spieler.titel?.name); auf { Spieler.pause() }; val a = Spieler.positionMs; Thread.sleep(900); val b = Spieler.positionMs; pruefe("Pause hält an", b - a < 400, "$a → $b"); auf { Spieler.weiter() }; pruefe("Weiter macht weiter", bis(5) { Spieler.positionMs > b + 400 }); auf { Spieler.naechster() }; pruefe("Nächster Titel von Hand", bis(5) { Spieler.titel?.id == l[2].id && Spieler.positionMs > 500 }); bild("06_spielt")
        auf { Bib.herzen(l[0]); Bib.herzen(l[2]) }; auf { f().zeige("herzen") }; bild("07_herzen"); pruefe("Favoriten", auf { Bib.herzTitel().size } == 2); val nr = auf { Bib.neuePlaylist("Feuerabend", l.map { it.id }) }; auf { f().zeige("liste:$nr") }; auf { Bib.setzePlaylist(nr, ids = sichtbarVerschieben(Bib.playlist(nr)!!.titel, { it in Bib.titel }, 2, 0)) }; pruefe("Playlist umsortiert", auf { Bib.playlist(nr)!!.titel.first() } == l[2].id); bild("08_playlist"); auf { f().zeige("suche:nebel") }; bild("09_suche"); auf { f().zeige("schlange") }; bild("10_schlange"); auf { f().zeige("einstellungen") }; bild("11_einstellungen")
        val m = auf { Bib.stilMix("Sleep") }; pruefe("Genre-Knopf findet Ambient", m.isNotEmpty(), m.size); Bib.sofortSichern(); pruefe("Gespeichert", File(Ort.daten, "meins.json").readText().contains("Feuerabend"))
        if (System.getProperty("mukke.hub") != null) { GitHubAblage.HEIM = System.getProperty("mukke.hub"); val e = try { Abgleichen.einrichten("ich/abgleich", "github_pat_test"); "" } catch (x: Exception) { "$x" }; pruefe("Abgleich eingerichtet", e.isEmpty(), e); pruefe("Playlist vom Handy erscheint", bis(5) { Bib.playlists.any { it.name == "Vom Handy" } }); pruefe("Herz vom Handy erscheint", auf { Bib.herzTitel().any { it.name == "Morgenrot" } }); auf { f().zeige("liste:${Bib.playlists.first { it.name == "Vom Handy" }.id}") }; bild("12_vom_handy"); val ab = System.currentTimeMillis(); auf { Bib.herzen(l[1]) }; pruefe("Neues Herz geht von allein raus", bis(12) { Abgleichen.zuletzt > ab + 500 }, "${Abgleichen.zuletzt - ab} ms") }
        if (System.getProperty("mukke.hub") != null) pruefe("Schlüssel liegt verschlüsselt und lässt sich wieder lesen", Tresor.lesen() == "github_pat_test" && (!Ort.windows || !File(Ort.daten, "schluessel").readText().contains("github_pat")))
        if (System.getProperty("mukke.update") != null) { val s = Update.suchen(true); pruefe("Update geladen, abgebrochener Download fortgesetzt", s.contains("geladen"), s) }
        auf { Spieler.sichern() }; bild("13_ende") }
}

/** Schreibt das Programmsymbol als .ico; wird nur beim Packen gerufen. */
object Symbol { @JvmStatic fun main(a: Array<String>) { val l = listOf(16, 24, 32, 48, 64, 128, 256).map { k -> k to java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(Start.symbol(k), "png", it) }.toByteArray() }
    val b = java.nio.ByteBuffer.allocate(6 + 16 * l.size + l.sumOf { it.second.size }).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.putShort(0).putShort(1).putShort(l.size.toShort()); var o = 6 + 16 * l.size; for ((k, d) in l) { b.put((k and 255).toByte()).put((k and 255).toByte()).put(0).put(0).putShort(1).putShort(32).putInt(d.size).putInt(o); o += d.size }; for ((_, d) in l) b.put(d); File(a[0]).writeBytes(b.array()) } }
