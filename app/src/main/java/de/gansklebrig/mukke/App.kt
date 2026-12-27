package de.gansklebrig.mukke

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory

/** Hält die Teile der App zusammen. Alles entsteht erst, wenn es gebraucht wird. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ctx = this; da = true
        Absturz.einrichten(this)
        im { Updater.aufraeumen(this) }; im { bilder.aufraeumen() }
        Sperre.an(this)
        im { HolAuftrag.planen(this) }
        analyse.beobachten(this)
        if (pruefstand) stauwaechter()
    }
    /** Nur im Emulator: schreibt auf, wo der Haupt-Faden steht, wenn er über eine Sekunde nicht drankommt. */
    private fun stauwaechter() = Thread({ val h = Looper.getMainLooper().thread; val dran = java.util.concurrent.atomic.AtomicBoolean()
        fun eigene(l: Array<StackTraceElement>) = l.take(28).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
        while (true) { dran.set(false); haupt.post { dran.set(true) }; var ms = 0; while (!dran.get()) { Thread.sleep(100); ms += 100; if (ms == 1000 || ms == 3000) { android.util.Log.w("Mukke", "STAU $ms ms ${h.state} " + eigene(h.stackTrace)); if (ms == 3000) for ((t, s) in Thread.getAllStackTraces()) if (t !== h && s.any { it.className.startsWith("de.gansklebrig") }) android.util.Log.w("Mukke", "STAU ${t.name} ${t.state} " + eigene(s)) } }; Thread.sleep(300) } }, "mukke-waechter").apply { isDaemon = true; start() }

    companion object {
        lateinit var ctx: Context; private set
        /** true, sobald [ctx] steht – Inhalte-Anbieter gibt es schon etwas früher */
        @Volatile var da = false; private set
        val haupt = Handler(Looper.getMainLooper())
        private fun faeden(name: String, n: Int, prio: Int) = Executors.newFixedThreadPool(n, ThreadFactory { r -> Thread({ android.os.Process.setThreadPriority(prio); r.run() }, name).apply { isDaemon = true } })
        private val allgemein = faeden("mukke-arbeit", 4, android.os.Process.THREAD_PRIORITY_BACKGROUND)
        /** Dringendes (Titel öffnen) – wartet nie hinter langen Abgleichen. */
        val eilig = faeden("mukke-eilig", 2, android.os.Process.THREAD_PRIORITY_DEFAULT)

        private val ordnung = faeden("mukke-merken", 1, android.os.Process.THREAD_PRIORITY_BACKGROUND)
        private val lange = Executors.newCachedThreadPool { r -> Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "mukke-lang").apply { isDaemon = true } }

        /** Nur im Emulator der automatischen Prüfung: SoundCloud wird dort nachgebaut, auf echten Geräten ist das nie an. */
        val pruefstand = android.os.Build.HARDWARE == "ranchu" && android.os.Build.PRODUCT.startsWith("sdk_")
        val einst by lazy { Einstellungen(ctx) }
        val db by lazy { Datenbank(ctx) }
        val bib by lazy { Bibliothek(ctx, db) }
        val podcasts by lazy { Podcasts() }
        val quellen by lazy { Zugaenge() }
        val spieler by lazy { Spieler(ctx) }
        val bcWeb by lazy { BcWeb(ctx) }
        val lader by lazy { Lader(ctx) }
        val bilder by lazy { Bilder(ctx) }
        val analyse by lazy { Analysierer() }

        /** Im Hintergrund ausführen; Fehler landen im Protokoll statt abzustürzen. */
        fun im(was: () -> Unit) { allgemein.execute { try { was() } catch (e: Throwable) { Log.w("Mukke", "Hintergrund", e) } } }
        /** Was gemerkt werden soll (Favoriten, Playlists, Stellen …): streng nacheinander, sonst gewinnt bei zwei schnellen Änderungen mal die ältere. */
        fun merken(was: () -> Unit) { ordnung.execute { try { was() } catch (e: Throwable) { Log.w("Mukke", "Merken", e) } } }
        /** Was lange auf fremde Geräte oder das Netz wartet: eigener Faden, damit [im] frei bleibt. */
        fun lang(was: () -> Unit) { lange.execute { try { was() } catch (e: Throwable) { Log.w("Mukke", "Hintergrund", e) } } }
        fun oben(was: () -> Unit) { if (Looper.myLooper() == Looper.getMainLooper()) was() else haupt.post(was) }
        /** Zeile fürs Protokoll; der Emulator-Test liest mit. */
        fun echo(s: String) { Log.i("Mukke", "ECHO $s") }
    }
}

/** Merkt sich den letzten Absturz, damit er in den Einstellungen als Text geteilt werden kann. */
object Absturz {
    private fun datei(c: Context) = java.io.File(c.filesDir, "absturz.txt")
    fun einrichten(c: Context) {
        val vorher = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { datei(c).writeText("Mukke ${Updater.name(c)} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\n${java.util.Date()} · ${t.name}\n\n${Log.getStackTraceString(e)}") } catch (_: Throwable) { }
            vorher?.uncaughtException(t, e)
        }
    }
    fun lesen(c: Context): String? = datei(c).takeIf { it.isFile }?.readText()
    fun loeschen(c: Context) { datei(c).delete() }
}
