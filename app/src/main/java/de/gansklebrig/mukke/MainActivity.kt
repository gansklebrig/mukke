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
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
    private lateinit var inhalt: FrameLayout; private lateinit var leiste: LinearLayout; private lateinit var rahmen: FrameLayout; private lateinit var saeule: LinearLayout; private lateinit var fuss: LinearLayout
    /** SoundClouds Player: eine Leiste für die ganze App, sie überlebt jeden Seitenwechsel. */
    val sc by lazy { ScPlayer(this) }
    private lateinit var mini: Mini; private lateinit var fortschritt: FortschrittAnzeige
    private val haupt = LinkedHashMap<String, Seite>(); private var tab = ""
    private val stapel = ArrayList<Seite>()
    private var spielerSeite: SpielerSeite? = null
    private val neuBib: () -> Unit = { oben()?.auffrischen(); spielerSeite?.auffrischen(); mini.auffrischen() }
    private val neuSpieler: () -> Unit = { if (sp.spielt && ScPlayer.aktiv?.spielt == true) ScPlayer.aktiv?.pause(); mini.auffrischen(); spielerSeite?.auffrischen(); oben()?.let { if (it is TitelSicht) it.spielerNeu() } }
    private val neuLader: () -> Unit = { oben()?.auffrischen() }
    val sp get() = App.spieler; val bib get() = App.bib; val e get() = App.einst

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        inhalt = FrameLayout(this)
        mini = Mini(this)
        leiste = waagrecht().apply { setBackgroundColor(F.GRUND) }
        for ((k, n, b) in listOf(Triple("start", "Start", R.drawable.i_start), Triple("musik", "Musik", R.drawable.i_note), Triple("kiste", "Kiste", R.drawable.i_kiste), Triple("listen", "Listen", R.drawable.i_listen))) leiste.addView(senkrecht().apply {
            gravity = Gravity.CENTER; tag = k; background = tippbar(null, dp(28).toFloat()); contentDescription = n; isFocusable = true
            addView(ImageView(context).apply { setImageResource(b) }, lp(dp(24), dp(24))); addView(passend(n, 11f, F.TEXT), lp(SOVIEL, SOVIEL, o = dp(4))); setOnClickListener { zuTab(k) } }, lp(0, dp(60), 1f))
        leiste.addView(senkrecht().apply { gravity = Gravity.CENTER; tag = "suche"; background = tippbar(null, dp(28).toFloat()); contentDescription = "Suche"; isFocusable = true
            addView(ImageView(context).apply { setImageResource(R.drawable.i_suche); farbe(F.MATT) }, lp(dp(24), dp(24))); addView(passend("Suche", 11f, F.MATT), lp(SOVIEL, SOVIEL, o = dp(4))); setOnClickListener { if (oben() !is SuchSeite) auf(SuchSeite(this@MainActivity)) } }, lp(0, dp(60), 1f))
        fuss = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; addView(mini.v); addView(leiste) }; fussStellen()
        val linie = FortschrittLinie(this); fortschritt = FortschrittAnzeige(this, linie); val mitte = FrameLayout(this).apply { addView(inhalt); addView(fortschritt.schild, fortschritt.platz) }
        saeule = senkrecht().apply { addView(mitte, lp(VOLL, 0, 1f)); addView(linie, lp(VOLL, dp(3))); addView(sc.v, lp(VOLL, SOVIEL)); addView(fuss, lp(VOLL, SOVIEL)) }
        rahmen = FrameLayout(this).apply { setBackgroundColor(F.GRUND); addView(saeule) }
        val lautBild = LautBild(this, true).apply { elevation = dp(12).toFloat(); outlineProvider = null }; laut = LautGriff(this, lautBild); laut.melden = { wer, x -> if (wer.isEmpty()) spielerSeite?.lautStand(x) else lautRegler[wer]?.invoke(Math.round(x * 100)) }
        rahmen.addView(lautBild, FrameLayout.LayoutParams(VOLL, VOLL))
        setContentView(rahmen)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        rahmen.setOnApplyWindowInsetsListener { _, i -> raender = raenderAus(i); saeule.setPadding(raender[0], raender[1], raender[2], raender[3])
            leiste.visibility = if (raender[3] > resources.displayMetrics.heightPixels / 4) View.GONE else View.VISIBLE
            // quer bliebe über der Tastatur sonst kein Platz für die Treffer
            fuss.visibility = if (leiste.visibility == View.GONE && fuss.orientation == LinearLayout.HORIZONTAL) View.GONE else View.VISIBLE; spielerSeite?.v?.setPadding(raender[0], raender[1], raender[2], raender[3]); i }
        zuTab(e.ansicht.takeIf { it in setOf("start", "musik", "kiste", "listen") } ?: "start")
        UmzugHandy.fenster = this; App.im { bib.laden(); UmzugHandy.fortsetzen(); bib.lokalLesen(); App.oben { sp.wiederherstellen(); App.lader.lesen(); App.im { Thread.sleep(400); App.oben { App.lader.starten() } } }; App.quellen.auffrischen(); App.analyse.anstossen(); Puffer.aufraeumen() }
        absichtLesen(intent)
        if (e.updateAuto) App.im { Thread.sleep(2500); try { Updater.check(this)?.let { u -> App.oben { updateDa = u; oben()?.auffrischen() } } } catch (_: Exception) { } }
    }
    var raender = intArrayOf(0, 0, 0, 0); private set
    var updateDa: UpdateInfo? = null

    override fun onStart() { super.onStart(); fortschritt.an(); Sperre.sichtbar = true; sp.zeiger = { s, r -> meldung(s, r) }; bib.hoerer += neuBib; sp.hoerer += neuSpieler; App.lader.hoerer += neuLader; App.bilder.netzWiederDa(); Geraete.zeigt(true); neuBib(); neuSpieler(); App.lader.starten() }
    override fun onDestroy() { if (UmzugHandy.fenster === this) UmzugHandy.fenster = null; sc.ende(); super.onDestroy() }
    override fun onStop() { super.onStop(); fortschritt.aus(); Geraete.zeigt(false); Sperre.sichtbar = false; sp.zeiger = null; bib.hoerer -= neuBib; sp.hoerer -= neuSpieler; App.lader.hoerer -= neuLader }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); absichtLesen(i); if (i.action == Intent.ACTION_MAIN && AnmeldeActivity.offen) anmelden() }
    private fun absichtLesen(i: Intent?) {
        i?.data?.let { u -> if (u.scheme == "mukke" && u.host == "soundcloud") { i.data = null; rahmen.post { ScSitzung.zurueck(this, u) }; return } }
        if (i?.action == "spieler" && sp.titel != null) rahmen.post { spielerAuf() }
        if (i?.action == "android.media.action.MEDIA_PLAY_FROM_SEARCH") { val q = i.getStringExtra(android.app.SearchManager.QUERY) ?: ""; App.im { bib.laden(); val s = Suche(q); val l = bib.sichtbar(emptySet()).filter { s.passt(it.name, it.kuenstler, it.album) }; if (l.isNotEmpty()) App.oben { sp.spiele(l, 0, s.leer) } } }
    }

    fun liegtNoch(s: Seite) = s in stapel
    fun oben(): Seite? = stapel.lastOrNull() ?: haupt[tab]

    private fun nachOben(v: View): Boolean { when (v) {
        is android.widget.HorizontalScrollView -> return false
        is android.widget.AbsListView -> { if (v.firstVisiblePosition > 8) v.setSelection(8); v.smoothScrollToPositionFromTop(0, 0, 220); return true }
        is android.widget.ScrollView -> { v.smoothScrollTo(0, 0); return true }
        is android.view.ViewGroup -> for (i in 0 until v.childCount) if (nachOben(v.getChildAt(i))) return true
        }; return false }
    fun zuTab(k: String) {
        // schon hier: nochmal tippen bringt an den Anfang
        if (tab == k && stapel.isEmpty()) { haupt[k]?.let { nachOben(it.v) }; return }
        tastaturWeg(); stapel.clear(); tab = k; e.ansicht = k
        val s = haupt.getOrPut(k) { when (k) { "musik" -> MusikSeite(this); "kiste" -> KisteSeite(this); "listen" -> ListenSeite(this); else -> StartSeite(this) } }
        tausch(s, 0); for (i in 0 until leiste.childCount) (leiste.getChildAt(i) as LinearLayout).takeIf { it.tag != "suche" }?.let { x -> val an = x.tag == k; (x.getChildAt(0) as ImageView).farbe(if (an) F.GOLD else F.MATT); (x.getChildAt(1) as TextView).setTextColor(if (an) F.GOLD else F.MATT); x.isSelected = an }
    }
    private var aufZeit = 0L
    // Der zweite Tipp eines Doppeltipps soll nicht die Taste treffen, die gerade erst unter dem Finger erschienen ist
    private var schluckt = false
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { schluckt = android.os.SystemClock.elapsedRealtime() - aufZeit < 250; lautZieht = false; tx = e.x; ty = e.y; amRand = !schluckt && spielerSeite?.amRand(e.x, e.y) == true }
        if (schluckt) return true
        if (lautZieht) { if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) laut.fertig() else laut.ziehen(e.getY(0), e.eventTime); return true }
        if (amRand && e.actionMasked == MotionEvent.ACTION_MOVE) { val dx = Math.abs(e.x - tx); val dy = Math.abs(e.y - ty)
            if (e.pointerCount > 1 || dx > dp(16) && dx > dy) amRand = false
            else if (dy > dp(12) && dy > 1.5f * dx) { lautZieht = true; val c = MotionEvent.obtain(e); c.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle(); laut.anfangen(e.y); return true } }
        return super.dispatchTouchEvent(e) }

    // ---- Lautstärke: Tasten (nur bei einer Anlage) und Ziehen am rechten Rand des Spielers ----
    lateinit var laut: LautGriff; private set
    /** Regler im offenen Blatt „Anlage“, je Adresse: gehen mit, wenn die Tasten stellen. */
    val lautRegler = HashMap<String, (Int) -> Unit>()
    private var lautZieht = false; private var amRand = false; private var tx = 0f; private var ty = 0f
    override fun dispatchKeyEvent(e: android.view.KeyEvent) = laut.taste(e) || super.dispatchKeyEvent(e)

    /** Quer ist die Höhe knapp: Dort stehen Mini-Spieler und Leiste nebeneinander statt übereinander. */
    private fun fussStellen() { val k = resources.configuration; val quer = k.screenWidthDp > k.screenHeightDp && k.screenHeightDp < 520; fuss.orientation = if (quer) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        for (x in listOf(mini.v, leiste)) x.layoutParams = if (quer) lp(0, SOVIEL, 1f) else lp(VOLL, SOVIEL) }
    override fun onConfigurationChanged(k: android.content.res.Configuration) { super.onConfigurationChanged(k); fussStellen(); val alt = spielerSeite ?: return
        if (alt.passtNicht()) { spielerSeite = null; alt.ende(); rahmen.removeView(alt.v); spielerAuf(false); spielerSeite?.wieVorher(alt); meldeFeld?.bringToFront() } }
    fun auf(s: Seite) { val j = android.os.SystemClock.elapsedRealtime(); if (stapel.lastOrNull()?.javaClass == s.javaClass && j - aufZeit < 450) return; aufZeit = j; tastaturWeg(); if (spielerSeite != null) spielerZu(); stapel += s; tausch(s, 1) }

    private fun tausch(s: Seite, richtung: Int) {
        val alt = if (inhalt.childCount > 0) inhalt.getChildAt(inhalt.childCount - 1) else null
        if (alt === s.v) return
        auswahl?.auswahlWeg()
        (s.v.parent as? FrameLayout)?.removeView(s.v)
        s.v.animate().cancel(); inhalt.addView(s.v, FrameLayout.LayoutParams(VOLL, VOLL)); s.gezeigt(); s.auffrischen()
        s.v.alpha = 0f; s.v.translationX = richtung * dp(28).toFloat(); s.v.animate().alpha(1f).translationX(0f).setDuration(170).start()
        if (alt != null) { alt.animate().cancel(); alt.animate().alpha(0f).setDuration(110).withEndAction { inhalt.removeView(alt); alt.alpha = 1f }.start() }
    }

    @Deprecated("Deprecated in Java") override fun onBackPressed() {
        if (auswahl != null) { auswahl?.auswahlWeg(); return }
        if (spielerSeite != null) { if (!spielerSeite!!.zurueck()) spielerZu(); return }
        if (oben()?.zurueck() == true) return
        if (stapel.isNotEmpty()) { tastaturWeg(); stapel.removeAt(stapel.size - 1); oben()?.let { tausch(it, -1) }; return }
        if (tab != "start") zuTab("start") else moveTaskToBack(true)
    }
    fun zurueck() { @Suppress("DEPRECATION") onBackPressed() }

    // ---- Hinweis-Leiste unten, auf Wunsch mit „Rückgängig“ ----
    private var meldeText: TextView? = null; private var meldeKnopf: TextView? = null; private var meldeFeld: LinearLayout? = null; private var meldeTat: (() -> Unit)? = null
    private val meldeWeg = Runnable { meldeFeld?.animate()?.alpha(0f)?.setDuration(160)?.withEndAction { meldeFeld?.visibility = View.GONE; meldeTat = null }?.start() }
    /** Im Spieler oben, sonst lägen sekundenlang die Tasten darunter; auf den Seiten über Mini-Spieler und Leiste. */
    private fun hinweisLegen(f: View) { val oben = spielerSeite != null; (f.layoutParams as FrameLayout.LayoutParams).apply { gravity = if (oben) Gravity.TOP else Gravity.BOTTOM; setMargins(dp(14) + raender[0], if (oben) raender[1] + dp(58) else 0, dp(14) + raender[2], if (oben) 0 else raender[3] + dp(16) + fuss.height) }; f.requestLayout() }
    private fun meldung(s: String, rueck: (() -> Unit)?) {
        if (rueck == null && Blatt.liegtDa) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show(); return }          // hinter dem offenen Blatt sähe man die Leiste nicht
        val f = meldeFeld ?: waagrecht().apply { gravity = Gravity.CENTER_VERTICAL; background = flaeche(F.FLAECHE2, dp(14).toFloat(), 0x66C9A961, dp(1)); setPadding(dp(16), dp(4), dp(6), dp(4)); minimumHeight = dp(52); setOnClickListener { rahmen.removeCallbacks(meldeWeg); meldeWeg.run() }          // antippen räumt sie weg
            meldeText = text("", 14f, F.TEXT).also { addView(it, lp(0, SOVIEL, 1f)) }
            meldeKnopf = text("Rückgängig", 14f, F.GOLD, MITTEL).apply { gravity = Gravity.CENTER; minHeight = dp(48); setPadding(dp(12), 0, dp(12), 0); background = tippbar(null, dp(20).toFloat()); isFocusable = true
                setOnClickListener { val t = meldeTat; meldeTat = null; rahmen.removeCallbacks(meldeWeg); meldeFeld?.visibility = View.GONE; t?.invoke() } }.also { addView(it) }
            rahmen.addView(this, FrameLayout.LayoutParams(VOLL, SOVIEL, Gravity.BOTTOM)); meldeFeld = this }
        hinweisLegen(f)
        meldeText?.text = s; meldeTat = rueck; meldeKnopf?.visibility = if (rueck != null) View.VISIBLE else View.GONE
        f.animate().cancel(); f.visibility = View.VISIBLE; f.alpha = 1f; f.bringToFront(); rahmen.removeCallbacks(meldeWeg); rahmen.postDelayed(meldeWeg, if (rueck == null) 2300 else if (App.pruefstand) 15_000 else 8000)
    }

    // ---- Mehrfachauswahl: Leiste mit dem, was man mit den gewählten Titeln tun kann ----
    private var auswahl: TitelListe? = null; private var wahlFeld: LinearLayout? = null; private var wahlText: TextView? = null
    private fun wahlKnopf(b: Int, s: String, f: (List<Titel>, TitelListe) -> Unit) = senkrecht().apply { gravity = Gravity.CENTER; background = tippbar(null, dp(20).toFloat()); contentDescription = s; isFocusable = true
        addView(ImageView(context).apply { setImageResource(b); farbe(F.GOLD) }, lp(dp(22), dp(22))); addView(passend(s, 11f, F.TEXT), lp(SOVIEL, SOVIEL, o = dp(4))); setOnClickListener { auswahl?.let { l -> f(l.gewaehlteTitel(), l) } } }
    fun auswahlNeu(l: TitelListe) {
        if (auswahl != null && auswahl !== l) { val alt = auswahl; auswahl = null; alt?.auswahlWeg() }
        val n = l.gewaehlt.size
        if (n == 0) { if (auswahl === l) { auswahl = null; wahlFeld?.visibility = View.GONE }; return }
        auswahl = l
        val f = wahlFeld ?: senkrecht().apply { background = flaeche(F.FLAECHE2, 0f, 0x66C9A961, dp(1)); isClickable = true
            wahlText = text("", 13f, F.MATT).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(2)) }.also { addView(it) }
            addView(waagrecht().apply {
                for (k in listOf(wahlKnopf(R.drawable.i_zu, "Fertig") { _, x -> x.auswahlWeg() }, wahlKnopf(R.drawable.i_haken, "Alle") { _, x -> x.alleWaehlen() },
                    wahlKnopf(R.drawable.i_schlange, "Schlange") { t, x -> x.auswahlWeg(); sp.ansEnde(t) }, wahlKnopf(R.drawable.i_plus, "Playlist") { t, x -> x.auswahlWeg(); inListe(this@MainActivity, t) },
                    wahlKnopf(R.drawable.i_herz, "Favorit") { t, x -> x.auswahlWeg(); for (y in t.reversed()) bib.favorit(y, true); sp.hinweis("${t.size} Titel sind jetzt Favoriten") },
                    wahlKnopf(R.drawable.i_laden, "Offline") { t, x -> x.auswahlWeg(); App.lader.titel(t.filter { !bib.istOffline(it) }); sp.hinweis("Wird geladen") }, wahlKnopf(R.drawable.i_teilen, "Teilen") { t, x -> x.auswahlWeg(); teilBlatt(this@MainActivity, t) })) addView(k, lp(0, dp(60), 1f)) })
            rahmen.addView(this, FrameLayout.LayoutParams(VOLL, SOVIEL, Gravity.BOTTOM)); wahlFeld = this }
        f.setPadding(raender[0], 0, raender[2], raender[3]); wahlText?.text = if (n == 1) "1 Titel gewählt – tippe weitere an" else "$n Titel gewählt"; f.visibility = View.VISIBLE; f.bringToFront()
    }

    fun spielerAuf(weich: Boolean = true) {
        if (spielerSeite != null || sp.titel == null) return
        if (weich) aufZeit = android.os.SystemClock.elapsedRealtime(); val s = SpielerSeite(this); spielerSeite = s; saeule.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS; s.v.setPadding(raender[0], raender[1], raender[2], raender[3])
        rahmen.addView(s.v, FrameLayout.LayoutParams(VOLL, VOLL)); s.auffrischen(); if (weich) s.v.translationY = rahmen.height.toFloat(); s.v.animate().translationY(0f).setDuration(240).setInterpolator(android.view.animation.DecelerateInterpolator(1.8f)).start()
    }
    fun spielerZu() { val s = spielerSeite ?: return; spielerSeite = null; s.ende()
        // ein Hinweis aus dem Spieler steht oben; auf der Seite läge er dort über den Reitern
        meldeFeld?.takeIf { it.visibility == View.VISIBLE }?.let { hinweisLegen(it) }
        saeule.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO; s.v.animate().translationY(rahmen.height.toFloat()).setDuration(190).withEndAction { rahmen.removeView(s.v) }.start() }

    fun tastaturWeg() { currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0); it.clearFocus() } }

    // ---- Berechtigungen ----
    fun darfFragen() { requestPermissions(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS) else if (Build.VERSION.SDK_INT == 29) arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 1) }
    private var mikroDann: ((Boolean) -> Unit)? = null
    /** Mikrofon nur fürs Einmessen, und nur wenn man es dort antippt. */
    fun mikroFragen(dann: (Boolean) -> Unit) { if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) dann(true) else { mikroDann = dann; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7) } }
    override fun onRequestPermissionsResult(code: Int, was: Array<out String>, erg: IntArray) {
        if (code == 7) { mikroDann?.invoke(erg.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED); mikroDann = null; return }
        if (bib.darf()) App.im { bib.laden(); bib.lokalLesen(); bib.melden() }
        else if (was.isNotEmpty() && !shouldShowRequestPermissionRationale(was[0])) startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        oben()?.auffrischen()
    }

    // ---- Dateien ----
    private var dateiDann: ((Uri) -> Unit)? = null
    fun dateiWaehlen(dann: (Uri) -> Unit) { dateiDann = dann; @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2) }
    fun dateiAnlegen(name: String, art: String, dann: (Uri) -> Unit) { dateiDann = dann; @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(art).putExtra(Intent.EXTRA_TITLE, name), 2) }
    private var ordnerDann: ((Uri) -> Unit)? = null
    fun ordnerWaehlen(dann: (Uri) -> Unit) { if (App.pruefstand) { dann(android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Music/Neuer Ort")); return }; ordnerDann = dann; try { @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 4) } catch (_: Exception) { sp.hinweis("Auf diesem Handy gibt es keinen Ordnerwähler") } }
    private var geloescht: (() -> Unit)? = null
    /** Androids eigene Frage, ob Mukke diese Dateien löschen darf. */
    fun loeschenFragen(l: List<Uri>, dann: () -> Unit) { geloescht = dann; try { if (Build.VERSION.SDK_INT >= 30) @Suppress("DEPRECATION") startIntentSenderForResult(android.provider.MediaStore.createDeleteRequest(contentResolver, l).intentSender, 5, null, 0, 0, 0) else dann() } catch (x: Exception) { android.util.Log.w("Mukke", "Fragen", x); dann() } }
    fun anmelden() { @Suppress("DEPRECATION") startActivityForResult(Intent(this, AnmeldeActivity::class.java), 3) }
    @Deprecated("Deprecated in Java") override fun onActivityResult(code: Int, erg: Int, d: Intent?) {
        if (code == 4 && erg == RESULT_OK) d?.data?.let { ordnerDann?.invoke(it) }
        if (code == 5) { geloescht?.invoke(); geloescht = null }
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

/**
 * Anmeldung bei Bandcamp – auf der echten Bandcamp-Seite, die App sieht das Passwort nicht.
 * Bandcamp schickt oft erst eine Mail. Darum überlebt die Seite den Wechsel zur Mail-App, auch wenn man über das
 * App-Symbol zurückkommt (das räumt alles über der Hauptansicht weg): Der Browser bleibt so lange im Speicher.
 */
class AnmeldeActivity : Activity() {
    private lateinit var adresse: TextView; private lateinit var meldung: TextView; private lateinit var balken: View; private lateinit var feld: FrameLayout

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        offen = true
        adresse = text("bandcamp.com", 12f, F.MATT, zeilen = 1); meldung = text("", 14f, F.HELL).apply { setPadding(dp(16), dp(10), dp(16), dp(10)); setBackgroundColor(F.FLAECHE2); setLineSpacing(0f, 1.15f); visibility = View.GONE; setOnClickListener { visibility = View.GONE } }
        balken = View(this).apply { setBackgroundColor(F.GOLD); pivotX = 0f; scaleX = 0f; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }; feld = FrameLayout(this)
        val ganz = senkrecht(waagrecht(bild(R.drawable.i_zu, "Schließen") { ende(RESULT_CANCELED) }, senkrecht(text("Bei Bandcamp anmelden", 16f, F.HELL, MITTEL, 1), adresse.apply { setPadding(0, dp(3), 0, 0) }).apply { layoutParams = lp(0, SOVIEL, 1f) }, bild(R.drawable.i_mehr, "Hilfe zur Anmeldung") { hilfe() }, knopf("Fertig") { ende(RESULT_OK) }).apply { setPadding(dp(4), dp(4), dp(12), dp(4)) })
        ganz.addView(balken, lp(VOLL, dp(2))); ganz.addView(meldung); ganz.addView(feld, lp(VOLL, 0, 1f)); setContentView(ganz)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        ganz.setOnApplyWindowInsetsListener { v, i -> raenderAus(i).let { v.setPadding(it[0], it[1], it[2], it[3]) }; i }
        val neu = web == null; val w = browser(); (w.parent as? FrameLayout)?.removeView(w); feld.addView(w, FrameLayout.LayoutParams(VOLL, VOLL))
        if (neu) w.loadUrl(START) else adresse.text = Uri.parse(w.url ?: START).host
    }

    private fun sagen(s: String) { App.echo("Anmeldung: $s"); meldung.text = s; meldung.visibility = View.VISIBLE }
    private fun ende(erg: Int) { offen = false; CookieManager.getInstance().flush(); setResult(erg); finish() }

    @SuppressLint("SetJavaScriptEnabled")
    private fun browser(): WebView {
        val h = huelle ?: android.content.MutableContextWrapper(this).also { huelle = it }; h.baseContext = this
        val w = web ?: WebView(h).also { web = it; it.settings.javaScriptEnabled = true; it.settings.domStorageEnabled = true; it.settings.allowFileAccess = false; it.settings.allowContentAccess = false }
        CookieManager.getInstance().setAcceptCookie(true); CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.webChromeClient = object : WebChromeClient() { override fun onProgressChanged(v: WebView, p: Int) { balken.scaleX = if (p >= 100) 0f else p / 100f } }       // zeigt nebenbei auch Meldungsfenster der Seite
        w.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { feld.removeView(v); v.destroy(); web = null; huelle = null; ende(RESULT_CANCELED); return true }          // sonst risse er die ganze App mit
            override fun onPageStarted(v: WebView, url: String, f: Bitmap?) { adresse.text = Uri.parse(url).host; meldung.visibility = View.GONE }
            override fun onPageFinished(v: WebView, url: String) { if (!url.contains("/login") && url.startsWith("https://bandcamp.com") && App.bcWeb.angemeldet()) ende(RESULT_OK) }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, x: WebResourceError) {
                val host = r.url.host ?: ""
                if (r.isForMainFrame) sagen("Die Seite lädt nicht (${x.description}). Internet prüfen, dann unter ⋮ „Neu laden“.")
                else if (host.endsWith("google.com") || host.endsWith("gstatic.com") || host.endsWith("recaptcha.net")) sagen("Die Sicherheitsprüfung von Google lädt nicht. Meist steckt ein Werbeblocker, ein privater DNS-Dienst oder ein VPN dahinter – bitte kurz ausschalten.")
            }
            override fun onReceivedHttpError(v: WebView, r: WebResourceRequest, x: WebResourceResponse) {
                val host = r.url.host ?: ""; if (host != "bandcamp.com" && host != "www.bandcamp.com" || (!r.isForMainFrame && !r.url.toString().contains("login"))) return
                sagen(when (x.statusCode) { 429 -> "Bandcamp bremst wegen zu vieler Versuche (429). Ein paar Stunden warten, jeder weitere Versuch verlängert es."; 403 -> "Bandcamp weist die Anfrage ab (403). Andere Verbindung probieren (mobile Daten statt WLAN) oder später nochmal."; in 500..599 -> "Bandcamp hat selbst gerade ein Problem (${x.statusCode}). Später nochmal versuchen."; else -> "Bandcamp meldet Fehler ${x.statusCode}." })
            }
        }
        return w
    }

    private fun hilfe() {
        Blatt(this, "Hilfe zur Anmeldung").zeile(R.drawable.i_teilen, "Link aus der Bandcamp-Mail öffnen", "Link in der Mail gedrückt halten, kopieren, hier einfügen") { linkEinfuegen() }
            .zeile(R.drawable.i_neu, "Neu laden") { web?.loadUrl(START) }
            .zeile(R.drawable.i_eimer, "Ganz von vorn", "vergisst alles von diesem Anmeldeversuch") { App.bcWeb.abmelden(); android.webkit.WebStorage.getInstance().deleteOrigin("https://bandcamp.com"); web?.clearCache(true); web?.clearHistory(); web?.loadUrl(START) }.zeigen()
    }
    private fun linkEinfuegen() {
        val vor = try { getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim() ?: "" } catch (_: Exception) { "" }
        eingabeFeld("Link aus der Mail", if (bandcampLink(vor)) vor else "", "https://…bandcamp.com/…") { s -> if (bandcampLink(s)) web?.loadUrl(s) else sagen("Das ist kein Bandcamp-Link. Er muss mit https:// beginnen und zu bandcamp.com gehören.") }
    }

    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (web?.canGoBack() == true) web?.goBack() else ende(RESULT_CANCELED) }
    override fun onDestroy() {
        web?.let { w -> if (w.parent === feld) { feld.removeView(w); if (offen) huelle?.baseContext = applicationContext else { w.destroy(); web = null; huelle = null } } }
        super.onDestroy()
    }

    companion object {
        private const val START = "https://bandcamp.com/login"
        /** Wartet eine angefangene Anmeldung (z. B. auf die Mail)? */
        var offen = false; private set
        @SuppressLint("StaticFieldLeak") private var web: WebView? = null
        private var huelle: android.content.MutableContextWrapper? = null
    }
}

/** Kachel in den Schnelleinstellungen: Play/Pause. */
class Kachel : TileService() {
    private val neu: () -> Unit = { zeigen() }
    override fun onStartListening() { App.spieler.hoerer += neu; zeigen() }
    override fun onStopListening() { App.spieler.hoerer -= neu }
    override fun onClick() { try { startForegroundService(Intent(this, Dienst::class.java).setAction("playpause")) } catch (_: Exception) { } }
    private fun zeigen() { val t = qsTile ?: return; t.state = if (App.spieler.spielt) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; t.label = "Mukke"; if (Build.VERSION.SDK_INT >= 29) t.subtitle = App.spieler.titel?.name ?: "Weiterhören"; t.updateTile() }
}
