package de.gansklebrig.mukke

import android.content.Context
import android.net.Uri
import android.os.BatteryManager
import java.util.ArrayDeque

/** Sieht sich Titel im Hintergrund an (Tempo, Tonart, Lautheit, Anfang und Ende). Dringendes – das Laufende und das Nächste – zuerst. */
class Analysierer {
    private val dringend = ArrayDeque<Titel>()
    private val pech = HashSet<String>()
    private val riegel = Object()
    private var faden: Thread? = null
    @Volatile var jetzt: String = ""; private set

    fun vorziehen(t: Titel) { if (App.bib.angaben(t.id) != null) return; synchronized(riegel) { dringend.removeAll { it.id == t.id }; dringend.addFirst(t); pech.remove(t.id); while (dringend.size > 8) dringend.removeLast(); los() } }
    fun anstossen() = synchronized(riegel) { los() }
    private fun los() { if (faden?.isAlive != true) faden = Thread({ lauf() }, "mukke-analyse").apply { isDaemon = true; start() } else riegel.notifyAll() }

    fun offen(): Int = App.bib.titel.values.count { it.quelle == Quelle.LOKAL && App.bib.angaben(it.id) == null && it.id !in pech }

    private fun darfNebenbei(): Boolean { if (!App.einst.allesAnalysieren) return false; val b = App.ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager; return b.isCharging || b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) > 40 }

    private fun naechster(): Pair<Titel, Boolean>? {
        synchronized(riegel) { dringend.pollFirst()?.let { return Pair(it, true) } }
        if (!darfNebenbei()) return null
        return App.bib.titel.values.firstOrNull { it.quelle == Quelle.LOKAL && it.id !in pech && it.dauerMs in 20_000..5_400_000 && App.bib.angaben(it.id) == null }?.let { Pair(it, false) }
    }

    private fun quelle(t: Titel): Eingabe? = App.bib.offlineDatei(t)?.let { Eingabe.Datei(it) } ?: App.bib.zwilling(t)?.let { Eingabe.Inhalt(Uri.parse(it.ort)) } ?: Puffer.vorhanden(t.id)?.let { Eingabe.Datei(it) }

    private fun lauf() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        while (true) {
            val n = naechster()
            if (n == null) {
                jetzt = ""
                synchronized(riegel) { if (dringend.isEmpty()) riegel.wait(60_000); if (dringend.isEmpty() && (!darfNebenbei() || offen() == 0)) { faden = null; return } }
                continue
            }
            val (t, eilt) = n
            if (App.bib.angaben(t.id) != null) continue
            val q = quelle(t) ?: continue                       // Netz-Titel kommt wieder, sobald er vollständig da ist
            jetzt = t.name
            try {
                val a = Analyse(t.dauerMs); var abbruch = false
                dekodieren(q, 0, { !abbruch }) { b, n -> a.dazu(b, n); if (!eilt) { if (synchronized(riegel) { dringend.isNotEmpty() }) abbruch = true else if (App.spieler.spielt) Thread.sleep(4) }; true }
                if (abbruch) continue
                val r = a.fertig()
                App.bib.angabenSetzen(t.id, r); App.echo("Analyse ${t.name} bpm=${"%.1f".format(java.util.Locale.US, r.bpm)} ton=${r.tonart} lufs=${"%.1f".format(java.util.Locale.US, r.lufs)} ende=${r.ende} ausklang=${r.ausklang}")
                if (eilt) App.haupt.post { App.spieler.angabenDa(t) }
            } catch (e: Throwable) { synchronized(riegel) { pech += t.id }; android.util.Log.w("Mukke", "Analyse ${t.name}", e) }
            if (!eilt) try { Thread.sleep(150) } catch (_: InterruptedException) { return }
        }
    }
}
