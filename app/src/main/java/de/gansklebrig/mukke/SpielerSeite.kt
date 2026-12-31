package de.gansklebrig.mukke

import android.annotation.SuppressLint
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

/** Der große Spieler: Cover, Wellenbild, Tasten und darunter alles für jetzt gerade. */
class SpielerSeite(a: MainActivity) : Seite(a) {
    private val sp get() = a.sp
    private val cover = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(16); setBackgroundColor(F.FLAECHE2) }
    private val name = a.text("", 22f, F.TEXT, MITTEL, 2); private val wer = a.text("", 15f, F.MATT, zeilen = 1)
    private val herz = a.bild(R.drawable.i_herz, "Favorit", F.GOLD, 52, 13) { sp.titel?.let { t -> a.bib.favorit(t); huepfen() } }
    private val welle = Welle(a) { x -> sp.springeVonHand((x * sp.dauerMs).toLong()) }
    private val links = a.text("0:00", 12.5f, F.MATT); private val rechts = a.text("0:00", 12.5f, F.MATT); private val mitte = a.text("", 12.5f, F.MATT, zeilen = 1).apply { gravity = Gravity.CENTER }
    private val play = ImageView(a).apply { setImageResource(R.drawable.i_play); farbe(F.GRUND); val p = a.dp(20); setPadding(p, p, p, p); background = tippbar(flaeche(F.GOLD, a.dp(38).toFloat()), a.dp(38).toFloat()); contentDescription = "Abspielen"; setOnClickListener { sp.umschalten() } }
    private val zufall = a.bild(R.drawable.i_zufall, "Zufall", F.MATT, 52, 14) { sp.mischen(!sp.schlange.zufall) }; private val wieder = a.bild(R.drawable.i_schleife, "Wiederholen", F.MATT, 52, 14) { sp.wiederholen() }
    private val angaben = a.text("", 13f, F.GOLD).apply { gravity = Gravity.CENTER; minHeight = a.dp(44); setPadding(a.dp(14), 0, a.dp(14), 0); hinter(tippbar(flaeche(F.FLAECHE2, a.dp(15).toFloat()), a.dp(15).toFloat()), 7); isFocusable = true; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setOnClickListener { if (sp.kapitel.isNotEmpty()) kapitelBlatt(a) else passendBlatt() } }
    private val ausgang = a.text("", 12.5f, F.MATT, zeilen = 1).apply { gravity = Gravity.CENTER }
    private val timer = a.werkzeug(R.drawable.i_mond, "Schlafen") { schlafBlatt(a) }; private val blende = a.werkzeug(R.drawable.i_blende, "Übergang") { uebergangBlatt(a) }; private val anlage = a.werkzeug(R.drawable.i_box, "Anlage") { boxBlatt(a) }
    private val textFeld = FrameLayout(a).apply { visibility = View.GONE }; private var textVon = ""; private var songtext: Songtext? = null; private val zeilen = ArrayList<TextView>(); private var zeileJetzt = -2
    private val textKnopf = a.werkzeug(R.drawable.i_text, "Text") { textUmschalten() }
    private var zieht = -1f
    private val strich = LautStrich(a); private var lautUhr = 0L; private var lautVon = ""; private val ort = IntArray(2)
    fun lautStand(x: Float) { strich.stand = x }
    private fun drin(w: View, x: Float, y: Float, rand: Int): Boolean { if (!w.isShown) return false; w.getLocationInWindow(ort); return x >= ort[0] - rand && x <= ort[0] + w.width + rand && y >= ort[1] && y <= ort[1] + w.height }
    /** Darf ein Zug von hier aus die Lautstärke stellen? Auf der Leiste immer, sonst am rechten Rand, wo nichts anderes gerollt oder gezogen wird. */
    fun amRand(x: Float, y: Float) = drin(strich, x, y, a.dp(10)) || !quer && textFeld.visibility != View.VISIBLE && x > v.width - a.dp(56) && !drin(welle, x, y, 0)
    private fun istQuer() = a.resources.configuration.let { it.screenWidthDp > it.screenHeightDp }
    private val quer = istQuer()
    /** Nach dem Drehen passt der Aufbau nicht mehr: dann baut [MainActivity] den Spieler neu, mit Text und Klangbild wie vorher. */
    fun passtNicht() = quer != istQuer()
    fun wieVorher(alt: SpielerSeite) { if (alt.textFeld.visibility == View.VISIBLE) textUmschalten(); if (alt.voll) vollbild(true, false) }
    // „Als Nächstes“: tippen öffnet die Warteschlange, zur Seite wischen überspringt den Titel
    private val gleich: TextView = a.text("", 13f, F.MATT, zeilen = 1).apply { gravity = Gravity.CENTER; minHeight = a.dp(44); setPadding(a.dp(12), 0, a.dp(12), 0); background = tippbar(null, a.dp(20).toFloat()); isFocusable = true }
    private fun gleichWeg() { val k = sp.schlange.kommt ?: return; val i = sp.schlange.titel.indexOfFirst { it === k }; if (i >= 0 && i != sp.schlange.stelle) sp.entfernen(i) }
    // Klangbild: erst gebaut, wenn man es einschaltet
    private var klang: Klangbild? = null; private lateinit var buehne: FrameLayout; private var randWeg = emptyList<View>(); private var voll = false
    private val klangKnopf: ImageView = a.bild(R.drawable.i_welle, "Klangbild") { klangSetzen(klang?.visibility != View.VISIBLE) }
    private fun klangSetzen(an: Boolean) {
        a.e.klangbild = an
        if (an && klang == null) klang = Klangbild(a, sp.motor, { a.e.klangArt = it }) { vollbild(!voll) }.also { it.wisch = { w -> when (w) { 1 -> sp.naechster(); -1 -> sp.zurueck(); else -> if (voll) vollbild(false) else a.spielerZu() } }; it.art = a.e.klangArt; buehne.addView(it, 1) }
        klang?.visibility = if (an) View.VISIBLE else View.GONE; if (!an && voll) vollbild(false)
        klangKnopf.farbe(if (an) F.GOLD else F.TEXT); klangKnopf.contentDescription = if (an) "Klangbild ausschalten" else "Klangbild"; deckkraft()
    }
    private fun deckkraft() { cover.animate().alpha(if (klang?.visibility == View.VISIBLE) 0f else if (textFeld.visibility == View.VISIBLE) 0.12f else 1f).setDuration(180).start() }
    /** Nur noch das Klangbild, ohne Knöpfe. Doppelt tippen oder „zurück“ holt sie wieder. */
    private fun vollbild(an: Boolean, sagen: Boolean = true) { voll = an; for (w in randWeg) w.visibility = if (an) View.GONE else View.VISIBLE
        (buehne.layoutParams as ViewGroup.MarginLayoutParams).let { p -> if (an) { buehne.tag = intArrayOf(p.leftMargin, p.topMargin, p.rightMargin, p.bottomMargin); p.setMargins(0, 0, 0, 0) } else (buehne.tag as? IntArray)?.let { m -> p.setMargins(m[0], m[1], m[2], m[3]) }; buehne.layoutParams = p }
        if (an && sagen) a.sp.hinweis("Doppelt tippen bringt die Knöpfe zurück") }

    private fun sprung(s: String, was: String, ms: Long) = a.text(s, 13f, F.TEXT, MITTEL).apply { gravity = Gravity.CENTER; minWidth = a.dp(52); minHeight = a.dp(44); background = tippbar(null, a.dp(22).toFloat()); contentDescription = was; isFocusable = true; setOnClickListener { sp.spule(ms) } }
    private fun huepfen() { herz.animate().scaleX(1.3f).scaleY(1.3f).setDuration(90).withEndAction { herz.animate().scaleX(1f).scaleY(1f).setDuration(140).start() }.start() }

    @SuppressLint("ClickableViewAccessibility")
    override fun bauen(): View {
        welle.ziehen = { x -> zieht = x; zeit() }
        for (w in listOf(links, rechts, mitte)) w.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO        // sonst redet TalkBack im Sekundentakt
        var runter = false          // schräg nach unten gewischt heißt schließen, nicht auch noch Titel wechseln
        val g = GestureDetector(a, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean { runter = false; return true }
            override fun onDoubleTap(e: MotionEvent): Boolean { geste(a.e.tippDoppelt); return true }
            override fun onLongPress(e: MotionEvent) { cover.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); geste(a.e.tippLang) }
            override fun onScroll(x: MotionEvent?, y: MotionEvent, dx: Float, dy: Float): Boolean { cover.translationX = (cover.translationX - dx).coerceIn(-cover.width * 0.6f, cover.width * 0.6f); return true }
            override fun onFling(x: MotionEvent?, y: MotionEvent, vx: Float, vy: Float): Boolean { if (abs(vy) > abs(vx) && vy > 0) { runter = true; a.spielerZu() }; return true }
        })
        cover.setOnTouchListener { _, e -> g.onTouchEvent(e); if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { val x = cover.translationX; cover.animate().translationX(0f).setDuration(180).start(); if (!runter && abs(x) > cover.width * 0.24f && e.actionMasked == MotionEvent.ACTION_UP) { if (x < 0) sp.naechster() else sp.zurueck() } }; true }
        buehne = object : FrameLayout(a) { override fun onLayout(ch: Boolean, l: Int, o: Int, r: Int, u: Int) { val s = minOf(r - l, u - o); val x = (r - l - s) / 2; val y = (u - o - s) / 2; cover.layout(x, y, x + s, y + s); textFeld.layout(0, 0, r - l, u - o); klang?.layout(0, 0, r - l, u - o) }
            override fun onMeasure(b: Int, h: Int) { super.onMeasure(b, h); val s = minOf(measuredWidth, measuredHeight); cover.measure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY)); textFeld.measure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)); klang?.measure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)) } }.apply { addView(cover); addView(textFeld) }
        val kopf = a.waagrecht(a.bild(R.drawable.i_ab, "Spieler schließen") { a.spielerZu() }, ausgang.apply { layoutParams = lp(0, SOVIEL, 1f) }, klangKnopf, a.bild(R.drawable.i_mehr, "Mehr") { mehrBlatt() }).apply { setPadding(a.dp(6), a.dp(4), a.dp(6), a.dp(2)) }
        val unten = a.senkrecht().apply { setPadding(a.dp(24), 0, a.dp(24), a.dp(8))
            addView(a.waagrecht().apply { addView(a.senkrecht(name, wer.apply { setPadding(0, a.dp(7), 0, a.dp(9)); setOnClickListener { sp.titel?.let { x -> if (x.istKapitel) buchOeffnen(a, x) else if (x.wort) App.podcasts.abos.firstOrNull { it.id == x.albumId }?.let { a.auf(PodcastSeite(a, it)) } else a.auf(KuenstlerSeite(a, x.kuenstler)) } } }), lp(0, SOVIEL, 1f)); addView(herz) })
            addView(welle, lp(VOLL, SOVIEL, o = a.dp(1))); addView(a.waagrecht().apply { gravity = Gravity.CENTER_VERTICAL; addView(links); addView(sprung("−15", "15 Sekunden zurück", -15_000)); addView(mitte, lp(0, SOVIEL, 1f, a.dp(4), 0, a.dp(4))); addView(sprung("+15", "15 Sekunden vor", 15_000)); addView(rechts) }, lp(VOLL, SOVIEL))
            addView(a.waagrecht().apply { gravity = Gravity.CENTER; addView(zufall); addView(View(a), lp(0, 1, 1f)); addView(a.bild(R.drawable.i_zurueck, "Voriger Titel", F.TEXT, 62, 15) { sp.zurueck() }); addView(play, lp(a.dp(76), a.dp(76), l = a.dp(10), r = a.dp(10))); addView(a.bild(R.drawable.i_weiter, "Nächster Titel", F.TEXT, 62, 15) { sp.naechster() }); addView(View(a), lp(0, 1, 1f)); addView(wieder) }, lp(VOLL, SOVIEL, o = a.dp(4), u = a.dp(8)))
            val gw = GestureDetector(a, object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true
                override fun onSingleTapUp(e: MotionEvent): Boolean { schlangeAuf(); return true }
                override fun onScroll(x: MotionEvent?, y: MotionEvent, dx: Float, dy: Float): Boolean { gleich.translationX -= dx; gleich.alpha = (1f - abs(gleich.translationX) / (gleich.width * 0.5f)).coerceIn(0.2f, 1f); return true } })
            gleich.setOnTouchListener { _, e -> gw.onTouchEvent(e); if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { val x = gleich.translationX; gleich.animate().translationX(0f).alpha(1f).setDuration(160).start(); if (abs(x) > gleich.width * 0.22f && e.actionMasked == MotionEvent.ACTION_UP) gleichWeg() }; true }
            gleich.setOnClickListener { schlangeAuf() }          // für TalkBack
            addView(gleich, lp(VOLL, SOVIEL))
            addView(a.waagrecht().apply { for (w in listOf(textKnopf, a.werkzeug(R.drawable.i_eq, "Equalizer") { klangBlatt(a) }.apply { setOnLongClickListener { a.equalizer(); true } }, blende, timer, anlage, a.werkzeug(R.drawable.i_schlange, "Schlange") { schlangeAuf() })) addView(w, lp(0, a.dp(62), 1f)) }) }
        val z = a.waagrecht().apply { gravity = Gravity.CENTER; addView(angaben) }
        val rolle = ScrollView(a); randWeg = if (quer) listOf(kopf, rolle, strich) else listOf(kopf, z, unten, strich)
        val ganz = if (quer) a.senkrecht(kopf).apply { addView(a.waagrecht().apply { addView(buehne, lp(0, VOLL, 0.8f, a.dp(20), 0, 0, a.dp(12))); addView(strich, lp(a.dp(28), VOLL)); addView(rolle.apply { addView(a.senkrecht(z, unten)) }, lp(0, VOLL, 1.2f)) }, lp(VOLL, 0, 1f)) }
        else a.senkrecht(kopf).apply { addView(a.waagrecht().apply { addView(buehne, lp(0, VOLL, 1f, a.dp(24), a.dp(6), 0, a.dp(7))); addView(strich, lp(a.dp(24), VOLL)) }, lp(VOLL, 0, 1f)); addView(z, lp(VOLL, SOVIEL, u = a.dp(5))); addView(unten) }
        ganz.setBackgroundColor(F.GRUND); ganz.isClickable = true
        if (a.e.klangbild) klangSetzen(true)
        return ganz
    }

    private val uhr = object : Runnable { override fun run() { if (zu) return; zeit(); v.postDelayed(this, if (sp.spielt) 250 else 700) } }
    private var laeuftUhr = false; private var zu = false
    fun ende() { zu = true }
    private fun zeit() {
        // Leiste: das Handy jede Sekunde, eine Anlage seltener (jede Frage geht durchs WLAN) – und sofort, wenn der Ausgang wechselt
        val j = android.os.SystemClock.elapsedRealtime(); val von = sp.box?.ort ?: ""; if (von != lautVon || j - lautUhr > (if (sp.box == null) 1000 else 8000)) { if (von != lautVon) strich.stand = -1f; lautVon = von; lautUhr = j; a.laut.nachsehen() }
        val d = sp.dauerMs; val p = if (zieht >= 0) (zieht * d).toLong() else sp.positionMs; val t = sp.titel
        val zl = zeitText(p); val zr = if (d > 0) "-" + zeitText((d - p).coerceAtLeast(0)) else ""; if (links.text.toString() != zl) links.text = zl; if (rechts.text.toString() != zr) rechts.text = zr
        welle.setzen(t?.let { a.bib.angaben(it.id)?.welle }, if (d > 0) (sp.positionMs / d.toFloat()).coerceIn(0f, 1f) else 0f)
        welle.schleife = if (sp.motor.schleifeB != -1L && d > 0) Pair(sp.motor.schleifeA / d.toFloat(), abs(sp.motor.schleifeB) / d.toFloat()) else null
        welle.kapitel(sp.kapitel, d)
        val s = sp.schlafBis; val txt = when { s > 0 -> "Pause in ${zeitText(s - System.currentTimeMillis())}"; sp.schlafNachTitel -> "Pause nach diesem Titel"; sp.uebergang.isNotEmpty() && d - p < 40_000 -> "gleich: ${sp.schlange.kommt?.name ?: ""}"; else -> "" }; if (mitte.text.toString() != txt) mitte.text = txt
        songtext?.takeIf { it.mitZeiten && textFeld.visibility == View.VISIBLE }?.let { x -> val z = x.zeileBei(p + 250); if (z != zeileJetzt) { zeilen.getOrNull(zeileJetzt)?.let { it.setTextColor(F.MATT) }; zeileJetzt = z; zeilen.getOrNull(z)?.let { w -> w.setTextColor(F.HELL); (textFeld.getChildAt(0) as? ScrollView)?.smoothScrollTo(0, w.top - textFeld.height / 3) } } }
    }

    override fun auffrischen() {
        val t = sp.titel ?: run { a.spielerZu(); return }
        if (name.text.toString() != t.name) name.text = t.name; wer.text = listOf(t.kuenstler, t.album).filter { it.isNotEmpty() }.joinToString(" · ")
        App.bilder.zeigen(cover, t.cover, t.album, 1000)
        val fav = a.bib.istFavorit(t); herz.setImageResource(if (fav) R.drawable.i_herz_voll else R.drawable.i_herz); herz.contentDescription = if (fav) "Kein Favorit mehr" else "Favorit"
        play.setImageResource(if (sp.spielt) R.drawable.i_pause else R.drawable.i_play); play.contentDescription = if (sp.spielt) "Pause" else "Abspielen"; play.alpha = if (sp.laedt) 0.6f else 1f
        val gl = sp.schlange.kommt?.takeIf { it !== sp.schlange.jetzt }?.let { "Als Nächstes: ${it.name} · ${it.kuenstler}" } ?: "Danach ist Schluss"; if (gleich.text.toString() != gl) { gleich.text = gl; gleich.contentDescription = "$gl. Tippen öffnet die Warteschlange." }
        for (w in listOf(zufall, wieder)) w.visibility = if (t.istKapitel) View.INVISIBLE else View.VISIBLE
        zufall.farbe(if (sp.schlange.zufall) F.GOLD else F.MATT); wieder.farbe(if (sp.schlange.wiederholung != Wiederholung.AUS) F.GOLD else F.MATT); wieder.setImageResource(if (sp.schlange.wiederholung == Wiederholung.EINS) R.drawable.i_schleife1 else R.drawable.i_schleife)
        val x = a.bib.angaben(t.id); val s = listOfNotNull(x?.bpm?.takeIf { it > 0 }?.let { "${Math.round(it)} BPM" }, x?.tonart?.ifEmpty { null }?.let { "${tonartText(it)} · ${camelot(it)}" }).joinToString("   "); val kap = sp.kapitel.isNotEmpty(); val ang = if (kap) sp.kapitelJetzt?.name ?: "${sp.kapitel.size} Kapitel" else if (s.isEmpty()) (if (x == null) "wird analysiert …" else "ohne festen Beat") else s
        if (angaben.text.toString() != ang) angaben.text = ang; angaben.contentDescription = if (kap) "Kapitel: $ang" else null; angaben.visibility = if (t.wort && !kap) View.INVISIBLE else View.VISIBLE
        ausgang.text = if (sp.laedt) "lädt …" else if (sp.motor.puffert) "wartet aufs Netz …" else "über ${sp.ausgangName()}"; ausgang.setTextColor(if (sp.box != null) F.GOLD else F.MATT)
        werkzeugAn(timer, sp.schlafBis > 0 || sp.schlafNachTitel); werkzeugAn(anlage, sp.box != null); werkzeugAn(blende, a.e.blende.art != BlendArt.AUS); werkzeugAn(textKnopf, textFeld.visibility == View.VISIBLE)
        if (textFeld.visibility == View.VISIBLE && textVon != t.id) textHolen(t)
        if (!laeuftUhr) { laeuftUhr = true; v.post(uhr) } else zeit()
    }

    // ---- Songtext ----
    override fun zurueck(): Boolean { if (voll) { vollbild(false); return true }; if (textFeld.visibility == View.VISIBLE) { textUmschalten(); return true }; return false }
    private fun textUmschalten() { val an = textFeld.visibility != View.VISIBLE; textFeld.visibility = if (an) View.VISIBLE else View.GONE; deckkraft(); if (an) sp.titel?.let { textHolen(it) }; auffrischen() }
    private fun textHolen(t: Titel) {
        if (textVon == t.id && textFeld.childCount > 0) return
        textVon = t.id; songtext = null; zeilen.clear(); zeileJetzt = -2; textFeld.removeAllViews(); textFeld.addView(a.text("Sucht den Text …", 15f, F.MATT).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(VOLL, VOLL))
        App.im { val x = App.quellen.songtext(t); App.oben { if (textVon != t.id) return@oben; textFeld.removeAllViews()
            if (x == null) { textFeld.addView(leer(a, R.drawable.i_text, "Kein Text gefunden", if (a.e.textNetz) "Oder das Stück kommt ohne Worte aus." else "Die Suche im Netz ist ausgeschaltet.")); return@oben }
            songtext = x; val s = a.senkrecht().apply { setPadding(a.dp(4), a.dp(20), a.dp(4), a.dp(120)) }
            for ((ms, z) in x.zeilen) { val w = a.text(z.ifEmpty { " " }, 20f, if (x.mitZeiten) F.MATT else F.TEXT, MITTEL).apply { setPadding(0, a.dp(8), 0, a.dp(8)); setLineSpacing(0f, 1.1f); if (ms >= 0) setOnClickListener { sp.springe(ms) } }; zeilen += w; s.addView(w) }
            s.addView(a.text("Quelle: ${x.woher}", 12f, 0xFF6E6656.toInt()).apply { setPadding(0, a.dp(20), 0, 0) }); textFeld.addView(ScrollView(a).apply { addView(s); isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(a.dp(40)) }, FrameLayout.LayoutParams(VOLL, VOLL)) } }
    }

    // ---- Kleine Blätter ----
    private fun geste(was: String) { when (was) { "favorit" -> sp.titel?.let { a.bib.favorit(it); huepfen() }; "pause" -> sp.umschalten(); "menue" -> sp.titel?.let { titelMenue(a, it) }; "text" -> textUmschalten(); "album" -> sp.titel?.let { t -> a.bib.platteVon(t)?.let { a.auf(AlbumSeite(a, it)) } }; "liste" -> sp.titel?.let { inListe(a, listOf(it)) }; "schlange" -> schlangeAuf() } }
    private fun schlangeAuf() { a.auf(SchlangeSeite(a)) }
    private fun mehrBlatt() { val t = sp.titel ?: return; if (t.wort) { folgenMenue(a, t); return }; Blatt(a, t.name, t.kuenstler).zeile(R.drawable.i_wuerfel, "30 ähnliche Lieder spielen", "kommen gleich nach diesem") { aehnlicheSpielen(a, t) }.also { b -> a.bib.angaben(t.id)?.takeIf { it.bpm > 0 }?.let { x -> b.zeile(R.drawable.i_uhr, "Tempo stimmt nicht", "erkannt: ${Math.round(x.bpm)} BPM") { tempoBlatt(a, t) } } }.zeile(R.drawable.i_uhr, "BPM tippen", "im Takt mittippen, Mukke zählt das Tempo") { klopfBlatt(a) }.zeile(R.drawable.i_uhr, "Üben: Tempo und Schleife", "langsamer spielen, eine Stelle wiederholen") { uebenBlatt(a) }.zeile(R.drawable.i_blende, "Eine Stunde dazu", "passende Titel aus deiner Sammlung") { stundeBlatt(a, t.name, listOf(t)) }.also { b -> teilZeilen(a, b, t) }.zeile(R.drawable.i_platte, "Album öffnen") { a.bib.platteVon(t)?.let { a.auf(AlbumSeite(a, it)) } ?: sp.hinweis("Zu diesem Titel gibt es kein Album") }.zeile(R.drawable.i_person, "Künstler öffnen") { a.auf(KuenstlerSeite(a, t.kuenstler)) }
        .zeile(R.drawable.i_plus, "Zu Playlist hinzufügen") { inListe(a, listOf(t)) }.zeile(R.drawable.i_laden, if (a.bib.istOffline(t)) "Liegt auf dem Handy" else "Offline verfügbar machen") { if (!a.bib.istOffline(t)) { App.lader.titel(listOf(t)); sp.hinweis("Wird geladen") } else sp.hinweis("Liegt schon auf dem Handy") }.zeile(R.drawable.i_schlange, "Warteschlange als Playlist sichern") { a.eingabeFeld("Neue Playlist", "", "Name") { n -> a.bib.listeNeu(n, sp.schlange.titel.map { it.id }); sp.hinweis("„$n“ gesichert") } }.zeile(R.drawable.i_neu, "Neu anhören lassen", "Tempo, Tonart und Übergänge nochmal bestimmen") { a.bib.angabenWeg(t.id); App.analyse.vorziehen(t); auffrischen(); sp.hinweis("Mukke hört sich den Titel nochmal an") }.zeigen() }
    private fun passendBlatt() { val t = sp.titel ?: return; val x = a.bib.angaben(t.id); if (x == null) { sp.hinweis("Mukke analysiert den Titel gerade noch"); return }
        Blatt(a, "Passt zu diesem Titel", "Ähnliches Tempo und harmonisch passende Tonart (${camelot(x.tonart).ifEmpty { "?" }})").zeile(R.drawable.i_play, "Danach passend weiterspielen", "ersetzt, was in der Warteschlange noch kommt") { App.im { val l = Dienst.liste("passend"); App.oben { if (l.isEmpty()) sp.hinweis("Noch zu wenige Titel angehört") else sp.danach(l) } } }
            .zeile(R.drawable.i_listen, "Passende Titel zeigen") { a.auf(TitelSeite(a, "Passt zu ${t.name}") { Mischung.passendZu(t, a.bib.sichtbar(emptySet())) { a.bib.angaben(it) } }) }
            .zeile(R.drawable.i_handpan, "Diese Tonart merken als meine Handpan", if (a.e.handpan.isEmpty()) "dann findet Mukke Titel zum Mitspielen" else "jetzt: ${tonartText(a.e.handpan)}") { if (x.tonart.isNotEmpty()) { a.e.handpan = x.tonart; sp.hinweis("Handpan: ${tonartText(x.tonart)}") } }.zeigen() }
}

fun MainActivity.werkzeug(b: Int, s: String, tipp: () -> Unit) = senkrecht().apply { gravity = Gravity.CENTER; background = tippbar(null, dp(24).toFloat()); contentDescription = s; isFocusable = true; setOnClickListener { tipp() }; addView(ImageView(context).apply { setImageResource(b); farbe(F.MATT) }, lp(dp(24), dp(24))); addView(passend(s, 10.5f, F.MATT), lp(SOVIEL, SOVIEL, o = dp(6))) }
fun werkzeugAn(w: LinearLayout, an: Boolean) { val f = if (an) F.GOLD else F.MATT; (w.getChildAt(0) as ImageView).farbe(f); (w.getChildAt(1) as TextView).setTextColor(f); w.isSelected = an }

fun uebergangBlatt(a: MainActivity) {
    val e = a.e; val b = Blatt(a, "Übergang zum nächsten Titel"); val zeilen = a.senkrecht()
    val info = a.text("", 13f, F.MATT).apply { setLineSpacing(0f, 1.2f) }; val sek = a.text("", 15f, F.HELL, MITTEL); val knoepfe = HashMap<BlendArt, TextView>()
    fun zeigen() { for ((k, c) in knoepfe) c.chipAn(k == e.blende.art); info.text = when (e.blende.art) { BlendArt.KLUG -> "Mukke hört, wie der Titel endet und der nächste beginnt: Ausklänge laufen darunter aus, ruhige Intros kommen früher, ähnliche Tempi treffen sich auf dem Beat und die Bässe tauschen sauber."; BlendArt.FEST -> "Immer gleich lang überblenden."; BlendArt.AUS -> "Titel folgen ohne Pause direkt aufeinander." }; zeilen.alpha = if (e.blende.art == BlendArt.AUS) 0.35f else 1f }
    b.dazu(a.waagrecht().apply { for (k in listOf(BlendArt.KLUG, BlendArt.FEST, BlendArt.AUS)) addView(a.chip(k.text, false) { e.blendArt = k.name; a.sp.naechstesNeu(); zeigen(); a.sp.melden() }.also { knoepfe[k] = it }, lp(0, SOVIEL, 1f, r = a.dp(8))) }).dazu(info)
    zeilen.addView(a.waagrecht().apply { addView(a.text("Länge", 15f), lp(0, SOVIEL, 1f)); addView(sek) }, lp(VOLL, SOVIEL, o = a.dp(12)))
    zeilen.addView(Regler(a, 2, 12, e.blendSekunden, 6, { sek.text = if (e.blende.art == BlendArt.KLUG) "bis zu $it Sekunden" else "$it Sekunden" }) { e.blendSekunden = it; a.sp.naechstesNeu() })
    b.dazu(zeilen); b.inhalt.addView(schalter(a, "Alben am Stück lassen", "Übergänge, die der Künstler so gewollt hat, bleiben", e.albumLassen) { e.albumLassen = it; a.sp.naechstesNeu() })
    b.inhalt.addView(schalter(a, "Tempo leicht anpassen", "Der neue Titel startet im Tempo des alten und kehrt unhörbar langsam zurück", e.tempoZiehen) { e.tempoZiehen = it; a.sp.naechstesNeu() })
    b.inhalt.addView(schalter(a, "Auch beim Umschalten überblenden", "Startest du etwas anderes, geht die laufende Musik weich darin über", e.weichWechseln) { e.weichWechseln = it })
    b.inhalt.addView(schalter(a, "Gleiche Lautstärke", "alle Titel klingen gleich laut", e.gleichLaut) { e.gleichLaut = it; a.sp.lautstaerkeNeu() }); zeigen(); b.zeigen()
}
fun schalter(a: MainActivity, s: String, info: String, an: Boolean, dann: (Boolean) -> Unit): View { var ist = an; val punkt = View(a); val bahn = FrameLayout(a).apply { addView(punkt, FrameLayout.LayoutParams(a.dp(20), a.dp(20)).apply { gravity = Gravity.CENTER_VERTICAL; leftMargin = a.dp(3) }) }
    fun zeigen(x: Boolean) { bahn.background = flaeche(if (ist) F.GOLD else F.LINIE, a.dp(13).toFloat()); punkt.background = flaeche(if (ist) F.GRUND else F.MATT, a.dp(10).toFloat()); val z = if (ist) a.dp(20).toFloat() else 0f; if (x) punkt.animate().translationX(z).setDuration(130).start() else punkt.translationX = z }
    zeigen(false)
    return a.waagrecht().apply { minimumHeight = a.dp(56); setPadding(a.dp(20), a.dp(9), a.dp(20), a.dp(9)); background = tippbar(null, 0f); contentDescription = "$s, ${if (ist) "an" else "aus"}"
        addView(a.senkrecht(a.text(s, 16f)).apply { if (info.isNotEmpty()) addView(a.text(info, 13f, F.MATT).apply { setLineSpacing(0f, 1.1f) }, lp(VOLL, SOVIEL, o = a.dp(3))) }, lp(0, SOVIEL, 1f, r = a.dp(14))); addView(bahn, lp(a.dp(46), a.dp(26)))
        setOnClickListener { ist = !ist; zeigen(true); contentDescription = "$s, ${if (ist) "an" else "aus"}"; dann(ist) } } }

/** Alle Kapitel: tippen springt hin. */
fun kapitelBlatt(a: MainActivity) { val l = a.sp.kapitel; val nr = Kapitelwerk.bei(l, a.sp.positionMs); val b = Blatt(a, "Kapitel", a.sp.titel?.name ?: "")
    val vorn = a.sp.titel?.istKapitel != true; if (vorn) b.inhalt.addView(werbungSchalter(a)); l.forEachIndexed { i, k -> b.zeile(0, k.name, zeitText(k.ms) + (if (k.werbung) " · Werbung" else ""), i == nr) { a.sp.springe(k.ms) } }; b.zeigen()
    b.inhalt.getChildAt(nr + if (vorn) 1 else 0)?.let { v -> v.post { v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height), true) } } }
fun werbungSchalter(a: MainActivity) = schalter(a, "Werbung überspringen", "geht, wenn der Podcast sie als eigenes Kapitel kennzeichnet", a.e.werbungWeg) { a.e.werbungWeg = it }

/** Bass, Mitten, Höhen – gemerkt je Kopfhörer, Box und Anlage. */
fun klangBlatt(a: MainActivity) { val k = a.sp.klang; val w = intArrayOf(k.bass, k.mitte, k.hoehen)
    val b = Blatt(a, "Equalizer", if (a.e.ausgangMerken) "Gilt für: ${a.sp.box?.name ?: a.sp.lokalName()}. Mukke merkt sich den Klang für jedes Gerät." else "Gilt überall. Wirkt auch auf WLAN-Anlagen.")
    listOf("Bass", "Mitten", "Höhen").forEachIndexed { i, n -> val t = a.text("", 14f, F.GOLD); b.dazu(a.waagrecht().apply { addView(a.text(n, 15f), lp(0, SOVIEL, 1f)); addView(t) })
        b.dazu(Regler(a, -12, 12, w[i], 0, { w[i] = it; t.text = (if (it > 0) "+$it" else if (it < 0) "−${-it}" else "0") + " dB"; a.sp.klangSetzen(w[0], w[1], w[2], false) }) { a.sp.klangSetzen(w[0], w[1], w[2]) }.apply { was = n }) }
    b.zeile(R.drawable.i_eq, "Equalizer-App öffnen", "wirkt zusätzlich, nur auf dem Handy. Schneller: Equalizer-Taste gedrückt halten") { a.equalizer() }.zeigen() }

fun schlafBlatt(a: MainActivity) { val b = Blatt(a, "Einschlafen", "Die Musik wird in der letzten Dreiviertelminute langsam leiser."); var m = 30; val t = a.text("", 24f, F.HELL, LICHT).apply { gravity = Gravity.CENTER }
    b.dazu(t); b.dazu(Regler(a, 1, 24, 6, 6, { m = it * 5; t.text = if (m >= 60) "${m / 60} Std ${m % 60} Min" else "$m Minuten" }) { }); b.dazu(a.knopf("Los", true, R.drawable.i_mond) { b.zu(); a.sp.schlafen(m) }); b.zeile(R.drawable.i_note, "Nach diesem Titel anhalten", an = a.sp.schlafNachTitel) { a.sp.schlafen(-1) }; if (a.sp.schlafBis > 0 || a.sp.schlafNachTitel) b.zeile(R.drawable.i_zu, "Timer ausschalten") { a.sp.schlafen(0) }; b.zeigen() }

/** Lautstärke mit − und + außen: ein Tipp ist genau ein Schritt, gedrückt halten läuft weiter. [setzen] läuft im Hintergrund, es zählt immer der letzte Wert. */
@SuppressLint("ClickableViewAccessibility")
fun lautRegler(a: MainActivity, name: String, bis: Int, wert: Int, wer: String = "", setzen: (Int) -> Unit): View {
    val text = a.text("", 14f, F.MATT, zeilen = 1).apply { setPadding(a.dp(8), a.dp(6), a.dp(8), 0) }
    val soll = java.util.concurrent.atomic.AtomicInteger(-1); val laeuft = java.util.concurrent.atomic.AtomicBoolean(false)
    fun los(n: Int) { a.laut.vergessen(); soll.set(n); if (laeuft.compareAndSet(false, true)) App.im { try { while (true) { val v = soll.getAndSet(-1); if (v < 0) break; setzen(v); App.echo("Lautstärke $name $v") } } catch (_: Exception) { App.oben { a.sp.hinweis("$name nimmt die Lautstärke nicht an") } } finally { laeuft.set(false); if (soll.get() >= 0) los(soll.get()) } } }
    val r = Regler(a, 0, bis, wert, wert.coerceIn(0, bis), { text.text = "$name: Lautstärke $it" + if (bis != 100) " von $bis" else "" }) { los(it) }
    if (wer.isNotEmpty()) a.lautRegler[wer] = { if (r.isAttachedToWindow) r.setzen(Math.round(it * bis / 100f)) }
    fun knopf(um: Int, bild: Int, was: String) = a.bild(bild, "$name $was", F.GOLD, 44, 12) { r.setzen(r.wert + um); los(r.wert) }.apply {
        val weiter = object : Runnable { override fun run() { if (!isPressed || !isAttachedToWindow) return; r.setzen(r.wert + um); los(r.wert); postDelayed(this, 110) } }
        setOnLongClickListener { post(weiter); true } }
    return a.senkrecht(text, a.waagrecht().apply { gravity = Gravity.CENTER_VERTICAL; addView(knopf(-1, R.drawable.i_minus, "leiser")); addView(r, lp(0, SOVIEL, 1f)); addView(knopf(1, R.drawable.i_plus, "lauter")) })
}

fun boxBlatt(a: MainActivity) {
    val b = Blatt(a, "Wo soll es spielen?", "WiiM und andere Lautsprecher im selben WLAN. Überblenden und gleiche Lautstärke klingen dort genauso. Die Anlage hat einige Sekunden Vorrat, darum wirken Tasten dort verzögert; Pause greift sofort. Läuft eine Anlage, kannst du weitere und auch Bluetooth dazunehmen.")
    b.zeile(R.drawable.i_handy, "Dieses Handy", "Lautsprecher, Kopfhörer oder Bluetooth", a.sp.box == null) { if (a.sp.box != null) a.sp.ausgeben(null) }
    val zusammen = listOfNotNull(a.sp.box) + a.sp.mitspieler
    for (g in a.sp.gruppen()) { val an = g.laeuft(zusammen); val z = a.menueZeile(R.drawable.i_box, g.name, if (an) "Gruppe spielt · tippen schaltet ab" else "Gruppe · tippen: alle zusammen · halten: vergessen", an) { b.zu(); if (an) a.sp.ausgeben(null) else a.sp.gruppeAn(g) }
        z.setOnLongClickListener { b.zu(); a.frage("Gruppe vergessen?", "„${g.name}“ verschwindet aus der Liste. Die Anlagen selbst bleiben.", "Vergessen") { App.einst.boxGruppen = BoxGruppe.schreiben(a.sp.gruppen().filter { it != g }) }; true }; b.inhalt.addView(z) }
    if (zusammen.size > 1 && a.sp.gruppen().none { it.laeuft(zusammen) }) b.zeile(R.drawable.i_plus, "Als Gruppe merken", zusammen.joinToString(" + ") { it.name } + ", dann mit einem Tipp") { val g = BoxGruppe.von(zusammen); a.eingabeFeld("Name der Gruppe", g.name, "Wohnung") { n -> App.einst.boxGruppen = BoxGruppe.schreiben(a.sp.gruppen() + g.copy(name = n.trim().ifEmpty { g.name })); a.sp.hinweis("Gruppe gemerkt. Sie steht jetzt oben bei den Anlagen") } }
    val feld = a.senkrecht(); val sucht = a.text("Sucht im WLAN …", 14f, F.MATT).apply { setPadding(a.dp(20), a.dp(14), a.dp(20), a.dp(14)) }; b.inhalt.addView(feld)
    // feste Höhe, und alles Nachgeladene kommt ganz unten dazu: Sonst rutschen die Zeilen unter dem Finger weg
    b.inhalt.minimumHeight = a.resources.displayMetrics.heightPixels; val fund = a.senkrecht()
    if (a.sp.box != null) {
        val an = a.sp.motor.lokalAn; feld.addView(a.menueZeile(R.drawable.i_handy, "${a.sp.lokalName()} spielt mit", if (an) "zusammen mit der Anlage · tippen beendet" else "Bluetooth, Kopfhörer oder Handy zugleich mit der Anlage", an) { b.zu(); if (!an && a.sp.zweitBox != null) a.sp.zweitWeg(); a.sp.lokal(!an) })
        if (an || a.sp.zweitBox != null || a.sp.mitspieler.isNotEmpty()) feld.addView(a.menueZeile(R.drawable.i_blende, "Gleichlauf", "messen mit Testton, Regler") { b.zu(); gleichlaufBlatt(a) })
    }
    a.sp.box?.let { x -> feld.addView(a.menueZeile(R.drawable.i_box, x.name, "spielt gerade", true) { })
        // je Lautsprecher, der gerade spielt, ein eigener Regler
        val halter = a.senkrecht().apply { setPadding(a.dp(12), a.dp(4), a.dp(12), 0) }; b.inhalt.addView(halter)
        val alle = listOf(x) + listOfNotNull(a.sp.zweitBox) + a.sp.mitspieler
        for (y in alle) { if (y.lautstaerke.isEmpty()) continue; val platz = a.senkrecht().apply { minimumHeight = a.dp(76) }; halter.addView(platz); App.im { try { val v = a.sp.boxenLaut(listOf(y))[y.ort] ?: return@im; App.oben { platz.addView(lautRegler(a, y.name, 100, v, y.ort) { n -> a.sp.boxLaut(y, n) }) } } catch (_: Exception) { } } }
        if (a.sp.motor.lokalAn) { val am = a.getSystemService(android.media.AudioManager::class.java); val art = android.media.AudioManager.STREAM_MUSIC; halter.addView(lautRegler(a, a.sp.lokalName(), am.getStreamMaxVolume(art), am.getStreamVolume(art), "handy") { n -> am.setStreamVolume(art, n, 0) }) } }
    b.zeigen()
    // Läuft schon eine Anlage, lassen sich weitere WiiM-Anlagen dazukoppeln: Tippen = spielt mit, gedrückt halten = nur dort
    val haupt = a.sp.box; val schon = HashSet<String>(); a.sp.mitspieler.mapTo(schon) { Wiim.ip(it) }
    // Anlagen, die Mukke angemacht hat und die vielleicht noch laufen: hier lassen sie sich immer abschalten
    for (x in a.sp.verwaiste()) { val z = a.menueZeile(R.drawable.i_box, "${x.name} ausschalten", "wird geprüft …", true) { b.zu(); a.sp.hinweis("${x.name} wird ausgeschaltet …"); a.sp.abschalten(listOf(x)) }; feld.addView(z)
        val info = ((z as android.view.ViewGroup).getChildAt(1) as android.view.ViewGroup).getChildAt(1) as TextView
        App.im { val s = Dlna.spielt(x); if (s == false) a.sp.eingeschaltet(x, false); App.oben { info.text = when (s) { true -> "spielt noch, ist aber nicht mehr mit Mukke verbunden"; false -> "ist schon aus"; else -> "antwortet gerade nicht" } } } }
    if (haupt != null) b.zeile(R.drawable.i_zu, "Alle Anlagen ausschalten", "hält die Musik an und trennt alle Boxen") { a.sp.hinweis("Wird ausgeschaltet …"); a.sp.allesAus() }
    val gezeigt = HashSet<String>()
    fun zeile(x: Box): View { if (haupt == null) return a.menueZeile(R.drawable.i_box, x.name) { b.zu(); a.sp.ausgeben(x) }
        a.sp.zweitBox?.let { y -> if (y.ort == x.ort) return a.menueZeile(R.drawable.i_box, x.name, "spielt mit, getrennt beschickt · tippen trennt", true) { b.zu(); a.sp.zweitWeg() } }
        val an = Wiim.ip(x) in schon; lateinit var z: View
        z = a.menueZeile(R.drawable.i_box, x.name, if (an) "spielt mit · tippen trennt" else "tippen: spielt mit · halten: nur hier", an) {
            a.sp.koppeln(x, !an) { ok -> if (ok) { if (an) schon.remove(Wiim.ip(x)) else schon.add(Wiim.ip(x)); val i = fund.indexOfChild(z); if (i >= 0) { fund.removeViewAt(i); fund.addView(zeile(x), i) } } else if (!an) { b.zu(); a.frage("Getrennt senden?", "„${x.name}“ lässt sich nicht koppeln. Mukke kann ihr einen eigenen Strom schicken; den Gleichlauf stellst du dann mit Regler oder Testton ein.", "Getrennt senden") { if (a.sp.motor.lokalAn) a.sp.lokal(false); a.sp.zweitDazu(x) } } } }
        z.setOnLongClickListener { b.zu(); a.sp.ausgeben(x); true }; return z }
    b.zeile(R.drawable.i_plus, "Nicht dabei? Adresse eingeben", "IP-Adresse der Anlage, z. B. 192.168.0.23") { a.eingabeFeld("Adresse der Anlage", if (App.pruefstand) "http://10.0.2.2:4540/d.xml" else "", "192.168.0.23") { t -> a.sp.hinweis("Fragt nach …"); App.im {
        val u = t.trim(); val orte = if (u.startsWith("http")) listOf(u) else listOf("http://$u:49152/description.xml", "http://$u:59152/description.xml", "http://$u:1400/xml/device_description.xml")
        val x = orte.filter { imHeimnetz(it) }.firstNotNullOfOrNull { Dlna.box(it) }; App.oben { if (x == null) a.sp.hinweis("Unter dieser Adresse antwortet keine Anlage") else if (a.sp.box == null) a.sp.ausgeben(x) else { if (a.sp.motor.lokalAn) a.sp.lokal(false); a.sp.zweitDazu(x) } } } } }
    b.inhalt.addView(fund); b.inhalt.addView(sucht)
    App.im { if (haupt != null) { schon.addAll(Wiim.mitspieler(haupt))
            // gekoppelte Boxen melden sich bei der Suche oft nicht selbst: gleich zeigen, damit man sie trennen kann
            for (ip in schon.toList()) { val x = (a.sp.mitspieler + a.sp.bekannteBoxen()).firstOrNull { Wiim.ip(it) == ip } ?: Dlna.box("http://$ip:49152/description.xml") ?: continue; App.oben { if (gezeigt.add(x.ort)) fund.addView(zeile(x)) } } }
        var n = 0; try { Dlna.suchen { x -> n++; a.sp.boxMerken(x); App.oben { if (x.ort != a.sp.box?.ort && gezeigt.add(x.ort)) fund.addView(zeile(x)) } } } catch (_: Exception) { }; App.oben { if (n == 0 && (haupt != null || gezeigt.isNotEmpty())) { sucht.visibility = View.GONE; return@oben }; sucht.text = if (n == 0) "Nichts gefunden – sind Handy und Anlage im selben WLAN?" else "" ; if (n > 0) sucht.visibility = View.GONE } }
}

fun uebenBlatt(a: MainActivity) { val m = a.sp.motor; val b = Blatt(a, "Üben", "Zum Mitspielen: langsamer machen, ohne dass sich die Tonhöhe ändert, und eine Stelle im Kreis laufen lassen."); val t = a.text("", 15f, F.HELL, MITTEL); val s = a.text("", 14f, F.MATT)
    fun zeigen() { s.text = if (m.schleifeB > 0) "Schleife ${zeitText(m.schleifeA)} bis ${zeitText(m.schleifeB)}" else if (m.schleifeA >= 0) "Anfang ${zeitText(m.schleifeA)} – jetzt „Ende“ tippen" else "Keine Schleife" }
    b.dazu(a.waagrecht().apply { addView(a.text("Tempo", 15f), lp(0, SOVIEL, 1f)); addView(t) }).dazu(Regler(a, 50, 150, (m.tempo * 100).toInt(), 100, { t.text = "$it %" }) { m.tempoSetzen(it / 100f) }).dazu(s)
        .dazu(a.waagrecht().apply { addView(a.knopf("Anfang") { m.schleifeA = a.sp.positionMs; m.schleifeB = -1; zeigen() }, lp(0, SOVIEL, 1f, r = a.dp(8))); addView(a.knopf("Ende") { val p = a.sp.positionMs; if (m.schleifeA in 0 until p - 500) m.schleifeB = p; zeigen() }, lp(0, SOVIEL, 1f, r = a.dp(8))); addView(a.knopf("Aus") { m.schleifeA = -1; m.schleifeB = -1; zeigen() }, lp(0, SOVIEL, 1f)) }); zeigen(); b.zeigen() }

// ------------------------------------------------------------------ Warteschlange
class SchlangeSeite(a: MainActivity) : Seite(a), TitelSicht {
    private val liste = TitelListe(a) { t, i -> titelMenue(a, t) { a.sp.entfernen(i) } }; private lateinit var sicht: ListView; private val info = a.text("", 13f, F.MATT); private var erst = true
    override fun bauen(): View { sicht = listenSicht(a).apply { adapter = liste; wischRechts = "Aus der Schlange"; wischLinks = "Aus der Schlange"; wisch = { _, i, _ -> a.sp.entfernen(i) }; setOnItemClickListener { _, _, i, _ -> a.sp.gehe(i) }; setOnItemLongClickListener { _, _, i, _ -> titelMenue(a, liste.l[i]) { a.sp.entfernen(i) }; true } }; ziehbar(a, sicht, liste) { von, nach -> a.sp.verschieben(von, nach); zeigen() }
        return a.senkrecht(kopfzeile(a, "Warteschlange", true, a.bild(R.drawable.i_blende, "Nach Tempo und Tonart ordnen") { a.sp.flussOrdnen() }, a.bild(R.drawable.i_plus, "Als Playlist sichern") { a.eingabeFeld("Neue Playlist", "", "Name") { n -> a.bib.listeNeu(n, a.sp.schlange.titel.map { it.id }); a.sp.hinweis("„$n“ gesichert") } }), info.apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(8)) }).apply { addView(sicht, lp(VOLL, 0, 1f)) } }
    private fun zeigen() { val l = a.sp.schlange.titel; liste.setzen(ArrayList(l)); val r = l.drop(a.sp.schlange.stelle + 1); info.text = if (r.isEmpty()) "Danach ist Schluss" else "noch ${r.size} Titel · ${dauerText(r.sumOf { it.dauerMs })}" }
    override fun spielerNeu() = zeigen()
    override fun auffrischen() { zeigen(); if (erst) { erst = false; sicht.setSelection((a.sp.schlange.stelle - 1).coerceAtLeast(0)) } }
}
