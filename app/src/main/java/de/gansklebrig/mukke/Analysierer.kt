package de.gansklebrig.mukke

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import java.io.File
import java.util.ArrayDeque

/**
 * Hört sich Titel im Hintergrund an (Tempo, Tonart, Lautheit, Anfang und Ende). Reihenfolge: erst Dringendes (das
 * Laufende und das Nächste), dann ausdrücklich Gewünschtes (Alben, Playlists – Netz-Titel werden dafür geholt, auf Wunsch auch mobil),
 * dann nebenbei alles, was auf dem Handy liegt.
 */
class Analysierer {
    private class Auftrag(val t: Titel, val eilt: Boolean, val wunsch: Boolean)
    private val dringend = ArrayDeque<Titel>()
    private val wunsch = ArrayDeque<Titel>()
    private val wartet = ArrayList<Titel>()               // gewünscht, braucht aber WLAN (oder überhaupt Netz)
    private val pech = HashSet<String>()
    private val riegel = Object()
    private var faden: Thread? = null; private var erledigt = 0
    private var gelesen = false; private var seitMerken = 0
    @Volatile var jetzt: String = ""; private set
    val gewuenscht: Int get() = synchronized(riegel) { wunsch.size + wartet.size }

    /** Diese Titel nebenbei vor allen anderen anhören: aus ihnen wurde eben gewürfelt. */
    @Volatile private var vorn: List<Titel> = emptyList()
    fun zuerst(l: List<Titel>) { vorn = l.filter { it.quelle == Quelle.LOKAL && !kennt(it) }; if (vorn.isNotEmpty()) anstossen() }
    /** Alles bekannt, auch die Klangfarbe? Titel, die eine ältere Fassung angehört hat, brauchen nur diese noch. */
    private fun kennt(t: Titel) = App.bib.angaben(t.id)?.klang?.isNotEmpty() == true
    fun vorziehen(t: Titel) { if (t.wort || kennt(t)) return; synchronized(riegel) { dringend.removeAll { it.id == t.id }; dringend.addFirst(t); pech.remove(t.id); while (dringend.size > 8) dringend.removeLast(); los() } }
    fun anstossen() = synchronized(riegel) { lesen(); wunsch.addAll(wartet); wartet.clear(); los() }
    private fun los() { if (faden?.isAlive != true) faden = Thread({ lauf() }, "mukke-analyse").apply { isDaemon = true; start() } else riegel.notifyAll() }

    /** Diese Titel sollen angehört werden, auch wenn sie dafür erst geholt werden müssen. Rückgabe: wie viele neu dazukamen. */
    fun wuenschen(l: List<Titel>): Int = synchronized(riegel) {
        lesen(); val da = HashSet<String>(); wunsch.mapTo(da) { it.id }; wartet.mapTo(da) { it.id }
        val neu = l.filter { !it.wort && !kennt(it) && da.add(it.id) }
        for (t in neu) pech.remove(t.id)
        wunsch.addAll(neu); wunsch.addAll(wartet); wartet.clear(); merken(); los(); neu.size
    }
    fun wuenscheLeeren() = synchronized(riegel) { wunsch.clear(); wartet.clear(); merken() }
    private fun lesen() { if (gelesen || !App.bib.geladen) return; gelesen = true; wunsch.addAll(App.bib.finden(App.einst.analyseWunsch.split('\n').filter { it.isNotEmpty() })) }
    private fun merken() { App.einst.analyseWunsch = (wunsch + wartet).take(4000).joinToString("\n") { it.id } }

    /** Nebenbei höchstens anderthalb Stunden lange Titel. */
    private fun nebenbei(t: Titel) = t.quelle == Quelle.LOKAL && t.dauerMs in 20_000..5_400_000 && t.id !in pech && !kennt(t)
    fun offen(): Int = App.bib.titel.values.count { nebenbei(it) }

    private fun darfNebenbei(): Boolean { if (!App.einst.allesAnalysieren) return false; val b = App.ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager; return b.isCharging || b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) > 40 }

    private fun naechster(): Auftrag? {
        synchronized(riegel) {
            dringend.pollFirst()?.let { return Auftrag(it, true, false) }
            while (true) {
                val t = wunsch.pollFirst() ?: break
                if (++seitMerken >= 15 || wunsch.isEmpty()) { seitMerken = 0; merken() }
                if (!kennt(t) && t.id !in pech) return Auftrag(t, false, true)
            }
        }
        if (!darfNebenbei()) return null
        return (vorn.firstOrNull { nebenbei(it) } ?: App.bib.titel.values.firstOrNull { nebenbei(it) && App.bib.angaben(it.id) == null } ?: App.bib.titel.values.firstOrNull { nebenbei(it) })?.let { Auftrag(it, false, false) }
    }

    private fun quelle(t: Titel): Eingabe? = App.bib.offlineDatei(t)?.let { Eingabe.Datei(it) } ?: App.bib.zwilling(t)?.let { Eingabe.Inhalt(Uri.parse(it.ort)) } ?: Puffer.vorhanden(t.id)?.let { Eingabe.Datei(it) }

    /** Darf gerade etwas nur fürs Anhören geladen werden? Im WLAN immer, mobil nur mit dem Schalter. */
    fun darfHolen() = App.quellen.wlan() || App.einst.analyseMobil && App.quellen.netzDa()
    /** Kommt passendes Netz, geht es mit den Wartenden von allein weiter. */
    fun beobachten(c: Context) { try { c.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, f: NetworkCapabilities) { if (synchronized(riegel) { wartet.isNotEmpty() } && darfHolen()) anstossen() } }) } catch (e: Exception) { android.util.Log.w("Mukke", "Netz beobachten", e) } }

    /** Netz-Titel für die Analyse in den Zwischenspeicher holen, gemächlich. */
    private fun holen(t: Titel): Eingabe? {
        if (!darfHolen()) { zurueckstellen(t); return null }
        val z = Puffer.datei(t.id); val teil = File(z.path + ".analyse"); z.parentFile?.mkdirs()
        // Funkloch oder WLAN weg: aufheben statt aufgeben
        val da = try { Netz.laden(App.quellen.strom(t), teil, { darfHolen() }) } catch (e: java.io.IOException) { if (darfHolen()) throw e; false }
        if (!da) { teil.delete(); if (!darfHolen()) { zurueckstellen(t); return null }; throw java.io.IOException("Download brach ab") }
        teil.renameTo(z); Puffer.aufraeumen(); Thread.sleep(1200)
        return Eingabe.Datei(z)
    }

    private fun zurueckstellen(t: Titel) = synchronized(riegel) { wartet += t; merken() }

    private fun lauf() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        while (true) {
            val n = naechster()
            if (n == null) {
                jetzt = ""; erledigt = 0; Taetigkeit.weg("analyse")
                synchronized(riegel) { if (dringend.isEmpty() && wunsch.isEmpty()) riegel.wait(60_000); if (dringend.isEmpty() && wunsch.isEmpty() && (!darfNebenbei() || offen() == 0)) { faden = null; return } }
                continue
            }
            val t = n.t
            if (kennt(t)) continue
            val alt = App.bib.angaben(t.id)
            jetzt = t.name; if (!n.eilt) { val rest = gewuenscht + (if (App.einst.allesAnalysieren) offen() else 1).coerceAtLeast(1); Taetigkeit.setze("analyse", "Hört Lieder an: ${erledigt + 1} von ${erledigt + rest}", erledigt / (erledigt + rest).toFloat()) }
            val q = try { quelle(t) ?: (if (n.wunsch) holen(t) else null) } catch (e: Throwable) { synchronized(riegel) { pech += t.id }; android.util.Log.w("Mukke", "Analyse holen ${t.name}", e); null }
            if (q == null) continue                             // Netz-Titel kommt wieder, sobald er vollständig da ist
            try {
                val a = if (alt == null) Analyse(t.dauerMs) else null; val nach = Nachhoeren(alt?.dauer?.toLong() ?: 0); var abbruch = false
                dekodieren(q, if (alt == null) 0 else nach.ab, { !abbruch }) { b, k -> var mehr = true; if (a != null) a.dazu(b, k) else mehr = nach.dazu(b, k); if (!n.eilt) { if (synchronized(riegel) { dringend.isNotEmpty() }) abbruch = true else if (App.spieler.spielt) Thread.sleep(4) }; mehr }
                if (abbruch) { if (n.wunsch) synchronized(riegel) { wunsch.addFirst(t) }; continue }
                val r = if (alt != null) alt.copy(klang = nach.fertig()) else a!!.fertig(); if (!n.eilt) erledigt++
                App.bib.angabenSetzen(t.id, r); App.echo((if (alt != null) "Klangfarbe" else "Analyse") + " ${t.name} bpm=${"%.1f".format(java.util.Locale.US, r.bpm)} ton=${r.tonart} lufs=${"%.1f".format(java.util.Locale.US, r.lufs)} ende=${r.ende} ausklang=${r.ausklang} farbe=${r.klang.size}")
                if (n.eilt) App.haupt.post { App.spieler.angabenDa(t) }
            } catch (e: Throwable) { synchronized(riegel) { pech += t.id }; android.util.Log.w("Mukke", "Analyse ${t.name}", e) }
            if (!n.eilt) try { Thread.sleep(150) } catch (_: InterruptedException) { return }
        }
    }
}
