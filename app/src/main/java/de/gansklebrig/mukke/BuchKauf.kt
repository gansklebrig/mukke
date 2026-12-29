package de.gansklebrig.mukke

import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File

/** Hörbücher kaufen, Gekauftes ins Regal stellen, Nextory von hier aus. */
fun buchDazu(a: MainActivity) { val b = Blatt(a, "Hörbuch dazuholen", "Gekauftes gehört dir: laden, dann „Gekauftes ins Regal stellen“.")
    for (l in BUCHLAEDEN) b.zeile(R.drawable.i_teilen, "Bei ${l.name} kaufen", l.info) { imNetz(a, l.adresse("")) }
    b.zeile(R.drawable.i_laden, "Gekauftes ins Regal stellen", "ZIP, MP3 oder M4B aus „Downloads“") { a.dateiWaehlen { u -> buchHolen(a, u) } }
    b.zeile(R.drawable.i_buch, "Nextory öffnen", "die App mit deinem Konto; Mukke macht Pause") { nextoryAuf(a) }
    b.zeile(R.drawable.i_suche, "Freie Hörbücher suchen", "Klassiker, kostenlos") { a.auf(BuchSuche(a)) }.zeigen() }
private fun imNetz(a: MainActivity, u: String) { try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (_: Exception) { a.sp.hinweis("Kein Browser gefunden") } }
fun nextoryAuf(a: MainActivity) { val i = a.packageManager.getLaunchIntentForPackage(Nextory.PAKET); if (i == null) { imNetz(a, "https://play.google.com/store/apps/details?id=" + Nextory.PAKET); return }; if (a.sp.spielt) a.sp.pause(); try { a.startActivity(i) } catch (_: Exception) { a.sp.hinweis("Nextory ließ sich nicht öffnen") } }

/** Packt nach „Audiobooks/<Name>“ aus; dort findet Mukke es von allein. Abgebrochenes räumt sich selbst weg. */
private fun buchHolen(a: MainActivity, u: Uri) { val cr = App.ctx.contentResolver
    App.lang { var name = "Hörbuch"; val neu = ArrayList<Uri>(); val z = File(App.ctx.cacheDir, "buch.zip"); var gut = false
        val sagen = { s: String -> App.echo("Buch holen: $s"); App.oben { a.sp.hinweis(s) } }
        try { val (wo, unter) = Orte.ablage(Orte.ort(Fach.BUECHER)); var gross = -1L; cr.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) { name = c.getString(0) ?: name; if (!c.isNull(1)) gross = c.getLong(1) } }
            val zip = name.endsWith(".zip", true); if (!zip && !BuchImport.istTon(name)) throw QuellFehler("Das ist weder ZIP noch Hörbuch-Datei"); val buch = BuchImport.nameAus(name)
            if (gross > 0 && minOf(App.ctx.cacheDir.usableSpace, Orte.ort(Fach.BUECHER).let { o -> generateSequence(o) { it.parentFile }.first { it.exists() }.usableSpace }) < gross * (if (zip) 2 else 1) + 200_000_000) throw QuellFehler("Auf dem Handy ist zu wenig Platz")
            val ein = { cr.openInputStream(u) ?: throw QuellFehler("Die Datei lässt sich nicht öffnen") }; val kopf = "Holt „$buch“"; Taetigkeit.setze("buch", kopf)
            fun ablegen(weg: String): java.io.OutputStream { val datei = weg.substringAfterLast('/'); val e = datei.substringAfterLast('.').lowercase(); val art = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e)?.takeIf { it.startsWith("audio/") }
                // kennt Android die Endung .m4b nicht als Ton, hängt es sonst eine zweite an
                val n = if (art == null) datei.substringBeforeLast('.') + ".m4a" else datei; val o = weg.substringBeforeLast('/', "")
                val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, n); put(MediaStore.MediaColumns.MIME_TYPE, art ?: "audio/mp4"); put(MediaStore.MediaColumns.RELATIVE_PATH, "$unter/$buch" + (if (o.isEmpty()) "" else "/$o")); put(MediaStore.MediaColumns.IS_PENDING, 1) }
                val x = cr.insert(MediaStore.Audio.Media.getContentUri(wo), v) ?: throw QuellFehler("Android lässt den Ordner „$unter“ nicht zu"); neu += x; return cr.openOutputStream(x) ?: throw QuellFehler("Die Datei lässt sich nicht schreiben") }
            if (zip) { ein().use { i -> z.outputStream().use { i.copyTo(it, 256 * 1024) } }; var st = -1; BuchImport.auspacken(z, mitBild = false, stand = { val p = (it * 100).toInt(); if (p != st) { st = p; Taetigkeit.setze("buch", kopf, it) } }) { ablegen(it) } }
            else ein().use { i -> ablegen(BuchImport.sauber(name.substringBeforeLast('.')) + "." + name.substringAfterLast('.')).use { i.copyTo(it, 256 * 1024) } }
            for (x in neu) cr.update(x, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); gut = true; sagen("„$buch“ steht gleich im Regal") }
        catch (e: QuellFehler) { sagen(e.message ?: "Das ging nicht") } catch (e: java.util.zip.ZipException) { sagen("Das ZIP ist beschädigt oder noch nicht fertig geladen") } catch (e: Exception) { sagen("Das ging nicht: ${e.message ?: e.javaClass.simpleName}") }
        finally { if (!gut) for (x in neu) try { cr.delete(x, null, null) } catch (_: Exception) { }; z.delete(); Taetigkeit.weg("buch") } } }

/**
 * Was Nextory gerade spielt, samt Pause und Springen – über Androids offene Medien-Schnittstelle, wie Auto und Uhr sie nutzen.
 * Ob Nextory Mukke dort hineinlässt, entscheidet Nextory; sonst bleibt der Knopf zum Öffnen. Mukke bittet dafür nie um Zugriff auf Benachrichtigungen.
 */
class Nextory(private val c: android.content.Context, private val neu: () -> Unit) { companion object { const val PAKET = "com.gtl.nextory" }
    private var b: MediaBrowser? = null; private var s: MediaController? = null
    private val hoert = object : MediaController.Callback() { override fun onPlaybackStateChanged(p: PlaybackState?) = neu(); override fun onMetadataChanged(m: android.media.MediaMetadata?) = neu(); override fun onSessionDestroyed() { s = null; neu() } }
    val installiert: Boolean get() = c.packageManager.getLaunchIntentForPackage(PAKET) != null
    fun verbinden() { if (b != null) return; val d = try { c.packageManager.queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(PAKET), 0).firstOrNull()?.serviceInfo } catch (_: Exception) { null } ?: return
        try { b = MediaBrowser(c, ComponentName(d.packageName, d.name), object : MediaBrowser.ConnectionCallback() { override fun onConnected() { try { s = b?.sessionToken?.let { MediaController(c, it) }?.also { it.registerCallback(hoert) }; App.echo("Nextory verbunden") } catch (_: Exception) { }; neu() }; override fun onConnectionFailed() { App.echo("Nextory lässt keine Steuerung zu"); neu() }; override fun onConnectionSuspended() { s = null; neu() } }, null).also { it.connect() } } catch (_: Exception) { } }
    fun trennen() { s?.unregisterCallback(hoert); s = null; try { b?.disconnect() } catch (_: Exception) { }; b = null }
    val titel: String get() = s?.metadata?.let { it.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM)?.ifEmpty { null } ?: it.getString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: it.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) } ?: ""
    val laeuft: Boolean get() = s?.playbackState?.state == PlaybackState.STATE_PLAYING
    fun umschalten() { val t = s?.transportControls ?: return; if (laeuft) t.pause() else { if (App.spieler.spielt) App.spieler.pause(); t.play() } }
}
