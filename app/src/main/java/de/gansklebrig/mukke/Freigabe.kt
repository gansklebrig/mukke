package de.gansklebrig.mukke

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

/**
 * Lässt die Bilder-App „Piks“ Lieder aus der eigenen Sammlung wählen, um sie unter Videos zu legen.
 * Nur Piks mit der echten Unterschrift darf herein, nur lesend, und nie mit Zugangsdaten oder Ton-Adressen.
 *
 * `titel` = Liste · Aufruf `holen` mit der Kennung = Lied bereitlegen, mehrfach rufen, bis `fertig` · `ton/<Kennung>` = die Datei
 */
class Freigabe : ContentProvider() {
    private class Auftrag { @Volatile var prozent = 0; @Volatile var datei: File? = null; @Volatile var fehler: String? = null }
    private val auftraege = ConcurrentHashMap<String, Auftrag>()

    override fun onCreate() = true

    private fun <T> darf(was: () -> T): T {
        val uid = Binder.getCallingUid(); val pm = context!!.packageManager
        val gut = uid == Process.myUid() || (pm.getPackagesForUid(uid)?.contains(PIKS) == true && pm.hasSigningCertificate(PIKS, UNTERSCHRIFT, PackageManager.CERT_INPUT_SHA256))
        if (!gut) throw SecurityException("Nur Piks darf hier lesen")
        val k = Binder.clearCallingIdentity()
        try { bereit(); return was() } finally { Binder.restoreCallingIdentity(k) }
    }
    /** Der Anbieter ist einen Augenblick früher da als die App. */
    private fun bereit() { for (i in 0 until 100) { if (App.da) break; Thread.sleep(50) }; App.bib.laden() }

    /** Schon vollständig auf dem Handy? */
    private fun datei(t: Titel): File? = App.bib.offlineDatei(t) ?: Puffer.datei(t.id).takeIf { it.isFile && it.length() > 0 } ?: File(ordner(), name(t)).takeIf { it.isFile && it.length() > 0 }
    private fun ordner() = File(context!!.cacheDir, "piks").apply { mkdirs() }
    private fun name(t: Titel) = Integer.toHexString(t.id.hashCode()) + "-" + t.dauerMs

    /** Die öffentliche Bandcamp-Seite, zum Weitergeben in Piks. Nur sie, nie eine Tonadresse oder die eines eigenen Servers. */
    private fun seite(t: Titel) = if (t.quelle == Quelle.BANDCAMP && Regex("https://[^/?#@]+/(album|track)/[^?#]+").matches(t.ort)) t.ort else ""

    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor = darf {
        if (u.pathSegments != listOf("titel")) throw IllegalArgumentException("$u")
        val c = MatrixCursor(arrayOf("id", "name", "kuenstler", "album", "nr", "dauer", "quelle", "hinzu", "bpm", "da", "seite"))
        for (t in App.bib.sichtbar(setOf(Quelle.LOKAL))) c.addRow(arrayOf<Any>(t.id, t.name, t.kuenstler, t.album, t.nr, t.dauerMs, t.quelle.text, t.hinzu, App.bib.angaben(t.id)?.bpm ?: 0f, if (datei(t) != null) 1 else 0, seite(t)))
        c
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = darf {
        if (method != "holen" || arg == null) return@darf null
        val b = Bundle(); val t = App.bib.titel[arg]?.takeIf { !it.wort }
        if (t == null) { b.putString("fehler", "Das Lied gibt es in Mukke nicht mehr"); return@darf b }
        datei(t)?.let { b.putBoolean("fertig", true); return@darf b }
        val neu = Auftrag(); val a = auftraege.putIfAbsent(t.id, neu) ?: neu.also { holen(t, it) }
        a.fehler?.let { b.putString("fehler", it); auftraege.remove(t.id) }
        b.putInt("prozent", a.prozent); b
    }
    private fun holen(t: Titel, a: Auftrag) = App.im {
        val teil = File(ordner(), name(t) + ".teil")
        try {
            ordner().listFiles()?.sortedBy { it.lastModified() }?.dropLast(12)?.forEach { it.delete() }
            if (!App.quellen.netzDa()) throw QuellFehler("Kein Internet")
            val f: (Long, Long) -> Unit = { n, von -> if (von > 0) a.prozent = (n * 100 / von).toInt() }
            val gut = try { Netz.laden(App.quellen.strom(t), teil, fortschritt = f) } catch (e: java.io.IOException) { teil.delete(); Netz.laden(App.quellen.strom(t, true), teil, fortschritt = f) }
            if (!gut || !teil.renameTo(File(ordner(), name(t)))) throw QuellFehler("Der Download brach ab")
            auftraege.remove(t.id); App.echo("Für Piks bereit: ${t.name}")
        } catch (e: Throwable) { android.util.Log.w("Mukke", "Für Piks holen", e); a.fehler = (e as? QuellFehler)?.message ?: "Das Lied ließ sich nicht laden" }
    }

    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor = darf {
        if (mode != "r" || u.pathSegments.size != 2 || u.pathSegments[0] != "ton") throw FileNotFoundException()
        val t = App.bib.titel[u.pathSegments[1]]?.takeIf { !it.wort } ?: throw FileNotFoundException()
        ParcelFileDescriptor.open(datei(t) ?: throw FileNotFoundException(), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun getType(u: Uri): String = "audio/*"
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    private companion object {
        const val PIKS = "de.gansklebrig.piks"
        /** SHA-256 des öffentlichen Zertifikats, mit dem Piks unterschrieben ist (steht in jeder Piks.apk) */
        val UNTERSCHRIFT = "eff8d2d9f3bab81e3f043137b123454a7f4a8fa5db71b7f5d339c4bced2eca52".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
