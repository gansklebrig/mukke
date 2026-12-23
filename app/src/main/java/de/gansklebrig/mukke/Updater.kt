package de.gansklebrig.mukke

import android.app.Activity
import android.app.DownloadManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import org.json.JSONObject
import java.io.File

/** Neue Version laut Update-Ablage. */
class UpdateInfo(val versionCode: Long, val versionName: String, val notes: String, val apkUrl: String, val sha256: String)

/**
 * Update: Die fertigen Fassungen liegen als Release im öffentlichen Repository gansklebrig/mukke (version.json + Mukke.apk).
 * Die App fragt dort nach, lädt die neue Fassung (abgebrochene Downloads werden fortgesetzt), prüft sie und legt sie als
 * „Mukke.apk“ in „Downloads“ – installiert wird vom System, mit einem Tipp.
 */
object Updater {
    const val BASE = "https://github.com/gansklebrig/mukke/releases/latest/download/"


    fun installedVersion(ctx: Context): Long {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }

    fun name(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    /** Hintergrund-Thread. null = keine neuere Version (oder nicht erreichbar → Exception). */
    fun check(ctx: Context): UpdateInfo? {
        val text = get(BASE + "version.json").toString(Charsets.UTF_8)
        val o = JSONObject(text)
        val info = UpdateInfo(o.getLong("versionCode"), o.optString("versionName"), o.optString("notes"),
            o.optString("apk").let { if (it.startsWith("https://github.com/gansklebrig/mukke/")) it else BASE + "Mukke.apk" }, o.optString("sha256"))
        return if (info.versionCode > installedVersion(ctx)) info else null
    }

    private fun apkFile(ctx: Context, code: Long) = File(ctx.cacheDir, "update-$code.apk")

    /** Nur Dateien annehmen, die mit demselben Schlüssel unterschrieben sind wie diese App. */
    private fun gleicherSchluessel(ctx: Context, f: File): Boolean {
        val was = android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        fun s(p: android.content.pm.PackageInfo?) = p?.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet() ?: emptySet()
        val ich = s(ctx.packageManager.getPackageInfo(ctx.packageName, was)); return ich.isNotEmpty() && ich == s(ctx.packageManager.getPackageArchiveInfo(f.path, was))
    }

    /** Liegt genau diese Version schon vollständig heruntergeladen vor (und ist ein lesbares Paket)? */
    fun cached(ctx: Context, info: UpdateInfo): File? {
        val f = apkFile(ctx, info.versionCode)
        if (!f.exists() || f.length() < 100_000) return null
        val pi = ctx.packageManager.getPackageArchiveInfo(f.path, 0) ?: return null
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
        return if (pi.packageName == ctx.packageName && code == info.versionCode && gleicherSchluessel(ctx, f)) f else null
    }

    /**
     * Alte Installationsdateien löschen: abgebrochene Downloads (*.part) und alle Versionen außer [keep].
     * Ohne [keep] (z. B. beim Start nach einem Update) bleibt nur eine Datei, die neuer ist als die installierte App.
     */
    fun aufraeumen(ctx: Context, keep: Long? = null) {
        val installed = runCatching { installedVersion(ctx) }.getOrDefault(Long.MAX_VALUE)
        // Update ist drauf: die Installationsdatei in „Downloads“ wird nicht mehr gebraucht
        val davor = App.einst.p.getLong("bereit", -1); if (keep == null && davor in 0 until installed) { cleanDownloads(ctx.contentResolver); App.einst.p.edit().remove("bereit").apply() }
        ctx.cacheDir.listFiles()?.forEach { f ->
            val n = f.name
            val code = Regex("""^update-(\d+)\.apk$""").find(n)?.groupValues?.get(1)?.toLongOrNull()
            val old = when {
                n == "update.apk" -> true
                // abgebrochene Downloads bleiben drei Tage zum Fortsetzen liegen, solange es keine neuere Fassung gibt
                n.startsWith("update-") && n.endsWith(".part") -> (keep != null && n != "update-$keep.part") || System.currentTimeMillis() - f.lastModified() > 3 * 86400_000L
                code == null -> false
                keep != null -> code != keep
                else -> code <= installed
            }
            if (old) f.delete()
        }
    }

    /**
     * Lädt die APK herunter (Hintergrund-Thread) – oder nimmt die schon vorhandene, vollständige Datei.
     * [progress] in Prozent. Erst nach vollständigem Download wird die Datei unter ihrem Namen abgelegt.
     */
    fun download(ctx: Context, info: UpdateInfo, progress: (Int) -> Unit): File {
        aufraeumen(ctx, keep = info.versionCode)
        cached(ctx, info)?.let { progress(100); return it }
        val out = apkFile(ctx, info.versionCode)
        val part = File(ctx.cacheDir, "update-${info.versionCode}.part")
        if (!Netz.laden(Adresse(info.apkUrl), part) { n, von -> if (von > 0) progress((n * 100 / von).toInt()) }) throw IllegalStateException("Download unterbrochen – geht beim nächsten Mal dort weiter")
        if (info.sha256.isNotEmpty()) {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            part.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
            if (md.digest().joinToString("") { "%02x".format(it) } != info.sha256) { part.delete(); throw IllegalStateException("Die geladene Datei war beschädigt – bitte nochmal") }
        }
        out.delete()
        if (!part.renameTo(out)) { part.delete(); throw IllegalStateException("Datei konnte nicht abgelegt werden") }
        return cached(ctx, info) ?: run { out.delete(); throw IllegalStateException("Heruntergeladene Datei ist beschädigt") }
    }

    /** Legt die geladene Fassung als Datei in „Downloads“ – angetippt installiert Android sie selbst.
     *
     * Die App installiert sich bewusst nicht selbst: Wer Apps installieren darf (REQUEST_INSTALL_PACKAGES), sieht für
     * Google Play Protect aus wie eine nachladende Schadsoftware. Ganz automatisch geht es mit Obtainium. */
    fun prepare(ctx: Context, apk: File): Uri {
        if (Build.VERSION.SDK_INT < 29) throw IllegalStateException("Bitte die neue Fassung über den Browser laden (Android 9 und älter)")
        val cr = ctx.contentResolver
        cleanDownloads(cr)
        val werte = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "Mukke.apk")
            put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val ziel = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, werte)
            ?: throw IllegalStateException("In „Downloads“ ließ sich nichts anlegen")
        try {
            cr.openOutputStream(ziel).use { out ->
                if (out == null) throw IllegalStateException("In „Downloads“ ließ sich nicht schreiben")
                apk.inputStream().use { it.copyTo(out) }
            }
        } catch (e: Exception) {
            runCatching { cr.delete(ziel, null, null) }
            throw e
        }
        cr.update(ziel, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        App.einst.p.edit().putLong("bereit", installedVersion(ctx)).apply()
        return ziel
    }

    /** Frühere Installationsdateien in „Downloads“ entfernen – es soll immer nur die neueste dort liegen. */
    private fun cleanDownloads(cr: android.content.ContentResolver) {
        if (Build.VERSION.SDK_INT < 29) return
        runCatching {
            cr.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Downloads._ID),
                MediaStore.Downloads.DISPLAY_NAME + " LIKE ?", arrayOf("Mukke%.apk"), null)?.use { c ->
                while (c.moveToNext()) {
                    runCatching { cr.delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)), null, null) }
                }
            }
        }
    }

    /** Öffnet die Liste „Downloads“, damit die bereitgelegte Datei nur noch angetippt werden muss. */
    fun openDownloads(a: Activity) {
        runCatching { a.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun get(url: String): ByteArray { val a = Netz.ruf(url); if (a.code != 200) throw IllegalStateException(if (a.code == 404) "Noch keine Fassung veröffentlicht" else "GitHub meldet ${a.code}"); return a.text.toByteArray() }
}
