package de.gansklebrig.mukke

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView

/** Seiten mit Titeln, die den laufenden hervorheben. */
interface TitelSicht { fun spielerNeu() }

fun kopfzeile(a: MainActivity, titel: String, zurueck: Boolean, vararg rechts: View): LinearLayout = a.waagrecht().apply {
    setPadding(a.dp(if (zurueck) 4 else 20), a.dp(8), a.dp(6), a.dp(4)); minimumHeight = a.dp(60)
    if (zurueck) addView(a.bild(R.drawable.i_links, "Zurück") { a.zurueck() })
    addView(a.text(titel, if (zurueck) 20f else 27f, F.HELL, LICHT, 1).apply { tag = "titel" }, lp(0, SOVIEL, 1f, l = if (zurueck) a.dp(4) else 0)); rechts.forEach { addView(it) } }
fun ueberschrift(a: Context, s: String, mehr: String = "", bild: Int = 0, tipp: (() -> Unit)? = null) = a.waagrecht().apply { setPadding(a.dp(20), a.dp(if (tipp == null) 24 else 14), a.dp(12), a.dp(if (tipp == null) 10 else 0)); addView(a.text(s, 17f, F.TEXT, MITTEL).apply { if (bild != 0) { setCompoundDrawablesRelative(a.getDrawable(bild)!!.mutate().also { it.setTint(F.GOLD); it.setBounds(0, 0, a.dp(20), a.dp(20)) }, null, null, null); compoundDrawablePadding = a.dp(9) } }, lp(0, SOVIEL, 1f)); if (tipp != null) addView(a.text(mehr, 14f, F.GOLD).apply { gravity = Gravity.CENTER; minHeight = a.dp(44); setPadding(a.dp(12), 0, a.dp(12), 0); hinter(tippbar(null, a.dp(16).toFloat()), 5); setOnClickListener { tipp() } }) }
fun leer(a: Context, bild: Int, s: String, info: String, knopf: View? = null) = a.senkrecht().apply { gravity = Gravity.CENTER; setPadding(a.dp(36), a.dp(40), a.dp(36), a.dp(40)); addView(ImageView(a).apply { setImageResource(bild); farbe(0xFF5D5340.toInt()) }, lp(a.dp(52), a.dp(52))); addView(a.text(s, 18f, F.TEXT, MITTEL).apply { gravity = Gravity.CENTER }, lp(SOVIEL, SOVIEL, o = a.dp(16))); addView(a.text(info, 14f, F.MATT).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f) }, lp(SOVIEL, SOVIEL, o = a.dp(8), u = a.dp(18))); if (knopf != null) addView(knopf, lp(SOVIEL, SOVIEL)) }

/** Eine Zeile für einen Titel; wird beim Blättern wiederverwendet. */
@SuppressLint("ViewConstructor")
class TitelZeile(private val a: MainActivity, mitCover: Boolean, private val menue: (Titel, Int) -> Unit) : LinearLayout(a) {
    private val cover = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(6) }; private val nr = a.text("", 14f, F.MATT).apply { gravity = Gravity.CENTER }
    private val name = a.text("", 15.5f, F.TEXT, zeilen = 1); private val info = a.text("", 13f, F.MATT, zeilen = 1); private val rechts = a.text("", 12f, F.MATT).apply { gravity = Gravity.END }
    private val herkunft = ImageView(a); private val laeuft = View(a)
    val griff = ImageView(a).apply { setImageResource(R.drawable.i_griff); farbe(F.MATT); scaleType = ImageView.ScaleType.CENTER_INSIDE; val p = a.dp(13); setPadding(p, p, p, p); contentDescription = "Verschieben"; visibility = View.GONE }
    var t: Titel? = null; private set; private var i = 0
    val ort: Int get() = i
    var imWaehlen = false; private set
    /** Liegt [x] auf dem Griff zum Verschieben? Dann ist es kein Wischen. */
    fun amGriff(x: Float) = griff.visibility == View.VISIBLE && x >= griff.left && x <= griff.right
    init {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = a.dp(62); descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        addView(laeuft, lp(a.dp(3), a.dp(34)))
        if (mitCover) addView(cover, lp(a.dp(46), a.dp(46), l = a.dp(13))) else addView(nr, lp(a.dp(40), SOVIEL, l = a.dp(8)))
        addView(a.senkrecht(name, a.waagrecht().apply { addView(herkunft, lp(a.dp(13), a.dp(13), r = a.dp(5))); addView(info, lp(0, SOVIEL, 1f)) }.apply { setPadding(0, a.dp(4), 0, 0) }), lp(0, SOVIEL, 1f, l = a.dp(13)))
        addView(rechts, lp(SOVIEL, SOVIEL, l = a.dp(8))); addView(griff, lp(a.dp(48), VOLL))
        // die Taste ist so hoch wie die Zeile: knapp daneben soll nicht den Titel starten
        addView(a.bild(R.drawable.i_mehr, "Mehr", F.MATT, 48, 12) { t?.let { x -> menue(x, i) } }.apply { scaleType = ImageView.ScaleType.CENTER_INSIDE }, lp(a.dp(48), VOLL))
    }
    fun setzen(x: Titel, ort: Int, mitAlbum: Boolean, gewaehlt: Boolean = false, waehlen: Boolean = false) {
        imWaehlen = waehlen; setBackgroundColor(if (gewaehlt) 0x33C9A961 else 0); translationX = 0f
        t = x; i = ort; val jetzt = a.sp.titel?.id == x.id
        name.text = x.name; name.setTextColor(if (jetzt) F.GOLD else F.TEXT); laeuft.setBackgroundColor(if (jetzt) F.GOLD else 0)
        info.text = if (mitAlbum && x.album.isNotEmpty()) "${x.kuenstler} · ${x.album}" else x.kuenstler
        val off = a.bib.istOffline(x); herkunft.setImageResource(quellenBild(if (off && x.quelle != Quelle.LOKAL) Quelle.LOKAL else x.quelle)); herkunft.farbe(if (off) F.GOLD else 0xFF6E6656.toInt())
        val an = a.bib.angaben(x.id); rechts.text = listOfNotNull(if (x.dauerMs > 0) zeitText(x.dauerMs) else null, an?.let { listOfNotNull(if (it.bpm > 0) "${Math.round(it.bpm)}" else null, it.tonart.ifEmpty { null }).joinToString(" ") }?.ifEmpty { null }).joinToString("\n")
        if (cover.parent != null) App.bilder.zeigen(cover, x.cover, x.album, a.dp(46)) else nr.text = if (x.nr > 0) "${x.nr % 1000}" else "·"
        contentDescription = "${x.name} von ${x.kuenstler}" + if (gewaehlt) ", ausgewählt" else ""
    }
}

/** Liste von Titeln; [marke] beschriftet das Schnellblättern. */
class TitelListe(private val a: MainActivity, private val mitCover: Boolean = true, private val mitAlbum: Boolean = true, private val menue: (Titel, Int) -> Unit = { t, _ -> titelMenue(a, t) }) : BaseAdapter() {
    var l: List<Titel> = emptyList(); private set
    var abschnitt: ((Titel) -> String)? = null; private var nachName: Boolean? = null
    /** Fürs Schnellblättern: der Abschnitt an dieser Stelle; ohne Vorgabe der Anfangsbuchstabe, wenn die Liste nach Namen geordnet ist. */
    fun marke(i: Int): String? { val t = l.getOrNull(i) ?: return null; abschnitt?.let { return it(t) }
        val n = nachName ?: l.asSequence().map { it.name.lowercase() }.zipWithNext().all { (x, y) -> x <= y }.also { nachName = it }; return if (n) anfang(t.name) else null }
    var ziehen: ((TitelZeile, Int) -> Unit)? = null
    // Mehrfachauswahl: gedrückt halten fängt an, danach wählt jeder Tipp dazu oder ab
    val gewaehlt = LinkedHashSet<String>()
    fun gewaehlteTitel() = l.filter { it.id in gewaehlt }
    fun lang(i: Int) { l.getOrNull(i)?.let { umschalten(it) } }
    fun tipp(i: Int): Boolean { if (gewaehlt.isEmpty()) return false; l.getOrNull(i)?.let { umschalten(it) }; return true }
    private fun umschalten(t: Titel) { if (!gewaehlt.remove(t.id)) gewaehlt += t.id; notifyDataSetChanged(); a.auswahlNeu(this) }
    fun alleWaehlen() { l.mapTo(gewaehlt) { it.id }; notifyDataSetChanged(); a.auswahlNeu(this) }
    fun auswahlWeg() { if (gewaehlt.isEmpty()) return; gewaehlt.clear(); notifyDataSetChanged(); a.auswahlNeu(this) }
    fun setzen(neu: List<Titel>) { if (neu == l) { notifyDataSetChanged(); return }; l = neu; nachName = null; notifyDataSetChanged() }
    override fun getCount() = l.size; override fun getItem(i: Int) = l[i]; override fun getItemId(i: Int) = i.toLong()
    @SuppressLint("ClickableViewAccessibility")
    override fun getView(i: Int, alt: View?, eltern: ViewGroup): View { val z = alt as? TitelZeile ?: TitelZeile(a, mitCover, menue); z.setzen(l[i], i, mitAlbum, l[i].id in gewaehlt, gewaehlt.isNotEmpty())
        ziehen?.let { f -> z.griff.visibility = View.VISIBLE; z.griff.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) f(z, i); false } }; return z }
}

/** Android stellt Listen auf den Anfang, sobald ihre Seite kurz aus dem Fenster war. Das hier merkt sich die Stelle und holt sie zurück. */
class Ort(private val l: AbsListView) {
    private var stelle = -1; private var oben = 0
    fun merken() { stelle = if (l.childCount > 0) l.firstVisiblePosition else -1; if (stelle >= 0) oben = l.getChildAt(0).top - l.paddingTop }
    fun zurueck() { val n = l.count; if (stelle in 0 until n) l.setSelectionFromTop(stelle, oben) else if (stelle >= n && n > 0) l.setSelectionFromTop(n - 1, 0) }
}
/** Cover-Raster, das seine Stelle behält. */
class CoverRaster(c: Context) : GridView(c) {
    private val ort = Ort(this); private var n = 0
    /** Cover je Reihe im Hochformat; quer passen doppelt so viele hin. */
    var spalten = 2; set(v) { field = v; anpassen() }
    private fun anpassen() { val k = resources.configuration; val x = if (k.screenWidthDp > k.screenHeightDp) spalten * 2 else spalten; if (x != n) { n = x; numColumns = x } }
    override fun onConfigurationChanged(k: android.content.res.Configuration?) { super.onConfigurationChanged(k); anpassen() }
    // Androids Raster überhört setSelectionFromTop, solange man mit dem Finger bedient: erst zur Reihe, dann nachmessen und nur den Unterschied ausgleichen
    private var ziel = -1; private var zielOben = 0
    override fun setSelectionFromTop(position: Int, y: Int) { ziel = position; zielOben = y; setSelection(position) }
    override fun layoutChildren() { super.layoutChildren(); if (ziel < 0 || childCount == 0) return
        val k = getChildAt(ziel - firstVisiblePosition); ziel = -1; if (k != null) { val d = k.top - paddingTop - zielOben; if (d != 0) scrollListBy(d) } }
    val schnell = Schnell(this) { maxOf(1, n) }
    override fun dispatchTouchEvent(e: MotionEvent) = schnell.beruehrt(e) { super.dispatchTouchEvent(it) }
    override fun onScrollChanged(l: Int, t: Int, x: Int, y: Int) { super.onScrollChanged(l, t, x, y); if (childCount > 0) schnell.gerollt() }
    override fun dispatchDraw(c: android.graphics.Canvas) { super.dispatchDraw(c); schnell.malen(c) }
    override fun onDetachedFromWindow() { ort.merken(); schnell.ende(); super.onDetachedFromWindow() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anpassen(); ort.zurueck() }
}

/**
 * Liste, in der man Titelzeilen zur Seite wischen kann. Solange [wisch] leer ist, verhält sie sich wie jede Liste.
 */
class Liste(c: Context) : ListView(c) {
    private val ort = Ort(this)
    val schnell = Schnell(this)
    override fun onScrollChanged(l: Int, t: Int, x: Int, y: Int) { super.onScrollChanged(l, t, x, y); if (childCount > 0) schnell.gerollt() }
    override fun onDetachedFromWindow() { ort.merken(); schnell.ende(); super.onDetachedFromWindow() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); ort.zurueck() }
    /** (Titel, Ort in der Liste, nach rechts?) */
    var wisch: ((Titel, Int, Boolean) -> Unit)? = null
    var wischRechts = "In die Schlange"; var wischLinks = "Zur Playlist"
    private var x0 = 0f; private var y0 = 0f; private var zeile: TitelZeile? = null; private var zieht = false
    private val schwelle = android.view.ViewConfiguration.get(c).scaledTouchSlop
    private val stift = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = c.dp(14).toFloat(); typeface = MITTEL }
    override fun dispatchTouchEvent(e: MotionEvent) = schnell.beruehrt(e) { innen(it) }
    private fun innen(e: MotionEvent): Boolean {
        val f = wisch ?: return super.dispatchTouchEvent(e)
        when (e.actionMasked) {
            // zweiter Finger: das ist kein Wischen, Zeile zurücklegen
            MotionEvent.ACTION_POINTER_DOWN -> { if (zieht) { zieht = false; zeile?.animate()?.translationX(0f)?.setDuration(120)?.start(); invalidate(); zeile = null; return true }; zeile = null }
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; zieht = false; val i = pointToPosition(e.x.toInt(), e.y.toInt()); zeile = if (i >= 0) getChildAt(i - firstVisiblePosition) as? TitelZeile else null; if (zeile?.imWaehlen == true || zeile?.amGriff(e.x) == true) zeile = null }
            MotionEvent.ACTION_MOVE -> zeile?.let { z -> val dx = e.x - x0
                if (!zieht && Math.abs(dx) > schwelle * 2 && Math.abs(dx) > Math.abs(e.y - y0) * 2) { zieht = true; parent?.requestDisallowInterceptTouchEvent(true); val c = MotionEvent.obtain(e); c.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle() }
                if (zieht) { z.translationX = dx.coerceIn(-width * 0.6f, width * 0.6f); invalidate(); return true } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (zieht) { val z = zeile; zieht = false; zeile = null
                if (z != null) { val dx = z.translationX; z.animate().translationX(0f).setDuration(160).start(); if (e.actionMasked == MotionEvent.ACTION_UP && Math.abs(dx) > width * 0.25f) { z.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); z.t?.let { f(it, z.ort, dx > 0) } } }
                invalidate(); return true }
        }
        return super.dispatchTouchEvent(e)
    }
    // hinter der weggeschobenen Zeile steht, was das Loslassen bewirkt
    override fun dispatchDraw(c: android.graphics.Canvas) {
        val z = zeile
        if (zieht && z != null) { val dx = z.translationX; stift.color = if (Math.abs(dx) > width * 0.25f) F.GOLD else F.MATT; val y = z.top + z.height / 2f + stift.textSize / 3
            if (dx > 0) { stift.textAlign = android.graphics.Paint.Align.LEFT; c.drawText(wischRechts, context.dp(20).toFloat(), y, stift) } else { stift.textAlign = android.graphics.Paint.Align.RIGHT; c.drawText(wischLinks, width - context.dp(20).toFloat(), y, stift) } }
        super.dispatchDraw(c); schnell.malen(c)
    }
}
/** Üblich in Titellisten: nach rechts = ans Ende der Warteschlange, nach links = in eine Playlist. */
fun Liste.titelWisch(a: MainActivity): Liste { wisch = { t, _, rechts -> if (rechts) a.sp.ansEnde(listOf(t)) else inListe(a, listOf(t)) }; return this }

fun listenSicht(a: Context) = Liste(a).apply { divider = null; selector = tippbar(null, 0f); setBackgroundColor(F.GRUND); clipToPadding = false; setPadding(0, 0, 0, a.dp(16)); isVerticalScrollBarEnabled = false }

/** Album-Kachel fürs Raster. */
@SuppressLint("ViewConstructor")
class AlbumKachel(private val a: MainActivity, breite: Int = 0) : LinearLayout(a) {
    private val bild = Quadrat(a).apply { rund(10) }; private val name = a.text("", 14f, F.TEXT, MITTEL, 1); private val wer = a.text("", 12.5f, F.MATT, zeilen = 1); private val zeichen = a.waagrecht(); private val px = if (breite > 0) breite else a.resources.displayMetrics.widthPixels / 2
    /** Ein Tipp hierauf spielt das Album sofort, ohne es erst zu öffnen. */
    private val spiel = ImageView(a).apply { setImageResource(R.drawable.i_play); farbe(F.GOLD); val p = a.dp(14); setPadding(p, p, p, p); hinter(tippbar(flaeche(0xE0100E0A.toInt(), a.dp(20).toFloat(), 0x66C9A961, a.dp(1)), a.dp(20).toFloat()), 4, 4); contentDescription = "Sofort abspielen" }
    init { orientation = VERTICAL; val r = a.dp(6); setPadding(r, r, r, a.dp(10)); background = tippbar(null, a.dp(12).toFloat())
        // auf kleinen Covern (drei oder vier je Reihe) auch eine kleinere Taste, sonst träfe man das Album selbst kaum noch
        addView(object : FrameLayout(a) { override fun onMeasure(b: Int, h: Int) { val g = a.dp(if (MeasureSpec.getSize(b) < a.dp(120)) 36 else 48); val q = a.dp(if (g < a.dp(40)) 9 else 14); spiel.layoutParams.let { it.width = g; it.height = g }; if (spiel.paddingLeft != q) spiel.setPadding(q, q, q, q); super.onMeasure(b, h) } }.apply { addView(bild, FrameLayout.LayoutParams(VOLL, SOVIEL)); addView(spiel, FrameLayout.LayoutParams(a.dp(48), a.dp(48), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, a.dp(4), a.dp(4)) }) }, lp(VOLL, SOVIEL))
        addView(name, lp(VOLL, SOVIEL, o = a.dp(9))); addView(a.waagrecht().apply { addView(zeichen); addView(wer, lp(0, SOVIEL, 1f)) }, lp(VOLL, SOVIEL, o = a.dp(4))); if (breite > 0) layoutParams = LayoutParams(breite, SOVIEL) }
    fun setzen(p: Platte): AlbumKachel { name.text = p.haupt.name; wer.text = p.haupt.kuenstler; App.bilder.zeigen(bild, p.cover, p.haupt.name, px); zeichen.removeAllViews(); spiel.setOnClickListener { spielePlatte(a, p) }
        for (q in p.quellen) zeichen.addView(ImageView(a).apply { setImageResource(quellenBild(q)); farbe(if (q == Quelle.LOKAL) F.GOLD else 0xFF7A705C.toInt()) }, lp(a.dp(13), a.dp(13), r = a.dp(4))); if (a.bib.istHerz(p)) zeichen.addView(ImageView(a).apply { setImageResource(R.drawable.i_herz_voll); farbe(F.GOLD) }, lp(a.dp(13), a.dp(13), r = a.dp(4))); contentDescription = "${p.haupt.name} von ${p.haupt.kuenstler}"; return this }
}

// ------------------------------------------------------------------ Start (nach Quellen)
class StartSeite(a: MainActivity) : Seite(a) {
    private val saeule = a.senkrecht()
    private val hinweis = a.senkrecht(); private val kacheln = a.senkrecht().apply { setPadding(a.dp(14), a.dp(4), a.dp(14), 0) }; private val rest = a.senkrecht()
    private val staende = HashMap<Quelle, Pair<TextView, ImageView>>()
    private var podStand: TextView? = null; private var buchStand: TextView? = null; private var stand = ""; private var holt = false; private var gezeigt: List<Quelle>? = null; private var alle = listOf<Platte>()
    /** Unter den Reihen geht es mit der ganzen Sammlung weiter – zwei Cover je Zeile, erst beim Blättern gebaut. */
    private val raster = object : BaseAdapter() {
        override fun getCount() = (alle.size + 1) / 2; override fun getItem(i: Int) = i; override fun getItemId(i: Int) = i.toLong()
        // Zeilen selbst sind nicht wählbar (nur die Cover darin): sonst springt die Liste nach einem Tastendruck zur ersten Zeile
        override fun isEnabled(i: Int) = false; override fun areAllItemsEnabled() = false
        override fun getView(i: Int, v: View?, eltern: ViewGroup): View {
            val z = v as? LinearLayout ?: LinearLayout(a).apply { setPadding(a.dp(10), 0, a.dp(10), 0); repeat(2) { addView(AlbumKachel(a), lp(0, SOVIEL, 1f)) } }
            for (n in 0..1) { val x = z.getChildAt(n) as AlbumKachel; val p = alle.getOrNull(i * 2 + n); x.visibility = if (p == null) View.INVISIBLE else View.VISIBLE
                if (p != null) { x.setzen(p); x.setOnClickListener { beruehrt = ""; a.auf(AlbumSeite(a, p)) }; x.setOnLongClickListener { beruehrt = ""; plattenMenue(a, p); true } } }
            return z }
    }
    private lateinit var sicht: Liste
    // ---- Nichts darf springen: Reihen bleiben stehen, solange sich ihr Inhalt nicht ändert; sonst behalten sie ihre Stelle ----
    private class Teil(val v: LinearLayout, val inhalt: String)
    private val teile = LinkedHashMap<String, Teil>()
    /** Tauscht nur die Reihen aus, die sich geändert haben. */
    private fun teileSetzen(neu: List<Triple<String, String, () -> LinearLayout>>) = ruhig {
        val alt = HashMap(teile); teile.clear()
        for ((name, inhalt, bauen) in neu) { val da = alt[name]; teile[name] = if (da != null && da.inhalt == inhalt) da else Teil(bauen().also { v -> da?.let { stelleHalten(it.v, v) } }, inhalt) }
        teile.values.forEachIndexed { i, t -> if (rest.getChildAt(i) !== t.v) { (t.v.parent as? ViewGroup)?.removeView(t.v); rest.addView(t.v, minOf(i, rest.childCount)) } }
        while (rest.childCount > teile.size) rest.removeViewAt(rest.childCount - 1)
    }
    /** Überträgt den seitlichen Stand: Was eben zu sehen war, bleibt an seinem Platz, auch wenn vorn etwas dazukommt. */
    private fun stelleHalten(alt: LinearLayout, neu: LinearLayout) {
        val x = alt.getChildAt(alt.childCount - 1) as? HorizontalScrollView ?: return; val y = neu.getChildAt(neu.childCount - 1) as? HorizontalScrollView ?: return
        val war = x.tag as? Int ?: x.scrollX; if (war <= 0) return
        val vorher = ArrayList<Pair<Any, Int>>(); if (x.tag == null) (x.getChildAt(0) as ViewGroup).let { g -> for (i in 0 until g.childCount) g.getChildAt(i).let { c -> if (c.tag != null && c.right > war && c.left < war + x.width) vorher += Pair(c.tag, c.left) } }
        y.tag = war
        y.addOnLayoutChangeListener(object : View.OnLayoutChangeListener { override fun onLayoutChange(v: View, l: Int, o: Int, r: Int, u: Int, a1: Int, a2: Int, a3: Int, a4: Int) {
            y.removeOnLayoutChangeListener(this); y.tag = null; val g = y.getChildAt(0) as ViewGroup
            // die kleinste Verschiebung gewinnt: Ein einzelnes Cover, das ganz nach vorn gerückt ist, zieht die Reihe nicht mit
            val um = vorher.mapNotNull { (t, links) -> (0 until g.childCount).firstOrNull { g.getChildAt(it).tag == t }?.let { g.getChildAt(it).left - links } }.minByOrNull { Math.abs(it) } ?: 0
            y.scrollTo(war + um, 0) } })
    }
    /** Die Reihe, in der zuletzt ein Album angetippt wurde ("" = das Raster darunter); sie bleibt beim nächsten Neuzeichnen stehen. */
    private var beruehrt: String? = null
    /**
     * Führt [f] aus und hält dabei fest, was gerade zählt, auch wenn darüber eine Reihe dazukommt oder wegfällt: die zuletzt
     * angetippte Reihe, sonst die Bildschirmmitte. Ganz oben ohne Berührung bleibt es ganz oben, damit Neues zu sehen ist.
     */
    private fun ruhig(f: () -> Unit) {
        fun oben(n: String) = teile[n]?.let { saeule.top + rest.top + it.v.top }
        val m = sicht.height / 2; val da = saeule.parent != null && sicht.childCount > 0 && teile.isNotEmpty()
        val griff = beruehrt; beruehrt = null; if (griff == null && saeule.parent != null && saeule.top >= 0) { f(); return }
        val name = if (da && griff != null && griff in teile) griff else if (da && griff != "") teile.entries.firstOrNull { (n, t) -> val y = oben(n)!!; m >= y && m < y + t.v.height }?.key else null
        val drunter = da && name == null && (griff == "" || saeule.bottom <= m); val war = if (name != null) oben(name)!! else saeule.bottom
        f(); if (name == null && !drunter) return
        sicht.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener { override fun onPreDraw(): Boolean {
            sicht.viewTreeObserver.removeOnPreDrawListener(this); if (saeule.parent == null) return true
            val d = (if (name != null) oben(name) ?: return true else saeule.bottom) - war; if (d != 0) sicht.scrollListBy(d); return true } })
    }

    override fun bauen(): View {
        saeule.addView(hinweis); saeule.addView(kacheln); saeule.addView(rest)
        sicht = listenSicht(a).apply { schnell.an = false; selector = android.graphics.drawable.ColorDrawable(0); addHeaderView(saeule, null, false); itemsCanFocus = true; adapter = raster }
        return a.senkrecht(kopfzeile(a, "Mukke", false, a.bild(R.drawable.i_suche, "Suchen") { a.auf(SuchSeite(a)) }, a.bild(R.drawable.i_zahnrad, "Einstellungen") { a.auf(EinstellungenSeite(a)) })).apply { addView(sicht, lp(VOLL, 0, 1f)) }
    }
    private fun kachel(bild: Int, name: String, tipp: () -> Unit, lang: (() -> Unit)? = null): Triple<View, TextView, ImageView> { val z = a.text("", 13f, F.MATT, zeilen = 1); val b = ImageView(a).apply { setImageResource(bild) }; val r = a.dp(16).toFloat()
        val v = a.senkrecht(b.apply { layoutParams = lp(a.dp(24), a.dp(24)) }, View(a).apply { layoutParams = lp(1, 0, 1f) }, a.text(name, 16f, F.TEXT, MITTEL), z.apply { setPadding(0, a.dp(4), 0, 0) }).apply { setPadding(a.dp(15), a.dp(12), a.dp(12), a.dp(12)); background = tippbar(flaeche(F.FLAECHE, r, F.LINIE, a.dp(1)), r); contentDescription = name; isFocusable = true
            setOnClickListener { tipp() }; if (lang != null) setOnLongClickListener { lang(); true } }
        return Triple(v, z, b) }
    /** Auf „Start“ stehen nur Quellen, die eingerichtet sind. Online-Drive und Heimserver richtet man in den Einstellungen ein. */
    private fun kachelnBauen() {
        val q = listOf(Quelle.LOKAL, Quelle.BANDCAMP, Quelle.DRIVE, Quelle.SERVER).filter { it == Quelle.LOKAL || it == Quelle.BANDCAMP || App.quellen.eingerichtet(it) }
        if (q == gezeigt) return; gezeigt = q; kacheln.removeAllViews(); staende.clear(); val m = a.dp(6)
        val l = ArrayList<View>()
        for (x in q) { val (v, z, b) = kachel(quellenBild(x), x.text, { if (x == Quelle.LOKAL && !a.bib.darf()) a.darfFragen() else if (App.quellen.eingerichtet(x)) { a.zuTab("musik"); (a.oben() as? MusikSeite)?.nurQuelle(x) } else einrichten(a, x) }) { if (App.quellen.eingerichtet(x)) App.quellen.abgleichen(x) { f -> a.sp.hinweis(f ?: "${x.text} ist auf dem neuesten Stand") } }; staende[x] = Pair(z, b); l += v }
        // SoundCloud füllt eine Lücke oder bekommt eine eigene Zeile: So geht das Raster immer auf, und Podcasts und Hörbücher stehen nebeneinander
        val sc: () -> Unit = { a.auf(SoundCloudSeite(a)) }; val luecke = l.size % 2 == 1
        if (luecke) { val (v, z, b) = kachel(R.drawable.i_wolke, "SoundCloud", sc); z.text = "Likes und Playlists"; b.farbe(F.GOLD); l += v }
        val (pv, pz, pb) = kachel(R.drawable.i_podcast, "Podcasts", { a.auf(PodcastsSeite(a)) }); pb.farbe(F.GOLD); podStand = pz; l += pv
        val (hv, hz, hb) = kachel(R.drawable.i_buch, "Hörbücher", { a.auf(HoerbuchSeite(a)) }); hb.farbe(F.GOLD); buchStand = hz; l += hv
        for (paar in l.chunked(2)) kacheln.addView(LinearLayout(a).apply { for (v in paar) addView(v, lp(0, a.dp(88), 1f, m, m, m, m)) })
        if (!luecke) { val r = a.dp(16).toFloat(); kacheln.addView(a.menueZeile(R.drawable.i_wolke, "SoundCloud", "Likes und Playlists mit dem SoundCloud-Player", false, sc).apply { background = tippbar(flaeche(F.FLAECHE, r, F.LINIE, a.dp(1)), r); setPadding(a.dp(15), a.dp(10), a.dp(12), a.dp(10)) }, lp(VOLL, SOVIEL, l = m, o = m, r = m, u = m)) }
    }

    override fun auffrischen() {
        kachelnBauen()
        for ((q, x) in staende) { val n = a.bib.alben.values.count { it.quelle == q }; val l = a.bib.laeuft[q]; val da = App.quellen.eingerichtet(q) && (q != Quelle.LOKAL || a.bib.darf())
            x.first.text = l ?: if (!da) (if (q == Quelle.LOKAL) "Zugriff erlauben" else "einrichten") else albenText(n); x.first.setTextColor(if (!da && q == Quelle.LOKAL) F.GOLD else F.MATT); x.second.farbe(if (da) F.GOLD else 0xFF6E6656.toInt()) }
        podStand?.text = App.podcasts.let { p -> val n = p.neue().size; if (p.abos.isEmpty()) "suchen und hören" else if (n == 0) "alles gehört" else if (n == 1) "1 neue Folge" else "$n neue Folgen" }
        buchStand?.text = App.podcasts.let { p -> val b = p.buecher(); val n = b.count { p.angefangen(it) }; if (b.isEmpty()) "suchen und hören" else if (n > 0) "$n angefangen" else if (b.size == 1) "1 Buch" else "${b.size} Bücher" }
        val h = listOf(a.updateDa?.versionName, Absturz.lesen(a) != null, App.lader.stand?.name).joinToString()
        if (hinweis.tag != h) { hinweis.tag = h; if (saeule.top < 0) ruhig { hinweisBauen() } else hinweisBauen() }
        val s = "${a.bib.platten.size}|${a.bib.platten.sumOf { it.alle.size }}|${a.bib.favoriten.size}|${a.bib.laeuft.isEmpty()}|${a.bib.listen.map { it.id }}|${a.bib.herzAlben.hashCode()}|${a.bib.offeneStellen().size}|${App.quellen.neuStand}|${a.e.startFolge}|${a.e.startWeg}|${a.e.stilVonHand.hashCode()}|${a.e.bcNeues}"
        if (s != stand && !holt) { stand = s; laden() }
    }
    private fun hinweisBauen() { hinweis.removeAllViews()
            a.updateDa?.let { u -> hinweis.addView(karte(R.drawable.i_laden, "Version ${u.versionName} ist da", u.notes.ifEmpty { "Tippen zum Laden" }) { updateBlatt(a, u) }) }
            App.lader.stand?.let { hinweis.addView(karte(R.drawable.i_laden, "Lädt: ${it.name}", "Tippen für alle Downloads") { a.auf(LadeSeite(a)) }) }
            if (Absturz.lesen(a) != null) hinweis.addView(karte(R.drawable.i_neu, "Mukke ist zuletzt abgestürzt", "Bericht teilen, damit es behoben werden kann") { teilen(a, "Mukke-Absturzbericht", Absturz.lesen(a) ?: ""); Absturz.loeschen(a); auffrischen() }) }
    override fun gezeigt() { if (stand.isNotEmpty() && !holt) laden() }
    private fun karte(b: Int, s: String, i: String, f: () -> Unit) = a.menueZeile(b, s, i, false, f).apply { background = tippbar(flaeche(F.FLAECHE2, a.dp(14).toFloat(), 0x66C9A961, a.dp(1)), a.dp(14).toFloat()); layoutParams = lp(VOLL, SOVIEL, l = a.dp(20), r = a.dp(20), u = a.dp(8)) }

    private fun laden() { holt = true; App.im {
        a.bib.laden()
        val nach = HashMap<String, Platte>(); for (p in a.bib.platten) for (x in p.alle) nach[x.id] = p
        val zuletzt = a.bib.finden(App.db.zuletzt(120)).mapNotNull { nach[it.albumId] }.distinctBy { it.haupt.id }.take(10)
        val nachDatum = a.bib.platten.sortedByDescending { it.hinzu }; val neu = nachDatum.take(18); val z = App.db.albenZeit()
        // die Auswahl bleibt ein paar Stunden dieselbe, sonst stünde bei jedem Zurückkommen etwas anderes da
        val nachName = a.bib.platten.associateBy { it.haupt.schluessel }; var lange = langeWahl.mapNotNull { nachName[it] }
        if (lange.size < 6 || System.currentTimeMillis() - langeZeit > 6 * 3600_000L) { lange = a.bib.platten.sortedBy { z[normTitel(it.haupt.name)] ?: 0 }.take(80).shuffled().take(14); langeWahl = lange.map { it.haupt.schluessel }; langeZeit = System.currentTimeMillis() }
        saison = rueckblickSaison(); val langeJetzt = lange; bcNeu = App.quellen.neues(); val zahl = a.bib.stile().mapValues { it.value.size }; val genres = a.bib.genres?.weitere?.take(12) ?: emptyList(); stilZahl = zahl
        App.oben { holt = false; zeigen(zuletzt, neu, langeJetzt, genres, nachDatum); auffrischen() } } }
    @Volatile private var bcNeu = listOf<BcNeu>(); @Volatile private var saison: Triple<String, Long, Long>? = null
    // ---- Genre-Knöpfe: Favoriten vorn, dann nach Nutzung. Umsortiert wird nur, wenn gerade niemand hinsieht ----
    @Volatile private var stilZahl = mapOf<String, Int>(); private var stilFolge = listOf<String>(); private var stilNamen = listOf<String>(); private var stilZeit = 0L
    private fun stilOrdnen(namen: List<String>): List<String> { val j = android.os.SystemClock.elapsedRealtime()
        if (stilFolge.isEmpty() || j - stilZeit > 30 * 60_000L) { stilFolge = Stile.ordnen(namen, a.e.stilFavoriten.split('\n'), Stile.nutzung(a.e.stilNutzung)); stilZeit = j } else if (namen != stilNamen) stilFolge = stilFolge.filter { it in namen } + namen.filter { it !in stilFolge }
        stilNamen = namen; return stilFolge }
    private fun stilKnopf(n: String): View { val s = Stile.von(n) != null; val da = !s || (stilZahl[n] ?: 0) > 0; val fav = n in a.e.stilFavoriten.split('\n')
        return a.chip(n, false) { if (!da && n == "Sleep") App.im { a.bib.stileFrisch(); val n = a.bib.stile()[n]?.size ?: 0; if (n == 0) a.bib.schlafSuchen(0); App.oben { if (n > 0) { stilZahl = stilZahl + ("Sleep" to n); mischen(a, "Sleep", "stil:Sleep"); auffrischen() } else a.sp.hinweis("Zum Einschlafen spielt Mukke nur, was es vorher analysiert hat. Das läuft jetzt an, schau später nochmal") } } else if (!da) a.sp.hinweis("Zu „$n“ kennt Mukke noch nichts. Im Menü eines Albums geht „Genre festlegen“") else { a.e.stilNutzung = Stile.gezaehlt(a.e.stilNutzung, n); mischen(a, n, if (s) "stil:$n" else "genre:$n") } }.apply { tag = n; minHeight = a.dp(44); if (!da) setTextColor(0xFF6E6656.toInt())
            val b = if (fav) R.drawable.i_herz_voll else 0
            if (b != 0) { val d = a.getDrawable(b)!!.mutate(); d.setTint(F.GOLD); d.setBounds(0, 0, a.dp(17), a.dp(17)); setCompoundDrawablesRelative(d, null, null, null); compoundDrawablePadding = a.dp(7) }
            contentDescription = n + if (fav) ", Favorit" else ""
            setOnLongClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); stilFavorit(n); true } } }
    private fun stilFavorit(n: String) { val war = a.e.stilFavoriten; val l = war.split('\n').filter { it.isNotEmpty() }; val an = n !in l; a.e.stilFavoriten = (if (an) listOf(n) + l else l - n).joinToString("\n"); val folge = stilFolge
        // der neue Favorit rückt sofort nach vorn; was gerade zu sehen ist, bleibt durch stelleHalten() stehen
        fun neu() { stand = ""; auffrischen() }
        stilFolge = if (an) listOf(n) + folge.filter { it != n } else folge; beruehrt = "genres"; neu()
        a.sp.hinweis(if (an) "„$n“ ist jetzt Favorit und steht vorn" else "„$n“ ist kein Favorit mehr") { a.e.stilFavoriten = war; stilFolge = folge; neu() } }
    private var langeWahl = listOf<String>(); private var langeZeit = 0L; private var herzStand = listOf<String>()

    private fun zeigen(zuletzt: List<Platte>, neu: List<Platte>, lange: List<Platte>, genres: List<String>, sammlung: List<Platte>) {
        val t = ArrayList<Triple<String, String, () -> LinearLayout>>()
        fun teil(name: String, inhalt: String, bauen: LinearLayout.() -> Unit) { t += Triple(name, inhalt) { a.senkrecht().apply(bauen) } }
        fun platten(l: List<Platte>) = l.joinToString("|") { p -> p.alle.joinToString(",") { it.id } + p.cover + a.bib.istHerz(p) }
        // nur im Dezember und Januar, wenn genug lief
        saison?.let { z -> teil("rueckblick", z.first) { addView(ueberschrift(a, "Rückblick")); addView(karte(R.drawable.i_platte, "Dein Rückblick ${z.first}", "Tippen und zurücklehnen") { rueckblickStarten(a, z) }) } }
        if (a.bib.platten.isNotEmpty()) teil("jetzt", "${a.bib.favoriten.isNotEmpty()}|${a.e.handpan.isNotEmpty()}") {
            addView(ueberschrift(a, "Für jetzt"))
            val c = arrayListOf<View>(a.knopf("Zufallsalbum", true, R.drawable.i_wuerfel) { mischen(a, "Zufallsalbum", "zufallsalbum") })
            if (a.bib.favoriten.isNotEmpty()) c += a.knopf("Favoriten", bild = R.drawable.i_herz_voll) { mischen(a, "Favoriten", "fav") }
            for (m in Mischung.STIMMUNGEN) c += a.knopf(m.name) { mischen(a, m.name, "mix:${m.name}") }
            c += a.knopf("Passt zum Laufenden", bild = R.drawable.i_blende) { mischen(a, "Passt zum Laufenden", "passend") }
            if (a.e.handpan.isNotEmpty()) c += a.knopf("Passt zur Handpan", bild = R.drawable.i_handpan) { mischen(a, "Passt zur Handpan", "handpan") }
            addView(a.reihe(c, 20))
        } else if (a.bib.geladen && a.bib.laeuft.isEmpty()) teil("leer", "${a.bib.darf()}") { addView(leer(a, R.drawable.i_platte, "Noch keine Musik", if (a.bib.darf()) "Melde dich bei Bandcamp an oder leg Musik aufs Handy. Online-Drive und Heimserver richtest du in den Einstellungen unter „Musikquellen“ ein." else "Tippe oben auf „Handy“, damit Mukke deine Musik finden darf. Online-Drive und Heimserver richtest du in den Einstellungen unter „Musikquellen“ ein.")) }
        // Playlists: ein Tipp spielt sofort, gedrückt halten öffnet
        val listen = a.bib.listen.filter { it.titel.isNotEmpty() }.take(8)
        if (listen.isNotEmpty()) teil("playlists", listen.joinToString("|") { "${it.id}${it.name}" }) { addView(ueberschrift(a, "Playlists", "Alle") { a.zuTab("listen") }); addView(a.reihe(listen.map { p -> a.knopf(p.name, bild = R.drawable.i_play) { starte(a, "liste:${p.id}") }.apply { tag = "${p.id}"; setOnLongClickListener { a.auf(playlistSeite(a, p)); true } } }, 20)) }
        // nur wirklich Angefangenes: lange Sets, die mittendrin verlassen wurden (höchstens vier, 30 Tage lang)
        // von einem Buch nur das Kapitel, bei dem es wirklich weitergeht, und nur solange es im Regal steht
        val buecher = App.podcasts.buecher().associateBy { it.id }
        val offen = a.bib.offeneStellen().filter { (x, _) -> if (x.istKapitel) buecher[x.albumId]?.let { it.kapitel.getOrNull(App.podcasts.weiterBei(it))?.id == x.id } == true else a.e.stelleMerken || x.wort }.take(4)
        if (offen.isNotEmpty()) teil("weiter", offen.joinToString("|") { "${it.first.id}${it.second}" }) { addView(ueberschrift(a, "Weiterhören")); addView(a.reihe(offen.map { (x, ms) -> val buch = if (x.istKapitel) buecher[x.albumId] else null
            a.knopf(if (buch != null) buch.name.take(28) + (if (buch.kapitel.size > 1) " · Kapitel ${x.nr}" else " · ab ${zeitText(ms)}") else "${x.name.take(28)} · ab ${zeitText(ms)}", bild = if (buch != null) R.drawable.i_buch else R.drawable.i_play) { if (buch != null) App.podcasts.buchSpielen(buch) else a.sp.spiele(listOf(x)) }.apply { tag = x.id; setOnLongClickListener { a.bib.stelleSetzen(x.id, 0); stand = ""; auffrischen(); a.sp.hinweis("Stelle vergessen") { a.bib.stelleSetzen(x.id, ms); stand = ""; auffrischen() }; true } } }, 20)) }
        if (bcNeu.isNotEmpty()) { val l = bcNeu; teil("bcneu", l.toString()) { addView(ueberschrift(a, "Neu auf Bandcamp")); addView(a.reihe(l.map { n -> bcKachel(a, n) }, 14)) } }
        val lieb = a.bib.herzPlatten().take(14)
        if (lieb.isNotEmpty()) teil("lieblinge", platten(lieb)) { addView(ueberschrift(a, "Lieblingsalben", "Abspielen") { starte(a, "herzalben") }); addView(cover("lieblinge", lieb)) }
        if (zuletzt.isNotEmpty()) teil("zuletzt", platten(zuletzt)) { addView(ueberschrift(a, "Zuletzt gehört")); addView(cover("zuletzt", zuletzt)) }
        if (neu.size > 2 && zuletzt.isNotEmpty()) teil("neu", platten(neu)) { addView(ueberschrift(a, "Neu dabei")); addView(cover("neu", neu)) }
        if (a.bib.platten.isNotEmpty()) { val l = stilOrdnen(Stile.ALLE.map { it.name } + genres)
            teil("genres", l.joinToString("|") { "$it${Stile.von(it) == null || (stilZahl[it] ?: 0) > 0}" } + a.e.stilFavoriten) { addView(ueberschrift(a, "Nach Genre mischen", "Alle", R.drawable.i_wuerfel) { a.auf(StilSeite(a)) }); addView(a.reihe(l.map { stilKnopf(it) }, 20)) } }
        if (lange.size > 5 && zuletzt.isNotEmpty()) teil("lange", platten(lange)) { addView(ueberschrift(a, "Lange nicht gehört")); addView(cover("lange", lange)) }
        if (sammlung.isNotEmpty()) teil("sammlung", "") { addView(ueberschrift(a, "Deine Sammlung, Neuestes zuerst", "Sortieren") { a.zuTab("musik") }) }
        // eigene Reihenfolge; die Sammlung steht immer unten, weil ihr Raster dort weitergeht
        val weg = a.e.startWeg.split(',').toSet(); val folge = reihenOrdnen(START_REIHEN.map { it.first }, a.e.startFolge.split(','))
        val o = t.filter { it.first !in weg }.sortedBy { x -> folge.indexOf(x.first).let { if (it >= 0) it else if (x.first == "sammlung") 99 else -1 } }
        teileSetzen(o.map { (n, i, f) -> Triple(n, i) { f().also { v -> if (n in folge) v.getChildAt(0)?.setOnLongClickListener { a.auf(StartOrdnenSeite(a)); true } } } })
        if (sammlung != alle || herzStand != a.bib.herzAlben) { alle = sammlung; herzStand = a.bib.herzAlben; raster.notifyDataSetChanged() }
    }
    private fun cover(reihe: String, l: List<Platte>) = a.reihe(l.map { p -> AlbumKachel(a, a.dp(142)).setzen(p).apply { tag = p.haupt.schluessel; setOnClickListener { beruehrt = reihe; a.auf(AlbumSeite(a, p)) }; setOnLongClickListener { beruehrt = reihe; plattenMenue(a, p); true } } }, 14)
}

/** Reihen auf „Start“ in der üblichen Folge. */
val START_REIHEN = listOf("rueckblick" to "Rückblick", "jetzt" to "Für jetzt", "playlists" to "Playlists", "weiter" to "Weiterhören", "bcneu" to "Neu auf Bandcamp", "lieblinge" to "Lieblingsalben", "zuletzt" to "Zuletzt gehört", "neu" to "Neu dabei", "genres" to "Nach Genre mischen", "lange" to "Lange nicht gehört")

/** Eine Veröffentlichung, die noch nicht in der Sammlung ist: tippen öffnet sie bei Bandcamp, dort lässt sie sich anhören und kaufen. */
private fun bcKachel(a: MainActivity, n: BcNeu): View { val b = a.dp(142); val r = a.dp(6); val zukunft = n.datum * 1000 > System.currentTimeMillis()
    val wann = java.text.SimpleDateFormat("d. MMM", java.util.Locale.getDefault()).format(java.util.Date(n.datum * 1000)).let { if (zukunft) "ab $it" else it }
    val bild = Quadrat(a).apply { rund(10) }; App.bilder.zeigen(bild, n.cover, n.titel, b)
    return a.senkrecht().apply { tag = n.id; setPadding(r, r, r, a.dp(10)); background = tippbar(null, a.dp(12).toFloat()); layoutParams = lp(b, SOVIEL); isFocusable = true; contentDescription = "${n.titel} von ${n.kuenstler}, $wann"
        addView(bild, lp(VOLL, SOVIEL)); addView(a.text(n.titel, 14f, F.TEXT, MITTEL, 1), lp(VOLL, SOVIEL, o = a.dp(9))); addView(a.text(n.kuenstler, 12.5f, F.MATT, zeilen = 1), lp(VOLL, SOVIEL, o = a.dp(4))); addView(a.text(wann, 12f, F.GOLD, zeilen = 1), lp(VOLL, SOVIEL, o = a.dp(3)))
        setOnClickListener { bcOeffnen(a, n.seite) }
        setOnLongClickListener { Blatt(a, n.titel, n.kuenstler).zeile(R.drawable.i_play, "Bei Bandcamp anhören") { bcOeffnen(a, n.seite) }.zeile(R.drawable.i_person, "Künstler in meiner Sammlung") { a.auf(KuenstlerSeite(a, n.kuenstler)) }.zeile(R.drawable.i_teilen, "Teilen") { teilen(a, n.titel, n.seite) }
            .zeile(R.drawable.i_zu, "Ausblenden") { App.quellen.neuesWeg(n, true); a.sp.hinweis("Ausgeblendet") { App.quellen.neuesWeg(n, false) } }.zeigen(); true } } }
private fun bcOeffnen(a: MainActivity, seite: String) { try { a.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(seite))) } catch (_: Exception) { a.sp.hinweis("Kein Browser gefunden") } }

/** Reihen auf „Start“ verschieben und ausblenden. Beim Tippen wandert nur die eine Zeile. */
class StartOrdnenSeite(a: MainActivity) : Seite(a) {
    private val s = a.senkrecht(); private val zeilen = HashMap<String, Pair<View, TextView>>(); private var folge = listOf<String>()
    override fun bauen(): View { fuellen(); return a.senkrecht(kopfzeile(a, "Startseite ordnen", true, a.bild(R.drawable.i_neu, "Wieder wie am Anfang") { val f = a.e.startFolge; val w = a.e.startWeg; a.e.startFolge = ""; a.e.startWeg = ""; fuellen(); a.sp.hinweis("Wieder wie am Anfang") { a.e.startFolge = f; a.e.startWeg = w; fuellen() } }), a.text("Pfeile verschieben eine Reihe, tippen blendet sie aus oder wieder ein. Leere Reihen erscheinen ohnehin nicht.", 13f, F.MATT).apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(12)); setLineSpacing(0f, 1.2f) }).apply { addView(android.widget.ScrollView(a).apply { addView(s); isVerticalScrollBarEnabled = false }, lp(VOLL, 0, 1f)) } }
    private fun fuellen() { s.removeAllViews(); folge = reihenOrdnen(START_REIHEN.map { it.first }, a.e.startFolge.split(',')); val namen = START_REIHEN.toMap()
        for (n in folge) { val name = namen[n]!!; val t = a.text(name, 16f, zeilen = 1); val z = a.waagrecht().apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = a.dp(56); setPadding(a.dp(20), 0, a.dp(8), 0); background = tippbar(null, 0f); isFocusable = true
            addView(t, lp(0, SOVIEL, 1f)); addView(a.bild(R.drawable.i_ab, "$name nach oben") { schieben(n, -1) }.apply { rotation = 180f }); addView(a.bild(R.drawable.i_ab, "$name nach unten") { schieben(n, 1) }); setOnClickListener { val w = weg(); a.e.startWeg = (if (n in w) w - n else w + n).joinToString(","); zeigen(n) } }
            zeilen[n] = Pair(z, t); s.addView(z); zeigen(n) } }
    private fun weg() = a.e.startWeg.split(',').filter { it.isNotEmpty() }.toSet()
    private fun zeigen(n: String) { val (z, t) = zeilen[n]!!; val aus = n in weg(); t.setTextColor(if (aus) 0xFF6E6656.toInt() else F.TEXT); val name = START_REIHEN.toMap()[n]; t.text = if (aus) "$name · ausgeblendet" else name; z.contentDescription = "$name, ${if (aus) "ausgeblendet" else "sichtbar"}" }
    private fun schieben(n: String, um: Int) { val i = folge.indexOf(n); val j = i + um; if (j !in folge.indices) return; folge = folge.toMutableList().apply { add(j, removeAt(i)) }; a.e.startFolge = folge.joinToString(","); val z = zeilen[n]!!.first; s.removeView(z); s.addView(z, j); z.translationY = -um * z.height.toFloat(); z.animate().translationY(0f).setDuration(140).start() }
}

/** Alle Genre-Knöpfe mit dem, was dahintersteckt: zum Nachsehen und Berichtigen. */
class StilSeite(a: MainActivity) : Seite(a) {
    private val s = a.senkrecht().apply { setPadding(0, 0, 0, a.dp(24)) }; private var stand = ""
    override fun bauen(): View = a.senkrecht(kopfzeile(a, "Nach Genre mischen", true), a.text("Zugeordnet wird nach den Schlagworten der Alben, sonst nach Künstler und Klang. Passt etwas nicht: im Menü des Albums „Genre festlegen“. Auf „Start“ macht gedrückt halten einen Knopf zum Favoriten.", 13f, F.MATT).apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(10)); setLineSpacing(0f, 1.2f) }).apply { addView(android.widget.ScrollView(a).apply { addView(s); isVerticalScrollBarEnabled = false }, lp(VOLL, 0, 1f)) }
    override fun auffrischen() { App.im { val z = a.bib.stile().mapValues { it.value.size }; val ohne = a.bib.alben.values.count { it.quelle == Quelle.BANDCAMP && it.id !in a.bib.marken }; App.oben { val n = "$z$ohne"; if (n == stand) return@oben; stand = n; s.removeAllViews()
        a.bib.genres?.let { g -> val alle = g.je.size; val neu = App.analyse.offen(); s.addView(a.text("${alle - g.offen} von $alle Songs haben ein Genre" + (if (g.geahnt.isNotEmpty()) ", ${g.geahnt.size} davon nach Klang oder Künstler erkannt" else "") + "." + (if (neu > 0) " $neu Songs auf dem Handy sind noch nicht fertig analysiert, danach werden es mehr." else ""), 13f, F.TEXT).apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(10)); setLineSpacing(0f, 1.2f) }) }
        for (x in Stile.ALLE.map { it.name } + (a.bib.genres?.weitere ?: emptyList())) { val c = z[x] ?: 0; s.addView(a.waagrecht().apply { gravity = Gravity.CENTER_VERTICAL; addView(a.menueZeile(0, x, if (c == 0) "noch nichts" else if (c == 1) "1 Titel" else "$c Titel") { a.auf(TitelSeite(a, x) { a.bib.stile()[x] ?: emptyList() }) }, lp(0, SOVIEL, 1f)); if (c > 0) addView(a.bild(R.drawable.i_play, "${x} mischen", F.GOLD) { mischen(a, x, (if (Stile.von(x) != null) "stil:$x" else "genre:$x")) }, lp(a.dp(48), a.dp(48), r = a.dp(12))) }) }
        if (ohne > 0) s.addView(a.text("Bei $ohne Bandcamp-Alben fehlen noch die Schlagworte. Mukke holt sie im WLAN nach und nach, solange die App läuft.", 13f, F.MATT).apply { setPadding(a.dp(20), a.dp(16), a.dp(20), 0); setLineSpacing(0f, 1.2f) }) } } }
}
/** Von Hand zuordnen; gilt für das ganze Album, egal aus welcher Quelle. */
fun stilBlatt(a: MainActivity, p: Platte) { val k = p.haupt.schluessel; App.im { val da = a.bib.stile().filterValues { l -> l.any { t -> p.alle.any { it.id == t.albumId } } }.keys; App.oben { val b = Blatt(a, "Genre festlegen", "${p.haupt.name}: Für welche Genre-Knöpfe soll das Album dabei sein?")
    for (x in Stile.ALLE) b.inhalt.addView(schalter(a, x.name, "", x.name in da) { an -> a.e.stilVonHand = Stile.vonHandSetzen(a.e.stilVonHand, k, x.name, an) })
    if (Stile.vonHand(a.e.stilVonHand)[k]?.keys?.any { it != Stile.WEG } == true) b.zeile(R.drawable.i_neu, "Wieder automatisch zuordnen") { for (x in Stile.ALLE) a.e.stilVonHand = Stile.vonHandSetzen(a.e.stilVonHand, k, x.name, null); a.bib.melden(); a.sp.hinweis("Wird wieder automatisch zugeordnet") }
    b.zeigen() } } }

fun starte(a: MainActivity, w: String) { if (w.startsWith("liste:")) w.substring(6).toLongOrNull()?.let { a.bib.listeGespielt(it) }
    App.im { val l = try { Dienst.liste(w) } catch (e: Exception) { App.oben { a.sp.hinweis(e.message ?: "Geht gerade nicht") }; return@im }; App.oben { if (l.isEmpty()) a.sp.hinweis(if (w.startsWith("mix") || w == "passend" || w == "handpan") "Dafür kennt Mukke noch zu wenige Titel – die Analyse läuft im Hintergrund" else "Da ist noch nichts drin") else { a.sp.spiele(l); if (Regex("(mix|stil|genre):.*").matches(w)) w.substringAfter(':').let { n -> Becher.thema(n).let { if (it.isNotEmpty()) a.sp.hinweis("$n: $it") } } } } } }
/** Die Misch-Knöpfe auf „Start“: Läuft schon Musik, erst fragen – man sieht ihnen nicht an, dass sie das Laufende ablösen. */
fun mischen(a: MainActivity, name: String, w: String) { if (!a.sp.spielt) { starte(a, w); return }
    Blatt(a, name, "Es läuft gerade Musik.").zeile(R.drawable.i_play, "Jetzt abspielen", "löst das Laufende ab") { starte(a, w) }
        .zeile(R.drawable.i_schlange, "Danach spielen", "hängt es ans Ende der Warteschlange") { App.im { val l = try { Dienst.liste(w) } catch (e: Exception) { emptyList() }; App.oben { if (l.isEmpty()) a.sp.hinweis("Da ist noch nichts drin") else { a.sp.ansEnde(l); a.sp.hinweis("${l.size} Titel kommen danach") } } } }
        .zeile(R.drawable.i_zu, "Doch nicht") { }.zeigen() }
fun teilen(a: MainActivity, titel: String, text: String) { a.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_SUBJECT, titel).putExtra(android.content.Intent.EXTRA_TEXT, text), titel)) }

// ------------------------------------------------------------------ Musik (alles in einer Liste)
class MusikSeite(a: MainActivity) : Seite(a), TitelSicht {
    private var was = "alben"; private val arten = listOf("alben" to "Alben", "titel" to "Titel", "kuenstler" to "Künstler", "genre" to "Genres")
    private val reiter = HashMap<String, TextView>(); private val quellen = HashMap<Quelle, TextView>(); private val alle = a.chip("Alles", true) { a.e.quellenAus = ""; neu() }
    private val zahl = a.text("", 13f, F.MATT); private val feld = FrameLayout(a)
    private var platten = listOf<Platte>(); private var gruppen = listOf<Triple<String, String, Platte>>()
    private val titel = TitelListe(a)
    private val raster by lazy { CoverRaster(a).apply { spalten = a.e.spalten; stretchMode = GridView.STRETCH_COLUMN_WIDTH; clipToPadding = false; setPadding(a.dp(10), 0, a.dp(10), a.dp(16)); isVerticalScrollBarEnabled = false; selector = tippbar(null, 0f); adapter = rasterAdapter
        schnell.marke = { i -> platten.getOrNull(i)?.let { p -> when (a.e.albumSort) { "name" -> anfang(p.haupt.name); "kuenstler" -> anfang(p.haupt.kuenstler); "jahr" -> p.alle.maxOf { it.jahr }.takeIf { it > 0 }?.toString() ?: "–"; else -> null } } }
        setOnItemClickListener { _, _, i, _ -> platten.getOrNull(i)?.let { a.auf(AlbumSeite(a, it)) } }; setOnItemLongClickListener { _, _, i, _ -> platten.getOrNull(i)?.let { plattenMenue(a, it) }; true } } }
    private val liste by lazy { listenSicht(a).apply { schnell.marke = titel::marke; adapter = titel; titelWisch(a); setOnItemClickListener { _, _, i, _ -> if (!titel.tipp(i)) a.sp.spiele(titel.l, i) }; setOnItemLongClickListener { _, _, i, _ -> titel.lang(i); true } } }
    private val gruppe by lazy { listenSicht(a).apply { schnell.marke = { i -> gruppen.getOrNull(i)?.let { anfang(it.first) } }; adapter = gruppenAdapter; setOnItemClickListener { _, _, i, _ -> gruppen.getOrNull(i)?.let { g -> if (was == "genre") a.auf(TitelSeite(a, g.first) { val aus = aus(); a.bib.sichtbar(aus).filter { it.genre == g.first } }) else a.auf(KuenstlerSeite(a, g.first)) } } } }
    private val rasterAdapter = object : BaseAdapter() { override fun getCount() = platten.size; override fun getItem(i: Int) = platten[i]; override fun getItemId(i: Int) = i.toLong(); override fun getView(i: Int, v: View?, p: ViewGroup) = (v as? AlbumKachel ?: AlbumKachel(a)).setzen(platten[i]) }
    private val gruppenAdapter = object : BaseAdapter() { override fun getCount() = gruppen.size; override fun getItem(i: Int) = gruppen[i]; override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup): View { val z = v as? LinearLayout ?: a.waagrecht().apply { setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8)); addView(ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP }, lp(a.dp(48), a.dp(48))); addView(a.senkrecht(a.text("", 16f, zeilen = 1), a.text("", 13f, F.MATT).apply { setPadding(0, a.dp(4), 0, 0) }), lp(0, SOVIEL, 1f, l = a.dp(14))) }
            val g = gruppen[i]; val b = z.getChildAt(0) as ImageView; b.rund(if (was == "genre") 8 else 24); App.bilder.zeigen(b, g.third.cover, g.first, a.dp(48)); (z.getChildAt(1) as LinearLayout).let { (it.getChildAt(0) as TextView).text = g.first; (it.getChildAt(1) as TextView).text = g.second }; return z } }

    override fun bauen(): View {
        val r = a.reihe(arten.map { (k, n) -> a.text(n, 16f, F.MATT, MITTEL).apply { setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12)); background = tippbar(null, a.dp(20).toFloat()); reiter[k] = this; setOnClickListener { was = k; neu() } } }, 10)
        val q = a.reihe(listOf(alle) + MUSIKQUELLEN.map { x -> a.chip(x.text, false) { nurOderDazu(x) }.also { c -> quellen[x] = c; c.setOnLongClickListener { nurQuelle(x); true } } }, 20)
        val k = kopfzeile(a, "Musik", false, a.bild(R.drawable.i_suche, "Suchen") { a.auf(SuchSeite(a)) }, a.bild(R.drawable.i_balken, "Sortieren") { sortieren() }, a.bild(R.drawable.i_zufall, "Alles gemischt abspielen") { mischen() })
        return a.senkrecht(k, r, q.apply { layoutParams = lp(VOLL, SOVIEL, o = a.dp(6)) }, zahl.apply { setPadding(a.dp(20), a.dp(10), a.dp(20), a.dp(8)) }).apply { addView(feld, lp(VOLL, 0, 1f)) }
    }
    private fun aus(): Set<Quelle> = a.e.quellenAus.split(',').mapNotNull { n -> MUSIKQUELLEN.firstOrNull { it.name == n } }.toSet()
    fun nurQuelle(q: Quelle) { a.e.quellenAus = MUSIKQUELLEN.filter { it != q }.joinToString(",") { it.name }; neu() }
    /** Von „Alles“ aus: nur diese Quelle. Sonst dazu- oder wegschalten. */
    private fun nurOderDazu(q: Quelle) { val x = aus(); if (x.isEmpty()) { nurQuelle(q); return }; val n = if (q in x) x - q else x + q; a.e.quellenAus = if (n.size == MUSIKQUELLEN.size) "" else n.joinToString(",") { it.name }; neu() }
    private var stand = ""; private var herzStand = listOf<String>()
    private fun neu() { stand = ""; auffrischen() }
    override fun spielerNeu() { if (was == "titel") titel.notifyDataSetChanged() }

    override fun auffrischen() {
        val x = aus(); alle.chipAn(x.isEmpty()); for ((q, c) in quellen) { c.chipAn(x.isNotEmpty() && q !in x); c.visibility = if (App.quellen.eingerichtet(q)) View.VISIBLE else View.GONE }
        for ((k, t) in reiter) { t.setTextColor(if (k == was) F.GOLD else F.MATT); t.isSelected = k == was }
        val s = "$was|${a.e.quellenAus}|${a.e.albumSort}|${a.e.titelSort}|${a.bib.titel.size}|${a.bib.platten.size}|${System.identityHashCode(a.bib.platten)}"
        val herzNeu = herzStand != a.bib.herzAlben; herzStand = a.bib.herzAlben
        if (s == stand) { if (was == "titel") titel.notifyDataSetChanged() else if (herzNeu && was == "alben") rasterAdapter.notifyDataSetChanged(); return }; stand = s
        val w = was
        App.im {
            val p = a.bib.platten.mapNotNull { p -> val l = p.alle.filter { it.quelle !in x }; if (l.isEmpty()) null else if (l.size == p.alle.size) p else Platte(l[0], l) }
            when (w) {
                "alben" -> { val l = when (a.e.albumSort) { "name" -> p.sortedBy { it.haupt.name.lowercase() }; "kuenstler" -> p.sortedWith(compareBy({ it.haupt.kuenstler.lowercase() }, { it.haupt.jahr })); "jahr" -> p.sortedByDescending { it.alle.maxOf { y -> y.jahr } }; else -> p.sortedByDescending { it.hinzu } }; zeigen(s, albenText(l.size)) { platten = l; rasterAdapter.notifyDataSetChanged(); raster } }
                "titel" -> { val l = titelSortieren(a, a.bib.sichtbar(x), a.e.titelSort); zeigen(s, "${l.size} Titel · ${dauerText(l.sumOf { it.dauerMs })}") { titel.abschnitt = when (a.e.titelSort) { "name" -> { t -> anfang(t.name) }; "kuenstler" -> { t -> anfang(t.kuenstler) }; "bpm" -> { t -> a.bib.angaben(t.id)?.bpm?.takeIf { it > 0 }?.let { "${Math.round(it)}" } ?: "–" }; else -> null }; titel.setzen(l); liste } }
                "kuenstler" -> { val l = p.groupBy { normName(it.haupt.kuenstler) }.values.map { g -> Triple(g[0].haupt.kuenstler.ifEmpty { "Unbekannt" }, albenText(g.size), g.firstOrNull { it.cover.isNotEmpty() } ?: g[0]) }.sortedBy { it.first.lowercase() }; zeigen(s, "${l.size} Künstler") { gruppen = l; gruppenAdapter.notifyDataSetChanged(); gruppe } }
                else -> { val nach = HashMap<String, Platte>(); for (y in p) for (z in y.alle) nach[z.id] = y; val l = a.bib.sichtbar(x).filter { it.genre.isNotEmpty() }.groupBy { it.genre }.mapNotNull { (g, t) -> t.firstNotNullOfOrNull { nach[it.albumId] }?.let { Triple(g, "${t.size} Titel", it) } }.sortedBy { it.first.lowercase() }; zeigen(s, "${l.size} Genres") { gruppen = l; gruppenAdapter.notifyDataSetChanged(); gruppe } }
            }
        }
    }
    private fun zeigen(s: String, z: String, f: () -> View) = App.oben { if (s != stand) return@oben; zahl.text = z; val v = f(); if (feld.getChildAt(0) !== v) { feld.removeAllViews(); feld.addView(v); v.alpha = 0f; v.animate().alpha(1f).setDuration(140).start() } }
    private fun mischen() { val x = aus(); App.im { val l = a.bib.sichtbar(x); App.oben { a.sp.spiele(l, 0, true) } } }
    private fun sortieren() { val b = Blatt(a, if (was == "titel") "Sortieren" else "Alben sortieren")
        if (was == "titel") for ((k, n) in TITELSORT) b.zeile(0, n, an = a.e.titelSort == k) { a.e.titelSort = k; neu() }
        else { for ((k, n) in listOf("neu" to "Neueste zuerst", "name" to "Albumname", "kuenstler" to "Künstler", "jahr" to "Erscheinungsjahr")) b.zeile(0, n, an = a.e.albumSort == k) { a.e.albumSort = k; was = "alben"; neu() }
            b.dazu(a.text("Cover pro Reihe", 14f, F.MATT).apply { setPadding(0, a.dp(12), 0, a.dp(4)) }).dazu(a.waagrecht().apply { for (n in 1..4) addView(a.chip("$n", a.e.spalten == n) { a.e.spalten = n; raster.spalten = n; b.zu() }, lp(0, SOVIEL, 1f, r = a.dp(8))) }) }
        b.zeigen() }
}
val TITELSORT = listOf("name" to "Name", "kuenstler" to "Künstler", "neu" to "Neueste zuerst", "bpm" to "Tempo (BPM)", "ton" to "Tonart", "dauer" to "Länge")
fun titelSortieren(a: MainActivity, l: List<Titel>, wie: String): List<Titel> = when (wie) { "kuenstler" -> l.sortedWith(compareBy({ it.kuenstler.lowercase() }, { it.album.lowercase() }, { it.nr })); "neu" -> l.sortedByDescending { it.hinzu }; "bpm" -> l.sortedBy { a.bib.angaben(it.id)?.bpm?.takeIf { b -> b > 0 } ?: 999f }
    "ton" -> l.sortedBy { camelot(a.bib.angaben(it.id)?.tonart ?: "").padStart(3, '0').ifBlank { "zz" }.let { s -> if (s == "000") "zz" else s } }; "dauer" -> l.sortedByDescending { it.dauerMs }; else -> l.sortedBy { it.name.lowercase() } }
fun anfang(s: String) = s.trim().firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
fun albenText(n: Int) = if (n == 1) "1 Album" else "$n Alben"
fun dauerText(ms: Long): String { val m = ms / 60000; return if (m >= 60) "${m / 60} Std ${m % 60} Min" else if (m == 0L && ms > 0) "unter 1 Min" else "$m Min" }

/** Eine Auswahl von Alben als Cover-Raster, etwa die Lieblingsalben. */
class PlattenSeite(a: MainActivity, private val titel: String, private val leerText: String, private val start: String, private val holen: () -> List<Platte>) : Seite(a) {
    private var l = listOf<Platte>(); private val hinweis = FrameLayout(a)
    private val raster = object : BaseAdapter() {
        override fun getCount() = (l.size + 1) / 2; override fun getItem(i: Int) = i; override fun getItemId(i: Int) = i.toLong()
        override fun isEnabled(i: Int) = false; override fun areAllItemsEnabled() = false
        override fun getView(i: Int, v: View?, eltern: ViewGroup): View {
            val z = v as? LinearLayout ?: LinearLayout(a).apply { setPadding(a.dp(10), 0, a.dp(10), 0); repeat(2) { addView(AlbumKachel(a), lp(0, SOVIEL, 1f)) } }
            for (n in 0..1) { val x = z.getChildAt(n) as AlbumKachel; val p = l.getOrNull(i * 2 + n); x.visibility = if (p == null) View.INVISIBLE else View.VISIBLE
                if (p != null) { x.setzen(p); x.setOnClickListener { a.auf(AlbumSeite(a, p)) }; x.setOnLongClickListener { plattenMenue(a, p); true } } }
            return z }
    }
    override fun bauen(): View = a.senkrecht(kopfzeile(a, titel, true, a.bild(R.drawable.i_play, "$titel abspielen", F.GOLD) { if (l.isNotEmpty()) starte(a, start) else a.sp.hinweis("Hier ist noch nichts drin") }.apply { if (start.isEmpty()) visibility = View.GONE })).apply { addView(listenSicht(a).apply { selector = android.graphics.drawable.ColorDrawable(0); addHeaderView(hinweis, null, false); adapter = raster }, lp(VOLL, 0, 1f)) }
    override fun auffrischen() { val n = holen(); if (n != l || hinweis.childCount == 0 && n.isEmpty()) { l = n; hinweis.removeAllViews(); if (n.isEmpty()) hinweis.addView(leer(a, R.drawable.i_herz, "Noch nichts hier", leerText)); raster.notifyDataSetChanged() } }
}

// ------------------------------------------------------------------ Kiste
class KisteSeite(a: MainActivity) : Seite(a) {
    private val name = a.text("", 20f, F.TEXT, MITTEL, 2).apply { gravity = Gravity.CENTER }; private val wer = a.text("", 15f, F.MATT, zeilen = 1).apply { gravity = Gravity.CENTER }; private val info = a.text("", 13f, 0xFF7A705C.toInt(), zeilen = 1).apply { gravity = Gravity.CENTER }
    private var jetzt: Platte? = null; private var fach = ""; private var stand = ""; private val faecher = a.waagrecht()
    private val kiste = Kiste(a, { p -> jetzt = p; name.text = p?.haupt?.name ?: ""; wer.text = p?.haupt?.kuenstler ?: ""; info.text = p?.let { listOfNotNull(it.haupt.jahr.takeIf { j -> j > 0 }?.toString(), it.genre.ifEmpty { null }, it.quellen.joinToString(" + ") { q -> q.text }).joinToString(" · ") } ?: "" }, { a.auf(AlbumSeite(a, it)) }, { spielePlatte(a, it) })
    override fun bauen(): View = a.senkrecht(kopfzeile(a, "Kiste", false, a.bild(R.drawable.i_suche, "Suchen") { a.auf(SuchSeite(a)) }), android.widget.HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; setPadding(a.dp(20), 0, a.dp(12), 0); addView(faecher) }).apply {
        addView(kiste, lp(VOLL, 0, 1f)); addView(a.senkrecht(name, wer.apply { setPadding(0, a.dp(6), 0, a.dp(6)) }, info).apply { setPadding(a.dp(28), 0, a.dp(28), 0); gravity = Gravity.CENTER; minimumHeight = a.dp(96) })
        addView(a.waagrecht().apply { gravity = Gravity.CENTER; setPadding(a.dp(20), a.dp(14), a.dp(20), a.dp(18)); addView(a.knopf("Ziehen", bild = R.drawable.i_wuerfel) { if (kiste.anzahl > 0) kiste.hin((0 until kiste.anzahl).random()) }, lp(SOVIEL, SOVIEL, r = a.dp(10))); addView(a.knopf("Auflegen", true, R.drawable.i_play) { jetzt?.let { spielePlatte(a, it) } }) }) }
    override fun auffrischen() { val s = "$fach|${System.identityHashCode(a.bib.platten)}"; if (s == stand) return; stand = s; App.im {
        val g = a.bib.platten.filter { it.genre.isNotEmpty() }.groupingBy { it.genre }.eachCount().entries.sortedByDescending { it.value }.take(12).map { it.key }
        val l = a.bib.platten.filter { p -> when (fach) { "" -> true; "Offline" -> p.alle.any { it.quelle == Quelle.LOKAL }; else -> p.genre == fach } }.sortedByDescending { it.hinzu }
        App.oben { if (s != stand) return@oben; faecher.removeAllViews(); for ((k, n) in listOf("" to "Alle", "Offline" to "Auf dem Handy") + g.map { it to it }) faecher.addView(a.chip(n, fach == k) { fach = k; auffrischen() }, lp(SOVIEL, SOVIEL, r = a.dp(8))); kiste.setzen(l); if (l.isEmpty()) { name.text = "Die Kiste ist noch leer"; wer.text = "Auf „Start“ eine Quelle einrichten" } } } }
}
fun spielePlatte(a: MainActivity, p: Platte, zufall: Boolean = false, dann: (List<Titel>) -> Unit = { l -> a.sp.spiele(l, 0, zufall) }) { if (a.bib.titelVon(p).isEmpty()) a.sp.hinweis("Holt die Titel …"); App.im { try { val l = Dienst.titelHolen(p); App.oben { if (l.isEmpty()) a.sp.hinweis("In diesem Album sind keine Titel") else dann(l) } } catch (e: Exception) { App.oben { a.sp.hinweis(e.message ?: "Geht gerade nicht") } } } }

// ------------------------------------------------------------------ Album, Künstler, beliebige Titelliste
class AlbumSeite(a: MainActivity, private var p: Platte) : Seite(a), TitelSicht {
    private val liste = TitelListe(a, mitCover = false, mitAlbum = false); private val info = a.text("", 13f, F.MATT); private var holt = false; private val lade = a.knopf("Offline", bild = R.drawable.i_laden) { ladeKnopf() }
    private val herz: ImageView = a.bild(R.drawable.i_herz, "Lieblingsalbum", F.GOLD) { a.bib.herz(p) }
    override fun bauen(): View {
        val c = Quadrat(a).apply { rund(14); scaleType = ImageView.ScaleType.CENTER_CROP }; App.bilder.zeigen(c, p.cover, p.haupt.name, 900)
        val kopf = a.senkrecht().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(a.dp(20), a.dp(4), a.dp(20), a.dp(14)); val b = minOf(a.resources.displayMetrics.widthPixels * 7 / 10, a.dp(320)); addView(c, lp(b, SOVIEL))
            addView(a.text(p.haupt.name, 22f, F.TEXT, MITTEL, 3).apply { gravity = Gravity.CENTER }, lp(SOVIEL, SOVIEL, o = a.dp(18))); addView(a.text(p.haupt.kuenstler, 16f, F.GOLD, zeilen = 1).apply { gravity = Gravity.CENTER; minHeight = a.dp(44); setPadding(a.dp(12), 0, a.dp(12), 0); hinter(tippbar(null, a.dp(16).toFloat()), 4); setOnClickListener { a.auf(KuenstlerSeite(a, p.haupt.kuenstler)) } }, lp(SOVIEL, SOVIEL)); addView(info.apply { gravity = Gravity.CENTER }, lp(SOVIEL, SOVIEL, u = a.dp(14)))
            addView(a.waagrecht().apply { addView(a.knopf("Abspielen", true, R.drawable.i_play) { spielePlatte(a, p) }, lp(0, SOVIEL, 1.2f, r = a.dp(8))); addView(lade, lp(0, SOVIEL, 1f)) }, lp(VOLL, SOVIEL))
            addView(a.waagrecht().apply { addView(a.knopf("Zur Playlist", bild = R.drawable.i_plus) { spielePlatte(a, p) { inListe(a, it) } }, lp(0, SOVIEL, 1f, r = a.dp(8))); addView(a.knopf("In die Schlange", bild = R.drawable.i_schlange) { spielePlatte(a, p) { a.sp.ansEnde(it) } }, lp(0, SOVIEL, 1f)) }, lp(VOLL, SOVIEL, o = a.dp(8))) }
        return a.senkrecht(kopfzeile(a, "", true, herz, a.bild(R.drawable.i_zufall, "Gemischt abspielen") { spielePlatte(a, p, true) }, a.bild(R.drawable.i_mehr, "Mehr") { plattenMenue(a, p) })).apply { addView(listenSicht(a).apply { addHeaderView(kopf, null, false); adapter = liste; titelWisch(a); setOnItemClickListener { _, _, i, _ -> if (i > 0 && !liste.tipp(i - 1)) a.sp.spiele(liste.l, i - 1) }; setOnItemLongClickListener { _, _, i, _ -> if (i > 0) liste.lang(i - 1); true } }, lp(VOLL, 0, 1f)) }
    }
    override fun spielerNeu() = liste.notifyDataSetChanged()
    override fun auffrischen() {
        p = a.bib.allePlatten.firstOrNull { it.haupt.schluessel == p.haupt.schluessel } ?: p
        val h = a.bib.istHerz(p); herz.setImageResource(if (h) R.drawable.i_herz_voll else R.drawable.i_herz); herz.contentDescription = if (h) "Kein Lieblingsalbum mehr" else "Lieblingsalbum"
        val l = a.bib.titelVon(p); liste.setzen(l); val alleDa = l.isNotEmpty() && l.all { a.bib.istOffline(it) }; val nurHandy = p.quellen == listOf(Quelle.LOKAL)
        lade.visibility = if (nurHandy) View.GONE else View.VISIBLE; val s = App.lader.auftraege.firstOrNull { x -> p.alle.any { it.id == x.album } }; (lade.getChildAt(1) as TextView).text = when { alleDa -> "Offline da"; s?.fehler?.isNotEmpty() == true -> "Nochmal laden"; s != null -> App.lader.stand?.takeIf { it.name == s.name }?.let { "${it.prozent} %" } ?: "wartet"; else -> "Offline" }
        info.text = if (l.isEmpty()) (if (holt) "Titel werden geholt …" else "") else listOfNotNull(p.alle.firstOrNull { it.jahr > 0 }?.jahr?.toString(), p.genre.ifEmpty { null }, "${l.size} Titel", dauerText(l.sumOf { it.dauerMs })).joinToString(" · ")
        val offen = p.alle.firstOrNull { it.quelle == Quelle.BANDCAMP && !it.titelDa }
        if (offen != null && !holt && p.alle.none { it.quelle != Quelle.BANDCAMP }) { holt = true; if (l.isEmpty()) info.text = "Titel werden geholt …"; App.im { val f = try { App.quellen.albumLaden(offen); null } catch (e: Exception) { e.message }; App.oben { if (f != null) info.text = f; auffrischenOhne() } } }
    }
    fun zeigt(x: Platte) = x.haupt.schluessel == p.haupt.schluessel
    private fun auffrischenOhne() { if (a.bib.titelVon(p).isNotEmpty()) auffrischen() }
    private fun ladeKnopf() { val l = a.bib.titelVon(p); if (l.isNotEmpty() && l.all { a.bib.istOffline(it) }) a.sp.hinweis("Liegt schon auf dem Handy") else if (App.lader.auftraege.any { x -> p.alle.any { it.id == x.album } }) a.auf(LadeSeite(a)) else { App.lader.album(p); a.sp.hinweis("Wird geladen") } }
}

class KuenstlerSeite(a: MainActivity, private val name: String) : Seite(a) {
    private var l = listOf<Platte>()
    private val ad = object : BaseAdapter() { override fun getCount() = l.size; override fun getItem(i: Int) = l[i]; override fun getItemId(i: Int) = i.toLong(); override fun getView(i: Int, v: View?, p: ViewGroup) = (v as? AlbumKachel ?: AlbumKachel(a)).setzen(l[i]) }
    override fun bauen(): View = a.senkrecht(kopfzeile(a, name, true, a.bild(R.drawable.i_zufall, "Gemischt abspielen") { App.im { val n = normName(name); val t = a.bib.sichtbar(emptySet()).filter { normName(it.kuenstler) == n || l.any { p -> p.alle.any { x -> x.id == it.albumId } } }; App.oben { a.sp.spiele(t, 0, true) } } })).apply { addView(CoverRaster(a).apply { spalten = 2; adapter = ad; clipToPadding = false; setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(16)); selector = tippbar(null, 0f); isVerticalScrollBarEnabled = false; setOnItemClickListener { _, _, i, _ -> a.auf(AlbumSeite(a, l[i])) }; setOnItemLongClickListener { _, _, i, _ -> plattenMenue(a, l[i]); true } }, lp(VOLL, 0, 1f)) }
    override fun auffrischen() { val n = normName(name); val titelIn = a.bib.titel.values.filter { normName(it.kuenstler) == n }.mapTo(HashSet()) { it.albumId }; val neu = a.bib.platten.filter { p -> normName(p.haupt.kuenstler) == n || p.alle.any { it.id in titelIn } }.sortedByDescending { it.haupt.jahr }; if (neu != l || herzStand != a.bib.herzAlben) { l = neu; herzStand = a.bib.herzAlben; ad.notifyDataSetChanged() } }
    private var herzStand = listOf<String>()
}

/** Titelliste mit Namen: Playlist, Favoriten, Genre, Zuletzt … */
class TitelSeite(a: MainActivity, private val name: String, private val pl: Playliste? = null, private val passtDazu: Boolean = pl != null, private val holen: () -> List<Titel>) : Seite(a), TitelSicht {
    private var dazu: PasstDazu? = null; private var bearbeiten = false; private val info = a.text("", 13f, F.MATT); private var kopf: LinearLayout? = null; private lateinit var sicht: ListView
    private val liste = TitelListe(a) { t, i -> titelMenue(a, t, if (pl != null && pl.herkunft == "eigen") ({ entfernen(i) }) else null) }
    private fun jetzt() = pl?.let { p -> a.bib.listen.firstOrNull { it.id == p.id } }
    /** Merkt sich, dass diese Playlist gespielt wurde – oft gespielte rücken nach oben. */
    private fun gezaehlt() { pl?.let { a.bib.listeGespielt(it.id) } }
    private fun entfernen(i: Int) { val p = jetzt() ?: return; val t = liste.l.getOrNull(i) ?: return; val vorher = p.titel; a.bib.listeSetzen(p, sichtbarEntfernen(vorher, { it in a.bib.titel }, i, t.id)); a.sp.hinweis("„${t.name}“ aus „${p.name}“ entfernt") { jetzt()?.let { a.bib.listeSetzen(it, vorher) } } }
    override fun bauen(): View { val r = ArrayList<View>(); if (pl != null) r += a.bild(R.drawable.i_mehr, "Mehr") { listenMenue(a, jetzt() ?: pl) }
        kopf = kopfzeile(a, name, true, *r.toTypedArray())
        sicht = listenSicht(a).apply { schnell.marke = liste::marke; adapter = liste; titelWisch(a); setOnItemClickListener { _, _, i, _ -> if (!liste.tipp(i)) { gezaehlt(); a.sp.spiele(liste.l, i) } }; setOnItemLongClickListener { _, _, i, _ -> liste.lang(i); true } }
        if (pl?.herkunft == "eigen") ziehbar(a, sicht, liste) { von, nach -> jetzt()?.let { p -> a.bib.listeSetzen(p, sichtbarVerschieben(p.titel, { it in a.bib.titel }, von, nach)) } }
        if (passtDazu) dazu = PasstDazu(a, sicht, liste, pl?.id)
        return a.senkrecht(kopf!!, a.waagrecht().apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(12)); addView(a.knopf("Abspielen", true, R.drawable.i_play) { gezaehlt(); a.sp.spiele(liste.l) }, lp(0, SOVIEL, 1f, r = a.dp(8))); addView(a.knopf("Gemischt", bild = R.drawable.i_zufall) { gezaehlt(); a.sp.spiele(liste.l, 0, true) }, lp(0, SOVIEL, 1f)) }, info.apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(8)) }).apply { addView(sicht, lp(VOLL, 0, 1f)) } }
    override fun spielerNeu() = liste.notifyDataSetChanged()
    override fun auffrischen() { jetzt()?.let { p -> kopf?.findViewWithTag<TextView>("titel")?.text = p.name }; App.im { val l = holen(); App.oben { dazu?.setzen(l) ?: liste.setzen(l); info.text = "${l.size} Titel · ${dauerText(l.sumOf { it.dauerMs })}" + (l.count { a.bib.istOffline(it) }.let { if (it in 1 until l.size) " · $it offline" else if (it == l.size && it > 0) " · alles offline" else "" }) } } }
}

/** Zeilen am Griff verschieben. */
@SuppressLint("ClickableViewAccessibility")
fun ziehbar(a: MainActivity, sicht: ListView, liste: TitelListe, verschieben: (Int, Int) -> Unit) {
    var von = -1; var zeile: View? = null
    liste.ziehen = { z, i -> von = i; zeile = z; z.alpha = 0.6f; z.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); sicht.requestDisallowInterceptTouchEvent(true) }
    sicht.setOnTouchListener { _, e -> if (von < 0) false else { when (e.actionMasked) {
        MotionEvent.ACTION_MOVE -> { if (e.y < a.dp(50)) sicht.smoothScrollBy(-a.dp(40), 60) else if (e.y > sicht.height - a.dp(50)) sicht.smoothScrollBy(a.dp(40), 60); val z = sicht.pointToPosition(a.dp(40), e.y.toInt()); if (z in liste.l.indices && z != von) { verschieben(von, z); von = z; zeile?.alpha = 1f; sicht.post { zeile = sicht.getChildAt(von - sicht.firstVisiblePosition); zeile?.alpha = 0.6f } } }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { zeile?.alpha = 1f; for (k in 0 until sicht.childCount) sicht.getChildAt(k).alpha = 1f; von = -1 } }; true } }
}

// ------------------------------------------------------------------ Suche
class SuchSeite(a: MainActivity) : Seite(a), TitelSicht {
    private val f = a.feld("", "Titel, Album, Künstler, Playlist …"); private val liste = TitelListe(a); private val oben = a.senkrecht(); private var nr = 0; private var alle: List<Titel>? = null
    override fun bauen(): View { f.addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable?) = suchen(); override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}; override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {} }); f.setOnEditorActionListener { _, _, _ -> a.tastaturWeg(); true }
        return a.senkrecht(a.waagrecht().apply { setPadding(a.dp(4), a.dp(8), a.dp(16), a.dp(8)); addView(a.bild(R.drawable.i_links, "Zurück") { a.zurueck() }); addView(f, lp(0, SOVIEL, 1f)) }).apply { addView(listenSicht(a).apply { addHeaderView(oben, null, false); adapter = liste; titelWisch(a); setOnItemClickListener { _, _, i, _ -> if (i > 0 && !liste.tipp(i - 1)) { a.tastaturWeg(); a.sp.spiele(liste.l, i - 1) } }; setOnItemLongClickListener { _, _, i, _ -> if (i > 0) { a.tastaturWeg(); liste.lang(i - 1) }; true } }, lp(VOLL, 0, 1f)) } }
    override fun gezeigt() { f.requestFocus(); f.postDelayed({ a.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0) }, 180) }
    override fun spielerNeu() = liste.notifyDataSetChanged()
    private fun suchen() { val n = ++nr; val s = Suche(f.text.toString()); App.eilig.execute { if (n != nr) return@execute
        val t = if (s.leer) emptyList() else (alle ?: a.bib.sichtbar(emptySet()).also { alle = it }).filter { s.passt(it.name, it.kuenstler, it.album) }.sortedBy { if (s.passt(it.name)) 0 else 1 }.take(300)
        val p = if (s.leer) emptyList() else a.bib.platten.filter { s.passt(it.haupt.name, it.haupt.kuenstler) }.take(20); val l = if (s.leer) emptyList() else a.bib.listen.filter { s.passt(it.name) }.take(6)
        App.haupt.post { if (n != nr) return@post; oben.removeAllViews(); for (x in l) oben.addView(a.waagrecht().apply { gravity = Gravity.CENTER_VERTICAL; addView(a.menueZeile(R.drawable.i_listen, x.name, "${x.titel.size} Titel") { a.auf(playlistSeite(a, x)) }, lp(0, SOVIEL, 1f)); if (x.titel.isNotEmpty()) addView(a.bild(R.drawable.i_play, "${x.name} abspielen", F.GOLD, 48, 13) { a.tastaturWeg(); starte(a, "liste:${x.id}") }, lp(a.dp(48), a.dp(48), r = a.dp(10))) }); if (p.isNotEmpty()) oben.addView(a.reihe(p.map { x -> AlbumKachel(a, a.dp(124)).setzen(x).apply { setOnClickListener { a.auf(AlbumSeite(a, x)) }; setOnLongClickListener { a.tastaturWeg(); plattenMenue(a, x); true } } }, 12)); if (!s.leer && t.isEmpty() && p.isEmpty() && l.isEmpty()) oben.addView(leer(a, R.drawable.i_suche, "Nichts gefunden", if (a.bib.alben.values.any { it.quelle == Quelle.BANDCAMP && !it.titelDa }) "Die Titel deiner Bandcamp-Alben werden noch nach und nach geholt. Such solange nach Album oder Künstler." else "Vielleicht anders geschrieben?")); liste.setzen(t) } } }
}
fun playlistSeite(a: MainActivity, p: Playliste) = TitelSeite(a, p.name, p) { a.bib.listen.firstOrNull { it.id == p.id }?.let { a.bib.finden(it.titel) } ?: emptyList() }
