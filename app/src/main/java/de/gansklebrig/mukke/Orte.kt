package de.gansklebrig.mukke

import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Wohin Geladenes kommt: Handy, SD-Karte oder ein eigener Ordner. */
enum class Fach(val titel: String) { MUSIK("Musik"), BUECHER("Hörbücher"), PODCASTS("Podcasts") }

object Orte {
    private val e get() = App.einst
    val handy: File get() = Environment.getExternalStorageDirectory()
    /** Oberste Ordner aller Speicher: Handy, danach die SD-Karte. */
    fun speicher(): List<File> = listOf(handy) + App.ctx.getExternalFilesDirs(null).drop(1).filterNotNull().map { File(it.path.substringBefore("/Android/")) }
    fun ort(f: Fach): File = when (f) { Fach.MUSIK -> App.lader.wurzel(); Fach.BUECHER -> File(e.buchOrdner.ifEmpty { File(handy, "Audiobooks").path }); Fach.PODCASTS -> App.podcasts.ordner() }
    fun setzen(f: Fach, o: File) { when (f) { Fach.MUSIK -> e.musikOrdner = o.path; Fach.PODCASTS -> e.podOrdner = o.path; Fach.BUECHER -> { e.buchOrdner = o.path; if (!Buecher.vonAllein(o.path + "/")) e.buchOrte = (e.buchOrte.split('\n') + o.path).filter { it.isNotEmpty() }.distinct().joinToString("\n") } } }
    fun vorschlaege(f: Fach): List<File> = when (f) { Fach.MUSIK -> speicher().map { File(it, "Music/Mukke") }; Fach.BUECHER -> speicher().map { File(it, "Audiobooks") }; Fach.PODCASTS -> App.ctx.getExternalFilesDirs(null).filterNotNull().map { File(it, "Podcasts") } }.filter { it.path != ort(f).path }
    fun lesbar(o: File): String { val s = speicher(); val i = s.indexOfFirst { Umzug.liegtIn(o.path, it.path) }; val w = if (i < 0) return o.path else if (i == 0) "Handy" else "SD-Karte"; val r = o.path.removePrefix(s[i].path).trim('/'); return if (r.startsWith("Android/")) "$w, im Bereich von Mukke" else (listOf(w) + r.split('/').filter { it.isNotEmpty() }).joinToString(" › ") }
    /** Android lässt Apps Ton-Dateien nur in bestimmten Ordnern ablegen. Ausprobieren ist verlässlicher als jede Liste. */
    fun geht(o: File): Boolean { val p = File(o, "mukke-probe.mp3"); return try { (o.isDirectory || o.mkdirs()) && run { p.writeBytes(ByteArray(16)); p.length() == 16L } } catch (_: Exception) { false } finally { p.delete() } }
    /** Was der Android-Ordnerwähler liefert, als Pfad; null = kein Ordner auf Handy oder Karte. */
    fun pfad(u: Uri, f: Fach): File? { val d = try { DocumentsContract.getTreeDocumentId(u) } catch (_: Exception) { return null }; if (u.authority != "com.android.externalstorage.documents" || ':' !in d) return null; val v = d.substringBefore(':'); val r = d.substringAfter(':').trim('/'); val w = if (v == "primary") handy else speicher().firstOrNull { it.name.equals(v, true) } ?: return null
        // ein Hauptordner wie „Music“ bekommt einen eigenen Unterordner, damit sich nichts vermischt
        return if (r.isEmpty()) File(w, if (f == Fach.MUSIK) "Music/Mukke" else "Audiobooks") else if ('/' in r || r.equals("Audiobooks", true)) File(w, r) else File(File(w, r), if (f == Fach.MUSIK) "Mukke" else "Hörbücher") }
    /** Für Androids Medien-Ablage: Speicher und Ordner darin. */
    fun ablage(o: File): Pair<String, String> { val w = speicher().firstOrNull { Umzug.liegtIn(o.path, it.path) } ?: handy; return Pair(if (w == handy) MediaStore.VOLUME_EXTERNAL_PRIMARY else w.name.lowercase(), o.path.removePrefix(w.path).trim('/')) }
}

/** Der Umzug auf dem Handy. Läuft im [LadeDienst]; unterbrochen geht er beim nächsten Öffnen weiter. */
object UmzugHandy {
    private val e get() = App.einst
    @Volatile var laeuft = false; private set
    @Volatile private var halt = false; @Volatile private var pause = false
    private val merkzettel get() = File(App.ctx.filesDir, "umzug.txt")
    /** Solange ein Umzug offen ist, lesen weder Bibliothek noch Abgleich neu: Sonst sähe es aus, als wären Lieder gelöscht. */
    val offen get() = e.umzug.isNotEmpty()
    fun anhalten() { halt = true }
    /** Android nimmt dem Dienst die Zeit. */
    fun unterbrechen() { if (laeuft) { pause = true; halt = true } }

    fun los(f: Fach, von: File, nach: File) { App.im { val l = App.bib.titel.values.filter { (it.quelle == Quelle.LOKAL || it.quelle == Quelle.BUCH) && Umzug.liegtIn(it.pfad, von.path) }; merkzettel.writeText(l.joinToString("\n") { listOf(it.id, it.albumId, it.ort, it.pfad.replace('\n', ' ')).joinToString("\t") }); e.umzug = listOf(f.name, von.path, nach.path).joinToString("\n"); Orte.setzen(f, nach); starten() } }
    fun fortsetzen() { if (offen && !laeuft) starten() }
    private fun starten() { App.oben { try { App.ctx.startForegroundService(Intent(App.ctx, LadeDienst::class.java)) } catch (_: Exception) { App.lang { arbeiten { } } } } }          // darf der Dienst gerade nicht starten, geht es ohne ihn

    /** Vom Dienst, im Hintergrund. */
    fun arbeiten(zeigen: (Lader.Stand) -> Unit) { synchronized(this) { if (laeuft || !offen) return; laeuft = true }; halt = false; pause = false; var s: String? = null
        try { s = arbeit(zeigen) } catch (x: Exception) { android.util.Log.w("Mukke", "Umzug", x); s = "Der Umzug stockt. Er geht beim nächsten Öffnen weiter" } finally { laeuft = false; Taetigkeit.weg("umzug") }
        if (s != null) { App.echo("Umzug: $s"); App.oben { App.spieler.hinweis(s) } }; if (!offen) { App.bib.lokalLesen(); App.bib.melden(); App.analyse.anstossen(); App.lader.lesen(); App.oben { App.lader.melden() } } }

    private fun arbeit(zeigen: (Lader.Stand) -> Unit): String? { val m = e.umzug.split('\n'); val f = Fach.entries.firstOrNull { it.name == m[0] }; if (f == null || m.size != 3) { e.umzug = ""; return null }; val von = File(m[1]); val nach = File(m[2])
        App.lader.unterbrechen(); var n = 0; while (App.lader.arbeitet && n++ < 300) Thread.sleep(100)
        val t0 = System.nanoTime(); var letzte = 0L; val b = if (von.isDirectory && (nach.isDirectory || nach.mkdirs())) Umzug.lauf(von, nach, Build.VERSION.SDK_INT >= 30, { !halt }) { g, alle, _ -> val j = System.nanoTime(); if (j - letzte > 400_000_000) { letzte = j; val s = (j - t0) / 1e9; val rest = if (s < 10 || g < 30_000_000) "" else ((alle - g) / (g / s) / 60).toInt().let { if (it < 1) ", gleich fertig" else ", noch etwa $it Min" }; val t = "Zieht um: ${Umzug.groesse(g)} von ${Umzug.groesse(alle)}$rest"; val p = if (alle > 0) g / alle.toFloat() else 0f; Taetigkeit.setze("umzug", t, p); zeigen(Lader.Stand(t, (p * 100).toInt())) } } else Umzug.Bericht()
        if (pause) return null
        Taetigkeit.setze("umzug", "Zieht um: Listen und Favoriten kommen nach", 1f)
        val zettel = try { merkzettel.readLines().map { it.split('\t') }.filter { it.size == 4 } } catch (_: Exception) { emptyList() }
        if (b.spaeter.isNotEmpty() && !fremde(b, zettel)) return "Öffne Mukke, dann geht der Umzug zu Ende"
        val neu = { p: String -> Umzug.neuerOrt(p, von.path, nach.path)?.takeIf { File(it).isFile && !File(p).isFile } ?: p }
        App.bib.offlineUmziehen(neu)
        if (f != Fach.PODCASTS) { val wege = Umzug.dateien(nach).map { it.path } + zettel.map { it[3] }.filter { !File(it).isFile }; val da = CountDownLatch(wege.size); if (wege.isNotEmpty()) { MediaScannerConnection.scanFile(App.ctx, wege.toTypedArray(), null) { _, _ -> da.countDown() }; da.await(3, TimeUnit.MINUTES) }
            // Buch-Orte von Hand ziehen mit, solange dort nichts zurückbleibt
            e.buchOrte = e.buchOrte.split('\n').filter { it.isNotEmpty() }.flatMap { p -> val z = Umzug.neuerOrt(p, von.path, nach.path) ?: return@flatMap listOf(p); if (File(p).isFile || File(p).isDirectory && Umzug.dateien(File(p)).isNotEmpty()) listOf(p, z) else listOf(z) }.distinct().joinToString("\n")
            App.bib.lokalLesen(true); val jetzt = App.bib.titel.values.filter { it.quelle == Quelle.LOKAL || it.quelle == Quelle.BUCH }.associateBy { it.pfad }; val lied = HashMap<String, Titel>(); val alben = HashMap<String, String>()
            for (z in zettel) jetzt[neu(z[3])]?.let { t -> if (t.id != z[0]) lied[z[0]] = t; if (t.albumId != z[1]) alben[z[1]] = t.albumId }
            App.bib.umziehen(lied.mapValues { it.value.id }); e.buchZuletzt = e.buchZuletzt.split('\n').filter { '\t' in it }.joinToString("\n") { val (x, y) = it.split('\t'); (alben[x] ?: x) + "\t" + (lied[y]?.id ?: y) }; e.analyseWunsch = e.analyseWunsch.split('\n').joinToString("\n") { lied[it]?.id ?: it }; e.schlange = e.schlange.split('\n').joinToString("\n") { lied[it]?.id ?: it }
            val fertig = CountDownLatch(1); App.oben { try { App.spieler.umziehen { lied[it] } } finally { fertig.countDown() } }; fertig.await(20, TimeUnit.SECONDS); App.echo("Umzug: ${zettel.size} Lieder, ${lied.size} neue Kennungen") }
        e.umzug = ""; merkzettel.delete(); for ((x, g) in b.liegen) App.echo("Umzug, blieb liegen: ${x.name}: $g"); if (von.list()?.isEmpty() == true && !von.path.endsWith("/Audiobooks")) von.delete()
        val z = if (b.bewegt == 1) "1 Datei" else "${b.bewegt} Dateien"; return if (b.abbruch == "angehalten") "Umzug angehalten. $z sind schon am neuen Ort, der Rest liegt am alten" else if (b.abbruch.isNotEmpty()) "${b.abbruch}. $z sind umgezogen, der Rest liegt am alten Ort" else if (b.liegen.isNotEmpty()) "$z umgezogen, ${b.liegen.size} blieben am alten Ort: ${b.liegen.values.first()}" else "Umgezogen: $z liegen jetzt in ${Orte.lesbar(nach)}" }

    @Volatile var fenster: MainActivity? = null
    /** Dateien, die eine andere App abgelegt hat (oder Mukke vor einer Neuinstallation): Löschen darf sie nur, wer Androids Frage mit Ja beantwortet. Bei Nein verschwindet die Kopie wieder. false = gerade niemand da, der antworten könnte. */
    private fun fremde(b: Umzug.Bericht, zettel: List<List<String>>): Boolean { val orte = zettel.associate { it[3] to it[2] }; val u = b.spaeter.keys.mapNotNull { orte[it.path] }.filter { it.startsWith("content:") }.map { Uri.parse(it) }
        if (Build.VERSION.SDK_INT >= 30) for (teil in u.chunked(1500)) { val a = fenster ?: return false; val da = CountDownLatch(1); App.echo("Umzug fragt nach ${teil.size} Originalen"); App.oben { a.loeschenFragen(teil) { da.countDown() } }; if (!da.await(20, TimeUnit.MINUTES)) return false }
        for ((q, z) in b.spaeter) if (q.isFile) { z.delete(); b.bewegt--; b.liegen[q] = "du hast das Löschen am alten Ort nicht erlaubt" }; return true }
}

/** Auswahl des Orts, danach die Frage, was mit dem Bisherigen passiert. */
fun ortBlatt(a: MainActivity, f: Fach, neu: () -> Unit) { val hier = Orte.ort(f); if (UmzugHandy.offen) { a.sp.hinweis("Es zieht gerade schon etwas um"); return }
    val b = Blatt(a, "Wohin mit ${if (f == Fach.MUSIK) "deiner Musik" else if (f == Fach.BUECHER) "deinen Hörbüchern" else "deinen Podcasts"}?", "Zurzeit: ${Orte.lesbar(hier)}")
    for (o in Orte.vorschlaege(f)) b.zeile(if (Umzug.liegtIn(o.path, Orte.handy.path)) R.drawable.i_handy else R.drawable.i_kiste, Orte.lesbar(o), "noch ${Umzug.groesse(generateSequence(o) { it.parentFile }.first { it.exists() }.usableSpace)} frei") { ortSetzen(a, f, hier, o, neu) }
    if (f != Fach.PODCASTS) b.zeile(R.drawable.i_plus, "Anderer Ordner …", "innerhalb von Music oder Audiobooks, auf Handy oder SD-Karte") { a.ordnerWaehlen { u -> val o = Orte.pfad(u, f); if (o == null) a.sp.hinweis("Bitte einen Ordner auf dem Handy oder der SD-Karte wählen") else ortSetzen(a, f, hier, o, neu) } }
    b.zeigen() }
private fun ortSetzen(a: MainActivity, f: Fach, von: File, nach: File, neu: () -> Unit) { App.im { if (!Orte.geht(nach)) { App.oben { a.sp.hinweis("Android lässt Mukke dort nichts ablegen. Es geht in „Music“ und „Audiobooks“ und in Ordnern darin") }; return@im }
    val l = if (von.isDirectory) Umzug.dateien(von) else emptyList(); val gr = l.sumOf { it.length() }; val h = if (l.isEmpty()) (if (von.path == nach.path) "Dort liegt schon alles" else null) else Umzug.hindernis(von, nach, gr)
    App.oben { if (h != null) { a.sp.hinweis(h); return@oben }; val nurNeues = { Orte.setzen(f, nach); a.sp.hinweis("${f.titel}: Neues landet jetzt in ${Orte.lesbar(nach)}"); neu() }; if (l.isEmpty()) { nurNeues(); return@oben }
        val b = Blatt(a, "Was ist mit dem, was schon da ist?", "${if (l.size == 1) "1 Datei" else "${l.size} Dateien"}, ${Umzug.groesse(gr)}, in ${Orte.lesbar(von)}")
        b.zeile(R.drawable.i_weiter, "Alles umziehen", "Favoriten, Playlists und Stellen ziehen mit. Du kannst weiter Musik hören") { UmzugHandy.los(f, von, nach); App.haupt.postDelayed({ neu() }, 600) }; if (f != Fach.PODCASTS) b.zeile(R.drawable.i_plus, "Nur Neues dorthin", "das Bisherige bleibt, wo es ist") { nurNeues() } else b.zeile(R.drawable.i_plus, "Nur Neues dorthin", "geladene Folgen bleiben, wo sie sind") { nurNeues() }; b.zeigen() } } }
