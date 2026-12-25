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
        Intent.ACTION_SCREEN_ON -> { SperrActivity.offen?.wecken(); if (SperrActivity.offen == null && e.sperrbild && passt(c)) { anlauf(c, 200); anlauf(c, 2200) } }       // kurz warten: Vielleicht entsperrt der Finger auf der Taste gerade
        Intent.ACTION_SCREEN_OFF -> { val o = SperrActivity.offen; beimSperrenOffen = sichtbar || offenBis > 0 && SystemClock.elapsedRealtime() - offenBis < 3000
            if (o != null) o.wirklichAus() else if (e.sperrbild && (e.sperrSchwarz && App.spieler.spielt || beimSperrenOffen && App.spieler.titel != null)) wartenBisGesperrt(c, 0) }
        Intent.ACTION_USER_PRESENT -> SperrActivity.offen?.finish()
    } } }
    fun an(c: Context) { c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(KANAL, "Große Tasten auf dem Sperrbildschirm", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false); setShowBadge(false) })
        c.registerReceiver(empfang, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) }) }

    /** Zeigt die Tasten, wenn sie dann noch fehlen. Der zweite Anlauf fängt ab, dass Android den ersten verschluckt. */
    private fun anlauf(c: Context, ms: Long) { App.haupt.postDelayed({ if (gesperrt(c) && SperrActivity.offen == null && c.getSystemService(PowerManager::class.java).isInteractive && passt(c)) zeigen(c, false) }, ms) }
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
    private var a = ""; private var b = ""; private var danach = ""; private var kurz = ""
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = F.HELL; textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12.5f, c.resources.displayMetrics) }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    /** Was als Nächstes kommt, steht zwischen den beiden Zeiten: braucht so keinen eigenen Platz. */
    fun naechster(s: String) { if (s == danach) return; danach = s; kuerzen(); importantForAccessibility = if (s.isEmpty()) IMPORTANT_FOR_ACCESSIBILITY_NO else IMPORTANT_FOR_ACCESSIBILITY_YES; contentDescription = if (s.isEmpty()) null else "Danach: $s"; invalidate() }
    private fun kuerzen() { val platz = width - 2 * (p.measureText("-00:00:00") + context.dp(8)); kurz = if (danach.isEmpty() || platz < context.dp(60)) "" else TextUtils.ellipsize("Danach: $danach", android.text.TextPaint(p), platz, TextUtils.TruncateAt.END).toString() }
    override fun onSizeChanged(w: Int, h: Int, x: Int, y: Int) = kuerzen()
    fun setzen(x: String, y: String) { if (x != a || y != b) { a = x; b = y; invalidate() } }
    override fun onDraw(c: android.graphics.Canvas) { val u = -p.ascent(); c.drawText(a, 0f, u, p); c.drawText(b, width - p.measureText(b), u, p); if (kurz.isNotEmpty()) c.drawText(kurz, (width - p.measureText(kurz)) / 2, u, p) }
}

/** Große Anzeige, solange am rechten Rand die Lautstärke gezogen wird. */
private class LautBild(c: Context) : View(c) {
    private var v = 0; private var bis = 100; private var wo = ""
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER; typeface = LICHT }
    init { visibility = GONE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun zeigen(v: Int, bis: Int, wo: String) { this.v = v; this.bis = maxOf(1, bis); this.wo = wo; visibility = VISIBLE; invalidate() }
    override fun onDraw(c: android.graphics.Canvas) {
        val x = width / 2f; val y = height / 2f; val b = context.dp(118).toFloat(); val h = context.dp(82).toFloat(); val r = context.dp(28).toFloat()
        p.style = android.graphics.Paint.Style.FILL; p.color = 0xF215120D.toInt(); c.drawRoundRect(x - b, y - h, x + b, y + h, r, r, p)
        p.color = F.GOLD; p.textSize = context.dp(52).toFloat(); c.drawText((if (bis == 200) "${v / 2},${if (v % 2 == 1) 5 else 0}" else "$v") + " %", x, y + context.dp(8), p); p.color = F.HELL; p.textSize = context.dp(14).toFloat(); c.drawText(wo, x, y + context.dp(34), p)
        val l = x - b + context.dp(24); val w = 2 * b - context.dp(48); p.strokeWidth = context.dp(4).toFloat(); p.strokeCap = android.graphics.Paint.Cap.ROUND; val z = y + context.dp(56); p.color = F.LINIE; c.drawLine(l, z, l + w, z, p); p.color = F.GOLD; if (v > 0) c.drawLine(l, z, l + w * v / bis, z, p)
    }
}

class SperrActivity : Activity(), SensorEventListener {
    companion object { var offen: SperrActivity? = null; private set; private const val NICHTS = Int.MIN_VALUE }
    private val sp get() = App.spieler; private val bib get() = App.bib
    private lateinit var tasten: View; private lateinit var nacht: View; private lateinit var welle: Welle; private lateinit var zeiten: Zeiten; private lateinit var spulen: View; private lateinit var wechsel: View; private lateinit var spulenGross: View; private lateinit var wechselKlein: View; private lateinit var hinten: ImageView; private lateinit var lautBild: LautBild; private var probe = false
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
        fun taste(b: Int, s: String, farbe: Int, grund: Int, linie: Int, rand: Int = 38, tipp: () -> Unit) = bild(b, s, farbe, 48, 0) { tipp() }.apply { scaleType = ImageView.ScaleType.FIT_CENTER; val q = dp(rand); setPadding(q, q, q, q); background = tippbar(flaeche(grund, r, linie, dp(1)), r) }
        val glas = (if (App.einst.sperrCover) 0xC015120D else 0xD915120D).toInt(); val kante = 0x55C9A961
        play = taste(R.drawable.i_play, "Abspielen", F.GRUND, F.GOLD, F.GOLD) { geste(Geste.PLAY) }
        herz = taste(R.drawable.i_herz, "Favorit", F.GOLD, glas, kante) { sp.titel?.let { bib.favorit(it); fuehlen(); zeigen() } }
        val vor = taste(R.drawable.i_weiter, "Nächster Titel", F.TEXT, glas, kante) { geste(Geste.WEITER) }; val zurueck = taste(R.drawable.i_zurueck, "Voriger Titel", F.TEXT, glas, kante) { geste(Geste.ZURUECK) }
        fun zeile(a: View, b: View) = android.widget.LinearLayout(this).apply { for (v in listOf(a, b)) addView(v, lp(0, VOLL, 1f, rand, rand, rand, rand)) }
        // nur bei langen Titeln (Sets, Podcasts, Hörbücher): bei Liedern bleiben die vier Tasten so groß wie möglich
        fun spule(s: String, wort: String, ms: Long, gross: Float = 24f) = text(s, gross, F.GOLD, MITTEL).apply { gravity = Gravity.CENTER; contentDescription = wort; background = tippbar(flaeche(glas, r, kante, dp(1)), r); setOnClickListener { sp.spule(ms); fuehlen(); zeigen() } }
        spulen = zeile(spule("− 20 s", "20 Sekunden zurück", -20_000), spule("+ 20 s", "20 Sekunden vor", 20_000)).apply { visibility = View.GONE }
        // bei Podcasts und Hörbüchern umgekehrt: Spulen groß an der gewohnten Stelle, Titelwechsel klein darüber
        wechsel = zeile(zurueck, vor)
        spulenGross = zeile(spule("− 20 s", "20 Sekunden zurück", -20_000, 40f), spule("+ 20 s", "20 Sekunden vor", 20_000, 40f)).apply { visibility = View.GONE }
        wechselKlein = zeile(taste(R.drawable.i_zurueck, "Voriger Titel", F.TEXT, glas, kante, 20) { geste(Geste.ZURUECK) }, taste(R.drawable.i_weiter, "Nächster Titel", F.TEXT, glas, kante, 20) { geste(Geste.WEITER) }).apply { visibility = View.GONE }
        val zeit = TextClock(this).apply { format24Hour = "HH:mm"; format12Hour = "HH:mm"; typeface = LICHT; setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f); setTextColor(F.HELL) }
        tasten = senkrecht().apply { setPadding(dp(5), dp(2), dp(5), 0)
            addView(waagrecht().apply { setPadding(dp(8), 0, dp(8), 0); addView(senkrecht(name, wer.apply { setPadding(0, dp(3), 0, 0) }), lp(0, SOVIEL, 1f, r = dp(12))); addView(zeit) }, lp(VOLL, SOVIEL))
            addView(welle, lp(VOLL, SOVIEL, l = dp(8), o = dp(2), r = dp(8))); addView(zeiten, lp(VOLL, dp(19), l = dp(8), r = dp(8)))
            addView(spulen, lp(VOLL, dp(84))); addView(wechselKlein, lp(VOLL, dp(84))); addView(zeile(play, herz), lp(VOLL, 0, 1f)); addView(wechsel, lp(VOLL, 0, 1f)); addView(spulenGross, lp(VOLL, 0, 1f))
            addView(text("Nach oben wischen zum Entsperren", 13f, F.HELL).apply { gravity = Gravity.CENTER; minHeight = dp(28); contentDescription = "Entsperren"; setOnClickListener { geste(Geste.ENTSPERREN) } }, lp(VOLL, SOVIEL)) }
        nacht = View(this).apply { setBackgroundColor(Color.BLACK); visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        hinten = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; if (Build.VERSION.SDK_INT >= 31) setRenderEffect(android.graphics.RenderEffect.createBlurEffect(dp(10).toFloat(), dp(10).toFloat(), android.graphics.Shader.TileMode.CLAMP)) }
        lautBild = LautBild(this)
        setContentView(FrameLayout(this).apply { addView(hinten, FrameLayout.LayoutParams(VOLL, VOLL)); addView(View(context).apply { setBackgroundColor(0x99000000.toInt()) }, FrameLayout.LayoutParams(VOLL, VOLL))          // hinter dem Schleier: Cover oder Hintergrundbild
            addView(tasten, FrameLayout.LayoutParams(VOLL, VOLL)); addView(nacht, FrameLayout.LayoutParams(VOLL, VOLL)); addView(lautBild, FrameLayout.LayoutParams(VOLL, VOLL))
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
        if (name.text.toString() != t.name) name.text = t.name; val w = sp.kapitelJetzt?.name ?: t.kuenstler; if (wer.text.toString() != w) wer.text = w
        welle.kapitel(sp.kapitel, sp.dauerMs)
        balken(); val wort = gesprochen(t); fun sicht(v: View, an: Boolean) { val s = if (an) View.VISIBLE else View.GONE; if (v.visibility != s) v.visibility = s }
        sicht(spulen, !wort && sp.dauerMs >= 10 * 60_000L); sicht(wechselKlein, wort); sicht(wechsel, !wort); sicht(spulenGross, wort)
        zeiten.naechster(sp.schlange.kommt?.takeIf { it.id != t.id }?.name ?: ""); coverZeigen(t)
        val s = if (sp.spielt) "Pause" else "Abspielen"; if (play.contentDescription != s || play.tag == null) { play.tag = 1; play.contentDescription = s; play.setImageResource(if (sp.spielt) R.drawable.i_pause else R.drawable.i_play) }
        val f = bib.istFavorit(t); if (herz.tag != f) { herz.tag = f; herz.setImageResource(if (f) R.drawable.i_herz_voll else R.drawable.i_herz); herz.contentDescription = if (f) "Kein Favorit mehr" else "Favorit" } }
    /** Das Cover kommt erst, wenn es wirklich da ist; bis dahin (und ohne Cover) bleibt das Hintergrundbild. */
    private fun coverZeigen(t: Titel) { if (hinten.tag == t.cover) return; hinten.tag = t.cover
        if (!App.einst.sperrCover || t.cover.isEmpty()) { hinten.visibility = View.GONE; return }
        var gleich = true; App.bilder.holen(t.cover, 480) { b -> if (hinten.tag == t.cover) { hinten.setImageBitmap(b); hinten.visibility = View.VISIBLE; hinten.animate().cancel(); if (gleich) hinten.alpha = 1f else { hinten.alpha = 0f; hinten.animate().alpha(1f).setDuration(220).start() }; App.echo("Sperrbild Cover") } }; gleich = false
        if (App.bilder.da(t.cover, 480) == null) App.haupt.postDelayed({ if (hinten.tag == t.cover && App.bilder.da(t.cover, 480) == null) hinten.visibility = View.GONE }, 1500) }

    // ---- Lautstärke: am rechten Rand auf und ab ziehen. Spielt eine Anlage, gilt es für sie (und alle, die mitspielen) ----
    private var laut = false; private var lautZeit = 0L; private var lautRest = 0f; private var lautStart = -1; private var lautBis = 100; private var lautJetzt = 0; private var lautWo = ""; private var boxen = listOf<Pair<Box, Int>>(); private var lautNr = 0
    private val lautSoll = java.util.concurrent.atomic.AtomicInteger(NICHTS); private val lautLaeuft = java.util.concurrent.atomic.AtomicBoolean(false)
    private val lautWeg = Runnable { lautBild.visibility = View.GONE }
    private fun lautAnfangen(y: Float) { laut = true; y0Laut = y; lautRest = 0f; lautZeit = SystemClock.uptimeMillis(); lautStart = -1; boxen = emptyList(); lautBild.removeCallbacks(lautWeg); val nr = ++lautNr; val b = sp.box
        if (b == null) { lautBis = 200; lautStart = sp.handyLaut(); lautJetzt = lautStart; lautWo = sp.lokalName(); lautMalen() }
        else { lautBis = 100; lautWo = b.name; val alle = (listOfNotNull(b, sp.zweitBox) + sp.mitspieler).filter { it.lautstaerke.isNotEmpty() }.distinctBy { it.ort }
            App.im { val l = alle.mapNotNull { x -> try { Pair(x, Dlna.lautstaerke(x)) } catch (_: Exception) { null } }; App.haupt.post { if (nr == lautNr) { if (l.isEmpty()) sp.hinweis("${b.name} antwortet nicht") else { boxen = l; lautStart = l[0].second; lautJetzt = lautStart; if (laut) lautMalen() } } } } } }
    private var y0Laut = 0f
    /** Kleinster Schritt: beim Handy ein halbes Prozent, bei Anlagen 1 (feiner nehmen sie es nicht an). Langsam ziehen = Schritt für Schritt, schnell = weiter. */
    private fun lautZiehen(y: Float, zeit: Long) {
        val weg = (y0Laut - y) / resources.displayMetrics.density; val dauer = (zeit - lautZeit).coerceIn(1, 1000); y0Laut = y; lautZeit = zeit; if (lautStart < 0) return
        lautRest += weg / (if (boxen.isEmpty()) lautWeg(Math.abs(weg) / dauer, 7f, 2f) else lautWeg(Math.abs(weg) / dauer, 12f, 7f)); val schritte = lautRest.toInt(); lautRest -= schritte; val n = (lautJetzt + schritte).coerceIn(0, lautBis)
        if (n == lautJetzt) return; lautJetzt = n; window.decorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); lautMalen()
        if (boxen.isEmpty()) { sp.handyLautSetzen(n); App.echo("Lautstärke Handy ${n / 2f} fein ${sp.motor.fein}") } else { lautSoll.set(n - lautStart); lautSenden() } }
    private fun lautSenden() { if (!lautLaeuft.compareAndSet(false, true)) return; val l = boxen
        App.im { try { while (true) { val d = lautSoll.getAndSet(NICHTS); if (d == NICHTS) break; for ((x, v) in l) try { sp.boxLaut(x, (v + d).coerceIn(0, 100)); App.echo("Lautstärke ${x.name} ${(v + d).coerceIn(0, 100)}") } catch (_: Exception) { }; Thread.sleep(80) } } finally { lautLaeuft.set(false); if (lautSoll.get() != NICHTS) lautSenden() } } }
    private fun lautMalen() { if (nacht.visibility != View.VISIBLE) lautBild.zeigen(lautJetzt, lautBis, lautWo) }
    private fun lautFertig() { laut = false; lautBild.removeCallbacks(lautWeg); lautBild.postDelayed(lautWeg, 700); letzte = SystemClock.elapsedRealtime() }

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
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { x.clear(); y.clear(); finger = 1; laut = false; weg = nah; warDunkel = nacht.visibility == View.VISIBLE; if (nah) return true; if (!warDunkel) letzte = SystemClock.elapsedRealtime()
            welle.getLocationOnScreen(lage); amBalken = !warDunkel && e.rawY >= lage[1] && e.rawY < lage[1] + welle.height }
        if (amBalken) return super.dispatchTouchEvent(e)          // im Balken wird gezogen, nicht gezeichnet
        if (weg && x.isEmpty()) return true
        finger = maxOf(finger, e.pointerCount); if (e.pointerCount == finger) { x += e.getX(0); y += e.getY(0) }          // beim Abheben zählt der zuletzt liegende Finger nicht mehr mit
        if (laut) { if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) lautFertig() else lautZiehen(e.getY(0), e.eventTime); return true }
        if (!weg && finger == 1 && x[0] > window.decorView.width - dp(60) && Math.abs(e.y - y[0]) > dp(16) && Math.abs(e.y - y[0]) > 1.5f * Math.abs(e.x - x[0])) { weg = true; abbrechen(e); lautAnfangen(e.y); return true }
        if (!weg && (finger > 1 || Math.hypot((e.x - x[0]).toDouble(), (e.y - y[0]).toDouble()) > dp(24))) { weg = true; abbrechen(e) }
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            if (weg) geste(gesteLesen(x, y, finger, resources.displayMetrics.density)) else if (warDunkel) { dunkel(false); return true }
        }
        return if (weg || warDunkel) true else super.dispatchTouchEvent(e)
    }
    private fun abbrechen(e: MotionEvent) { val c = MotionEvent.obtain(e); c.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() = finish()
}
