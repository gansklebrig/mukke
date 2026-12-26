package de.gansklebrig.mukke

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.service.media.MediaBrowserService

/** Hält die Musik im Hintergrund am Laufen und bedient Benachrichtigung, Sperrbildschirm, Kopfhörer-Tasten, Uhr und Android Auto. */
class Dienst : MediaBrowserService() {
    private lateinit var sitzung: MediaSession
    private val sp get() = App.spieler
    private var bild: Bitmap? = null; private var bildVon = ""
    private var wach: PowerManager.WakeLock? = null; private var wlan: WifiManager.WifiLock? = null
    private val neu: () -> Unit = { zeigen(); Sperre.gemeldet() }
    private val leiser = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { sp.kopfhoererAb() } }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(KANAL, "Wiedergabe", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        sitzung = MediaSession(this, "Mukke").apply {
            setSessionActivity(oeffnen(this@Dienst)); setCallback(rueckruf, App.haupt)
            if (Build.VERSION.SDK_INT >= 31) setMediaButtonBroadcastReceiver(android.content.ComponentName(this@Dienst, KnopfEmpfang::class.java))
            isActive = true
        }
        sessionToken = sitzung.sessionToken
        sp.hoerer += neu
        registerReceiver(leiser, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        wach = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mukke:ton").apply { setReferenceCounted(false) }
        @Suppress("DEPRECATION") run { wlan = applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "mukke:strom").apply { setReferenceCounted(false) } }
        App.im { App.bib.laden(); App.oben { sp.wiederherstellen() } }
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        vorne()                                                    // sofort, sonst beendet Android den Dienst
        val was = i?.action
        if (was != null) bibDa { befehl(this, was, i) }
        return START_NOT_STICKY
    }

    private fun bibDa(f: () -> Unit) { if (App.bib.geladen && (sp.titel != null || sp.schlange.jetzt != null)) f() else App.im { App.bib.laden(); App.oben { sp.wiederherstellen(); f(); zeigen() } } }

    private fun vorne() {
        val n = nachricht()
        try { if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(1, n) } catch (e: Exception) { android.util.Log.w("Mukke", "Vordergrund", e) }
    }

    private fun zeigen() {
        val t = sp.titel; val a = t?.let { App.bib.angaben(it.id) }
        sitzung.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND or PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or PlaybackState.ACTION_PLAY_FROM_SEARCH or PlaybackState.ACTION_STOP)
            .setState(if (sp.laedt) PlaybackState.STATE_BUFFERING else if (sp.spielt) PlaybackState.STATE_PLAYING else if (t == null) PlaybackState.STATE_NONE else PlaybackState.STATE_PAUSED, sp.positionMs, if (sp.spielt && !sp.laedt) sp.motor.tempo else 0f)
            .addCustomAction(PlaybackState.CustomAction.Builder("fav", "Favorit", if (t != null && App.bib.istFavorit(t)) R.drawable.i_herz_voll else R.drawable.i_herz).build())
            .addCustomAction(PlaybackState.CustomAction.Builder("mix", "Zufall", R.drawable.i_zufall).build()).build())
        if (t != null) {
            if (bildVon != t.cover) { bildVon = t.cover; bild = App.bilder.da(t.cover, 480); if (bild == null) App.bilder.holen(t.cover, 480) { b -> if (bildVon == t.cover) { bild = b; zeigen() } } }
            sitzung.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, t.name).putString(MediaMetadata.METADATA_KEY_ARTIST, t.kuenstler).putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
                .putString(MediaMetadata.METADATA_KEY_GENRE, t.genre).putLong(MediaMetadata.METADATA_KEY_DURATION, sp.dauerMs).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bild ?: App.bilder.ersatz(t.album)).build())
        }
        val laeuft = sp.spielt
        App.haupt.removeCallbacks(ruheNochmal); ruheNr = 0
        if (laeuft) { App.haupt.removeCallbacks(ruhe); vorne(); wach?.acquire(6 * 3600_000L); if (sp.box != null || t?.let { !App.bib.istOffline(it) } == true) wlan?.acquire() else wlan?.release() }
        else { wach?.release(); wlan?.release(); App.haupt.removeCallbacks(ruhe); App.haupt.postDelayed(ruhe, 10 * 60_000L); if (t != null) getSystemService(NotificationManager::class.java).notify(1, nachricht()) }
        App.haupt.removeCallbacks(nachziehen); if (laeuft && App.einst.leisteEigen) App.haupt.postDelayed(nachziehen, 5000)
        Widgets.zeichnen(this)
    }

    /** Erst zehn Minuten nach der Pause in den Hintergrund: so geht es nach einem Anruf oder per Kopfhörer sicher weiter. */
    private val ruhe: Runnable = Runnable { if (!sp.spielt) { if (sp.kommtWieder && ++ruheNr < 12) App.haupt.postDelayed(ruheNochmal, 10 * 60_000L) else stopForeground(STOP_FOREGROUND_DETACH) } }
    /** Langer Anruf: bis zu zwei Stunden bereitbleiben, denn aus dem Hintergrund dürfte Mukke danach nicht wieder anfangen. */
    private var ruheNr = 0; private val ruheNochmal = Runnable { ruhe.run() }

    /** Balken und Uhr der eigenen Anzeige nachziehen, solange jemand hinsehen kann. */
    private val nachziehen = object : Runnable { override fun run() { if (!sp.spielt || !App.einst.leisteEigen) return; if (getSystemService(PowerManager::class.java).isInteractive) getSystemService(NotificationManager::class.java).notify(1, nachricht()); App.haupt.postDelayed(this, 5000) } }

    private var rund: Bitmap? = null; private var rundVon: Any? = null
    /**
     * Eigene Anzeige in der Leiste. Größe und Farben des üblichen Players legt Android fest; darum hier ohne MediaStyle.
     * Kopfhörer-Tasten, Uhr und Auto laufen über die Sitzung und merken davon nichts.
     */
    private fun eigene(): Notification {
        val t = sp.titel; val wort = t != null && gesprochen(t); val fav = t != null && App.bib.istFavorit(t); val d = sp.dauerMs; val p = sp.positionMs.coerceAtLeast(0)
        val b = bild ?: App.bilder.ersatz(t?.album ?: "Mukke"); if (rundVon !== b || rund == null) { rundVon = b; rund = Widgets.rund(b, 180) }
        fun ansicht(l: Int) = android.widget.RemoteViews(packageName, l).apply {
            setTextViewText(R.id.w_titel, t?.name ?: "Mukke"); setTextViewText(R.id.w_kuenstler, sp.kapitelJetzt?.name ?: t?.kuenstler ?: "")
            setImageViewResource(R.id.w_play, if (sp.spielt) R.drawable.i_pause else R.drawable.i_play); setContentDescription(R.id.w_play, if (sp.spielt) "Pause" else "Abspielen")
            setOnClickPendingIntent(R.id.w_play, absicht(this@Dienst, "playpause")); setOnClickPendingIntent(R.id.w_weiter, absicht(this@Dienst, "next")) }
        val gross = ansicht(R.layout.n_gross).apply {
            setImageViewBitmap(R.id.w_cover, rund); setImageViewResource(R.id.w_extra, if (fav) R.drawable.i_herz_voll else R.drawable.i_herz); setContentDescription(R.id.w_extra, if (fav) "Kein Favorit mehr" else "Favorit")
            for ((i, was) in listOf(R.id.w_extra to "favorit", R.id.w_zurueck to "prev", R.id.n_rueck to "rueck20", R.id.n_vor to "vor20")) setOnClickPendingIntent(i, absicht(this@Dienst, was))
            // bei Podcasts und Hörbüchern spulen statt Favorit und zurück
            for ((i, da) in listOf(R.id.w_extra to !wort, R.id.w_zurueck to !wort, R.id.n_rueck to wort, R.id.n_vor to wort)) setViewVisibility(i, if (da) android.view.View.VISIBLE else android.view.View.GONE)
            setChronometer(R.id.n_zeit, android.os.SystemClock.elapsedRealtime() - p, null, sp.spielt && !sp.laedt); setTextViewText(R.id.n_dauer, if (d > 0) zeitText(d) else ""); setProgressBar(R.id.n_balken, 1000, if (d > 0) (p * 1000 / d).toInt().coerceIn(0, 1000) else 0, false) }
        return Notification.Builder(this, KANAL).setSmallIcon(R.drawable.i_note).setContentTitle(t?.name ?: "Mukke").setContentText(t?.kuenstler ?: "").setCategory(Notification.CATEGORY_TRANSPORT)
            .setColor(0xFF15120D.toInt()).setColorized(true).setCustomContentView(ansicht(R.layout.n_klein)).setCustomBigContentView(gross).setOnlyAlertOnce(true)
            .setContentIntent(oeffnen(this)).setDeleteIntent(absicht(this, "stop")).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(sp.spielt).setShowWhen(false).build()
    }

    private fun nachricht(): Notification {
        if (App.einst.leisteEigen) return eigene()
        val t = sp.titel
        fun knopf(bild: Int, text: String, was: String) = Notification.Action.Builder(Icon.createWithResource(this, bild), text, absicht(this, was)).build()
        return Notification.Builder(this, KANAL).setSmallIcon(R.drawable.i_note).setContentTitle(t?.name ?: "Mukke").setContentText(t?.kuenstler ?: "").setSubText(t?.album)
            .setLargeIcon(bild).setColor(0xFFC9A961.toInt()).setContentIntent(oeffnen(this)).setDeleteIntent(absicht(this, "stop")).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(sp.spielt).setShowWhen(false)
            .addAction(knopf(R.drawable.i_zurueck, "Zurück", "prev")).addAction(if (sp.spielt) knopf(R.drawable.i_pause, "Pause", "playpause") else knopf(R.drawable.i_play, "Abspielen", "playpause")).addAction(knopf(R.drawable.i_weiter, "Weiter", "next"))
            .setStyle(Notification.MediaStyle().setMediaSession(sitzung.sessionToken).setShowActionsInCompactView(0, 1, 2)).build()
    }

    private val rueckruf = object : MediaSession.Callback() {
        override fun onPlay() = bibDa { sp.weiter() }
        override fun onPause() = sp.pause()
        override fun onStop() = sp.pause()
        override fun onSkipToNext() = bibDa { sp.naechster() }
        override fun onSkipToPrevious() = bibDa { sp.zurueck() }
        override fun onSeekTo(pos: Long) = sp.springe(pos)
        override fun onFastForward() = sp.spule(15_000)
        override fun onRewind() = sp.spule(-15_000)
        override fun onCustomAction(action: String, extras: Bundle?) { if (action == "fav") sp.titel?.let { App.bib.favorit(it); zeigen() } else sp.mischen(!sp.schlange.zufall) }
        override fun onPlayFromMediaId(id: String, extras: Bundle?) = ausfuehren { spieleKennung(id) }
        override fun onPlayFromSearch(frage: String?, extras: Bundle?) = ausfuehren {
            val s = Suche(frage ?: ""); if (s.leer) { val l = App.bib.finden(App.bib.favoriten).filter { !it.wort }.ifEmpty { App.bib.sichtbar(emptySet()) }; App.oben { sp.spiele(l, 0, true) }; return@ausfuehren }
            val p = App.bib.listen.firstOrNull { s.passt(it.name) }?.let { App.bib.finden(it.titel) } ?: App.bib.platten.firstOrNull { s.passt(it.haupt.name, it.haupt.kuenstler) }?.let { titelHolen(it) }
            val l = p?.takeIf { it.isNotEmpty() } ?: App.bib.sichtbar(emptySet()).filter { s.passt(it.name, it.kuenstler, it.album) }; if (l.isNotEmpty()) App.oben { sp.spiele(l) }
        }
    }
    private fun ausfuehren(f: () -> Unit) { App.im { App.bib.laden(); f() } }

    // ---- Durchblättern (Android Auto, Uhr …) ----
    override fun onGetRoot(paket: String, uid: Int, hints: Bundle?): BrowserRoot? {
        // den Paketnamen nennt der Anrufer selbst: er muss auch wirklich zu ihm gehören
        if (uid != 1000 && packageManager.getPackagesForUid(uid)?.contains(paket) != true) return null
        val system = try { packageManager.getApplicationInfo(paket, 0).flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0 } catch (_: Exception) { false }
        val darf = uid == android.os.Process.myUid() || uid == 1000 || system
        if (!darf) return null
        if (hints?.getBoolean(BrowserRoot.EXTRA_RECENT) == true) return BrowserRoot("neulich", Bundle().apply { putBoolean(BrowserRoot.EXTRA_RECENT, true) })
        return BrowserRoot("start", null)
    }

    override fun onLoadChildren(eltern: String, erg: Result<MutableList<MediaBrowser.MediaItem>>) {
        erg.detach()
        App.im { App.bib.laden(); erg.sendResult(try { kinder(eltern) } catch (_: Exception) { mutableListOf() }) }
    }

    private fun ordner(id: String, name: String, info: String = "", cover: String = "", spielbar: Boolean = false) = MediaBrowser.MediaItem(MediaDescription.Builder().setMediaId(id).setTitle(name).setSubtitle(info).apply { if (cover.isNotEmpty()) App.bilder.laden(cover, 200)?.let { setIconBitmap(it) } }.build(),
        MediaBrowser.MediaItem.FLAG_BROWSABLE or (if (spielbar) MediaBrowser.MediaItem.FLAG_PLAYABLE else 0))
    private fun titel(woher: String, i: Int, t: Titel) = MediaBrowser.MediaItem(MediaDescription.Builder().setMediaId("t|$woher|$i|${t.id}").setTitle(t.name).setSubtitle(t.kuenstler).apply { if (i < 30) App.bilder.laden(t.cover, 200)?.let { setIconBitmap(it) } }.build(), MediaBrowser.MediaItem.FLAG_PLAYABLE)

    private fun kinder(e: String): MutableList<MediaBrowser.MediaItem> = when {
        e == "start" -> mutableListOf(ordner("schnell", "Für jetzt"), ordner("listen", "Playlists"), ordner("alben", "Alben"), ordner("l|fav", "Favoriten"))
        e == "neulich" -> App.db.zuletzt(1, true).let { App.bib.finden(it) }.map { titel(if (it.wort) "weiter" else "zuletzt", 0, it) }.toMutableList()
        e == "schnell" -> mutableListOf(ordner("l|zuletzt", "Zuletzt gehört", spielbar = true), ordner("l|zufallsalbum", "Zufallsalbum", "Lange nicht gehört", spielbar = true)).apply { Mischung.STIMMUNGEN.forEach { add(ordner("l|mix:${it.name}", it.name, it.info, spielbar = true)) } }
        e == "listen" -> App.bib.listen.map { ordner("l|liste:${it.id}", it.name, "${it.titel.size} Titel", spielbar = true) }.toMutableList()
        e == "alben" -> (listOf(ordner("alben:neu", "Neu dazugekommen")) + App.bib.platten.map { buchstabe(it.haupt.kuenstler) }.distinct().sorted().map { ordner("alben:$it", it) }).toMutableList()
        e == "alben:neu" -> App.bib.platten.sortedByDescending { it.hinzu }.take(40).map { album(it) }.toMutableList()
        e.startsWith("alben:") -> App.bib.platten.filter { buchstabe(it.haupt.kuenstler) == e.substring(6) }.sortedBy { it.haupt.kuenstler.lowercase() }.take(150).map { album(it, false) }.toMutableList()
        e.startsWith("l|") -> liste(e.substring(2)).take(300).mapIndexed { i, t -> titel(e.substring(2), i, t) }.toMutableList()
        else -> mutableListOf()
    }
    private fun buchstabe(s: String) = s.trim().firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() }?.toString() ?: "#"
    private fun album(p: Platte, bild: Boolean = true) = ordner("l|album:${p.haupt.id}", p.haupt.name, p.haupt.kuenstler, if (bild) p.cover else "", spielbar = true)
    private fun spieleKennung(id: String) {
        if (id.startsWith("t|")) { val (_, w, i, t) = id.split('|', limit = 4); val l = liste(w); val n = l.indexOfFirst { it.id == t }.let { if (it < 0) i.toInt() else it }; if (l.isNotEmpty()) App.oben { sp.spiele(l, n.coerceIn(l.indices)) } }
        else if (id.startsWith("l|")) { val l = liste(id.substring(2)); if (l.isNotEmpty()) App.oben { sp.spiele(l) } }
    }

    override fun onTaskRemoved(i: Intent?) { if (!sp.spielt) { sp.pause(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() } }
    override fun onDestroy() { App.haupt.removeCallbacks(ruhe); App.haupt.removeCallbacks(ruheNochmal); App.haupt.removeCallbacks(nachziehen); sp.hoerer -= neu; try { unregisterReceiver(leiser) } catch (_: Exception) { }; wach?.release(); wlan?.release(); sitzung.isActive = false; sitzung.release(); super.onDestroy() }

    companion object {
        private const val KANAL = "spielt"
        fun oeffnen(c: Context): PendingIntent = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).setAction("spieler").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        /** Knopf für Widget und Benachrichtigung: weckt den Dienst, auch wenn die App zu ist. */
        fun absicht(c: Context, was: String): PendingIntent = PendingIntent.getForegroundService(c, was.hashCode(), Intent(c, Dienst::class.java).setAction(was), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun sicherstellen(c: Context) { try { c.startForegroundService(Intent(c, Dienst::class.java)) } catch (e: Exception) { android.util.Log.w("Mukke", "Dienst", e) } }

        fun befehl(c: Context, was: String, i: Intent? = null) {
            val s = App.spieler
            when {
                // noch nichts in der Reihe: dann soll die Taste trotzdem Musik bringen
                was == "playpause" && s.titel == null && s.schlange.jetzt == null -> { befehl(c, "starte:alles"); return }
                was == "playpause" -> s.umschalten()
                was == "play" -> s.weiter()
                was == "next" -> s.naechster()
                was == "vor15" -> s.spule(15_000)
                was == "rueck15" -> s.spule(-15_000)
                was == "vor20" -> s.spule(20_000)
                was == "rueck20" -> s.spule(-20_000)
                was == "prev" -> s.zurueck()
                was == "stop" -> { s.pause(); c.stopService(Intent(c, Dienst::class.java)) }
                was == "favorit" -> s.titel?.let { App.bib.favorit(it) }
                was == "mischen" -> s.mischen(!s.schlange.zufall)
                was == "schlafen" -> s.schlafen(if (s.schlafBis > 0) 0 else 30)
                was.startsWith("starte:") -> { if (was.startsWith("starte:liste:")) was.substring(13).toLongOrNull()?.let { App.bib.listeGespielt(it) }; App.im { val l = liste(was.substring(7)); App.oben { if (l.isEmpty()) s.hinweis("Da ist noch keine Musik drin") else s.spiele(l, 0, was.substring(7).let { it == "fav" || it.startsWith("liste:") && s.schlange.zufall || it == "alles" }) } } }
            }
            s.melden(); Widgets.zeichnen(c)
        }

        /** Titel einer Platte; fehlende Bandcamp-Titel werden geholt (Hintergrund). */
        fun titelHolen(p: Platte): List<Titel> { App.bib.titelVon(p).takeIf { it.isNotEmpty() && p.alle.any { a -> a.titelDa } }?.let { return it }
            return p.alle.firstOrNull { it.quelle == Quelle.BANDCAMP }?.let { App.quellen.albumLaden(it) } ?: emptyList() }

        /** Benannte Titellisten – für Widget, Auto und Startseite. Hintergrund-Faden. */
        fun liste(w: String): List<Titel> { val b = App.bib; return when {
            w == "fav" -> b.finden(b.favoriten).filter { !it.wort }
            w == "zuletzt" -> b.finden(App.db.zuletzt(100))
            // nach einem Neustart bietet Android das zuletzt Gehörte an: ein Buch geht dann mit seinen übrigen Kapiteln weiter
            w == "weiter" -> b.finden(App.db.zuletzt(1, true)).firstOrNull()?.let { t -> App.podcasts.buch(t.albumId)?.kapitel?.takeIf { it.isNotEmpty() } ?: listOf(t) } ?: emptyList()
            w == "herzalben" -> b.herzPlatten().shuffled().take(40).flatMap { titelHolen(it) }
            w == "oft" -> b.finden(App.db.oft(100, 0).map { it.first })
            w == "alles" -> b.sichtbar(emptySet())
            w == "zufallsalbum" -> zufallsalbum()?.let { titelHolen(it) } ?: emptyList()
            w == "passend" -> App.spieler.titel?.let { Mischung.passendZu(it, b.sichtbar(emptySet())) { i -> b.angaben(i) } } ?: emptyList()
            w == "handpan" -> { val t = App.einst.handpan; b.sichtbar(emptySet()).filter { x -> tonAbstand(t, b.angaben(x.id)?.tonart ?: "") <= 1 }.shuffled().take(80) }
            w.startsWith("mix:") -> { val s = Mischung.STIMMUNGEN.first { it.name == w.substring(4) }; Mischung.flussOrdnen(b.sichtbar(emptySet()).filter { s.passt(it, b.angaben(it.id)) }.shuffled().take(60), { b.angaben(it) }) }
            w.startsWith("stil:") -> b.stilMix(w.substring(5))
            w.startsWith("genre:") -> Mischung.flussOrdnen(b.sichtbar(emptySet()).filter { it.genre.equals(w.substring(6), true) }.shuffled().take(80), { b.angaben(it) })
            w.startsWith("liste:") -> b.listen.firstOrNull { it.id == w.substring(6).toLongOrNull() }?.let { b.finden(it.titel) } ?: emptyList()
            w.startsWith("album:") -> b.platten.firstOrNull { p -> p.alle.any { it.id == w.substring(6) } }?.let { titelHolen(it) } ?: emptyList()
            else -> emptyList()
        } }

        /** Ein Album, das lange (oder noch nie) lief. */
        fun zufallsalbum(): Platte? {
            val z = App.db.albenZeit(); val netz = App.quellen.netzDa()
            val l = App.bib.platten.filter { p -> netz || p.alle.any { a -> App.bib.titelVon(a).any { App.bib.istOffline(it) } } }.sortedBy { z[normTitel(it.haupt.name)] ?: 0 }
            return l.take(maxOf(12, l.size / 3)).randomOrNull()
        }
    }
}

/** Kopfhörer-Taste, wenn die App zu ist: weckt den Dienst und spielt weiter. */
class KnopfEmpfang : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_MEDIA_BUTTON) return
        @Suppress("DEPRECATION") val k = i.getParcelableExtra<android.view.KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return
        if (k.action != android.view.KeyEvent.ACTION_DOWN) return
        val was = when (k.keyCode) { android.view.KeyEvent.KEYCODE_MEDIA_NEXT -> "next"; android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "prev"; android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> return; else -> "playpause" }
        try { c.startForegroundService(Intent(c, Dienst::class.java).setAction(was)) } catch (_: Exception) { }
    }
}
