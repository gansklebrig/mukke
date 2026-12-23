package de.gansklebrig.mukke

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Eine Seite der App. [auffrischen] wird bei Änderungen gerufen und darf nur Geändertes anfassen. */
abstract class Seite(val a: MainActivity) {
    val v: View by lazy { bauen() }
    protected abstract fun bauen(): View
    open fun auffrischen() {}
    open fun gezeigt() {}
    /** true = Zurück selbst behandelt. */
    open fun zurueck() = false
}

class MainActivity : Activity() {
    private lateinit var inhalt: FrameLayout; private lateinit var leiste: LinearLayout; private lateinit var rahmen: FrameLayout; private lateinit var saeule: LinearLayout
    private lateinit var mini: Mini
    private val haupt = LinkedHashMap<String, Seite>(); private var tab = ""
    private val stapel = ArrayList<Seite>()
    private var spielerSeite: SpielerSeite? = null
    private val neuBib: () -> Unit = { oben()?.auffrischen(); spielerSeite?.auffrischen(); mini.auffrischen() }
    private val neuSpieler: () -> Unit = { mini.auffrischen(); spielerSeite?.auffrischen(); oben()?.let { if (it is TitelSicht) it.spielerNeu() } }
    private val neuLader: () -> Unit = { oben()?.auffrischen() }
    val sp get() = App.spieler; val bib get() = App.bib; val e get() = App.einst

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        inhalt = FrameLayout(this)
        mini = Mini(this)
        leiste = waagrecht().apply { setBackgroundColor(F.GRUND) }
        for ((k, n, b) in listOf(Triple("start", "Start", R.drawable.i_start), Triple("musik", "Musik", R.drawable.i_note), Triple("kiste", "Kiste", R.drawable.i_kiste), Triple("listen", "Listen", R.drawable.i_listen))) leiste.addView(senkrecht().apply {
            gravity = Gravity.CENTER; tag = k; background = tippbar(null, dp(28).toFloat()); contentDescription = n; isFocusable = true
            addView(ImageView(context).apply { setImageResource(b) }, lp(dp(24), dp(24))); addView(text(n, 11f), lp(SOVIEL, SOVIEL, o = dp(4))); setOnClickListener { zuTab(k) } }, lp(0, dp(60), 1f))
        saeule = senkrecht().apply { addView(inhalt, lp(VOLL, 0, 1f)); addView(mini.v); addView(leiste) }
        rahmen = FrameLayout(this).apply { setBackgroundColor(F.GRUND); addView(saeule) }
        setContentView(rahmen)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        rahmen.setOnApplyWindowInsetsListener { _, i -> @Suppress("DEPRECATION") saeule.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom); @Suppress("DEPRECATION") run { raender = intArrayOf(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom) }
            leiste.visibility = if (raender[3] > resources.displayMetrics.heightPixels / 4) View.GONE else View.VISIBLE; spielerSeite?.v?.setPadding(raender[0], raender[1], raender[2], raender[3]); i }
        zuTab(e.ansicht.takeIf { it in setOf("start", "musik", "kiste", "listen") } ?: "start")
        App.im { bib.laden(); bib.lokalLesen(); App.oben { sp.wiederherstellen(); App.lader.lesen(); App.im { Thread.sleep(400); App.oben { App.lader.starten() } } }; App.quellen.auffrischen(); App.analyse.anstossen(); Puffer.aufraeumen() }
        absichtLesen(intent)
        if (e.updateAuto) App.im { Thread.sleep(2500); try { Updater.check(this)?.let { u -> App.oben { updateDa = u; oben()?.auffrischen() } } } catch (_: Exception) { } }
    }
    var raender = intArrayOf(0, 0, 0, 0); private set
    var updateDa: UpdateInfo? = null

    override fun onStart() { super.onStart(); bib.hoerer += neuBib; sp.hoerer += neuSpieler; App.lader.hoerer += neuLader; App.bilder.netzWiederDa(); neuBib(); neuSpieler(); App.lader.starten() }
    override fun onStop() { super.onStop(); bib.hoerer -= neuBib; sp.hoerer -= neuSpieler; App.lader.hoerer -= neuLader }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); absichtLesen(i) }
    private fun absichtLesen(i: Intent?) {
        i?.data?.let { u -> if (u.scheme == "mukke" && u.host == "soundcloud") { i.data = null; rahmen.post { ScSitzung.zurueck(this, u) }; return } }
        if (i?.action == "spieler" && sp.titel != null) rahmen.post { spielerAuf() }
        if (i?.action == "android.media.action.MEDIA_PLAY_FROM_SEARCH") { val q = i.getStringExtra(android.app.SearchManager.QUERY) ?: ""; App.im { bib.laden(); val s = Suche(q); val l = bib.sichtbar(emptySet()).filter { s.passt(it.name, it.kuenstler, it.album) }; if (l.isNotEmpty()) App.oben { sp.spiele(l, 0, s.leer) } } }
    }

    fun oben(): Seite? = stapel.lastOrNull() ?: haupt[tab]

    fun zuTab(k: String) {
        if (tab == k && stapel.isEmpty()) return
        tastaturWeg(); stapel.clear(); tab = k; e.ansicht = k
        val s = haupt.getOrPut(k) { when (k) { "musik" -> MusikSeite(this); "kiste" -> KisteSeite(this); "listen" -> ListenSeite(this); else -> StartSeite(this) } }
        tausch(s, 0); for (i in 0 until leiste.childCount) (leiste.getChildAt(i) as LinearLayout).let { x -> val an = x.tag == k; (x.getChildAt(0) as ImageView).farbe(if (an) F.GOLD else F.MATT); (x.getChildAt(1) as TextView).setTextColor(if (an) F.GOLD else F.MATT); x.isSelected = an }
    }
    fun auf(s: Seite) { tastaturWeg(); if (spielerSeite != null) spielerZu(); stapel += s; tausch(s, 1) }

    private fun tausch(s: Seite, richtung: Int) {
        val alt = if (inhalt.childCount > 0) inhalt.getChildAt(inhalt.childCount - 1) else null
        if (alt === s.v) return
        (s.v.parent as? FrameLayout)?.removeView(s.v)
        s.v.animate().cancel(); inhalt.addView(s.v, FrameLayout.LayoutParams(VOLL, VOLL)); s.gezeigt(); s.auffrischen()
        s.v.alpha = 0f; s.v.translationX = richtung * dp(28).toFloat(); s.v.animate().alpha(1f).translationX(0f).setDuration(170).start()
        if (alt != null) { alt.animate().cancel(); alt.animate().alpha(0f).setDuration(110).withEndAction { inhalt.removeView(alt); alt.alpha = 1f }.start() }
    }

    @Deprecated("Deprecated in Java") override fun onBackPressed() {
        if (spielerSeite != null) { if (!spielerSeite!!.zurueck()) spielerZu(); return }
        if (oben()?.zurueck() == true) return
        if (stapel.isNotEmpty()) { tastaturWeg(); stapel.removeAt(stapel.size - 1); oben()?.let { tausch(it, -1) }; return }
        if (tab != "start") zuTab("start") else moveTaskToBack(true)
    }
    fun zurueck() { @Suppress("DEPRECATION") onBackPressed() }

    fun spielerAuf() {
        if (spielerSeite != null || sp.titel == null) return
        val s = SpielerSeite(this); spielerSeite = s; saeule.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS; s.v.setPadding(raender[0], raender[1], raender[2], raender[3])
        rahmen.addView(s.v, FrameLayout.LayoutParams(VOLL, VOLL)); s.auffrischen(); s.v.translationY = rahmen.height.toFloat(); s.v.animate().translationY(0f).setDuration(240).setInterpolator(android.view.animation.DecelerateInterpolator(1.8f)).start()
    }
    fun spielerZu() { val s = spielerSeite ?: return; spielerSeite = null; s.ende(); saeule.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO; s.v.animate().translationY(rahmen.height.toFloat()).setDuration(190).withEndAction { rahmen.removeView(s.v) }.start() }

    fun tastaturWeg() { currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0); it.clearFocus() } }

    // ---- Berechtigungen ----
    fun darfFragen() { requestPermissions(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS) else if (Build.VERSION.SDK_INT == 29) arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 1) }
    override fun onRequestPermissionsResult(code: Int, was: Array<out String>, erg: IntArray) {
        if (bib.darf()) App.im { bib.laden(); bib.lokalLesen(); bib.melden() }
        else if (was.isNotEmpty() && !shouldShowRequestPermissionRationale(was[0])) startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        oben()?.auffrischen()
    }

    // ---- Dateien ----
    private var dateiDann: ((Uri) -> Unit)? = null
    fun dateiWaehlen(dann: (Uri) -> Unit) { dateiDann = dann; @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2) }
    fun dateiAnlegen(name: String, art: String, dann: (Uri) -> Unit) { dateiDann = dann; @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(art).putExtra(Intent.EXTRA_TITLE, name), 2) }
    fun anmelden() { @Suppress("DEPRECATION") startActivityForResult(Intent(this, AnmeldeActivity::class.java), 3) }
    @Deprecated("Deprecated in Java") override fun onActivityResult(code: Int, erg: Int, d: Intent?) {
        if (code == 2 && erg == RESULT_OK) d?.data?.let { dateiDann?.invoke(it) }
        if (code == 3 && App.bcWeb.angemeldet()) { App.bcWeb.neu(); e.bcStand = 0; App.quellen.abgleichen(Quelle.BANDCAMP) { f -> sp.hinweis(f ?: "${bib.alben.values.count { it.quelle == Quelle.BANDCAMP }} Käufe von Bandcamp sind da") } }
    }

    /** Direkt zum eigenen Equalizer, sonst zum Klang-Menü des Handys. */
    fun equalizer() {
        val i = packageManager.getLaunchIntentForPackage("de.eq.app") ?: Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sp.motor.sitzung).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        try { startActivity(i) } catch (_: Exception) { sp.hinweis("Kein Equalizer auf dem Handy gefunden") }
    }
}

/** Die Leiste unten mit dem laufenden Titel. Wischen = Titel wechseln, tippen = groß. */
class Mini(private val a: MainActivity) {
    private val cover = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(8) }
    private val name = a.text("", 14f, F.TEXT, MITTEL, 1); private val wer = a.text("", 12f, F.MATT, zeilen = 1)
    private val play = a.bild(R.drawable.i_play, "Abspielen", F.GOLD, 52, 12) { a.sp.umschalten() }
    private var anteil = 0f
    private val strich = object : View(a) { private val p = android.graphics.Paint().apply { color = F.GOLD }; override fun onDraw(c: android.graphics.Canvas) = c.drawRect(0f, 0f, width * anteil, height.toFloat(), p) }
    private val innen = a.waagrecht().apply { setPadding(a.dp(10), a.dp(7), a.dp(4), a.dp(7)); addView(cover, lp(a.dp(46), a.dp(46))); addView(a.senkrecht(name, wer.apply { setPadding(0, a.dp(4), 0, 0) }), lp(0, SOVIEL, 1f, l = a.dp(12), r = a.dp(6))); addView(play); addView(a.bild(R.drawable.i_weiter, "Nächster Titel", F.TEXT, 48, 13) { a.sp.naechster() }) }
    @SuppressLint("ClickableViewAccessibility")
    val v: View = FrameLayout(a).apply {
        background = flaeche(F.FLAECHE, 0f); addView(innen); addView(strich, FrameLayout.LayoutParams(VOLL, a.dp(2)))
        val g = GestureDetector(a, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent): Boolean { a.spielerAuf(); return true }
            override fun onFling(x: MotionEvent?, y: MotionEvent, vx: Float, vy: Float): Boolean { if (Math.abs(vx) > Math.abs(vy)) { if (vx < 0) a.sp.naechster() else a.sp.zurueck() } else if (vy < 0) a.spielerAuf(); return true }
        })
        setOnTouchListener { _, e -> g.onTouchEvent(e) }; contentDescription = "Laufender Titel"; setOnClickListener { a.spielerAuf() }; visibility = View.GONE
    }
    private var tick = false
    private val uhr = object : Runnable { override fun run() { tick = false; if (!v.isAttachedToWindow) return; ort(); if (a.sp.spielt) { tick = true; v.postDelayed(this, 500) } } }
    private fun ort() { val d = a.sp.dauerMs; val n = if (d > 0) (a.sp.positionMs / d.toFloat()).coerceIn(0f, 1f) else 0f; if (n != anteil) { anteil = n; strich.invalidate() } }
    fun auffrischen() {
        val t = a.sp.titel; v.visibility = if (t == null) View.GONE else View.VISIBLE; if (t == null) return
        if (name.text.toString() != t.name) name.text = t.name; val w = if (a.sp.laedt) "lädt …" else t.kuenstler; if (wer.text.toString() != w) wer.text = w
        App.bilder.zeigen(cover, t.cover, t.album, a.dp(46)); play.setImageResource(if (a.sp.spielt) R.drawable.i_pause else R.drawable.i_play); play.contentDescription = if (a.sp.spielt) "Pause" else "Abspielen"
        ort(); if (!tick && a.sp.spielt) { tick = true; v.postDelayed(uhr, 500) }
    }
}

/** Anmeldung bei Bandcamp – auf der echten Bandcamp-Seite, die App sieht das Passwort nicht. */
class AnmeldeActivity : Activity() {
    private lateinit var web: WebView
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val adresse = text("bandcamp.com", 12f, F.MATT, zeilen = 1)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true; CookieManager.getInstance().setAcceptCookie(true); CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(v: WebView, url: String, f: Bitmap?) { adresse.text = Uri.parse(url).host }
                override fun onPageFinished(v: WebView, url: String) { if (!url.contains("/login") && url.startsWith("https://bandcamp.com") && App.bcWeb.angemeldet()) { CookieManager.getInstance().flush(); setResult(RESULT_OK); finish() } }
            }
            loadUrl("https://bandcamp.com/login")
        }
        val ganz = senkrecht(waagrecht(bild(R.drawable.i_zu, "Schließen") { finish() }, senkrecht(text("Bei Bandcamp anmelden", 16f, F.HELL, MITTEL), adresse.apply { setPadding(0, dp(3), 0, 0) }), View(this).apply { layoutParams = lp(0, 1, 1f) }, knopf("Fertig") { CookieManager.getInstance().flush(); setResult(RESULT_OK); finish() }).apply { setPadding(dp(4), dp(4), dp(12), dp(4)) })
        ganz.addView(web, lp(VOLL, 0, 1f)); setContentView(ganz)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        ganz.setOnApplyWindowInsetsListener { v, i -> @Suppress("DEPRECATION") v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom); i }
    }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (web.canGoBack()) web.goBack() else { @Suppress("DEPRECATION") super.onBackPressed() } }
    override fun onDestroy() { web.destroy(); super.onDestroy() }
}

/** Kachel in den Schnelleinstellungen: Play/Pause. */
class Kachel : TileService() {
    private val neu: () -> Unit = { zeigen() }
    override fun onStartListening() { App.spieler.hoerer += neu; zeigen() }
    override fun onStopListening() { App.spieler.hoerer -= neu }
    override fun onClick() { try { startForegroundService(Intent(this, Dienst::class.java).setAction("playpause")) } catch (_: Exception) { } }
    private fun zeigen() { val t = qsTile ?: return; t.state = if (App.spieler.spielt) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; t.label = "Mukke"; if (Build.VERSION.SDK_INT >= 29) t.subtitle = App.spieler.titel?.name ?: "Weiterhören"; t.updateTile() }
}
