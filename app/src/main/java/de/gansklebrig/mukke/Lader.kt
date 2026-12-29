package de.gansklebrig.mukke

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.IBinder
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipFile

/** Macht Musik offline verfügbar. Aufträge überleben einen Neustart und werden fortgesetzt. */
class Lader(private val ctx: Context) {
    data class Stand(val name: String, val prozent: Int)
    @Volatile var stand: Stand? = null; private set
    @Volatile var auftraege: List<Datenbank.Auftrag> = emptyList(); private set
    val hoerer = CopyOnWriteArrayList<() -> Unit>()
    @Volatile private var laeuft = false
    val arbeitet get() = laeuft
    @Volatile private var abbruch = -1L
    @Volatile private var halt = false
    @Volatile var grund = ""; private set
    /** Android nimmt dem Dienst die Zeit: aufhören, ohne den Auftrag als gescheitert abzuhaken. */
    fun unterbrechen() { halt = true }
    private fun soll(a: Datenbank.Auftrag) = abbruch != a.nr && !halt
    /** Von allein geladene Podcast-Folgen warten immer auf WLAN, auch wenn sonst mobil geladen werden darf. */
    private fun fehltNetz(a: Datenbank.Auftrag? = null) = if (!App.quellen.netzDa()) "wartet auf Internet" else if (!App.quellen.wlan() && (App.einst.nurWlan || a != null && a.titel.isNotEmpty() && App.podcasts.auto().containsAll(a.titel))) "wartet auf WLAN" else ""

    fun melden() { App.oben { hoerer.forEach { it() } } }
    fun lesen() { auftraege = App.db.auftraege(); melden() }

    fun album(p: Platte) { val a = p.alle.firstOrNull { it.quelle != Quelle.LOKAL } ?: return; App.im { if (App.db.auftraege().none { it.album == a.id && it.titel.isEmpty() && it.fehler.isEmpty() }) App.db.auftragNeu(a.id, emptySet(), "${a.kuenstler} – ${a.name}"); lesen(); starten() } }
    /** Einzelne Titel (z. B. eine Playlist): je Album ein Auftrag, abgelegt werden nur diese Titel. */
    fun titel(l: List<Titel>): Int {
        val fehlt = l.filter { !App.bib.istOffline(it) }.distinctBy { it.id }
        if (fehlt.isNotEmpty()) App.im { vormerken(fehlt); starten() }
        return fehlt.size
    }
    /** Aufträge anlegen, ohne loszuladen (Hintergrund). */
    fun vormerken(l: List<Titel>) { val schon = App.db.auftraege().filter { it.fehler.isEmpty() }
        for ((a, t) in l.groupBy { it.albumId }) { val ids = t.mapTo(HashSet()) { it.id }; if (schon.none { x -> x.album == a && (x.titel.isEmpty() || x.titel.containsAll(ids)) }) App.db.auftragNeu(a, ids, if (t.size == 1) "${t[0].kuenstler} – ${t[0].name}" else "${t[0].kuenstler} – ${t[0].album} (${t.size} Titel)") }
        lesen() }
    fun weg(a: Datenbank.Auftrag) { abbruch = a.nr; App.im { App.db.auftragWeg(a.nr); lesen() } }
    fun nochmal() { App.im { App.db.auftraege().forEach { if (it.fehler.isNotEmpty()) App.db.auftragFehler(it.nr, "") }; lesen(); starten() } }

    fun starten() {
        if (laeuft || UmzugHandy.offen || auftraege.none { it.fehler.isEmpty() }) return
        fehltNetz().let { if (it.isNotEmpty()) { if (grund != it) { grund = it; melden() }; return } }
        try { ctx.startForegroundService(Intent(ctx, LadeDienst::class.java)) } catch (_: Exception) { }      // aus dem Hintergrund evtl. verboten – dann beim nächsten Öffnen
    }

    /** Vom [LadeDienst] im Hintergrund-Faden. */
    fun abarbeiten(zeigen: (Stand) -> Unit) {
        synchronized(this) { if (laeuft || UmzugHandy.offen) return; laeuft = true }; halt = false; grund = ""
        try {
            while (true) {
                lesen(); val a = auftraege.firstOrNull { it.fehler.isEmpty() } ?: break
                fehltNetz(a).let { grund = it }; if (grund.isNotEmpty()) break
                val g = App.einst.limitGb; if (g > 0 && belegt() > g * 1_000_000_000L) { grund = "Speichergrenze von $g GB erreicht"; break }
                abbruch = -1; var letzte = -1
                val f: (Long, Long) -> Unit = { n, von -> val p = if (von > 0) (n * 100 / von).toInt() else 0; if (p != letzte) { letzte = p; val s = Stand(a.name, p); stand = s; Taetigkeit.setze("laden", "Lädt ${a.name}", p / 100f); zeigen(s); if (p % 2 == 0) melden() } }
                f(0, 1)
                try { eins(a, f); if (abbruch != a.nr) App.db.auftragWeg(a.nr); App.echo("Geladen ${a.name}") }
                catch (e: Exception) { android.util.Log.w("Mukke", "Laden ${a.name}", e); if (abbruch != a.nr) { if (halt) { grund = "macht weiter, sobald du Mukke wieder öffnest"; break }; grund = fehltNetz(a); if (grund.isNotEmpty()) break; App.db.auftragFehler(a.nr, e.message ?: "ging nicht") } }
                stand = null
            }
        } finally { stand = null; Taetigkeit.weg("laden"); laeuft = false; lesen() }
    }

    fun wurzel(): File { if (App.einst.musikOrdner.isNotEmpty()) return File(App.einst.musikOrdner)
        val s = if (App.einst.aufSd) ctx.getExternalFilesDirs(null).drop(1).firstOrNull { it != null }?.path?.substringBefore("/Android/")?.let { File(it, "Music") } else null
        val w = File(s ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Mukke")
        if (w.isDirectory || w.mkdirs()) return w
        return File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "Mukke").apply { mkdirs() }          // Android erlaubt den Musik-Ordner nicht: eigener Bereich der App
    }
    fun hatSd() = ctx.getExternalFilesDirs(null).size > 1
    fun belegt(): Long = try { wurzel().walkTopDown().filter { it.isFile }.sumOf { it.length() } } catch (_: Exception) { 0L }

    private fun eins(a: Datenbank.Auftrag, f: (Long, Long) -> Unit) {
        if (a.album.startsWith("pod:")) {                      // Folgen: eigener Ordner, nicht bei der Musik
            val l = App.bib.finden(a.titel.toList()).sortedBy { it.nr }; if (l.isEmpty()) throw QuellFehler("Die Folge gibt es nicht mehr")
            for ((i, t) in l.withIndex()) { if (App.bib.istOffline(t)) continue; val o = File(App.podcasts.ordner(), Puffer.datei(t.id).name + "." + sichereEndung(t.pfad.substringBefore('\n'))); platz(App.podcasts.ordner(), 300_000_000)
                val da = Puffer.vorhanden(t.id)          // schon ganz gestreamt: nicht nochmal laden
                if (da != null) ganz(o) { da.copyTo(o, true) } else { val teil = File(o.path + ".teil"); if (!Netz.laden(App.quellen.strom(t), teil, { soll(a) }) { n, von -> f(i * 1000L + (if (von > 0) n * 1000 / von else 0), l.size * 1000L) }) { if (abbruch == a.nr) teil.delete(); throw QuellFehler("Download brach ab") }; if (!teil.renameTo(o)) throw QuellFehler("Ablegen ging nicht") }
                App.bib.offlineSetzen(t.id, o.path) }
            App.bib.melden(); return
        }
        val alb = App.bib.alben[a.album] ?: throw QuellFehler("Das Album gibt es nicht mehr in der Sammlung")
        wurzel().let { w -> if (!w.isDirectory && !w.mkdirs()) throw QuellFehler(if (Orte.speicher().none { Umzug.liegtIn(w.path, it.path) }) "Die SD-Karte ist nicht da" else "Der Download-Ordner ist nicht erreichbar") }
        val ziel = File(File(wurzel(), sauberName(alb.kuenstler)), sauberName(alb.name)); ziel.mkdirs()
        val zwischen = File(ctx.cacheDir, "laden").apply { mkdirs() }
        val fertig = ArrayList<File>()
        if (alb.quelle == Quelle.BANDCAMP) {
            var titel = App.bib.titelVon(alb); if (!alb.titelDa) titel = App.quellen.albumLaden(alb)
            val soll = titel.filter { a.titel.isEmpty() || it.id in a.titel }
            val teil = File(zwischen, "bc-${alb.id.substring(3)}-${App.einst.bcFormat}")
            val url = App.quellen.bandcamp.dateiAdresse(alb.laden, alb.id.substring(3).toLong(), App.einst.bcFormat)
            platz(zwischen, 400_000_000); platz(ziel, 200_000_000)
            try { if (!Netz.laden(Adresse(url), teil, { soll(a) }, f)) { if (abbruch == a.nr) teil.delete(); throw QuellFehler("Download brach ab") } }
            catch (e: java.io.IOException) { if (e.message?.contains("Webseite") == true) { teil.delete(); throw QuellFehler("Bandcamp will eine Bestätigung – den Kauf einmal im Browser laden") }; throw e }
            val istZip = teil.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }
            if (istZip) {
                val zip = try { ZipFile(teil) } catch (e: java.util.zip.ZipException) { teil.delete(); throw QuellFehler("Die geladene Datei war beschädigt – bitte nochmal") }
                zip.use { z ->
                    val audio = z.entries().toList().filter { !it.isDirectory && it.name.substringAfterLast('.').lowercase() in AUDIO_ENDUNGEN + "aiff" + "aif" }.sortedBy { it.name }
                    for ((i, e) in audio.withIndex()) {
                        val name = sauberName(e.name.replace('\\', '/').substringAfterLast('/'), 150); val n = normName(name.substringBeforeLast('.'))
                        val t = titel.filter { n.endsWith(normName(it.name)) }.maxByOrNull { it.name.length } ?: titel.firstOrNull { it.nr == i + 1 }
                        if (a.titel.isNotEmpty() && (t == null || t.id !in a.titel)) continue
                        val o = File(ziel, name); ganz(o) { z.getInputStream(e).use { ein -> o.outputStream().use { ein.copyTo(it) } } }
                        fertig += o; if (t != null) App.bib.offlineSetzen(t.id, o.path)
                    }
                }
            } else { val t = soll.firstOrNull() ?: titel.firstOrNull(); val o = File(ziel, sauberName("${alb.kuenstler} - ${t?.name ?: alb.name}") + "." + endung()); ganz(o) { teil.copyTo(o, true) }; fertig += o; if (t != null) App.bib.offlineSetzen(t.id, o.path) }
            teil.delete()
        } else {
            val l = App.bib.titelVon(alb).filter { a.titel.isEmpty() || it.id in a.titel }
            for ((i, t) in l.withIndex()) {
                if (App.bib.istOffline(t)) continue
                platz(ziel, 60_000_000)
                val o = File(ziel, sauberName((if (t.nr > 0) "%02d ".format(t.nr % 1000) else "") + "${t.kuenstler} - ${t.name}", 150) + "." + sichereEndung(t.pfad))
                val teil = File(zwischen, "t-" + t.id.hashCode())
                val adr = if (t.quelle == Quelle.SERVER) App.quellen.server()!!.original(t.ort) else App.quellen.strom(t)
                if (!Netz.laden(adr, teil, { soll(a) }) { n, von -> f(i * 1000L + (if (von > 0) n * 1000 / von else 0), l.size * 1000L) }) { if (abbruch == a.nr) teil.delete(); throw QuellFehler("Download brach ab") }
                ganz(o) { teil.copyTo(o, true) }; teil.delete(); fertig += o; App.bib.offlineSetzen(t.id, o.path)
            }
        }
        if (fertig.isEmpty() && a.titel.isNotEmpty()) throw QuellFehler("Der Titel war im Download nicht dabei")
        MediaScannerConnection.scanFile(ctx, fertig.map { it.path }.toTypedArray(), null, null)
        App.bib.melden()
    }
    private fun endung() = when (App.einst.bcFormat) { "flac" -> "flac"; "aac-hi" -> "m4a"; "vorbis" -> "ogg"; "wav" -> "wav"; "aiff-lossless" -> "aiff"; else -> "mp3" }
    /** Ganz oder gar nicht: Ein halbes Lied bliebe sonst bei voller Karte in der Musik liegen. */
    private fun ganz(o: File, f: () -> Unit) = try { f() } catch (e: Exception) { o.delete(); throw if (o.parentFile?.usableSpace ?: Long.MAX_VALUE < 20_000_000) QuellFehler("Der Speicher ist voll") else e }
    private fun platz(o: File, braucht: Long) { if (o.usableSpace < braucht) throw QuellFehler("Zu wenig Platz: noch ${o.usableSpace / 1_000_000} MB frei") }
}

class LadeDienst : Service() {
    private var laeufe = 0          // nur Haupt-Faden: Erst wenn der letzte Lauf fertig ist, darf der Dienst gehen
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("laden", "Downloads", NotificationManager.IMPORTANCE_LOW))
        try { startForeground(2, nachricht("Musik wird geladen", 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) } catch (_: Exception) { stopSelf(); return START_NOT_STICKY }
        laeufe++
        Thread({
            // ohne Wachhalter schläft das Handy bei ausgeschaltetem Bildschirm mitten im Album ein
            val wach = getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "mukke:laden").apply { setReferenceCounted(false); acquire(6 * 3600_000L) }
            try { App.bib.laden(); UmzugHandy.arbeiten { s -> getSystemService(NotificationManager::class.java).notify(2, nachricht(s.name, s.prozent)) }; App.lader.abarbeiten { s -> getSystemService(NotificationManager::class.java).notify(2, nachricht(s.name, s.prozent)) } } catch (e: Throwable) { android.util.Log.w("Mukke", "Laden", e) }
            finally { wach.release(); App.oben { if (--laeufe == 0) { stopForeground(STOP_FOREGROUND_REMOVE); getSystemService(NotificationManager::class.java).cancel(2); stopSelf() } } } }, "mukke-laden").start()
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, art: Int) { App.lader.unterbrechen(); UmzugHandy.unterbrechen(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    private fun nachricht(t: String, p: Int) = Notification.Builder(this, "laden").setSmallIcon(R.drawable.i_laden).setContentTitle(t).setProgress(100, p, p == 0).setOngoing(true).setOnlyAlertOnce(true).setColor(0xFFC9A961.toInt()).setContentIntent(Dienst.oeffnen(this)).build()
}

/** Alle paar Stunden im WLAN: neue Podcast-Folgen holen, auch wenn Mukke zu ist. */
class HolAuftrag : android.app.job.JobService() {
    @Volatile private var gestoppt = false
    override fun onStartJob(p: android.app.job.JobParameters): Boolean {
        gestoppt = false
        Thread({ var nochmal = false
            try { App.bib.laden(); if (App.einst.podLaden && App.podcasts.abos.isNotEmpty() && App.quellen.wlan()) { App.podcasts.nachsehen(false); App.podcasts.vonAllein(false); App.lader.abarbeiten { } } }
            catch (e: Exception) { android.util.Log.w("Mukke", "Holen", e); nochmal = true }
            if (Geraete.an) Geraete.lauf()
            App.echo("Holen fertig"); if (!gestoppt) jobFinished(p, nochmal) }, "mukke-holen").start()
        return true
    }
    override fun onStopJob(p: android.app.job.JobParameters): Boolean { gestoppt = true; App.lader.unterbrechen(); return true }
    companion object {
        private const val NR = 5
        fun planen(c: Context) { val s = c.getSystemService(android.app.job.JobScheduler::class.java); val will = App.einst.podLaden || Geraete.an
            if (!will) { s.cancel(NR); return }; if (s.getPendingJob(NR) != null) return
            try { s.schedule(android.app.job.JobInfo.Builder(NR, android.content.ComponentName(c, HolAuftrag::class.java)).setPeriodic(6 * 3600_000L).setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_UNMETERED).setRequiresBatteryNotLow(true).build()) } catch (e: Exception) { android.util.Log.w("Mukke", "Planen", e) } }
    }
}
