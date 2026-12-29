package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.io.File
import javax.swing.*

/** Wohin Geladenes kommt, und der Umzug dorthin. Alles, was an einem Lied hängt (Herzen, Playlists, Stellen, Hörzeit, Analysen), zieht mit. */
enum class Lager(val titel: String, val feld: String, val unter: String) { MUSIK("Bandcamp-Musik", "bcOrdner", "Mukke"), BUECHER("Hörbücher", "buchStamm", "Hörbücher"), PODCASTS("Podcasts", "podOrdner", "Podcasts"), ORDNER("Musikordner", "", "Musik");
    fun ort(): File = when (this) { MUSIK -> BcLader.ziel; BUECHER -> EigeneBuecher.stamm; PODCASTS -> Strom.ordner(); ORDNER -> File(Einst.ordner.firstOrNull() ?: "") } }

object Umziehen {
    @Volatile var laeuft = false; private set
    @Volatile private var halt = false; @Volatile private var von = ""; @Volatile private var nach = ""
    private val gross get() = !Ort.windows
    fun anhalten() { halt = true }
    /** Darf Mukke hier schreiben? null = ja, sonst was zu tun ist. */
    fun gesperrt(o: File): String? { val p = File(o, "mukke-probe-${System.nanoTime()}.tmp"); return try { java.nio.file.Files.createDirectories(o.toPath()); java.nio.file.Files.write(p.toPath(), ByteArray(8)); java.nio.file.Files.delete(p.toPath()); null } catch (e: Exception) { Ort.echo("Kein Schreiben in ${o.path}: $e")
        if (Ort.windows) "Windows lässt Mukke in „${o.path}“ nicht schreiben. Meist ist das der Ransomware-Schutz:\n\n1. Windows-Sicherheit öffnen, „Viren- & Bedrohungsschutz“\n2. Ganz unten „Ransomware-Schutz verwalten“\n3. „App durch überwachten Ordnerzugriff zulassen“, dann „Zugelassene App hinzufügen“\n4. „Kürzlich blockierte Apps“ und dort Mukke.exe wählen\n\nDanach Mukke neu starten. Steht der Schutz auf „Aus“, fehlt deinem Konto das Recht: Rechtsklick auf den Ordner, Eigenschaften, Sicherheit." else "In „${o.path}“ lässt sich nichts ablegen" } }
    /** Wo die Datei gerade liegt: Mitten im Umzug ist sie vielleicht schon drüben. */
    fun hier(p: String): String = if (!laeuft || File(p).exists()) p else Umzug.neuerOrt(p, von, nach, gross)?.takeIf { File(it).isFile } ?: p
    /** Eine ganze Platte wird nie vollgestreut: Dort bekommt es einen eigenen Ordner. */
    fun ziel(gewaehlt: File, a: Lager) = if (gewaehlt.parentFile == null) File(gewaehlt, a.unter) else gewaehlt

    /** Oberflächen-Faden. [dann] bekommt am Ende, was zu sagen ist. */
    fun los(a: Lager, v: File, n: File, dann: (String) -> Unit) { if (laeuft) return; laeuft = true; halt = false; von = v.path; nach = n.path; Einst.setzen("umzug", listOf(a.name, von, nach).joinToString("\n")); if (a == Lager.MUSIK) Einst.setzen("bcOrdner", nach); Einst.sofort()
        Thread({ val s = try { lauf(a, v, n) } catch (e: Throwable) { e.printStackTrace(); "Der Umzug brach ab. Beim nächsten Start geht es weiter" } finally { laeuft = false; Taetigkeit.weg("umzug") }; Ort.echo("Umzug: $s"); EigeneBuecher.lesen(); Bib.einlesen(); Ort.oben { dann(s); Bib.melden() } }, "mukke-umzug").start(); Bib.melden() }
    /** Beim Start: Ein unterbrochener Umzug geht weiter, bevor die Ordner neu gelesen werden. */
    fun fortsetzen(dann: (String) -> Unit) { nachraeumen(); val m = Einst.text("umzug").split('\n'); val a = Lager.entries.firstOrNull { it.name == m[0] } ?: return; if (m.size != 3) return
        // Ist eine der Platten gerade nicht angesteckt, bleibt alles, wie es ist
        val v = File(m[1]); val n = File(m[2]); if (!v.isDirectory && v.parentFile?.isDirectory != true || !n.isDirectory) { dann("Der angefangene Umzug wartet: Eine der Festplatten ist nicht da"); return }; los(a, v, n, dann) }
    private fun nachraeumen() { val l = Einst.text("umzugRest").split('\n').filter { '\t' in it }.associate { File(it.substringBefore('\t')) to File(it.substringAfter('\t')) }; if (l.isEmpty()) return; Ort.im { merkeRest(Umzug.nachraeumen(l)) } }
    private fun merkeRest(l: Map<File, File>) = Einst.setzen("umzugRest", l.entries.joinToString("\n") { "${it.key.path}\t${it.value.path}" })

    private fun lauf(a: Lager, v: File, n: File): String { while (Bib.liestGerade || EigeneBuecher.liestGerade) Thread.sleep(100)
        val t0 = System.nanoTime(); var letzte = 0L
        val b = if (v.isDirectory) Umzug.lauf(v, n, true, { !halt }) { f, g, _ -> val j = System.nanoTime(); if (j - letzte > 200_000_000) { letzte = j; val s = (j - t0) / 1e9; val rest = if (s < 8 || f < 50_000_000) "" else ((g - f) / (f / s) / 60).toInt().let { if (it < 1) ", gleich fertig" else if (it < 90) ", noch etwa $it Min" else ", noch etwa ${(it + 30) / 60} Std" }; Taetigkeit.setze("umzug", "Zieht um: ${Umzug.groesse(f)} von ${Umzug.groesse(g)}$rest", if (g > 0) f / g.toFloat() else 0f) } } else Umzug.Bericht()
        Taetigkeit.setze("umzug", "Zieht um: Listen und Favoriten kommen nach", 1f)
        val hinten = if (v.isDirectory) Umzug.dateien(v).filter { it !in b.spaeter }.mapTo(HashSet()) { schl(it.path) } else HashSet()
        val neu = { p: String -> if (schl(p) in hinten) p else Umzug.neuerOrt(p, von, nach, gross) ?: p }
        val stempel = HashMap<String, String>(); for (t in Bib.lokale() + Wort.eigeneAlle()) { val p = neu(t.ort); if (p != t.ort) File(p).let { if (it.isFile) stempel[p] = Bib.stempel(it) } }
        val orte = listOf(Lager.MUSIK, Lager.BUECHER, Lager.PODCASTS).associateWith { it.ort().path }; val bleibt = hinten.isNotEmpty()
        SwingUtilities.invokeAndWait {
            // Alles in einem Zug, damit der Abgleich nie einen halben Stand sieht und Herzen für gelöscht hält
            for ((x, p) in orte) if (x == a || Umzug.liegtIn(p, von, gross)) Einst.setzen(x.feld, if (x == a) nach else Umzug.neuerOrt(p, von, nach, gross)!!)
            val o = Einst.ordner.flatMap { p -> val m = Umzug.neuerOrt(p, von, nach, gross); if (m == null) listOf(p) else if (bleibt) listOf(p, m) else listOf(m) }.toMutableList(); if (a == Lager.MUSIK || a == Lager.ORDNER) { o += nach; if (bleibt && o.none { Umzug.liegtIn(von, it, gross) }) o += von }
            Einst.ordner = o.distinctBy { schl(it) }.let { l -> l.filter { p -> l.none { it !== p && Umzug.liegtIn(p, it, gross) } } }
            EigeneBuecher.orte = (EigeneBuecher.orte.map { neu(it) } + if (a == Lager.BUECHER && bleibt) listOf(von) else emptyList()).distinct()
            val buch = EigeneBuecher.umziehen(neu, stempel); val lied = Bib.umziehen(neu, stempel, buch); Spieler.umziehen({ t -> lied[t.id] ?: Wort.titel(buch[t.id] ?: t.id) ?: t }, von)
            Bib.sofortSichern() }
        Einst.setzen("umzug", ""); Einst.sofort(); if (b.spaeter.isNotEmpty()) { Thread.sleep(400); merkeRest(Umzug.nachraeumen(b.spaeter)) }
        if (!bleibt && v.parentFile?.path != System.getProperty("user.home") && v.list()?.isEmpty() == true) v.delete()
        for ((f, g) in b.liegen) Ort.echo("Umzug, blieb liegen: ${f.path}: $g")
        val n1 = if (b.bewegt == 1) "1 Datei" else "${b.bewegt} Dateien"; return when { b.abbruch == "angehalten" -> "Umzug angehalten. $n1 sind schon am neuen Ort, der Rest liegt am alten"; b.abbruch.isNotEmpty() -> "${b.abbruch}. $n1 sind umgezogen, der Rest liegt am alten Ort"
            b.liegen.isNotEmpty() -> "$n1 umgezogen, ${b.liegen.size} blieben am alten Ort: ${b.liegen.values.first()}"; else -> "Umgezogen: $n1 liegen jetzt in „${n.name.ifEmpty { n.path }}“" } }
    private fun schl(p: String) = if (gross) p else p.lowercase()
}

/** Ordner wählen und gleich fragen, was mit dem passiert, was schon da ist. */
internal fun Fenster.lagerWaehlen(a: Lager, von: File = a.ort()) { if (Umziehen.laeuft) { hinweis("Es zieht gerade schon etwas um"); return }
    val c = waehler(); c.currentDirectory = von.takeIf { it.isDirectory } ?: von.parentFile; c.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; c.dialogTitle = "Neuer Ort für ${a.titel}"; if (c.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) lagerSetzen(a, von, Umziehen.ziel(c.selectedFile, a)) }
internal fun Fenster.lagerSetzen(a: Lager, von: File, nach: File) { Ort.im { val l = if (von.isDirectory) Umzug.dateien(von) else emptyList(); val gr = l.sumOf { it.length() }; val wolke = l.count { Bib.nurCloud(it) }; val h = if (l.isEmpty()) (if (nach.isDirectory || nach.mkdirs()) null else "In „${nach.path}“ lässt sich nichts ablegen") else Umzug.hindernis(von, nach, gr, !Ort.windows)
    val zu = if (h != null) null else Umziehen.gesperrt(nach) ?: if (l.isNotEmpty() && !Umzug.gleichePlatte(von, nach) || a == Lager.ORDNER) Umziehen.gesperrt(von) else null
    Ort.oben { if (h != null) { hinweis(h); return@oben }; if (zu != null) { dialog(this, "Der Ordner ist gesperrt", spalte(*zu.split("\n\n").flatMap { it.split("\n") }.map { absatz(it, C.TEXT, 460) }.toTypedArray(), luecke = 8), "Verstanden" to { true }); return@oben }
        val nurNeues = { if (a == Lager.BUECHER && l.isNotEmpty()) EigeneBuecher.orte = (EigeneBuecher.orte + von.path).distinct(); if (a.feld.isNotEmpty()) Einst.setzen(a.feld, nach.path); if (a == Lager.BUECHER) EigeneBuecher.lesen(); hinweis("${a.titel}: Neues landet jetzt in „${nach.name.ifEmpty { nach.path }}“"); Bib.melden(); true }
        if (l.isEmpty()) { if (a == Lager.ORDNER) hinweis("In diesem Ordner liegt nichts") else nurNeues(); return@oben }
        val info = "${if (l.size == 1) "1 Datei" else "%,d Dateien".format(java.util.Locale.GERMANY, l.size)}, ${Umzug.groesse(gr)}"
        val text = spalte(absatz("Von: ${von.path}", C.TEXT, 460), absatz("Nach: ${nach.path}", C.TEXT, 460), absatz("Dort liegen $info. Mukke prüft jede Kopie, bevor das Original verschwindet. Favoriten, Playlists, Stellen und Analysen ziehen mit." + (if (a == Lager.ORDNER) " Auch Bilder und andere Dateien aus dem Ordner kommen mit." else "") + if (wolke > 0) " $wolke Dateien liegen nur in der Cloud und werden dafür heruntergeladen." else "", breite = 460), absatz("Du kannst weiter Musik hören. Schließt du Mukke, geht es beim nächsten Start weiter.", breite = 460), luecke = 10)
        val um = { Umziehen.los(a, von, nach) { hinweis(it) }; true }
        if (a == Lager.PODCASTS || a == Lager.ORDNER) dialog(this, "${a.titel} umziehen?", text, "Abbrechen" to { true }, "Umziehen" to um) else dialog(this, "Was ist mit dem, was schon da ist?", text, "Abbrechen" to { true }, "Nur Neues dorthin" to nurNeues, "Alles umziehen" to um) } } }

/** Für die Einstellungen: je Art ein Ort. */
internal fun Fenster.lagerKarte(k: Karte): () -> Unit { val kn = ArrayList<Pair<Lager, Knopf>>()
    for (a in listOf(Lager.MUSIK, Lager.BUECHER, Lager.PODCASTS)) { val b = Knopf("…") { }; b.addActionListener { menue("Anderer Ordner …" to { lagerWaehlen(a) }, "Ordner öffnen" to { val o = a.ort(); o.mkdirs(); try { java.awt.Desktop.getDesktop().open(o) } catch (_: Exception) { hinweis("Der Ordner ist gerade nicht da") } }).show(b, 0, b.height) }; k.reihe(a.titel, "Wohin Mukke ${a.titel} lädt. Beim Wechseln kann alles Bisherige mit umziehen", b); kn += a to b }
    val stand = info(); val stopp = Knopf("Umzug anhalten") { Umziehen.anhalten() }; val z = spalte(stand, stopp, luecke = 6); k.dazu(z, 6)
    return { for ((a, b) in kn) { val o = a.ort(); val s = listOfNotNull(o.parentFile?.name?.ifEmpty { o.parentFile.path }, o.name).joinToString(" › ").let { if (it.length > 26) "… " + it.takeLast(24) else it }; if (b.text != s) { b.text = s; b.toolTipText = o.path; b.revalidate() } }; if (z.isVisible != Umziehen.laeuft) { z.isVisible = Umziehen.laeuft; k.revalidate() }; stand.text = "Zieht gerade um …" } }
