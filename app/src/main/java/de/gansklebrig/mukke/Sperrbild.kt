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
    private val e get() = App.einst
    fun gemeldet() { val s = App.spieler.spielt; if (spielte && !s) pauseSeit = SystemClock.elapsedRealtime(); spielte = s }

    private val empfang = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { when (i.action) {
        Intent.ACTION_SCREEN_ON -> { SperrActivity.offen?.wecken(); if (SperrActivity.offen == null && e.sperrbild && passt(c)) App.haupt.postDelayed({ if (gesperrt(c) && SperrActivity.offen == null) zeigen(c, false) }, 200) }       // kurz warten: Vielleicht entsperrt der Finger auf der Taste gerade
        Intent.ACTION_SCREEN_OFF -> { val o = SperrActivity.offen; if (o != null) o.wirklichAus() else if (e.sperrbild && e.sperrSchwarz && App.spieler.spielt) wartenBisGesperrt(c, 0) }
        Intent.ACTION_USER_PRESENT -> SperrActivity.offen?.finish()
    } } }
    fun an(c: Context) { c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(KANAL, "Große Tasten auf dem Sperrbildschirm", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false); setShowBadge(false) })
        c.registerReceiver(empfang, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) }) }
    fun aus(c: Context) { try { c.unregisterReceiver(empfang) } catch (_: Exception) { }; SperrActivity.offen?.finish() }

    private fun gesperrt(c: Context) = c.getSystemService(KeyguardManager::class.java).isKeyguardLocked
    /** Es läuft Musik oder sie wurde gerade erst angehalten, und keine andere App spielt. */
    private fun passt(c: Context): Boolean { val s = App.spieler; if (s.titel == null) return false; if (s.spielt) return true
        return pauseSeit > 0 && SystemClock.elapsedRealtime() - pauseSeit < 10 * 60_000 && !c.getSystemService(AudioManager::class.java).isMusicActive }
    /** Erst wenn das Handy wirklich gesperrt ist: Ginge der Bildschirm vorher wieder an, bliebe es entsperrt. */
    private fun wartenBisGesperrt(c: Context, n: Int) { App.haupt.postDelayed({ if (!c.getSystemService(PowerManager::class.java).isInteractive && App.spieler.spielt && SperrActivity.offen == null) { if (gesperrt(c)) zeigen(c, true) else if (n < 40) wartenBisGesperrt(c, n + 1) } }, 500) }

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

class SperrActivity : Activity(), SensorEventListener {
    companion object { var offen: SperrActivity? = null; private set }
    private val sp get() = App.spieler; private val bib get() = App.bib
    private lateinit var tasten: View; private lateinit var nacht: View; private lateinit var cover: ImageView
    private lateinit var name: android.widget.TextView; private lateinit var wer: android.widget.TextView; private lateinit var play: ImageView; private lateinit var herz: ImageView
    private var immer = false; private var nah = false; private var coverVon = ""; private var letzte = 0L; private var stillSeit = 0L
    private var naehe: PowerManager.WakeLock? = null
    private val neu: () -> Unit = { zeigen() }
    private val uhr = object : Runnable { override fun run() { takt(); App.haupt.postDelayed(this, 1000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); if (intent.getBooleanExtra("schwarz", false)) setTurnScreenOn(true) }
        immer = intent.getBooleanExtra("schwarz", false); Sperre.weg(this)
        if (sp.titel == null || !getSystemService(KeyguardManager::class.java).isKeyguardLocked) { finish(); return }
        offen?.takeIf { it !== this }?.finish(); offen = this
        window.statusBarColor = Color.BLACK; window.navigationBarColor = Color.BLACK
        name = text("", 25f, F.TEXT, LICHT, 2).apply { gravity = Gravity.CENTER; ellipsize = TextUtils.TruncateAt.END }; wer = text("", 16f, F.GOLD, zeilen = 1).apply { gravity = Gravity.CENTER }
        cover = Quadrat(this).apply { rund(16) }
        play = bild(R.drawable.i_play, "Abspielen", F.GRUND, 116, 34) { geste(Geste.PLAY) }.apply { background = tippbar(flaeche(F.GOLD, dp(58).toFloat()), dp(58).toFloat()) }
        herz = bild(R.drawable.i_herz, "Favorit", F.GOLD, 84, 24) { sp.titel?.let { bib.favorit(it); fuehlen(); zeigen() } }.apply { background = tippbar(flaeche(F.FLAECHE, dp(42).toFloat(), F.LINIE, dp(1)), dp(42).toFloat()) }
        fun seite(b: Int, s: String, g: Geste) = bild(b, s, F.TEXT, 92, 24) { geste(g) }.apply { background = tippbar(flaeche(F.FLAECHE, dp(46).toFloat(), F.LINIE, dp(1)), dp(46).toFloat()) }
        val zeit = TextClock(this).apply { format24Hour = "HH:mm"; format12Hour = "HH:mm"; typeface = LICHT; setTextSize(TypedValue.COMPLEX_UNIT_SP, 58f); setTextColor(F.HELL); gravity = Gravity.CENTER }
        val tag = TextClock(this).apply { format24Hour = "EEEE, d. MMMM"; format12Hour = "EEEE, d. MMMM"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTextColor(F.MATT); gravity = Gravity.CENTER }
        fun luft(g: Float) = View(this).apply { layoutParams = lp(1, 0, g) }
        tasten = senkrecht().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(20), dp(20), dp(20), dp(12))
            addView(zeit, lp(VOLL, SOVIEL)); addView(tag, lp(VOLL, SOVIEL)); addView(luft(1f)); addView(cover, lp(dp(188), dp(188))); addView(name, lp(VOLL, SOVIEL, o = dp(18))); addView(wer, lp(VOLL, SOVIEL, o = dp(6))); addView(luft(1f))
            addView(waagrecht().apply { gravity = Gravity.CENTER; addView(seite(R.drawable.i_zurueck, "Voriger Titel", Geste.ZURUECK), lp(dp(92), dp(92))); addView(play, lp(dp(116), dp(116), l = dp(18), r = dp(18))); addView(seite(R.drawable.i_weiter, "Nächster Titel", Geste.WEITER), lp(dp(92), dp(92))) }, lp(VOLL, SOVIEL))
            addView(herz, lp(dp(84), dp(84), o = dp(22))); addView(luft(1f))
            addView(text("Nach oben wischen zum Entsperren", 14f, F.MATT).apply { gravity = Gravity.CENTER; minHeight = dp(48); contentDescription = "Entsperren"; setOnClickListener { geste(Geste.ENTSPERREN) } }, lp(VOLL, SOVIEL)) }
        nacht = View(this).apply { setBackgroundColor(Color.BLACK); visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        setContentView(FrameLayout(this).apply { setBackgroundColor(Color.BLACK); fitsSystemWindows = true; addView(tasten, FrameLayout.LayoutParams(VOLL, VOLL)); addView(nacht, FrameLayout.LayoutParams(VOLL, VOLL)) })
        zeigen(); if (immer) { bleiben(true); dunkel(true) }
        App.echo("Sperrbild da${if (immer) " schwarz" else ""}")
    }
    override fun onStart() { super.onStart(); if (isFinishing) return; sp.hoerer += neu; bib.hoerer += neu; zeigen(); App.haupt.post(uhr)
        getSystemService(SensorManager::class.java).let { m -> m.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) } }; naeheSperre(immer) }
    override fun onStop() { super.onStop(); sp.hoerer -= neu; bib.hoerer -= neu; App.haupt.removeCallbacks(uhr); getSystemService(SensorManager::class.java).unregisterListener(this); nah = false; naeheSperre(false) }
    override fun onDestroy() { if (offen === this) offen = null; super.onDestroy() }
    override fun finish() { super.finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }

    // In der Tasche oder am Ohr: nichts annehmen. In „immer bereit“ geht der Bildschirm dabei sogar ganz aus.
    override fun onSensorChanged(x: SensorEvent) { nah = x.values[0] < minOf(x.sensor.maximumRange, 5f) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    private fun naeheSperre(an: Boolean) { try { if (an) { val m = getSystemService(PowerManager::class.java); if (naehe == null && m.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) naehe = m.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "mukke:tasche").apply { setReferenceCounted(false); acquire(6 * 3600_000L) } } else { naehe?.release(); naehe = null } } catch (_: Exception) { naehe = null } }

    private fun bleiben(an: Boolean) { if (an) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    private fun dunkel(an: Boolean) { nacht.visibility = if (an) View.VISIBLE else View.GONE; tasten.visibility = if (an) View.INVISIBLE else View.VISIBLE; window.attributes = window.attributes.apply { screenBrightness = if (an) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }; letzte = SystemClock.elapsedRealtime() }
    /** Der Bildschirm ging an: Tasten zeigen. */
    fun wecken() { if (immer && SystemClock.elapsedRealtime() - geboren < 4000) return; dunkel(false) }          // das erste Angehen löst die Fläche selbst aus
    private val geboren = SystemClock.elapsedRealtime()
    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); Sperre.weg(this) }
    /** Die Einschalttaste wurde gedrückt, während die Fläche zu sehen war: dann soll er auch aus bleiben. */
    fun wirklichAus() { immer = false; bleiben(false); naeheSperre(false) }
    private fun takt() { val j = SystemClock.elapsedRealtime(); if (sp.spielt) stillSeit = j else if (stillSeit == 0L) stillSeit = j
        if (immer && nacht.visibility != View.VISIBLE && j - letzte > 7000) dunkel(true)
        if (immer && j - stillSeit > 3 * 60_000) wirklichAus() }

    private fun zeigen() { val t = sp.titel ?: run { finish(); return }
        if (name.text.toString() != t.name) name.text = t.name; if (wer.text.toString() != t.kuenstler) wer.text = t.kuenstler
        if (coverVon != t.cover + t.album) { coverVon = t.cover + t.album; App.bilder.zeigen(cover, t.cover, t.album, dp(188)) }
        val s = if (sp.spielt) "Pause" else "Abspielen"; if (play.contentDescription != s || play.tag == null) { play.tag = 1; play.contentDescription = s; play.setImageResource(if (sp.spielt) R.drawable.i_pause else R.drawable.i_play) }
        val f = bib.istFavorit(t); if (herz.tag != f) { herz.tag = f; herz.setImageResource(if (f) R.drawable.i_herz_voll else R.drawable.i_herz); herz.contentDescription = if (f) "Kein Favorit mehr" else "Favorit" } }
    private fun fuehlen() { window.decorView.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS) }
    private fun geste(g: Geste) { when (g) {
        Geste.PLAY -> sp.umschalten(); Geste.WEITER -> sp.naechster(); Geste.ZURUECK -> sp.zurueck()
        Geste.ENTSPERREN -> { dunkel(false); getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = finish(); override fun onDismissError() = finish() }); return }
        Geste.NICHTS -> return }
        fuehlen(); zeigen() }

    // ---- Gesten über der ganzen Fläche; ein ruhiger Tipp geht an die Taste darunter ----
    private val x = ArrayList<Float>(); private val y = ArrayList<Float>(); private var finger = 0; private var weg = false; private var warDunkel = false;
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { x.clear(); y.clear(); finger = 1; weg = nah; warDunkel = nacht.visibility == View.VISIBLE; if (nah) return true; if (!warDunkel) letzte = SystemClock.elapsedRealtime() }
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
