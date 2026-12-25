package de.gansklebrig.mukke

import android.app.Activity
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextClock

/**
 * Große Tasten auf dem Sperrbildschirm. Gezeigt wird die Seite wie bei einem Wecker über eine Benachrichtigung mit
 * Vollbild-Anzeige – das braucht kein „Über anderen Apps einblenden“ (steht aus gutem Grund auf der Verbotsliste).
 * Das Handy bleibt dabei gesperrt.
 */
object Sperre {
    private const val KANAL = "sperre"; private const val NR = 77
    private var pauseSeit = 0L; private var spielte = false
    /** Mukke ist gerade offen (dann gilt sie als benutzt, auch wenn nichts spielt). */
    var sichtbar = false; set(v) { field = v; if (!v) offenBis = SystemClock.elapsedRealtime() }
    private var offenBis = 0L; private var beimSperrenOffen = false
    private val e get() = App.einst
    fun gemeldet() { val s = App.spieler.spielt; if (spielte && !s) pauseSeit = SystemClock.elapsedRealtime(); spielte = s }

    private val empfang = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { when (i.action) {
        Intent.ACTION_SCREEN_ON -> { SperrActivity.offen?.wecken(); if (SperrActivity.offen == null && e.sperrbild && passt(c)) App.haupt.postDelayed({ if (gesperrt(c) && SperrActivity.offen == null) zeigen(c, false) }, 200) }       // kurz warten: Vielleicht entsperrt der Finger auf der Taste gerade
        Intent.ACTION_SCREEN_OFF -> { val o = SperrActivity.offen; beimSperrenOffen = sichtbar || offenBis > 0 && SystemClock.elapsedRealtime() - offenBis < 3000
            if (o != null) o.wirklichAus() else if (e.sperrbild && (e.sperrSchwarz && App.spieler.spielt || beimSperrenOffen && App.spieler.titel != null)) wartenBisGesperrt(c, 0) }
        Intent.ACTION_USER_PRESENT -> SperrActivity.offen?.finish()
    } } }
    fun an(c: Context) { c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(KANAL, "Große Tasten auf dem Sperrbildschirm", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false); setShowBadge(false) })
        c.registerReceiver(empfang, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) }) }

    private fun gesperrt(c: Context) = c.getSystemService(KeyguardManager::class.java).isKeyguardLocked
    /** Es läuft Musik, oder sie wurde in der letzten Stunde angehalten, oder Mukke war beim Sperren offen – und keine andere App spielt. */
    private fun passt(c: Context): Boolean { val s = App.spieler; if (s.titel == null) return false; if (s.spielt) return true
        return (beimSperrenOffen || pauseSeit > 0 && SystemClock.elapsedRealtime() - pauseSeit < 60 * 60_000) && !c.getSystemService(AudioManager::class.java).isMusicActive }
    /** Erst wenn das Handy wirklich gesperrt ist: Ginge der Bildschirm vorher wieder an, bliebe es entsperrt. */
    private fun wartenBisGesperrt(c: Context, n: Int) { App.haupt.postDelayed({ if (!c.getSystemService(PowerManager::class.java).isInteractive && SperrActivity.offen == null) { if (gesperrt(c)) {
        if (e.sperrSchwarz && App.spieler.spielt) zeigen(c, true)
        else try { c.startActivity(Intent(c, SperrActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) } catch (_: Exception) { }          // Mukke lag vorn: darf sich gleich bereitlegen und ist beim Aufwecken schon da
    } else if (n < 40) wartenBisGesperrt(c, n + 1) } }, if (n == 0) 0 else 500) }

    fun darf(c: Context): Boolean { val m = c.getSystemService(NotificationManager::class.java); return m.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 34 || m.canUseFullScreenIntent()) }
    private fun zeigen(c: Context, schwarz: Boolean) {
        if (!darf(c)) return; val m = c.getSystemService(NotificationManager::class.java)
        val i = PendingIntent.getActivity(c, if (schwarz) 78 else 77, Intent(c, SperrActivity::class.java).putExtra("schwarz", schwarz).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val t = App.spieler.titel
        m.notify(NR, Notification.Builder(c, KANAL).setSmallIcon(R.drawable.i_note).setContentTitle(t?.name ?: "Mukke").setContentText(t?.kuenstler ?: "").setCategory(Notification.CATEGORY_TRANSPORT).setVisibility(Notification.VISIBILITY_PUBLIC).setFullScreenIntent(i, true).setTimeoutAfter(4000).setAutoCancel(true).build())
        App.echo("Sperrbild angefragt${if (schwarz) " schwarz" else ""}")
    }
    fun weg(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(NR)
}

/** Gespielt und Rest. Gezeichnet statt als Textfeld: Ein Textfeld meldet jede Sekunde eine Änderung an Bedienhilfen. */
private class Zeiten(c: Context) : View(c) {
    private var a = ""; private var b = ""
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = F.HELL; textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12.5f, c.resources.displayMetrics) }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun setzen(x: String, y: String) { if (x != a || y != b) { a = x; b = y; invalidate() } }
    override fun onDraw(c: android.graphics.Canvas) { val u = -p.ascent(); c.drawText(a, 0f, u, p); c.drawText(b, width - p.measureText(b), u, p) }
}

class SperrActivity : Activity(), SensorEventListener {
    companion object { var offen: SperrActivity? = null; private set }
    private val sp get() = App.spieler; private val bib get() = App.bib
    private lateinit var tasten: View; private lateinit var nacht: View; private lateinit var welle: Welle; private lateinit var zeiten: Zeiten; private lateinit var spulen: View; private var probe = false
    private lateinit var name: android.widget.TextView; private lateinit var wer: android.widget.TextView; private lateinit var play: ImageView; private lateinit var herz: ImageView
    private var immer = false; private var nah = false; private var letzte = 0L; private var stillSeit = 0L
    private var naehe: PowerManager.WakeLock? = null
    private val neu: () -> Unit = { zeigen() }
    private val uhr = object : Runnable { override fun run() { takt(); App.haupt.postDelayed(this, 1000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); if (intent.getBooleanExtra("schwarz", false)) setTurnScreenOn(true) }
        immer = intent.getBooleanExtra("schwarz", false); probe = intent.getBooleanExtra("probe", false); Sperre.weg(this)
        if (sp.titel == null || !probe && !getSystemService(KeyguardManager::class.java).isKeyguardLocked) { finish(); return }
        offen?.takeIf { it !== this }?.finish(); offen = this
        window.statusBarColor = 0; window.navigationBarColor = 0
        name = text("", 22f, F.TEXT, MITTEL, 1).apply { ellipsize = TextUtils.TruncateAt.END }; wer = text("", 15f, F.HELL, zeilen = 1).apply { ellipsize = TextUtils.TruncateAt.END }
        zeiten = Zeiten(this)
        welle = Welle(this) { x -> sp.springe((x * sp.dauerMs).toLong()) }
        // vier Flächen, zusammen drei Viertel des Bildschirms: blind zu treffen
        val r = dp(30).toFloat(); val rand = dp(3)
        fun taste(b: Int, s: String, farbe: Int, grund: Int, linie: Int, tipp: () -> Unit) = bild(b, s, farbe, 48, 0) { tipp() }.apply { scaleType = ImageView.ScaleType.FIT_CENTER; val q = dp(38); setPadding(q, q, q, q); background = tippbar(flaeche(grund, r, linie, dp(1)), r) }
        val glas = 0xD915120D.toInt(); val kante = 0x55C9A961
        play = taste(R.drawable.i_play, "Abspielen", F.GRUND, F.GOLD, F.GOLD) { geste(Geste.PLAY) }
        herz = taste(R.drawable.i_herz, "Favorit", F.GOLD, glas, kante) { sp.titel?.let { bib.favorit(it); fuehlen(); zeigen() } }
        val vor = taste(R.drawable.i_weiter, "Nächster Titel", F.TEXT, glas, kante) { geste(Geste.WEITER) }; val zurueck = taste(R.drawable.i_zurueck, "Voriger Titel", F.TEXT, glas, kante) { geste(Geste.ZURUECK) }
        fun zeile(a: View, b: View) = android.widget.LinearLayout(this).apply { for (v in listOf(a, b)) addView(v, lp(0, VOLL, 1f, rand, rand, rand, rand)) }
        // nur bei langen Titeln (Sets, Podcasts, Hörbücher): bei Liedern bleiben die vier Tasten so groß wie möglich
        fun spule(s: String, wort: String, ms: Long) = text(s, 24f, F.GOLD, MITTEL).apply { gravity = Gravity.CENTER; contentDescription = wort; background = tippbar(flaeche(glas, r, kante, dp(1)), r); setOnClickListener { sp.spule(ms); fuehlen(); zeigen() } }
        spulen = zeile(spule("− 20 s", "20 Sekunden zurück", -20_000), spule("+ 20 s", "20 Sekunden vor", 20_000)).apply { visibility = View.GONE }
        val zeit = TextClock(this).apply { format24Hour = "HH:mm"; format12Hour = "HH:mm"; typeface = LICHT; setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f); setTextColor(F.HELL) }
        tasten = senkrecht().apply { setPadding(dp(5), dp(2), dp(5), 0)
            addView(waagrecht().apply { setPadding(dp(8), 0, dp(8), 0); addView(senkrecht(name, wer.apply { setPadding(0, dp(3), 0, 0) }), lp(0, SOVIEL, 1f, r = dp(12))); addView(zeit) }, lp(VOLL, SOVIEL))
            addView(welle, lp(VOLL, SOVIEL, l = dp(8), o = dp(2), r = dp(8))); addView(zeiten, lp(VOLL, dp(19), l = dp(8), r = dp(8)))
            addView(spulen, lp(VOLL, dp(84))); addView(zeile(play, herz), lp(VOLL, 0, 1f)); addView(zeile(zurueck, vor), lp(VOLL, 0, 1f))
            addView(text("Nach oben wischen zum Entsperren", 13f, F.HELL).apply { gravity = Gravity.CENTER; minHeight = dp(28); contentDescription = "Entsperren"; setOnClickListener { geste(Geste.ENTSPERREN) } }, lp(VOLL, SOVIEL)) }
        nacht = View(this).apply { setBackgroundColor(Color.BLACK); visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        setContentView(FrameLayout(this).apply { setBackgroundColor(0x99000000.toInt())          // dahinter scheint das Hintergrundbild durch
            addView(tasten, FrameLayout.LayoutParams(VOLL, VOLL)); addView(nacht, FrameLayout.LayoutParams(VOLL, VOLL))
            setOnApplyWindowInsetsListener { _, i -> @Suppress("DEPRECATION") run { if (i.systemWindowInsetTop > 0) { (tasten.layoutParams as FrameLayout.LayoutParams).setMargins(0, i.systemWindowInsetTop, 0, i.systemWindowInsetBottom); tasten.requestLayout() } }; i } })
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        zeigen(); if (immer) { bleiben(true); dunkel(true) }
        App.echo("Sperrbild da${if (immer) " schwarz" else ""}")
    }
    override fun onStart() { super.onStart(); if (isFinishing) return; sp.hoerer += neu; bib.hoerer += neu; zeigen(); App.haupt.post(uhr)
        getSystemService(SensorManager::class.java).let { m -> m.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) } }; naeheSperre(immer) }
    override fun onStop() { super.onStop(); sp.hoerer -= neu; bib.hoerer -= neu; App.haupt.removeCallbacks(uhr); getSystemService(SensorManager::class.java).unregisterListener(this); nah = false; naeheSperre(false) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (::nacht.isInitialized && nacht.visibility == View.VISIBLE) dunkel(true) }          // die Leisten lassen sich erst jetzt ausblenden
    override fun onDestroy() { if (offen === this) offen = null; super.onDestroy() }
    override fun finish() { super.finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }

    // In der Tasche oder am Ohr: nichts annehmen. In „immer bereit“ geht der Bildschirm dabei sogar ganz aus.
    override fun onSensorChanged(x: SensorEvent) { nah = x.values[0] < minOf(x.sensor.maximumRange, 5f) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    private fun naeheSperre(an: Boolean) { try { if (an) { val m = getSystemService(PowerManager::class.java); if (naehe == null && m.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) naehe = m.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "mukke:tasche").apply { setReferenceCounted(false); acquire(6 * 3600_000L) } } else { naehe?.release(); naehe = null } } catch (_: Exception) { naehe = null } }

    private fun bleiben(an: Boolean) { if (an) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    private fun dunkel(an: Boolean) {
        // wirklich schwarz: auch Uhrzeit und Akku oben verschwinden
        // (nur die obere Leiste: Verschwände auch die untere, legte Android seinen Vollbild-Hinweis darüber; die untere wird nur gedimmt)
        if (Build.VERSION.SDK_INT >= 30) window.decorView.windowInsetsController?.let { c -> if (an) c.hide(android.view.WindowInsets.Type.statusBars()) else c.show(android.view.WindowInsets.Type.statusBars()) }
        @Suppress("DEPRECATION") run { window.decorView.systemUiVisibility = if (an) View.SYSTEM_UI_FLAG_LOW_PROFILE else 0 }
        nacht.visibility = if (an) View.VISIBLE else View.GONE; tasten.visibility = if (an) View.INVISIBLE else View.VISIBLE; window.attributes = window.attributes.apply { screenBrightness = if (an) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }; letzte = SystemClock.elapsedRealtime() }
    /** Der Bildschirm ging an: Tasten zeigen. */
    fun wecken() { if (immer && SystemClock.elapsedRealtime() - geboren < 4000) return; dunkel(false) }          // das erste Angehen löst die Fläche selbst aus
    private val geboren = SystemClock.elapsedRealtime()
    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); Sperre.weg(this) }
    /** Die Einschalttaste wurde gedrückt, während die Fläche zu sehen war: dann soll er auch aus bleiben. */
    fun wirklichAus() { immer = false; bleiben(false); naeheSperre(false) }
    private fun balken() { if (nacht.visibility == View.VISIBLE) return; val d = sp.dauerMs; val p = sp.positionMs; welle.setzen(sp.titel?.let { bib.angaben(it.id)?.welle }, if (d > 0) (p / d.toFloat()).coerceIn(0f, 1f) else 0f)
        zeiten.setzen(zeitText(p), if (d > 0) "-" + zeitText(maxOf(0, d - p)) else "") }
    private fun takt() { balken(); val j = SystemClock.elapsedRealtime(); if (sp.spielt) stillSeit = j else if (stillSeit == 0L) stillSeit = j
        if (immer && nacht.visibility != View.VISIBLE && j - letzte > 7000) dunkel(true)
        if (immer && j - stillSeit > 3 * 60_000) wirklichAus() }

    private fun zeigen() { val t = sp.titel ?: run { finish(); return }
        if (name.text.toString() != t.name) name.text = t.name; if (wer.text.toString() != t.kuenstler) wer.text = t.kuenstler
        balken(); val lang = if (sp.dauerMs >= 10 * 60_000L) View.VISIBLE else View.GONE; if (spulen.visibility != lang) spulen.visibility = lang
        val s = if (sp.spielt) "Pause" else "Abspielen"; if (play.contentDescription != s || play.tag == null) { play.tag = 1; play.contentDescription = s; play.setImageResource(if (sp.spielt) R.drawable.i_pause else R.drawable.i_play) }
        val f = bib.istFavorit(t); if (herz.tag != f) { herz.tag = f; herz.setImageResource(if (f) R.drawable.i_herz_voll else R.drawable.i_herz); herz.contentDescription = if (f) "Kein Favorit mehr" else "Favorit" } }
    private fun fuehlen() { window.decorView.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS) }
    private fun geste(g: Geste) { when (g) {
        Geste.PLAY -> sp.umschalten(); Geste.WEITER -> sp.naechster(); Geste.ZURUECK -> sp.zurueck()
        Geste.ENTSPERREN -> { dunkel(false); if (probe) { finish(); return }; getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = finish(); override fun onDismissError() = finish() }); return }
        Geste.NICHTS -> return }
        fuehlen(); zeigen() }

    // ---- Gesten über der ganzen Fläche; ein ruhiger Tipp geht an die Taste darunter ----
    private var amBalken = false; private val lage = IntArray(2)
    private val x = ArrayList<Float>(); private val y = ArrayList<Float>(); private var finger = 0; private var weg = false; private var warDunkel = false;
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { x.clear(); y.clear(); finger = 1; weg = nah; warDunkel = nacht.visibility == View.VISIBLE; if (nah) return true; if (!warDunkel) letzte = SystemClock.elapsedRealtime()
            welle.getLocationOnScreen(lage); amBalken = !warDunkel && e.rawY >= lage[1] && e.rawY < lage[1] + welle.height }
        if (amBalken) return super.dispatchTouchEvent(e)          // im Balken wird gezogen, nicht gezeichnet
        if (weg && x.isEmpty()) return true
        finger = maxOf(finger, e.pointerCount); if (e.pointerCount == finger) { x += e.getX(0); y += e.getY(0) }          // beim Abheben zählt der zuletzt liegende Finger nicht mehr mit
        if (!weg && (finger > 1 || Math.hypot((e.x - x[0]).toDouble(), (e.y - y[0]).toDouble()) > dp(24))) { weg = true; val c = MotionEvent.obtain(e); c.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle() }
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            if (weg) geste(gesteLesen(x, y, finger, resources.displayMetrics.density)) else if (warDunkel) { dunkel(false); return true }
        }
        return if (weg || warDunkel) true else super.dispatchTouchEvent(e)
    }
    @Deprecated("Deprecated in Java") override fun onBackPressed() = finish()
}
