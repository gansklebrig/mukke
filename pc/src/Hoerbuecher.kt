package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.awt.*
import java.io.File
import javax.swing.*
import javax.swing.Box

/** Eigene Hörbücher: gekaufte ZIPs, M4B und Ordner. Alles steht im selben Regal wie die freien aus dem Archiv. */
object EigeneBuecher {
    private val datei = File(Ort.daten, "hoerbuecher.json"); private var roh: Map<String, Titel> = emptyMap()
    /** Hier landen Gekaufte; der Ordner liegt bei der Musik, zählt aber nie als Musik. */
    val stamm: File get() = File(Einst.text("buchStamm").ifEmpty { File(File(System.getProperty("user.home"), "Music"), "Hörbücher").path })
    var orte: List<String> get() = Einst.text("buchOrte").split('\n').filter { it.isNotEmpty() }; set(v) = Einst.setzen("buchOrte", v.joinToString("\n"))
    private fun alle() = listOf(stamm.path) + orte
    fun istBuch(pfad: String) = alle().any { pfad == it || pfad.startsWith(it + File.separator) }
    private val liest = java.util.concurrent.atomic.AtomicBoolean(false); @Volatile private var nochmal = false
    private fun s(x: Any?) = x as? String ?: ""
    fun laden() { try { roh = (Json.lesen(datei.readText()) as List<*>).associate { x -> val l = x as List<*>; val t = Titel(s(l[0]), Quelle.LOKAL, s(l[1]), s(l[2]), s(l[3]), "", (l[4] as Double).toInt(), (l[5] as Double).toLong(), "", 0, (l[6] as Double).toLong(), s(l[7]), s(l[8]), s(l[9])); t.ort to t }; zeigen(roh.values.toList()) } catch (_: Exception) { }; lesen() }
    /** Sieht die Ordner durch (Hintergrund). Ist eine Platte gerade nicht da, bleiben ihre Bücher stehen. */
    val liestGerade get() = liest.get()
    fun lesen(dann: () -> Unit = {}) { if (Umziehen.laeuft) { Ort.oben(dann); return }; if (!liest.compareAndSet(false, true)) { nochmal = true; return }; Ort.im { try { do { nochmal = false; val neu = LinkedHashMap<String, Titel>(); for (o in alle()) { val f = File(o); if (!f.exists()) { if (o != stamm.path) roh.values.filter { it.ort.startsWith(o) }.forEach { neu[it.ort] = it }; continue }
            f.walkTopDown().onEnter { !it.name.startsWith(".") }.onFail { _, _ -> }.filter { it.isFile && BuchImport.istTon(it.name) }.forEach { d -> val st = "${d.length()}|${d.lastModified()}"; val t0 = System.nanoTime(); neu[d.path] = roh[d.path]?.takeIf { it.pfad == st } ?: Bib.ansehen(d).copy(pfad = st).also { Ort.rast(t0, 1.0) } } }
        val anders = neu.keys != roh.keys || neu.any { roh[it.key] !== it.value }; roh = neu; if (anders) { schreiben(neu.values); zeigen(neu.values.toList()) } } while (nochmal) } catch (e: Exception) { e.printStackTrace() } finally { liest.set(false); Bib.melden(); Ort.oben(dann) } } }
    private fun schreiben(l: Collection<Titel>) = Ort.schreiben(datei, AbText.wert(l.map { listOf(it.id, it.name, it.kuenstler, it.album, it.nr.toDouble(), it.dauerMs.toDouble(), it.hinzu.toDouble(), it.ort, it.cover, it.pfad) }))
    /** Nach einem Umzug: Kapitel und Bücher heißen nach ihrem Ort, also alte Kennung → neue. Wo man in welchem Buch war, kommt mit. */
    fun umziehen(ort: (String) -> String, stempel: Map<String, String>): Map<String, String> { val alt = Wort.eigeneAlle(); roh = roh.values.map { t -> val p = ort(t.ort); if (p == t.ort) t else t.copy(id = "datei:$p", ort = p, cover = if (t.cover == "datei:" + t.ort) "datei:$p" else t.cover, pfad = stempel[p] ?: t.pfad) }.associateBy { it.ort }; schreiben(roh.values); zeigen(roh.values.toList())
        val neu = Wort.eigeneAlle().associateBy { it.ort }; val o = HashMap<String, String>(); val buch = HashMap<String, String>(); for (t in alt) neu[ort(t.ort)]?.let { n -> if (n.id != t.id) o[t.id] = n.id; if (n.albumId != t.albumId) buch[t.albumId] = n.albumId }
        for ((a, b) in buch) Einst.text("buch:$a").let { if (it.isNotEmpty()) { Einst.setzen("buch:$b", o[it] ?: it); Einst.setzen("buch:$a", "") } }; return o }
    private fun norm(p: String) = p.replace('\\', '/')
    private fun zeigen(l: List<Titel>) { val st = stamm.path; val eigene = alle().map { norm(it) } + l.filter { File(it.ort).parent == st }.map { norm(it.ort) }; Wort.eigeneSetzen(Buecher.ausDateien(l.map { it.copy(pfad = norm(it.ort)) }, eigene).groupBy { it.albumId }) }
    fun ordnerVon(b: Buch): File? = b.kapitel.firstOrNull()?.let { File(it.ort) }

    // ---- Neu Geladenes ----
    class Fund(val f: File, val teile: Int, val bytes: Long) { val name get() = BuchImport.nameAus(f.name) }
    private fun weg() = Einst.text("buchFundWeg").split('\n').filter { it.isNotEmpty() }; private fun marke(f: File) = "${f.name}|${f.length()}"
    fun ausblenden(f: File) = Einst.setzen("buchFundWeg", (listOf(marke(f)) + weg()).distinct().take(200).joinToString("\n"))
    var ladeOrdner: File = File(System.getProperty("user.home"), "Downloads"); private val gesehen = HashMap<String, BuchImport.Inhalt?>()
    /** Was in „Downloads“ nach Hörbuch oder Musik aussieht, höchstens zwei Wochen alt (Hintergrund). */
    @Synchronized fun funde(): List<Fund> { val ab = System.currentTimeMillis() - 14 * 86400_000L; val w = weg().toSet(); return (ladeOrdner.listFiles() ?: return emptyList()).filter { it.isFile && it.lastModified() > ab && it.extension.lowercase() in setOf("zip", "m4b") && marke(it) !in w }.sortedByDescending { it.lastModified() }.take(12).mapNotNull { f ->
        if (f.extension.equals("m4b", true)) Fund(f, 1, f.length()) else { val k = marke(f); val i = if (k in gesehen) gesehen[k] else BuchImport.ansehen(f).also { if (it != null) gesehen[k] = it }; if (i == null || i.ton == 0) null else Fund(f, i.ton, i.bytes) } } }
    /** Packt aus oder kopiert, erst in einen Zwischenordner: Abgebrochenes taucht nie als halbes Buch auf. Gibt den fertigen Ort zurück. */
    fun holen(f: File, unter: File): File { if (!f.exists()) throw QuellFehler("Die Datei ist nicht mehr da"); val zip = f.extension.equals("zip", true); val name = BuchImport.nameAus(f.name); unter.mkdirs(); if (!unter.isDirectory) throw QuellFehler("Der Ordner lässt sich nicht anlegen")
        val braucht = if (zip) BuchImport.ansehen(f)?.bytes ?: throw QuellFehler("Das ZIP ist beschädigt oder noch nicht fertig geladen") else f.length(); if (unter.usableSpace < braucht + 200_000_000) throw QuellFehler("Auf der Festplatte ist zu wenig Platz")
        fun frei(n: String, e: String): File { var z = File(unter, n + e); var i = 2; while (z.exists()) z = File(unter, "$n (${i++})$e"); return z }
        val teil = File(unter, ".mukke-" + System.nanoTime()); try { val kopf = "Holt „$name“"; Taetigkeit.setze("buch", kopf, 0f); teil.mkdirs()
            if (zip) { var st = -1; BuchImport.auspacken(f, stand = { val p = (it * 100).toInt(); if (p != st) { st = p; Taetigkeit.setze("buch", kopf, it) } }) { w -> File(teil, w).let { z -> if (!z.canonicalPath.startsWith(teil.canonicalPath + File.separator)) throw QuellFehler("Das ZIP ist beschädigt"); z.parentFile.mkdirs(); z.outputStream().buffered() } }; val z = frei(name, ""); if (!teil.renameTo(z)) throw QuellFehler("Der Ordner ließ sich nicht anlegen"); return z }
            val h = File(teil, f.name); f.copyTo(h); val z = frei(name, "." + f.extension.lowercase()); if (!h.renameTo(z)) throw QuellFehler("Die Datei ließ sich nicht ablegen"); return z } finally { teil.deleteRecursively(); Taetigkeit.weg("buch") } }
}

/** ZIP, M4B oder Ordner ins Regal stellen. */
internal fun Fenster.buchHolen(x: File, dann: () -> Unit = {}) { if (x.isDirectory) { EigeneBuecher.orte = (EigeneBuecher.orte.filter { !it.startsWith(x.path + File.separator) } + x.path).distinct(); EigeneBuecher.lesen { Bib.einlesen(); dann() }; hinweis("„${x.name}“ steht gleich im Regal"); return }
    Ort.im { try { EigeneBuecher.holen(x, EigeneBuecher.stamm); EigeneBuecher.ausblenden(x); EigeneBuecher.lesen { hinweis("„${BuchImport.nameAus(x.name)}“ steht im Regal"); dann() } } catch (e: Exception) { Ort.oben { hinweis(e.message ?: "Das ging nicht"); dann() } } } }

/** Die Leiste über dem Regal: kaufen, dazuholen, Nextory, und was in „Downloads“ wartet. */
internal class BuchLeiste(private val f: Fenster, private val frage: () -> String) : JPanel(BorderLayout()) { private val warten = spalte(luecke = 6); private var stand: List<String>? = null; private var sieht = false; private var laeuft = false
    init { isOpaque = false; alignmentX = 0f; val z = zeile(luecke = 8); z.add(text("Kaufen bei", Schrift.n(13), C.MATT)); z.add(Box.createHorizontalStrut(8)); for (l in BUCHLAEDEN) { z.add(Knopf(l.name, zeichen = "i_teilen") { f.oeffnen(l.adresse(frage())); f.hinweis("Nach dem Kauf laden – Mukke findet die Datei in „Downloads“") }.apply { toolTipText = l.info + ". Steht oben etwas im Suchfeld, sucht der Laden danach." }); z.add(Box.createHorizontalStrut(8)) }
        z.add(Knopf("Nextory", zeichen = "i_buch") { Nextory.oeffnen(f) }.apply { toolTipText = "Nextory vom Handy in einem Fenster am PC. Rechtsklick: Ton am Handy lassen, anderer Weg"; addMouseListener(object : java.awt.event.MouseAdapter() { override fun mouseReleased(e: java.awt.event.MouseEvent) { if (SwingUtilities.isRightMouseButton(e)) Nextory.wahl(f).show(e.component, e.x, e.y) } }) }); z.add(Box.createHorizontalStrut(8))
        val dazu = Knopf("Eigene dazuholen", zeichen = "i_plus") { }; dazu.toolTipText = "Oder einfach ins Fenster ziehen"; dazu.addActionListener { menue("ZIP oder Hörbuch-Datei …" to { waehlen(false) }, "Ordner als Hörbuch …" to { waehlen(true) }).show(dazu, 0, dazu.height) }; z.add(dazu); add(SeitenRolle(z), BorderLayout.NORTH); add(warten, BorderLayout.CENTER) }
    private fun waehlen(ordner: Boolean) { val c = waehler(); c.currentDirectory = EigeneBuecher.ladeOrdner; c.fileSelectionMode = if (ordner) JFileChooser.DIRECTORIES_ONLY else JFileChooser.FILES_ONLY; c.dialogTitle = if (ordner) "Ordner mit einem Hörbuch wählen" else "ZIP oder Hörbuch-Datei wählen"; if (c.showOpenDialog(f) == JFileChooser.APPROVE_OPTION) f.buchHolen(c.selectedFile) { neu() } }
    fun neu() { if (sieht) return; sieht = true; Ort.im { val l = try { EigeneBuecher.funde() } catch (_: Exception) { emptyList() }; Ort.oben { sieht = false; zeigen(l) } } }
    private fun zeigen(l: List<EigeneBuecher.Fund>) { val k = l.map { it.f.path } + "$laeuft"; if (k == stand) return; stand = k; warten.removeAll(); if (l.isNotEmpty()) warten.add(text("Wartet in „Downloads“", Schrift.mittel(14), C.GOLD).apply { alignmentX = 0f; border = BorderFactory.createEmptyBorder(14, 0, 4, 0) })
        for (x in l) warten.add(JPanel(BorderLayout(12, 0)).apply { isOpaque = false; alignmentX = 0f; maximumSize = Dimension(Int.MAX_VALUE, 44); add(spalte(text(x.name, Schrift.mittel(14)), text((if (x.teile == 1) "1 Datei" else "${x.teile} Dateien") + " · ${(x.bytes / 1_000_000).coerceAtLeast(1)} MB", Schrift.n(12), C.MATT), luecke = 1), BorderLayout.CENTER)
            add(zeile(Knopf("Ins Regal", true, "i_buch") { if (!laeuft) { laeuft = true; f.buchHolen(x.f) { laeuft = false; neu() } } }, Knopf("Ist Musik") { musik(x) }, Taste("i_zu", "Nicht mehr zeigen", 14, 32) { EigeneBuecher.ausblenden(x.f); neu() }, luecke = 6), BorderLayout.EAST) }); warten.revalidate(); warten.repaint(); revalidate() }
    private fun musik(x: EigeneBuecher.Fund) { if (laeuft) return; laeuft = true; val o = Einst.ordner.firstOrNull { File(it).isDirectory && !EigeneBuecher.istBuch(it) }?.let { File(it) } ?: File(System.getProperty("user.home"), "Music"); Ort.im { val m = try { EigeneBuecher.holen(x.f, o); EigeneBuecher.ausblenden(x.f); Bib.einlesen(); "„${x.name}“ liegt jetzt bei der Musik" } catch (e: Exception) { e.message ?: "Das ging nicht" }; Ort.oben { laeuft = false; f.hinweis(m); neu() } } }
}
