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
 * Der offizielle Einbett-Player von SoundCloud (w.soundcloud.com/player). Er liegt unverändert, aber eingeklappt in der Leiste über dem Mini-Spieler;
 * bedient wird er von hier, und er spielt weiter, egal wo man in Mukke gerade ist. Nie zusammen mit Mukke: startet er, macht Mukke Pause, und umgekehrt.
 * Kein Mischen, kein Speichern. Der Reihe nach spielt er allein, was auf SoundCloud eine Playlist oder ein Profil ist.
 */
class ScPlayer(private val a: MainActivity) {
    private val feld = FrameLayout(a)
    private val wo = a.text("SoundCloud", 11f, F.GOLD, zeilen = 1); private val info = a.text("", 15f, F.HELL, zeilen = 1); private val von = a.text("", 12.5f, F.MATT, zeilen = 2)
    private var web: WebView? = null; private var hoch = 166; private var auf = false; private var vonHand = false; private var kaputt = false
    private var seite = ""; private var name = ""; private var lauf = 0; private var ms = 0L; private var dauer = 0L
    var spielt = false; private set
    private var folge = false; private var dienst = false
    /** Zwischen zwei Titeln einer Playlist meldet der Player kurz „Ende“: Der Dienst bleibt so lange, aus dem Hintergrund käme er nicht wieder hoch. */
    private val dienstAus = Runnable { dienst = false; ScDienst.aus(a) }
    private fun still(gleich: Boolean) { spielt = false; zeigen(); if (!dienst) return; App.haupt.removeCallbacks(dienstAus); if (gleich) dienstAus.run() else App.haupt.postDelayed(dienstAus, 12_000) }
    private val play = a.bild(R.drawable.i_play, "SoundCloud abspielen", F.GOLD, 48, 12) { umschalten() }
    private val vor = a.bild(R.drawable.i_weiter, "Nächster auf SoundCloud", F.TEXT, 42, 12) { js("w.next()") }; private val rueck = a.bild(R.drawable.i_zurueck, "Voriger auf SoundCloud", F.TEXT, 42, 12) { js("w.prev()") }
    private val linie = Spule(a) { x -> if (dauer > 0) { ms = (dauer * x).toLong(); js("w.seekTo($ms)"); zeigen() } }
    val v: View = a.senkrecht(a.waagrecht().apply { setPadding(a.dp(16), a.dp(6), a.dp(4), 0); addView(a.senkrecht(wo, info, von), lp(0, SOVIEL, 1f, r = a.dp(4))); addView(rueck); addView(play); addView(vor)
        addView(a.bild(R.drawable.i_mehr, "SoundCloud: mehr", F.MATT, 42, 12) { mehr() }); addView(a.bild(R.drawable.i_zu, "SoundCloud-Player schließen", F.MATT, 42, 13) { ende() }) }, linie.apply { layoutParams = lp(VOLL, a.dp(20)) }, feld).apply { setBackgroundColor(F.FLAECHE); visibility = View.GONE }

    private fun js(s: String) { web?.evaluateJavascript("if(window.w){$s}", null) }
    fun umschalten() { if (spielt) js("leise()") else { a.sp.pause(); js("weiter()") } }
    private fun mehr() { Blatt(a, "SoundCloud", name).zeile(R.drawable.i_platte, if (auf) "Player von SoundCloud einklappen" else "Player von SoundCloud zeigen", "nur nötig, wenn dort etwas anzutippen ist") { vonHand = !auf; klappen(!auf) }
        .zeile(R.drawable.i_box, "Auf der WLAN-Anlage hören") { scAnlagen(a) { pause(); scOeffnen(a, seite) } }.zeile(R.drawable.i_play, "In der SoundCloud-App öffnen") { pause(); scOeffnen(a, seite) }.zeigen() }
    /** Eingeklappt bleibt der Player angeheftet, sonst hielte Android ihn an. */
    private fun klappen(x: Boolean) { auf = x; web?.let { it.layoutParams = FrameLayout.LayoutParams(VOLL, if (x) a.dp(hoch) else 1) } }
    private fun zeigen() { play.setImageResource(if (spielt) R.drawable.i_pause else R.drawable.i_play); play.contentDescription = if (spielt) "SoundCloud anhalten" else "SoundCloud abspielen"; linie.stand = if (dauer > 0) (ms / dauer.toFloat()).coerceIn(0f, 1f) else 0f
        val z = "SoundCloud" + if (dauer > 0) "  ·  ${zeitText(ms)} von ${zeitText(dauer)}" else ""; if (wo.text.toString() != z) wo.text = z; for (k in listOf(vor, rueck)) k.visibility = if (folge) View.VISIBLE else View.GONE }
    /** Fragt den Player nach Titel und Stelle, solange man es sehen kann. */
    private val uhr = object : Runnable { override fun run() { val w = web ?: return; val nr = lauf; if (v.isShown) w.evaluateJavascript("window.s?JSON.stringify(s):null") { t -> if (nr == lauf) lesen(t) }; App.haupt.postDelayed(this, 500) } }
    private fun lesen(t: String?) { val m = try { (Json.lesen(t ?: return) as? String)?.let { Json.lesen(it) as? Map<*, *> } } catch (_: Exception) { null } ?: return; ms = (m["m"] as? Double ?: 0.0).toLong(); dauer = (m["d"] as? Double ?: 0.0).toLong()
        val x = (m["t"] as? String).orEmpty(); if (x.isNotEmpty()) { if (info.text.toString() != x) info.text = x; val y = (m["v"] as? String).orEmpty(); if (spielt && von.text.toString() != y) von.text = y }; zeigen() }
    /** Kommt kein Ton, will SoundCloud wohl etwas angetippt haben: Dann erst klappt sein Player auf. */
    private val klemmt = Runnable { if (web != null && !spielt) { klappen(true); von.text = "Im Player auf „Listen in browser“ tippen, dann spielt es hier." } }

    /** Meldungen des Players. Auch die eingebettete Seite könnte das rufen – darum nur feste Wörter, keine Daten. */
    private inner class Bruecke(private val nr: Int) { @JavascriptInterface fun melden(was: String?) { App.haupt.post { if (nr == lauf) ereignis(was ?: "") } } }

    private fun ereignis(was: String) {
        when (was) {
            // auf Handys fragt SoundCloud erst, ob es in der App oder hier spielen soll
            "bereit" -> { App.echo("SoundCloud bereit"); if (!spielt && !kaputt) { js("weiter()"); App.haupt.postDelayed(klemmt, 3000) } }
            "spielt" -> if (!spielt) { spielt = true; kaputt = false; von.text = ""; aktiv = this; App.haupt.removeCallbacks(klemmt); if (auf && !vonHand) klappen(false); zeigen(); a.sp.pause(); App.haupt.removeCallbacks(dienstAus); if (!dienst) { dienst = true; ScDienst.an(a, name) }; App.echo("SoundCloud spielt") }
            "pause", "ende" -> if (spielt) { still(!folge); App.echo("SoundCloud $was") }
            "laeuft" -> App.echo("SoundCloud läuft")
            "fehler" -> { kaputt = true; still(!folge); App.haupt.removeCallbacks(klemmt); von.text = "SoundCloud gibt das hier nicht frei. Über die drei Punkte öffnet es sich in der SoundCloud-App."; App.echo("SoundCloud Fehler") }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    fun spiele(adresse: String, titel: String, liste: Boolean) {
        ende(); seite = adresse; name = titel; folge = liste; val nr = lauf; info.text = titel; von.text = "Lädt …"; ms = 0; dauer = 0; hoch = if (liste) 340 else 166; vonHand = false; auf = false; kaputt = false; a.sp.pause(); if (App.pruefstand) App.echo("SoundCloud-Adresse $adresse")
        val w = WebView(a); web = w
        w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true; w.settings.allowFileAccess = false; w.settings.allowContentAccess = false
        w.settings.mediaPlaybackRequiresUserGesture = false                 // der Tipp auf den Titel in Mukke war die Geste
        w.setBackgroundColor(F.FLAECHE); w.addJavascriptInterface(Bruecke(nr), "Mukke")
        w.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(x: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { if (x === web) ende(); return true }          // sonst risse er die ganze App mit
            override fun shouldOverrideUrlLoading(x: WebView, r: WebResourceRequest): Boolean {
                if (!r.isForMainFrame) return false
                if (r.hasGesture() && r.url.scheme == "https") scOeffnen(a, r.url.toString())       // Links im Player gehören nach draußen
                return true
            }
            override fun onReceivedError(x: WebView, r: WebResourceRequest, e: WebResourceError) { if (nr == lauf && r.url.host == "w.soundcloud.com") von.text = "Der SoundCloud-Player lädt nicht. Internet und Werbeblocker prüfen." }
        }
        feld.addView(w, FrameLayout.LayoutParams(VOLL, 1)); v.visibility = View.VISIBLE; zeigen(); App.haupt.removeCallbacks(uhr); App.haupt.postDelayed(uhr, 500)
        w.loadDataWithBaseURL("https://mukke.invalid/", SoundCloud.html(adresse), "text/html", "utf-8", null)
    }
    fun pause() { web?.evaluateJavascript("if(window.w){stopp();w.pause()}", null) }
    fun ende() { lauf++; App.haupt.removeCallbacks(uhr); App.haupt.removeCallbacks(klemmt); still(true); if (aktiv === this) aktiv = null; web?.let { feld.removeView(it); it.destroy() }; web = null; v.visibility = View.GONE }

    companion object {
        /** Spielt gerade (für die Pause-Taste der Benachrichtigung). */
        var aktiv: ScPlayer? = null; private set
    }
}

/** Dünne Linie zum Spulen: antippen oder ziehen. */
class Spule(c: Context, private val fertig: (Float) -> Unit) : View(c) { private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); private var zieht = -1f
    var stand = 0f; set(v) { if (v != field) { field = v; if (zieht < 0) invalidate() } }
    init { contentDescription = "SoundCloud spulen" }
    private fun rand() = context.dp(16).toFloat()
    override fun onDraw(c: android.graphics.Canvas) { val y = height / 2f; val l = width - 2 * rand(); val x = rand() + l * (if (zieht >= 0) zieht else stand); p.strokeWidth = context.dp(3).toFloat(); p.color = F.LINIE; c.drawLine(rand(), y, rand() + l, y, p); p.color = F.GOLD; c.drawLine(rand(), y, x, y, p); c.drawCircle(x, y, context.dp(if (zieht >= 0) 7 else 4).toFloat(), p) }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean { val x = ((e.x - rand()) / (width - 2 * rand())).coerceIn(0f, 1f); when (e.actionMasked) { android.view.MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); zieht = x }; android.view.MotionEvent.ACTION_MOVE -> zieht = x; android.view.MotionEvent.ACTION_UP -> { zieht = -1f; stand = x; fertig(x) }; else -> zieht = -1f }; invalidate(); return true } }
/** Mukke darf SoundClouds Ton nicht selbst an Anlagen schicken; SoundCloud und WiiM können es aber von sich aus. */
fun scAnlagen(a: MainActivity, app: () -> Unit) { Blatt(a, "SoundCloud auf der WLAN-Anlage", "Mukke darf den Ton von SoundCloud nicht weiterleiten. Zwei offizielle Wege gehen direkt auf deine Anlagen.")
    .zeile(R.drawable.i_box, "WiiM-Home-App", "SoundCloud dort bei den Musikdiensten anmelden. Spielt auf allen gekoppelten Anlagen") { a.sp.hinweis("WiiM Home öffnen und dort SoundCloud wählen") }
    .zeile(R.drawable.i_handy, "SoundCloud-App", "dort auf das Cast-Zeichen tippen. Geht mit dem WiiM Amp, nicht mit dem Mini") { app() }.zeigen() }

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
