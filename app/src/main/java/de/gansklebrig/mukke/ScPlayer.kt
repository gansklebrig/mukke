package de.gansklebrig.mukke

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.IBinder
import android.os.PowerManager
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/**
 * Der offizielle Einbett-Player von SoundCloud (w.soundcloud.com/player), unverändert und nur im SoundCloud-Bereich.
 * Er spielt nie zusammen mit Mukke: startet er, macht Mukke Pause, und umgekehrt. Keine Blende, kein Speichern, und gestartet wird nur,
 * was angetippt wurde. Der Reihe nach spielt er allein, was auf SoundCloud eine Playlist oder ein Profil ist.
 */
class ScPlayer(private val a: MainActivity, private val zu: () -> Unit) {
    private val feld = FrameLayout(a)
    private val info = a.text("", 13f, F.MATT, zeilen = 2)
    private var web: WebView? = null
    private var seite = ""; private var name = ""; private var lauf = 0
    var spielt = false; private set
    private var folge = false; private var dienst = false
    /** Zwischen zwei Titeln einer Playlist meldet der Player kurz „Ende“: Der Dienst bleibt so lange, aus dem Hintergrund käme er nicht wieder hoch. */
    private val dienstAus = Runnable { dienst = false; ScDienst.aus(a) }
    private fun still(gleich: Boolean) { spielt = false; if (!dienst) return; App.haupt.removeCallbacks(dienstAus); if (gleich) dienstAus.run() else App.haupt.postDelayed(dienstAus, 12_000) }
    val v: View = a.senkrecht(a.waagrecht().apply { setPadding(a.dp(20), a.dp(4), a.dp(4), 0); addView(info, lp(0, SOVIEL, 1f)); addView(a.bild(R.drawable.i_teilen, "In SoundCloud öffnen", F.MATT, 44, 12) { pause(); scOeffnen(a, seite) }); addView(a.bild(R.drawable.i_zu, "SoundCloud-Player schließen", F.MATT, 44, 12) { ende(); zu() }) }, feld).apply { setBackgroundColor(F.FLAECHE); visibility = View.GONE }

    /** Meldungen des Players. Auch die eingebettete Seite könnte das rufen – darum nur feste Wörter, keine Daten. */
    private inner class Bruecke(private val nr: Int) { @JavascriptInterface fun melden(was: String?) { App.haupt.post { if (nr == lauf) ereignis(was ?: "") } } }

    private fun ereignis(was: String) {
        when (was) {
            // auf Handys fragt SoundCloud erst, ob es in der App oder hier spielen soll
            "bereit" -> { App.echo("SoundCloud bereit"); if (!spielt) info.text = "Im Player auf „Listen in browser“ tippen, dann spielt es hier." }
            "spielt" -> if (!spielt) { spielt = true; info.text = name; aktiv = this; a.sp.pause(); App.haupt.removeCallbacks(dienstAus); if (!dienst) { dienst = true; ScDienst.an(a, name) }; App.echo("SoundCloud spielt") }
            "pause", "ende" -> if (spielt) { still(!folge); App.echo("SoundCloud $was") }
            "laeuft" -> App.echo("SoundCloud läuft")
            "fehler" -> { still(!folge); info.text = "SoundCloud gibt das hier nicht frei. Über den Pfeil rechts öffnet es sich in der SoundCloud-App."; App.echo("SoundCloud Fehler") }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    fun spiele(adresse: String, titel: String, liste: Boolean) {
        ende(); seite = adresse; name = titel; folge = liste; val nr = lauf; info.text = "Lädt …"; a.sp.pause()
        val w = WebView(a); web = w
        w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true; w.settings.allowFileAccess = false; w.settings.allowContentAccess = false
        w.settings.mediaPlaybackRequiresUserGesture = false                 // der Tipp auf den Titel in Mukke war die Geste
        w.setBackgroundColor(F.FLAECHE); w.addJavascriptInterface(Bruecke(nr), "Mukke")
        w.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(x: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { if (x === web) { ende(); zu() }; return true }          // sonst risse er die ganze App mit
            override fun shouldOverrideUrlLoading(x: WebView, r: WebResourceRequest): Boolean {
                if (!r.isForMainFrame) return false
                if (r.hasGesture() && r.url.scheme == "https") scOeffnen(a, r.url.toString())       // Links im Player gehören nach draußen
                return true
            }
            override fun onReceivedError(x: WebView, r: WebResourceRequest, e: WebResourceError) { if (nr == lauf && r.url.host == "w.soundcloud.com") info.text = "Der SoundCloud-Player lädt nicht. Internet und Werbeblocker prüfen." }
        }
        feld.addView(w, FrameLayout.LayoutParams(VOLL, a.dp(if (liste) 340 else 166))); v.visibility = View.VISIBLE
        w.loadDataWithBaseURL("https://mukke.invalid/", SoundCloud.html(adresse), "text/html", "utf-8", null)
    }
    fun pause() { web?.evaluateJavascript("if(window.w)w.pause()", null) }
    fun ende() { lauf++; still(true); if (aktiv === this) aktiv = null; web?.let { feld.removeView(it); it.destroy() }; web = null; v.visibility = View.GONE }

    companion object {
        /** Spielt gerade (für die Pause-Taste der Benachrichtigung). */
        var aktiv: ScPlayer? = null; private set
    }
}

/** Hält den SoundCloud-Player bei ausgeschaltetem Bildschirm am Leben, mit eigener Benachrichtigung. */
class ScDienst : Service() {
    private var wach: PowerManager.WakeLock? = null
    private val leiser = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { ScPlayer.aktiv?.pause() } }
    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); registerReceiver(leiser, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); wach = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mukke:soundcloud").apply { setReferenceCounted(false) } }
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("soundcloud", "SoundCloud-Player", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val stopp = PendingIntent.getService(this, 7, Intent(this, ScDienst::class.java).setAction("pause"), PendingIntent.FLAG_IMMUTABLE)
        val auf = PendingIntent.getActivity(this, 8, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "soundcloud").setSmallIcon(R.drawable.i_note).setContentTitle(i?.getStringExtra("name") ?: "SoundCloud").setContentText("SoundCloud").setColor(0xFFC9A961.toInt()).setContentIntent(auf).setOngoing(true).addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.i_pause), "Pause", stopp).build()).build()
        try { startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) } catch (e: Exception) { android.util.Log.w("Mukke", "SoundCloud-Dienst", e) }
        if (i?.action == "pause" || ScPlayer.aktiv?.spielt != true) { ScPlayer.aktiv?.pause(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() } else wach?.acquire(4 * 3600_000L)
        return START_NOT_STICKY
    }
    override fun onTaskRemoved(i: Intent?) { ScPlayer.aktiv?.ende(); stopSelf() }
    override fun onDestroy() { try { unregisterReceiver(leiser) } catch (_: Exception) { }; wach?.release(); super.onDestroy() }
    companion object {
        fun an(c: Context, name: String) { try { c.startForegroundService(Intent(c, ScDienst::class.java).putExtra("name", name)) } catch (e: Exception) { android.util.Log.w("Mukke", "SoundCloud-Dienst", e) } }
        /** Über den Dienst selbst beenden: ein stopService kurz nach dem Start ließe Android die App abstürzen. */
        fun aus(c: Context) { try { c.startForegroundService(Intent(c, ScDienst::class.java).setAction("aus")) } catch (_: Exception) { c.stopService(Intent(c, ScDienst::class.java)) } }
    }
}
