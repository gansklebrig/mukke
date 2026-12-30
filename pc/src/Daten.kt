package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

/** Ordner und kleine Helfer des Windows-Programms. */
object Ort {
    val daten: File = File(System.getProperty("mukke.daten") ?: ((System.getenv("LOCALAPPDATA") ?: (System.getProperty("user.home") + "/.local/share")) + "/Mukke-Daten")).apply { mkdirs() }
    val windows = System.getProperty("os.name").startsWith("Windows")
    val cover = File(daten, "cover").apply { mkdirs() }
    /** Erst daneben schreiben, dann tauschen: Ein Absturz mittendrin hinterlässt nie eine halbe Datei. */
    fun schreiben(f: File, t: String) { val n = File(f.path + ".neu"); n.writeText(t); try { Files.move(n.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (e: java.io.IOException) { Thread.sleep(120); Files.move(n.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING) } }          // Virenwächter halten Dateien gern kurz fest
    fun echo(s: String) { println("${java.time.LocalTime.now().withNano(0)} ECHO $s"); System.out.flush() }
    val protokoll = File(daten, "mukke.log")
    /** Alles, was sonst ins Leere ginge, in eine Datei; höchstens zwei Mal 1 MB. */
    fun protokollieren() { if (protokoll.length() > 1_000_000) { val alt = File(daten, "mukke-alt.log"); alt.delete(); protokoll.renameTo(alt) }; val p = java.io.PrintStream(java.io.FileOutputStream(protokoll, true), true, "UTF-8"); System.setOut(p); System.setErr(p); echo("==== Start ${Start.VERSION} ${java.time.LocalDate.now()} ${System.getProperty("os.name")} ====") }
    private fun faeden(name: String, n: Int) = Executors.newFixedThreadPool(n) { r -> Thread(r, name).apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } }
    val allgemein = faeden("mukke", 4); val bilder = faeden("mukke-bild", 3); val eilig = faeden("mukke-eilig", 2)
    val spaeter = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mukke-uhr").apply { isDaemon = true } }
    /** Pause im Verhältnis zur Arbeit seit [ab]: [mal] = 3 heißt, drei Viertel der Zeit gehören anderen. */
    fun rast(ab: Long, mal: Double) { val ms = ((System.nanoTime() - ab) / 1e6 * mal).toLong().coerceAtMost(2000); if (ms > 0) Thread.sleep(ms) }
    fun im(f: () -> Unit) { allgemein.execute { try { f() } catch (e: Throwable) { e.printStackTrace() } } }
    fun oben(f: () -> Unit) { if (SwingUtilities.isEventDispatchThread()) f() else SwingUtilities.invokeLater(f) }
}

/** ffmpeg liegt dem Programm bei und liest jedes Format. */
object Werkzeug {
    private fun finde(n: String): String { val x = if (Ort.windows) "$n.exe" else n; val neben = System.getProperty("mukke.werkzeug")?.let { File(it, x) }; return if (neben?.isFile == true) neben.path else x }
    val ffmpeg by lazy { finde("ffmpeg") }; val ffprobe by lazy { finde("ffprobe") }
    fun lauf(vararg b: String, sek: Long = 30): ByteArray? { val p = ProcessBuilder(*b).redirectError(ProcessBuilder.Redirect.DISCARD).start(); p.outputStream.close()
        val w = Ort.spaeter.schedule({ p.destroyForcibly() }, sek, TimeUnit.SECONDS); val d = p.inputStream.readBytes(); p.waitFor(); w.cancel(false); return if (p.exitValue() == 0) d else null }
}

/** Kleine Ablage für Geheimes: unter Windows an das eigene Benutzerkonto gebunden (DPAPI), sonst nur für den Nutzer lesbar. */
object Tresor : Tresorfach("schluessel")
open class Tresorfach(name: String) {
    private val f = File(Ort.daten, name)
    private fun ps(befehl: String, ein: String): String { val p = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", befehl).redirectError(ProcessBuilder.Redirect.DISCARD).start(); p.outputStream.use { it.write((ein + "\n").toByteArray()) }; return p.inputStream.readBytes().toString(Charsets.UTF_8).trim() }
    fun setzen(s: String) { if (s.isEmpty()) { f.delete(); return }
        val zu = if (Ort.windows) ps("ConvertFrom-SecureString (ConvertTo-SecureString ([Console]::In.ReadLine()) -AsPlainText -Force)", s).also { require(it.length > 40) { "Windows konnte den Schlüssel nicht verschlüsseln" } } else s
        Ort.schreiben(f, zu); if (!Ort.windows) { f.setReadable(false, false); f.setReadable(true, true) } }
    fun lesen(): String = if (!f.isFile) "" else if (Ort.windows) ps("[Net.NetworkCredential]::new('', (ConvertTo-SecureString ([Console]::In.ReadLine()))).Password", f.readText()) else f.readText()
}

/** Einstellungen als einfache JSON-Datei. */
object Einst {
    private val f = File(Ort.daten, "einstellungen.json")
    private val m: ConcurrentHashMap<String, Any> = ConcurrentHashMap<String, Any>().apply { for (q in listOf(f) + (File(Ort.daten, "sicherung").listFiles()?.filter { it.name.startsWith("einstellungen-") }?.sortedByDescending { it.name } ?: emptyList())) try { if (!q.isFile) continue; clear(); for ((k, v) in Json.lesen(q.readText()) as Map<*, *>) if (v != null) put(k as String, v); if (q !== f) Ort.echo("Einstellungen aus Sicherung ${q.name}"); break } catch (_: Exception) { clear() } }
    fun text(k: String, g: String = "") = m[k] as? String ?: g
    fun zahl(k: String, g: Int) = (m[k] as? Double)?.toInt() ?: g
    fun an(k: String, g: Boolean) = m[k] as? Boolean ?: g
    fun setzen(k: String, v: Any) { val n = if (v is Int) v.toDouble() else v; if (m.put(k, n) == n) return; if (offen.compareAndSet(false, true)) Ort.spaeter.schedule({ sofort() }, 700, TimeUnit.MILLISECONDS) }
    private val offen = java.util.concurrent.atomic.AtomicBoolean(false)
    /** Regler melden Dutzende Werte je Sekunde: geschrieben wird gesammelt im Hintergrund, beim Beenden sofort. */
    @Synchronized fun sofort() { offen.set(false); try { Ort.schreiben(f, AbText.wert(java.util.TreeMap(m))) } catch (e: Exception) { e.printStackTrace() } }
    val blende get() = BlendWunsch(BlendArt.entries.firstOrNull { it.name == text("blendArt") } ?: BlendArt.KLUG, zahl("blendSekunden", 6), an("albumLassen", true), an("tempoZiehen", true))
    var ordner: List<String> get() = text("ordner").split('\n').filter { it.isNotEmpty() }; set(v) = setzen("ordner", v.joinToString("\n"))
}

/** Der ganze Bestand im Speicher; geändert wird nur auf dem Oberflächen-Faden, gespeichert im Hintergrund. */
object Bib : AbBestand {
    @Volatile var titel: Map<String, Titel> = emptyMap(); private set
    @Volatile var alben: List<Platte> = emptyList(); private set
    /** Auch ausgeblendete Alben. */
    @Volatile var alleAlben: List<Platte> = emptyList(); private set
    /** Kennungen der ausgeblendeten Alben, aus allen Quellen. */
    @Volatile var weg: Set<String> = emptySet(); private set
    private var wegVon: Set<String> = emptySet(); private fun wegListe(): Set<String> = HashMap(stil).filter { it.value && it.key.endsWith("\t" + Stile.WEG) }.keys.mapTo(HashSet()) { it.substringBefore('\t') }
    /** Hat sich geändert, was ausgeblendet ist (auch durch den Abgleich)? Dann neu ordnen. */
    private fun wegNeu() { if (wegListe() != wegVon) Ort.im { ordnen(); melden() } }
    fun istWeg(p: Platte) = p.haupt.id in weg
    fun ausgeblendet() = alleAlben.filter { istWeg(it) }
    /** Album aus- oder wieder einblenden: Es fehlt dann in Listen, Vorschlägen, Mixen und beim Mischen; Dateien, Käufe und Playlists bleiben, wie sie sind. */
    fun ausblenden(p: Platte, an: Boolean) { for (k in p.alle.map { it.schluessel }.distinct()) stil.remove(k + "\t" + Stile.WEG); if (an) { stil[p.haupt.schluessel + "\t" + Stile.WEG] = true; Spieler.ohneAlbum(p.alle.mapTo(HashSet()) { it.id }) }; sichern(); wegNeu() }
    @Volatile private var jeAlbum: Map<String, List<Titel>> = emptyMap(); @Volatile private var nachSchluessel: Map<String, String> = emptyMap()
    private val herz = LinkedHashMap<String, Long>(); private val herzAlbum = LinkedHashMap<String, Long>(); private val pl = LinkedHashMap<Long, Playliste>(); private var plNr = 0L
    private val stelle = LinkedHashMap<String, Long>(); private val abo = LinkedHashMap<String, String>(); private val folge = LinkedHashSet<String>(); private val stil = LinkedHashMap<String, Boolean>()
    private val angaben = ConcurrentHashMap<String, Angaben>()
    @Volatile var verlauf: List<Gehoert> = emptyList(); private set
    val hoerer = ArrayList<() -> Unit>(); private var gemeldet = false
    @Volatile var laeuft = ""; private set
    private val bestand = File(Ort.daten, "bestand.json"); private val meins = File(Ort.daten, "meins.json"); private val hoerzeit = File(Ort.daten, "verlauf.json"); private val analyse = File(Ort.daten, "analyse.txt"); /** [Klangfarbe] in eigener Datei: So kommt auch eine ältere Fassung mit analyse.txt zurecht. */ private val klang = File(Ort.daten, "klang.txt")

    fun melden() = Ort.oben { if (!gemeldet) { gemeldet = true; javax.swing.Timer(60) { gemeldet = false; hoerer.toList().forEach { it() } }.apply { isRepeats = false; start() } } }

    // ---- Laden und Speichern ----
    private fun s(x: Any?) = x as? String ?: ""; private fun z(x: Any?) = (x as? Double ?: 0.0).toLong()
    fun laden() { Bc.laden()
        var da = false; try { setzen((Json.lesen(bestand.readText()) as List<*>).mapNotNull { x -> val l = x as? List<*>; if (l?.size != 13) null else Titel(s(l[0]), Quelle.LOKAL, s(l[1]), s(l[2]), s(l[3]), s(l[4]), z(l[5]).toInt(), z(l[6]), s(l[7]), z(l[8]).toInt(), z(l[9]), s(l[10]), s(l[11]), s(l[12])) }); da = true } catch (_: Exception) { }; if (!da) ordnen()
        for (q in listOf(meins) + sicherungen()) { if (!q.isFile) continue; try { meinsLesen(q); if (q !== meins) { Ort.echo("Listen aus Sicherung ${q.name} geholt"); geholt = q.name; Abgleichen.vonVorn() }; break } catch (e: Exception) { e.printStackTrace(); herz.clear(); herzAlbum.clear(); stelle.clear(); abo.clear(); folge.clear(); stil.clear(); pl.clear(); if (q === meins) { meins.copyTo(File(Ort.daten, "meins-kaputt.json"), true); Abgleichen.vonVorn() } } }
        verlauf = try { AbVerlauf.lesen(hoerzeit.readText()) } catch (_: Exception) { emptyList() }
        angabenLaden(); wegNeu(); Ort.im { taeglichSichern() }
    }
    /** Name der Sicherung, falls die Datei mit den eigenen Listen beschädigt war. */
    var geholt = ""; private set
    private fun sicherungen() = File(Ort.daten, "sicherung").listFiles()?.filter { it.name.startsWith("meins-") }?.sortedByDescending { it.name } ?: emptyList()
    /** Je Tag eine Kopie von Herzen, Playlists und Stellen, die letzten 14. */
    private fun taeglichSichern() { if (!meins.isFile || meins.length() < 50) return; val o = File(Ort.daten, "sicherung").apply { mkdirs() }; val z = File(o, "meins-${java.time.LocalDate.now()}.json"); if (!z.isFile) meins.copyTo(z); sicherungen().drop(14).forEach { it.delete() }
        // Analysen kosten Stunden: einmal am Tag eine Kopie, erst daneben, dann getauscht
        for (f in listOf(analyse, klang)) { val k = File(o, f.name); if (f.length() > 0 && f.length() >= k.length() / 2 && System.currentTimeMillis() - k.lastModified() > 20 * 3600_000L) try { val t = File(o, f.name + ".neu"); f.copyTo(t, true); Files.move(t.toPath(), k.toPath(), StandardCopyOption.REPLACE_EXISTING); k.setLastModified(System.currentTimeMillis()) } catch (_: Exception) { } }
        val e = File(Ort.daten, "einstellungen.json"); val ez = File(o, "einstellungen-${java.time.LocalDate.now()}.json"); if (e.isFile && !ez.isFile) try { Json.lesen(e.readText()); e.copyTo(ez); o.listFiles()?.filter { it.name.startsWith("einstellungen-") }?.sortedByDescending { it.name }?.drop(5)?.forEach { it.delete() } } catch (_: Exception) { } }
    private fun meinsLesen(q: File) { val m = Json.lesen(q.readText()) as Map<*, *>
        for ((k, v) in m["herz"] as Map<*, *>) herz[s(k)] = z(v); for ((k, v) in m["album"] as Map<*, *>) herzAlbum[s(k)] = z(v); for ((k, v) in m["stelle"] as Map<*, *>) stelle[s(k)] = z(v); for ((k, v) in m["abo"] as Map<*, *>) abo[s(k)] = s(v)
            for (x in m["folge"] as List<*>) folge += s(x); for ((k, v) in m["stil"] as Map<*, *>) stil[s(k)] = v == true
            for (x in m["listen"] as List<*>) { val l = x as List<*>; pl[z(l[0])] = Playliste(z(l[0]), s(l[1]), "eigen", (l[2] as List<*>).map { s(it) }) }; plNr = maxOf(z(m["nr"]), pl.keys.maxOrNull() ?: 0) }
    private var sichertBald = false
    /** Eigenes speichern (kurz gesammelt) und dem Abgleich Bescheid geben. */
    private fun sichern() { melden(); Abgleichen.anstossen(); if (sichertBald) return; sichertBald = true; javax.swing.Timer(400) { sofortSichern() }.apply { isRepeats = false; start() } }
    fun sofortSichern() { sichertBald = false; val t = AbText.wert(mapOf("herz" to herz.mapValues { it.value.toDouble() }, "album" to herzAlbum.mapValues { it.value.toDouble() }, "stelle" to stelle.mapValues { it.value.toDouble() }, "abo" to abo, "folge" to folge.toList(), "stil" to stil, "nr" to plNr.toDouble(), "listen" to pl.values.map { listOf(it.id.toDouble(), it.name, it.titel) })); synchronized(meins) { Ort.schreiben(meins, t) } }

    /** Musik in den eigenen Ordnern; [titel] enthält dazu die Bandcamp-Käufe. */
    @Volatile private var lokal: Map<String, Titel> = emptyMap(); @Volatile private var mehrfach: Map<String, List<Titel>> = emptyMap(); @Volatile private var albumSchluessel: Set<String> = emptySet(); @Volatile private var markenJe: Map<String, List<String>> = emptyMap()
    /** Jedes Lied einmal, auch wenn es als Datei und bei Bandcamp da ist; ohne Platzhalter. */
    @Volatile var musik: List<Titel> = emptyList(); private set
    private fun setzen(l: List<Titel>) { lokal = l.associateBy { it.id }; ordnen() }
    /** Bei Bandcamp hat sich etwas geändert (nie auf dem Oberflächen-Faden, wenn die Sammlung groß ist). */
    fun bandcampNeu() { ordnen(); melden() }
    /** Die eigene Datei zu einem gestreamten Titel, wenn es sie gibt. */
    @Volatile private var dateiZu: Map<String, Titel> = emptyMap(); @Volatile private var kaufZu: Map<String, List<String>> = emptyMap(); @Volatile private var hauptZu: Map<String, String> = emptyMap()
    fun zwilling(t: Titel): Titel? = if (t.quelle == Quelle.LOKAL) t else dateiZu[t.id] ?: mehrfach[t.schluessel]?.firstOrNull { it.quelle == Quelle.LOKAL && (t.dauerMs == 0L || it.dauerMs == 0L || Math.abs(it.dauerMs - t.dauerMs) < 4000) }
    /** Cover von Bandcamp für eine Platte, die als Datei keins hat. */
    fun ersatzCover(album: String) = coverJe[album] ?: ""
    @Volatile private var coverJe: Map<String, String> = emptyMap()
    fun hatAlbum(schluessel: String) = schluessel in albumSchluessel
    /** Schlagworte eines Titels: die seines Bandcamp-Albums, auch wenn die Datei auf der Platte liegt. */
    fun marken(t: Titel): List<String> = markenJe[t.albumId] ?: listOf(t.genre).filter { it.isNotEmpty() }
    @Synchronized private fun ordnen() { val bc = Bc.titel(); val l = bc + lokal.values; ohneAngaben.clear(); mehrfach = if (bc.isEmpty()) emptyMap() else l.groupBy { it.schluessel }.filterValues { it.size > 1 }; titel = l.associateBy { it.id }; musik = (if (bc.isEmpty()) l else ohneDoppelte(l).filter { !Bc.istPlatz(it) }); jeAlbum = l.groupBy { it.albumId }.mapValues { e -> e.value.sortedWith(compareBy({ it.nr }, { it.name })) }; nachSchluessel = l.associate { Pair(it.schluessel, it.id) }
        // eigene Dateien und Käufe zusammenführen, auch wenn die Namen nicht genau gleich sind
        val eigene = albenAus(lokal.values.toList(), emptyMap()); val paar = if (Bc.alben.isEmpty()) emptyMap() else Paarung.alben(eigene, Bc.alben.values.toList()) { a -> (jeAlbum[a.id] ?: emptyList()).filter { !Bc.istPlatz(it) } }
        val dz = HashMap<String, Titel>(); for ((k, e) in paar.entries.groupBy({ it.value }, { it.key })) dz += Paarung.titel(e.flatMap { jeAlbum[it] ?: emptyList() }, (jeAlbum[k] ?: emptyList()).filter { !Bc.istPlatz(it) }); dateiZu = dz; kaufZu = dz.entries.groupBy({ it.value.id }, { it.key }); if (dz.isNotEmpty()) musik = musik.filter { it.id !in dz }
        val pl = zusammenlegen(eigene + Bc.alben.values) { a -> paar[a.id]?.let { Bc.alben[it]?.schluessel } ?: a.schluessel }; hauptZu = pl.filter { it.alle.size > 1 }.flatMap { p -> p.alle.map { it.schluessel to p.haupt.schluessel } }.toMap(); albumSchluessel = pl.mapTo(HashSet()) { it.haupt.schluessel }; markenJe = if (bc.isEmpty()) emptyMap() else HashMap<String, List<String>>().apply { val m = bcOhneOrte(Bc.alleMarken()); for (p in pl) { val w = p.alle.flatMap { m[it.id] ?: emptyList() }; if (w.isNotEmpty()) for (a in p.alle) put(a.id, (w + a.genre).filter { it.isNotEmpty() }.distinct()) } }
        coverJe = pl.filter { it.alle.size > 1 }.flatMap { p -> val c = p.alle.firstOrNull { it.cover.startsWith("http") }?.cover; if (c == null) emptyList() else p.alle.map { it.id to c } }.toMap(); 
        val sortiert = pl.sortedWith(compareBy({ it.haupt.kuenstler.lowercase() }, { it.haupt.jahr }, { it.haupt.name.lowercase() })); val k = wegListe(); wegVon = k; val x = if (k.isEmpty()) emptyList() else sortiert.filter { p -> p.alle.any { it.schluessel in k } }
        weg = x.flatMap { p -> p.alle.map { it.id } }.toHashSet(); alleAlben = sortiert; alben = if (x.isEmpty()) sortiert else sortiert.filter { it.haupt.id !in weg }; if (x.isNotEmpty()) musik = musik.filter { it.albumId !in weg } }
    /** Auch Podcast-Folgen und Hörbuch-Kapitel, die zwischen der Musik nie auftauchen. */
    fun wo(id: String): Titel? = titel[id] ?: Wort.titel(id)
    fun gehoertSetzen(t: Titel, an: Boolean) { if (an) { folge += t.id; stelle.remove(t.id) } else folge -= t.id; sichern() }
    fun eigenesSichern() = sichern()
    /** Beste Quelle zuerst; ist sie lückenhaft (nur ein paar Lieder als Datei), gewinnt die vollständige. */
    fun titelVon(p: Platte): List<Titel> { val l = p.alle.groupBy { it.quelle }.values.map { a -> a.flatMap { jeAlbum[it.id] ?: emptyList() }.distinctBy { it.schluessel } }.filter { it.isNotEmpty() }; val max = l.maxOfOrNull { it.size } ?: 0; return l.firstOrNull { it.size >= max * 0.9 } ?: emptyList() }
    fun platteVon(t: Titel) = alleAlben.firstOrNull { p -> p.alle.any { it.id == t.albumId } }

    // ---- Musikordner lesen ----
    private val liest = java.util.concurrent.atomic.AtomicBoolean(false)
    val liestGerade get() = liest.get()
    fun einlesen() { if (Umziehen.laeuft || !liest.compareAndSet(false, true)) return; Ort.im { try { lesen() } finally { liest.set(false); laeuft = ""; Taetigkeit.weg("einlesen"); melden() } } }
    private fun lesen() {
        laeuft = "Sieht deine Musikordner durch …"; Taetigkeit.setze("einlesen", "Sieht deine Musikordner durch"); melden(); val da = ArrayList<File>()
        for (o in Einst.ordner) File(o).walkTopDown().onEnter { !it.name.startsWith(".") && !it.name.startsWith("$") }.onFail { _, _ -> }.forEach { if (it.isFile && it.extension.lowercase() in AUDIO_ENDUNGEN && !it.name.startsWith("._") && !EigeneBuecher.istBuch(it.path)) da += it }
        // Ist die Festplatte gerade nicht da, bleibt der alte Bestand, statt leer zu werden
        val weg = Einst.ordner.filter { !File(it).isDirectory }.map { File(it).path }
        val alt = lokal; val neu = java.util.Collections.synchronizedList(ArrayList<Titel>()); alt.values.filterTo(neu) { t -> weg.any { t.ort.startsWith(it) } }
        val offen = ArrayList<File>(); for (f in da) { val t = alt["datei:" + f.path]; if (t != null && t.pfad == stempel(f)) neu += t else offen += f }
        if (offen.isNotEmpty()) { val n = java.util.concurrent.atomic.AtomicInteger(); val pool = Executors.newFixedThreadPool(2) { r -> Thread(r, "mukke-lesen").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
            for (f in offen) pool.execute { val t0 = System.nanoTime(); try { neu += ansehen(f) } catch (e: Exception) { e.printStackTrace() }; val k = n.incrementAndGet(); Taetigkeit.setze("einlesen", "Liest neue Lieder: $k von ${offen.size}", k / offen.size.toFloat()); if (k % 200 == 0) { laeuft = "Liest neue Lieder: $k von ${offen.size}"; melden() }; Ort.rast(t0, 1.0) }          // zwischendurch Luft lassen, damit andere Programme nichts merken
            pool.shutdown(); pool.awaitTermination(6, TimeUnit.HOURS) }
        val l = synchronized(neu) { neu.sortedBy { it.id } }; if (l.map { it.id + it.pfad } != alt.values.sortedBy { it.id }.map { it.id + it.pfad }) { setzen(l); bestandSchreiben(l) }
        Ort.echo("Bibliothek ${l.size} Titel, ${alben.size} Alben"); melden(); Abgleichen.anstossen(); Ansehen.anstossen()
    }
    @Synchronized private fun bestandSchreiben(l: Collection<Titel>) = Ort.schreiben(bestand, l.joinToString(",\n", "[", "]") { AbText.wert(listOf(it.id, it.name, it.kuenstler, it.album, it.albumId, it.nr.toDouble(), it.dauerMs.toDouble(), it.genre, it.jahr.toDouble(), it.hinzu.toDouble(), it.ort, it.cover, it.pfad)) })
    fun lokale(): Collection<Titel> = lokal.values
    /** Nach einem Umzug: dieselben Lieder unter neuem Ort, samt allem, was an ihnen hängt (Oberflächen-Faden, in einem Zug). Gibt alte Kennung → neuer Titel zurück. */
    fun umziehen(ort: (String) -> String, stempel: Map<String, String>, buch: Map<String, String>): Map<String, Titel> { val o = LinkedHashMap<String, Titel>(); val zeilen = StringBuilder(); val farben = StringBuilder()
        for (t in lokal.values) { val p = ort(t.ort); if (p == t.ort) continue; val n = t.copy(id = "datei:$p", ort = p, cover = if (t.cover == "datei:" + t.ort) "datei:$p" else t.cover, albumId = "ordner:" + File(p).parent + "|" + t.albumId.substringAfterLast('|'), pfad = stempel[p] ?: t.pfad); o[t.id] = n
            angaben(t.id)?.let { a -> nachMarke[marke(n)] = a; angaben[n.id] = a; zeilen.append(marke(n) + "\t" + zeile(a) + "\n"); if (a.klang.isNotEmpty()) farben.append(klangZeile(marke(n), a.klang)) } }
        synchronized(nachMarke) { analyse.appendText(zeilen.toString()); klang.appendText(farben.toString()) }
        val id = { x: String -> o[x]?.id ?: buch[x] ?: if (x.startsWith("datei:")) "datei:" + ort(x.substring(6)) else x }
        fun <V> LinkedHashMap<String, V>.um() { val alt = entries.map { id(it.key) to it.value }; clear(); for ((k, v) in alt) put(k, v) }
        herz.um(); stelle.um(); val f = folge.map(id); folge.clear(); folge += f; for ((k, p) in pl.entries.toList()) pl[k] = p.copy(titel = p.titel.map(id))
        verlauf = verlauf.map { g -> val n = id(g.id); if (n == g.id) g else Gehoert(g.zeit, n, g.sek, g.name, g.kuenstler, g.album) }; val v = verlauf; synchronized(hoerzeit) { Ort.schreiben(hoerzeit, AbVerlauf.schreiben(v)) }
        val l = lokal.values.map { o[it.id] ?: it }.sortedBy { it.id }; setzen(l); bestandSchreiben(l); melden(); Ort.echo("Umzug: ${o.size} Titel, ${buch.size} Kapitel"); return o }
    fun stempel(f: File) = "${f.length()}|${f.lastModified()}"
    /** Liegt die Datei nur in der Cloud (OneDrive „bei Bedarf“)? Dann nicht anfassen, sonst lüde Windows alles herunter. */
    fun nurCloud(f: File) = Ort.windows && try { (Files.getAttribute(f.toPath(), "dos:attributes") as Int) and 0x400000 != 0 } catch (_: Exception) { false }
    internal fun ansehen(f: File): Titel {
        val w = Einst.ordner.firstOrNull { f.path.startsWith(it) } ?: f.parent; val aus = ausPfad(Quelle.LOKAL, "", f.path.removePrefix(w).replace('\\', '/').trim('/'), f.length(), f.lastModified() / 1000, f.path)
        val g = HashMap<String, String>(); var ms = 0L; val selbst = if (nurCloud(f)) null else Schilder.lesen(f.path)
        if (selbst != null) { g["title"] = selbst.name; g["artist"] = selbst.kuenstler; g["album"] = selbst.album; g["track"] = "${selbst.nr}"; g["genre"] = selbst.genre; g["date"] = "${selbst.jahr}"; ms = selbst.dauerMs } else if (!nurCloud(f)) Werkzeug.lauf(Werkzeug.ffprobe, "-v", "error", "-show_entries", "format=duration:format_tags:stream_tags", "-of", "json", f.path)?.let { d -> val m = Json.lesen(d.toString(Charsets.UTF_8)) as Map<*, *>
            fun tags(x: Any?) { for ((k, v) in (x as? Map<*, *>)?.get("tags") as? Map<*, *> ?: return) g.putIfAbsent(s(k).lowercase(), s(v).trim()) }
            tags(m["format"]); (m["streams"] as? List<*>)?.forEach { tags(it) }; ms = ((s((m["format"] as? Map<*, *>)?.get("duration"))).toDoubleOrNull() ?: 0.0).times(1000).toLong() }
        val name = g["title"].orEmpty().ifEmpty { aus.name }; val k = g["artist"].orEmpty().ifEmpty { aus.kuenstler }; val album = g["album"].orEmpty().ifEmpty { aus.album }
        return Titel("datei:" + f.path, Quelle.LOKAL, name, k, album, "ordner:" + f.parent + "|" + normTitel(album), g["track"].orEmpty().substringBefore('/').toIntOrNull()?.takeIf { it > 0 } ?: aus.nr, ms, g["genre"].orEmpty(), Regex("\\d{4}").find(g["date"] ?: g["year"] ?: "")?.value?.toInt() ?: 0, f.lastModified() / 1000, f.path, "datei:" + f.path, stempel(f)) }

    // ---- Herzen, Playlists … (Oberflächen-Faden) ----
    // Dasselbe Lied als Datei und bei Bandcamp hat ein gemeinsames Herz
    private fun gleiche(id: String): List<String> = (kaufZu[id] ?: emptyList()) + listOfNotNull(dateiZu[id]?.id)
    fun istHerz(t: Titel) = herz.containsKey(t.id) || gleiche(t.id).any { herz.containsKey(it) } || mehrfach[t.schluessel]?.any { herz.containsKey(it.id) } == true
    fun herzen(t: Titel, an: Boolean = !istHerz(t)) { if (an) herz[t.id] = System.currentTimeMillis() else for (x in herz.keys.toList()) if (x == t.id || titel[x]?.schluessel == t.schluessel || x in gleiche(t.id)) herz.remove(x); sichern() }
    fun herzTitel() = herz.entries.sortedByDescending { it.value }.mapNotNull { titel[it.key]?.let { t -> zwilling(t) ?: t } }.distinctBy { it.id }
    fun istHerzAlbum(p: Platte) = p.alle.any { herzAlbum.containsKey(it.schluessel) }
    fun herzen(p: Platte) { if (istHerzAlbum(p)) p.alle.forEach { herzAlbum.remove(it.schluessel) } else herzAlbum[p.haupt.schluessel] = System.currentTimeMillis(); sichern() }
    /** Ist ein Kauf schon (fast) ganz als Datei da? */
    fun kaufDa(id: String): Boolean { val p = alleAlben.firstOrNull { x -> x.alle.any { it.id == id } } ?: return false; val eigen = p.alle.filter { it.quelle == Quelle.LOKAL }.sumOf { jeAlbum[it.id]?.size ?: 0 }; val kauf = (jeAlbum[id] ?: emptyList()).count { !Bc.istPlatz(it) }; return eigen > 0 && (kauf == 0 || eigen >= kauf * 0.9) }
    fun herzAlben(): List<Platte> { val nach = alben.associateBy { it.haupt.schluessel }; return herzAlbum.entries.sortedByDescending { it.value }.mapNotNull { nach[it.key] ?: nach[hauptZu[it.key]] }.distinct() }
    /** Eigene, danach die von Bandcamp (negative Nummer; ändern lassen sie sich nur dort). */
    val playlists: List<Playliste> get() = pl.values.sortedByDescending { it.id } + Bc.listen; val eigene: List<Playliste> get() = pl.values.sortedByDescending { it.id }
    fun playlist(nr: Long) = pl[nr] ?: if (nr < 0) Bc.listen.firstOrNull { it.id == nr } else null; fun sichtbar(p: Playliste) = p.titel.mapNotNull { titel[it] }
    fun neuePlaylist(name: String, ids: List<String>): Long { pl[++plNr] = Playliste(plNr, name, "eigen", ids); sichern(); return plNr }
    fun setzePlaylist(nr: Long, name: String? = null, ids: List<String>? = null) { if (nr < 0) Spieler.hinweis("Bandcamp-Playlists lassen sich nur auf Bandcamp ändern", null); val p = pl[nr] ?: return; pl[nr] = p.copy(name = name ?: p.name, titel = ids ?: p.titel); sichern() }
    fun loeschePlaylist(nr: Long) { if (nr < 0) Spieler.hinweis("Bandcamp-Playlists lassen sich nur auf Bandcamp ändern", null); pl.remove(nr); sichern() }
    fun stelleVon(id: String) = stelle[id] ?: 0
    fun setzeStelle(id: String, ms: Long) { if (ms <= 0) { if (stelle.remove(id) == null) return } else { stelle.remove(id); stelle[id] = ms }; sichern() }
    fun weiterhoeren() = stelle.entries.reversed().mapNotNull { e -> wo(e.key)?.let { Pair(it, e.value) } }
    fun gehoertDazu(t: Titel, sek: Int) { verlauf = verlauf + Gehoert(System.currentTimeMillis() / 1000, t.id, sek, t.name, t.kuenstler, t.album); val v = verlauf; Ort.im { synchronized(hoerzeit) { Ort.schreiben(hoerzeit, AbVerlauf.schreiben(v)) } }; melden() }
    fun verlaufDazu(l: List<Gehoert>) { verlauf = (verlauf + l).sortedBy { it.zeit }; val v = verlauf; Ort.im { synchronized(hoerzeit) { Ort.schreiben(hoerzeit, AbVerlauf.schreiben(v)) } }; melden() }
    /** Gemerkt, solange sich nichts ändert: Vom Handy kommen Tausende Einträge, die es hier gar nicht gibt. */
    private var zuletztVon: List<Any> = emptyList(); private var zuletztListe = emptyList<Titel>()
    fun zuletzt(n: Int): List<Titel> { val von = listOf(verlauf, titel, n); if (zuletztVon.size != 3 || zuletztVon[0] !== verlauf || zuletztVon[1] !== titel || zuletztVon[2] != n) { zuletztListe = zuletztSuchen(n); zuletztVon = von }; return zuletztListe }
    private fun zuletztSuchen(n: Int) = verlauf.asReversed().asSequence().mapNotNull { titel[it.id] ?: nachSchluessel[normName(it.kuenstler) + "|" + normTitel(it.name)]?.let { i -> titel[i] } }.take(3000 + n).distinctBy { it.id }.take(n).toList()

    // ---- Analyse ----
    // Eine Datei, an die nur angehängt wird, statt einer je Lied: schnell gelesen, und ein Absturz kostet höchstens die letzte Zeile
    private fun marke(t: Titel) = Integer.toHexString((t.id + t.pfad).hashCode()) + java.lang.Long.toHexString(t.dauerMs)
    private val nachMarke = ConcurrentHashMap<String, Angaben>()
    private fun zeile(a: Angaben) = listOf(a.stand, a.bpm, a.tonart, a.lufs, a.anfang, a.ende, a.einklang, a.ausklang, a.bpmVorn, a.beatVorn, a.bpmHinten, a.beatHinten, a.dauer, java.util.Base64.getEncoder().encodeToString(a.welle)).joinToString("\t")
    private fun ausZeile(z: List<String>): Angaben? = if (z.size != 14 || (z[0].toIntOrNull() ?: 0) !in 1..ANALYSE_STAND) null else Angaben(z[1].toFloat(), z[2], z[3].toFloat(), z[4].toInt(), z[5].toInt(), z[6].toInt(), z[7].toInt(), z[8].toFloat(), z[9].toInt(), z[10].toFloat(), z[11].toInt(), z[12].toInt(), java.util.Base64.getDecoder().decode(z[13]), z[0].toInt())
    private fun klangLaden(): Map<String, ByteArray> { val o = HashMap<String, ByteArray>(); var n = 0; if (klang.isFile) klang.forEachLine { l -> n++; try { o[l.substringBefore('\t')] = java.util.Base64.getDecoder().decode(l.substringAfter('\t')) } catch (_: Exception) { } }
        if (n > o.size * 2 + 500) Ort.schreiben(klang, o.entries.joinToString("") { klangZeile(it.key, it.value) }); return o }
    private fun klangZeile(m: String, k: ByteArray) = m + "\t" + java.util.Base64.getEncoder().encodeToString(k) + "\n"
    /** Zeilen einer neueren Fassung: Läuft einmal eine ältere (frisch installiert), bleiben sie stehen, statt verloren zu gehen. */
    private val neuere = LinkedHashMap<String, String>()
    private fun angabenLaden() { for (f in listOf(analyse, klang)) { val s = File(File(Ort.daten, "sicherung"), f.name); try { if (s.isFile && f.length() < s.length() / 2) { s.copyTo(f, true); Ort.echo("${f.name} aus der Sicherung geholt") } } catch (_: Exception) { } }
        val farbe = klangLaden(); var n = 0; if (analyse.isFile) analyse.forEachLine { l -> n++; try { val m = l.substringBefore('\t'); val a = ausZeile(l.substringAfter('\t').split('\t')); if (a != null) nachMarke[m] = a else if ((l.split('\t').getOrNull(1)?.toIntOrNull() ?: 0) > ANALYSE_STAND) neuere[m] = l } catch (_: Exception) { } }
        val alt = File(Ort.daten, "analyse"); if (alt.isDirectory) { alt.listFiles()?.forEach { f -> try { ausZeile(f.readText().split('\t'))?.let { nachMarke[f.name.removeSuffix(".txt")] = it } } catch (_: Exception) { } }; n = Int.MAX_VALUE }
        if (n > (nachMarke.size + neuere.size) * 2 + 500) { Ort.schreiben(analyse, nachMarke.entries.joinToString("") { it.key + "\t" + zeile(it.value) + "\n" } + neuere.values.joinToString("") { it + "\n" }); alt.deleteRecursively() }
        for ((m, k) in farbe) nachMarke[m]?.let { nachMarke[m] = it.copy(klang = k) } }
    private val ohneAngaben = ConcurrentHashMap.newKeySet<String>()          // schon nachgesehen: steht nichts auf der Platte
    fun angaben(id: String): Angaben? = angaben[id] ?: if (id in ohneAngaben) null else angabenLesen(id).also { if (it == null) ohneAngaben += id }
    private fun angabenLesen(id: String): Angaben? = titel[id]?.let { t -> (nachMarke[marke(t)] ?: if (t.quelle == Quelle.BANDCAMP) zwilling(t)?.let { nachMarke[marke(it)] } else null)?.also { angaben[id] = it } }
    fun angabenSetzen(t: Titel, a: Angaben) { angaben[t.id] = a; ohneAngaben -= t.id; nachMarke[marke(t)] = a; synchronized(nachMarke) { analyse.appendText(marke(t) + "\t" + zeile(a) + "\n"); if (a.klang.isNotEmpty()) klang.appendText(klangZeile(marke(t), a.klang)) }; melden() }

    // ---- Genre-Knöpfe (gleiche Regeln wie auf dem Handy) ----
    private fun frage(t: Titel) = StilFrage(marken(t), t.name, angaben[t.id])
    private var bildVon: List<Any> = emptyList(); private var bildZeit = 0L; @Volatile private var bildDa: GenreBild? = null
    /** Zuletzt gerechnet; sofort da, nie auf den Hintergrund warten. */
    val genres: GenreBild? get() = bildDa
    /** Die ganze Sammlung nach Genres (Hintergrund). Läuft gerade die Analyse, höchstens einmal je Minute neu. */
    @Synchronized private fun genreBild(): GenreBild { val von = listOf<Any>(musik, HashMap(stil), angaben.size, Ansehen.fertigeZahl()); val j = System.currentTimeMillis(); bildDa?.let { if (bildVon == von || bildVon.size == 4 && bildVon[0] === von[0] && bildVon[1] == von[1] && j - bildZeit < 60_000 && Ansehen.offeneZahl() > 0) return it }
        val h = HashMap<String, Map<String, Boolean>>(); for ((k, v) in HashMap(stil)) { val a = k.substringBefore('\t'); h[a] = (h[a] ?: emptyMap()) + (k.substringAfter('\t') to v) }; val alb = HashMap<String, String>(); if (h.isNotEmpty()) for (p in alben) for (a in p.alle) alb[a.id] = p.haupt.schluessel
        return Genres.rechnen(musik, { marken(it) }, { angaben(it) }, { h[alb[it.albumId]] ?: emptyMap() }).also { bildDa = it; bildVon = von; bildZeit = System.currentTimeMillis(); Ort.echo("Genres: ${it.je.size - it.offen} von ${it.je.size} zugeordnet, ${it.geahnt.size} nach Klang oder Künstler, ${bildZeit - j} ms") } }
    fun genresRechnen() = genreBild()
    /** Ändert sich, wenn die Genres neu gerechnet werden sollten: vorn von Hand Gesetztes, dahinter Analysiertes. */
    fun genreStand() = "${HashMap(stil).hashCode()}|${angaben.size}|${Ansehen.fertigeZahl()}"
    fun stilTitel(name: String): List<Titel> = genreBild().titel[name] ?: emptyList()
    /** Genres je Album: ein Genre zählt, wenn mindestens ein Drittel der Titel dazu passt. */
    fun albumAngaben(l: List<Platte>): AlbumAngaben { val g0 = genreBild(); val st = HashMap<String, Set<String>>(); val w = HashMap<String, List<String>>()
        for (p in l) { val t = titelVon(p); val s = p.haupt.schluessel; val roh = t.flatMap { x -> marken(x).flatMap { it.split(',', ';', '/') } }.map { it.trim() }.filter { it.length > 1 }.distinctBy { Stile.marke(it) }; if (roh.isNotEmpty()) w[s] = roh; val z = HashMap<String, Int>(); for (x in t) for (n in g0.je[x.id] ?: emptySet()) z[n] = (z[n] ?: 0) + 1; val g = z.filterValues { it * 3 >= t.size }.keys; if (g.isNotEmpty()) st[s] = HashSet(g) }; val zeit = HashMap<String, Long>(); val von = HashMap<String, String>(); for (p in l) for (t in titelVon(p)) von[t.id] = p.haupt.schluessel; for (g in verlauf) von[g.id]?.let { zeit[it] = (zeit[it] ?: 0L) + g.sek }; return AlbumAngaben(st, w, zeit) }
    fun stilMix(name: String): List<Titel> { val s = Stile.von(name); val l = stilTitel(name); if (name != "Sleep") Ansehen.zuerst(l); val m = Becher.merken(name, if (name == "Sleep") Vorschlaege.wuerfeln(name, l, 60, ordnen = false) else Vorschlaege.wuerfeln(name, l, Wuerfel.LANG, if (s == null || s.teile.isEmpty()) null else { t -> Stile.richtungen(s, frage(t)) }, s?.teile?.size ?: 0)); Ort.echo("Gewürfelt $name: ${m.size} von ${l.size}, ${Becher.thema(name)}"); return if (name == "Sleep") { if (l.size < 60) Ansehen.wuenschen(musik.filter { angaben[it.id] == null && Stile.schlafKandidat(marken(it)) }.shuffled().take(40)); Nacht.merken(Stile.schlafOrdnen(m) { angaben(it) }) } else m }

    // ---- Für den Abgleich ----
    override fun titel(id: String) = wo(id); override fun finde(r: LiedRef) = nachSchluessel[r.schluessel]
    override fun herzen() = herz.toList(); override fun herz(id: String, an: Boolean, zeit: Long) { if (an) herz[id] = zeit else herz.remove(id) }
    override fun alben() = herzAlbum.toList(); override fun album(schluessel: String, an: Boolean) { if (an) herzAlbum[schluessel] = System.currentTimeMillis() else herzAlbum.remove(schluessel) }
    override fun listen() = pl.values.toList(); override fun listeNeu(name: String, titel: List<String>): Long { pl[++plNr] = Playliste(plNr, name, "eigen", titel); return plNr }
    override fun listeSetzen(nr: Long, name: String, titel: List<String>) { pl[nr] = Playliste(nr, name, "eigen", titel) }; override fun listeWeg(nr: Long) { pl.remove(nr) }
    override fun stellen(): Map<String, Long> = stelle; override fun stelle(id: String, ms: Long) { if (ms > 0) stelle[id] = ms else stelle.remove(id) }
    override fun abos(): Map<String, String> = abo; override fun abo(adresse: String, an: Boolean) { if (an) abo[adresse] = adresse else abo.remove(adresse) }
    override fun gehoert(): Set<String> = folge; override fun gehoert(id: String, an: Boolean) { if (an) folge += id else folge -= id }
    override fun stile(): Map<String, Boolean> = stil; override fun stil(k: String, an: Boolean?) { if (an == null) stil.remove(k) else stil[k] = an }
    override fun fertig() { sofortSichern(); melden(); wegNeu(); if (abo.keys != Wort.podcasts.mapTo(HashSet()) { it.adresse }) Wort.auffrischen() }
}

/** Bilder: Cover aus der Datei oder dem Ordner, verkleinert zwischengespeichert. */
object Bilder {
    private var belegt = 0L
    private val da = object : LinkedHashMap<String, java.awt.image.BufferedImage>(64, 0.75f, true) { override fun put(key: String, value: java.awt.image.BufferedImage): java.awt.image.BufferedImage? { belegt += value.width * value.height * 4L; val alt = super.put(key, value); if (alt != null) belegt -= alt.width * alt.height * 4L; return alt }
        // höchstens 80 MB Bilder im Speicher
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, java.awt.image.BufferedImage>?): Boolean { val i = entries.iterator(); while (belegt > 80_000_000 && size > 8 && i.hasNext()) { belegt -= i.next().value.let { it.width * it.height * 4L }; i.remove() }; return false } }
    private val unterwegs = HashSet<String>(); private val ohne = HashSet<String>()
    fun holen(t: Titel?, kante: Int, neu: () -> Unit): java.awt.image.BufferedImage? { if (t == null) return null; val k = "${t.albumId}|$kante"
        if (t.cover.startsWith("http")) return netz(t.cover, kante, neu); if (t.quelle != Quelle.LOKAL && t.quelle != Quelle.BUCH) return null; synchronized(da) { da[k]?.let { return it }; if (t.albumId !in ohne && !unterwegs.add(k)) return null; t.albumId in ohne }.let { if (it) return netz(Bib.ersatzCover(t.albumId), kante, neu) }
        Ort.bilder.execute { val b = try { lesen(t, kante) } catch (_: Exception) { null }; synchronized(da) { unterwegs -= k; if (b != null) da[k] = b else ohne += t.albumId }; if (b != null || Bib.ersatzCover(t.albumId).isNotEmpty()) Ort.oben(neu) }; return null }
    /** Bild aus dem Netz (Podcast, Hörbuch, Bandcamp); bleibt auf der Platte. */
    fun netz(url: String, kante: Int, neu: () -> Unit): java.awt.image.BufferedImage? { if (!url.startsWith("http")) return null; val k = "$url|$kante"; synchronized(da) { da[k]?.let { return it }; if (url in ohne || !unterwegs.add(k)) return null }
        Ort.bilder.execute { val b = try { val h = File(Ort.cover, "n-" + Rss.kurz(url)); if (!h.isFile) { val n = File(h.path + "." + System.nanoTime()); if (Netz.laden(Adresse(url), n)) n.renameTo(h) }; javax.imageio.ImageIO.read(h)?.let { klein(it, kante) } } catch (_: Exception) { null }; synchronized(da) { unterwegs -= k; if (b != null) da[k] = b else ohne += url }; if (b != null) Ort.oben(neu) }; return null }
    private fun lesen(t: Titel, kante: Int): java.awt.image.BufferedImage? {
        val h = File(Ort.cover, Integer.toHexString(t.albumId.hashCode()) + "-" + t.albumId.length + ".jpg")
        if (!h.isFile) { val o = File(t.ort).parentFile; val f = File(t.ort); val bild = o?.listFiles()?.firstOrNull { Regex("(?i)(cover|folder|front|album(art)?)\\.(jpe?g|png)").matches(it.name) }
            val roh = if (bild != null) bild.path else if (Bib.nurCloud(f)) return null else f.path
            val d = Werkzeug.lauf(Werkzeug.ffmpeg, "-v", "error", "-nostdin", "-i", roh, "-map", "0:v:0", "-frames:v", "1", "-vf", "scale='min(900,iw)':-2", "-f", "image2pipe", "-c:v", "mjpeg", "-q:v", "3", "-") ?: return null; if (d.size < 100) return null; val n = File(h.path + "." + Thread.currentThread().id); n.writeBytes(d); Files.move(n.toPath(), h.toPath(), StandardCopyOption.REPLACE_EXISTING) }
        return klein(javax.imageio.ImageIO.read(h) ?: return null, kante) }
    private fun klein(q: java.awt.image.BufferedImage, kante: Int): java.awt.image.BufferedImage { val s = minOf(q.width, q.height); val aus = java.awt.image.BufferedImage(kante, kante, java.awt.image.BufferedImage.TYPE_INT_RGB)
        // in Halbschritten verkleinern, sonst flimmert es
        var z = q.getSubimage((q.width - s) / 2, (q.height - s) / 2, s, s); while (z.width / 2 >= kante) { val k = java.awt.image.BufferedImage(z.width / 2, z.width / 2, java.awt.image.BufferedImage.TYPE_INT_RGB); val g = k.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR); g.drawImage(z, 0, 0, k.width, k.width, null); g.dispose(); z = k }
        val g = aus.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC); g.drawImage(z, 0, 0, kante, kante, null); g.dispose(); return aus }
}

/** Hält diesen PC mit den anderen Geräten gleich. Bestand lesen und ändern nur auf dem Oberflächen-Faden. */
object Abgleichen {
    @Volatile var fehler = ""; private set
    @Volatile var zuletzt = 0L; private set
    val an get() = Einst.text("abOrt").isNotEmpty(); val andere: List<String> get() = kern?.andere ?: emptyList()
    private var kern: Abgleicher? = null; private var ueber: AbUebersetzer? = null; private var ort: Ablage? = null; private val datei = File(Ort.daten, "abgleich.json"); private val kiste = File(Ort.daten, "abgleich")
    private var naechster: java.util.concurrent.ScheduledFuture<*>? = null; private var verlaufZeit = 0L; private val fassungen = HashMap<String, String>()
    private class Oben(private val u: AbUebersetzer) : AbLokal { private fun <T> auf(f: () -> T): T { var r: T? = null; var x: Throwable? = null; javax.swing.SwingUtilities.invokeAndWait { try { r = f() } catch (e: Throwable) { x = e } }; x?.let { throw it }; @Suppress("UNCHECKED_CAST") return r as T }
        override fun stand() = auf { u.stand() }; override fun zeit(schluessel: String) = auf { u.zeit(schluessel) }; override fun vorbereiten(fremd: Map<String, Any?>) = auf { u.vorbereiten(fremd) }; override fun anwenden(neu: Map<String, Any?>) = auf { u.anwenden(neu) } }
    private fun bereit() { if (kern != null) return; if (Einst.text("abGeraet").isEmpty()) Einst.setzen("abGeraet", java.util.UUID.randomUUID().toString().take(8))
        ort = GitHubAblage(Einst.text("abOrt"), Tresor.lesen()); val u = AbUebersetzer(Bib); val k = Abgleicher(Einst.text("abGeraet"), name(), Oben(u)); try { val m = Json.lesen(datei.readText()) as Map<*, *>; u.erinnern(m["u"] as String); k.erinnern(m["k"] as String) } catch (_: Exception) { }; k.schritt = { s, x -> Taetigkeit.setze("abgleich", "Abgleich: $s", x) }; ueber = u; kern = k }
    fun name() = Einst.text("abName").ifEmpty { System.getenv("COMPUTERNAME") ?: "Computer" }
    @Synchronized fun anstossen(ms: Long = 2000) { if (!an) return; naechster?.cancel(false); naechster = Ort.spaeter.schedule({ Ort.im { lauf(); anstossen(if (fehler.isEmpty()) 20_000 else 60_000) } }, ms, TimeUnit.MILLISECONDS) }
    private val riegel = Any()
    /** Der eigene Stand ist verloren oder alt: beim nächsten Mal zusammenführen wie beim ersten Mal, statt Fehlendes als „gelöscht“ weiterzugeben. */
    fun vonVorn() { datei.delete() }
    fun lauf(): String? = synchronized(riegel) { try { laufJetzt() } finally { Taetigkeit.weg("abgleich") } }
    private fun laufJetzt(): String? { return try { if (!an) return null; bereit(); val k = kern!!; val s = { t: String -> Ort.schreiben(datei, "{\"u\":" + Json.text(ueber!!.merken()) + ",\"k\":" + Json.text(t) + "}") }
        val anders = try { k.abgleichen(ort!!, s) } catch (x: Exception) { if (k.erfassen(Oben(ueber!!).stand())) s(k.merken()); throw x }
        Taetigkeit.setze("abgleich", "Abgleich: Hörzeit", 0.93f); verlauf(ort!!); analysen(ort!!); fehler = ""; zuletzt = System.currentTimeMillis(); Ort.echo(if (anders) "Abgleich übernommen" else "Abgleich fertig"); if (anders) Bib.melden(); null } catch (x: Exception) { fehler = x.message ?: "Ging nicht"; Ort.echo("Abgleich Fehler $fehler"); fehler } }
    private fun verlauf(o: Ablage) { val j = System.currentTimeMillis(); if (j - verlaufZeit < 600_000) return; verlaufZeit = j; kiste.mkdirs(); val meine = AbVerlauf.datei(Einst.text("abGeraet")); val fremd = ArrayList<Gehoert>()
        for ((d, f) in o.liste()) { if (!d.startsWith("verlauf-") || d == meine || !Regex("[\\w.-]+").matches(d)) continue; val h = File(kiste, d); if (fassungen[d] != f || !h.isFile) { h.writeText(o.lesen(d)); fassungen[d] = f }; fremd += AbVerlauf.lesen(h.readText()) }
        val s = fremd.mapTo(HashSet()) { AbVerlauf.schluessel(it) }; val alt = Bib.verlauf; val da = alt.mapTo(HashSet()) { AbVerlauf.schluessel(it) }
        val neu = Sicherungsregeln.verlauf(fremd.filter { AbVerlauf.schluessel(it) !in da }, { Bib.titel[it]?.name }, { g -> Bib.finde(LiedRef("", g.kuenstler, g.name, 0)) }, j / 1000); if (neu.isNotEmpty()) Ort.oben { Bib.verlaufDazu(neu) }
        val t = AbVerlauf.schreiben(alt.filter { AbVerlauf.schluessel(it) !in s }); val h = File(kiste, meine); if (!h.isFile || h.readText() != t) { o.schreiben(meine, t); h.writeText(t) } }
    private var analyseZeit = 0L; private var analyseZahl = -1; private var analyseGab = 0L
    /** Der Scan ist durch: beim nächsten Mal gleich abgeben. */
    fun analysenFertig() { analyseZeit = 0; analyseGab = 0; anstossen() }
    private fun analysen(o: Ablage) { val j = System.currentTimeMillis(); if (j - analyseZeit < 30 * 60_000) return; analyseZeit = j; kiste.mkdirs(); val meine = AbAnalyse.datei(Einst.text("abGeraet")); val fremd = HashMap<String, Angaben>()
        for ((d, f) in o.liste()) { if (!d.startsWith("analyse-") || d == meine || !Regex("[\\w.-]+").matches(d)) continue; val h = File(kiste, d); if (fassungen[d] != f || !h.isFile) { h.writeText(o.lesen(d)); fassungen[d] = f }; for ((k, a) in AbAnalyse.lesen(h.readText())) if ((fremd[k]?.stand ?: 0) < a.stand) fremd[k] = a }
        val l = Bib.musik + Bib.ausgeblendet().flatMap { Bib.titelVon(it) }; val neu = AbAnalyse.dazu(fremd, l) { Bib.angaben(it) }; for ((t, a) in neu) Bib.angabenSetzen(t, a); if (neu.isNotEmpty()) Ort.echo("Analysen von anderen Geräten: ${neu.size}")
        val eigen = AbAnalyse.eigene(l, fremd) { Bib.angaben(it) }; val h = File(kiste, meine); if (eigen.isNotEmpty() && eigen.size != analyseZahl && (j - analyseGab > 6 * 3600_000 || !h.isFile)) { val t = AbAnalyse.schreiben(eigen); if (!h.isFile || h.readText() != t) { o.schreiben(meine, t); h.writeText(t) }; analyseZahl = eigen.size; analyseGab = j; Ort.echo("Analysen abgegeben: ${eigen.size}") } }
    /** Prüft und richtet ein (Hintergrund); wirft mit verständlichem Text. */
    fun einrichten(repo: String, schluessel: String) { if (repo.isEmpty()) { synchronized(riegel) { kern = null; ort = null; Einst.setzen("abOrt", ""); Tresor.setzen(""); datei.delete(); kiste.deleteRecursively(); fehler = "" }; return }
        GitHubAblage(repo, schluessel).pruefen(); synchronized(riegel) { Tresor.setzen(schluessel); kern = null; datei.delete(); kiste.deleteRecursively(); fassungen.clear(); verlaufZeit = 0; Einst.setzen("abOrt", repo) }; lauf()?.let { throw QuellFehler(it) }; anstossen(20_000) }
}
