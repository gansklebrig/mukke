package de.gansklebrig.mukke

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Schwarz-Gold, zurückhaltend. Gold nur für das, was gerade läuft oder an ist. Kein Blau. */
object F {
    const val GRUND = 0xFF0B0A08.toInt()
    const val FLAECHE = 0xFF15120D.toInt()
    const val FLAECHE2 = 0xFF1F1A12.toInt()
    const val LINIE = 0xFF2C2519.toInt()
    const val GOLD = 0xFFC9A961.toInt()
    const val HELL = 0xFFE9D7A5.toInt()
    const val TEXT = 0xFFEDE6D6.toInt()
    const val MATT = 0xFF9C927E.toInt()
    const val WARN = 0xFFD9774A.toInt()
}

val LICHT: Typeface by lazy { Typeface.create("sans-serif-light", Typeface.NORMAL) }
val MITTEL: Typeface by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density + 0.5f).toInt()
fun flaeche(farbe: Int, radius: Float, rand: Int = 0, breite: Int = 1): GradientDrawable = GradientDrawable().apply { setColor(farbe); cornerRadius = radius; if (rand != 0) setStroke(breite, rand) }
fun tippbar(inhalt: Drawable?, radius: Float): Drawable = RippleDrawable(ColorStateList.valueOf(0x33C9A961), inhalt, flaeche(-1, radius))
fun View.rund(r: Int) { outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, context.dp(r).toFloat()) } }; clipToOutline = true }

fun Context.text(s: CharSequence, groesse: Float = 15f, farbe: Int = F.TEXT, schrift: Typeface = Typeface.DEFAULT, zeilen: Int = 0) = TextView(this).apply {
    text = s; textSize = groesse; setTextColor(farbe); typeface = schrift; includeFontPadding = false; if (zeilen > 0) { maxLines = zeilen; ellipsize = TextUtils.TruncateAt.END } }
/** Einzeilige Beschriftung: Wird es eng (große Schrift, schmales Handy), schrumpft sie bis auf 70 %, bevor etwas abgeschnitten wird. */
class SchrumpfText(c: Context) : TextView(c) {
    private var voll = 0f; private val mess = Paint()
    override fun onMeasure(b: Int, h: Int) {
        if (voll == 0f) voll = textSize; mess.set(paint); mess.textSize = voll; val w = mess.measureText(text.toString())
        val platz = if (MeasureSpec.getMode(b) == MeasureSpec.UNSPECIFIED) w else (MeasureSpec.getSize(b) - compoundPaddingLeft - compoundPaddingRight - 1).toFloat()
        val z = if (w <= platz) voll else (voll * platz / w).coerceAtLeast(voll * 0.7f); if (Math.abs(z - textSize) > 0.4f) setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, z)
        super.onMeasure(b, h) }
}
fun Context.passend(s: String, groesse: Float, farbe: Int, schrift: Typeface = Typeface.DEFAULT) = SchrumpfText(this).apply { text = s; textSize = groesse; setTextColor(farbe); typeface = schrift; includeFontPadding = false; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
/** Ränder, unter denen etwas verschwinden würde: Leisten, Kamera-Aussparung, Tastatur (links, oben, rechts, unten). */
fun raenderAus(i: android.view.WindowInsets): IntArray = if (android.os.Build.VERSION.SDK_INT >= 30) i.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime()).let { intArrayOf(it.left, it.top, it.right, it.bottom) }
    else @Suppress("DEPRECATION") intArrayOf(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
fun Context.bild(id: Int, sagt: String?, farbe: Int = F.TEXT, gross: Int = 48, innen: Int = 12, tipp: (View) -> Unit) = ImageView(this).apply {
    setImageResource(id); imageTintList = ColorStateList.valueOf(farbe); contentDescription = sagt; val p = dp(innen); setPadding(p, p, p, p); layoutParams = LinearLayout.LayoutParams(dp(gross), dp(gross))
    background = tippbar(null, dp(gross / 2).toFloat()); setOnClickListener(tipp) }
fun ImageView.farbe(f: Int) { imageTintList = ColorStateList.valueOf(f) }
fun Context.senkrecht(vararg v: View) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; v.forEach { addView(it) } }
fun Context.waagrecht(vararg v: View) = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; v.forEach { addView(it) } }
fun lp(b: Int, h: Int, gewicht: Float = 0f, l: Int = 0, o: Int = 0, r: Int = 0, u: Int = 0) = LinearLayout.LayoutParams(b, h, gewicht).apply { setMargins(l, o, r, u) }
const val VOLL = ViewGroup.LayoutParams.MATCH_PARENT
const val SOVIEL = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.knopf(s: String, voll: Boolean = false, bild: Int = 0, tipp: (View) -> Unit) = waagrecht().apply {
    gravity = Gravity.CENTER; minimumHeight = dp(46); setPadding(dp(14), 0, dp(14), 0); val r = dp(23).toFloat()
    background = tippbar(if (voll) flaeche(F.GOLD, r) else flaeche(F.FLAECHE2, r, 0x55C9A961), r)
    val f = if (voll) F.GRUND else F.HELL
    if (bild != 0) addView(ImageView(context).apply { setImageResource(bild); farbe(f) }, lp(dp(20), dp(20), r = dp(8)))
    addView(passend(s, 15f, f, MITTEL)); contentDescription = s; setOnClickListener(tipp); isFocusable = true
}
fun Context.chip(s: String, an: Boolean, tipp: (View) -> Unit) = text(s, 14f, if (an) F.GRUND else F.TEXT, if (an) MITTEL else Typeface.DEFAULT, 1).apply { gravity = Gravity.CENTER; minHeight = dp(46); setPadding(dp(15), dp(4), dp(15), dp(4)); chipAn(an); setOnClickListener(tipp) }
/** Bild kleiner als die Berührfläche: oben und unten bleiben [um] dp frei, tippen darf man dort trotzdem. */
fun View.hinter(d: Drawable, um: Int, seite: Int = 0) { val l = paddingLeft; val o = paddingTop; val r = paddingRight; val u = paddingBottom; background = android.graphics.drawable.InsetDrawable(d, context.dp(seite), context.dp(um), context.dp(seite), context.dp(um)); setPadding(l, o, r, u) }
fun TextView.chipAn(an: Boolean) { val r = context.dp(19).toFloat(); hinter(tippbar(flaeche(if (an) F.GOLD else F.FLAECHE2, r), r), 4); setTextColor(if (an) F.GRUND else F.TEXT); typeface = if (an) MITTEL else Typeface.DEFAULT; isSelected = an }
fun Context.reihe(v: List<View>, rand: Int = 16) = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; setPadding(dp(rand), 0, dp(rand - 8), 0); addView(waagrecht().apply { v.forEach { addView(it, lp(SOVIEL, SOVIEL, r = dp(8))) } }) }

/** Regler: zur Seite ziehen = stellen, tippen = dorthin, doppelt tippen = zurück auf den Grundwert. Wer darauf nur hoch- oder runterblättert, verstellt nichts. */
class Regler(ctx: Context, private val von: Int, private val bis: Int, wert: Int, private val grund: Int, private val zeigen: (Int) -> Unit, private val fertig: (Int) -> Unit) : View(ctx) {
    var wert = wert; private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var gross = 0f; private var x0 = 0f; private var y0 = 0f; private var zieht = false; private var grundwert = false
    private val schwelle = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
    private val tippen = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() { override fun onDown(e: MotionEvent) = true
        override fun onDoubleTap(e: MotionEvent): Boolean { grundwert = true; setzen(grund); performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); fertig(this@Regler.wert); return true } })
    init { isFocusable = true; zeigen(wert); sagen() }
    var was = "Regler"; set(v) { field = v; sagen() }
    private fun sagen() { contentDescription = "$was, $wert von $bis" }
    fun setzen(w: Int) { val n = w.coerceIn(von, bis); if (n != wert) { wert = n; zeigen(n); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); sagen(); invalidate() } }
    override fun onMeasure(b: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(b), context.dp(48))
    override fun onDraw(c: Canvas) {
        val r = context.dp(9) + gross * context.dp(3); val l = context.dp(14).toFloat(); val w = width - 2 * l; val y = height / 2f; val x = l + w * (wert - von) / (bis - von).toFloat()
        p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = context.dp(4).toFloat(); p.color = F.LINIE; c.drawLine(l, y, l + w, y, p); p.color = F.GOLD; c.drawLine(l, y, x, y, p)
        val gx = l + w * (grund - von) / (bis - von).toFloat(); p.color = F.MATT; c.drawCircle(gx, y + context.dp(13), context.dp(1.6f).toFloat(), p); p.color = F.HELL; c.drawCircle(x, y, r, p)
    }
    private fun anim(z: Float) = ValueAnimator.ofFloat(gross, z).apply { duration = 120; addUpdateListener { gross = it.animatedValue as Float; invalidate() }; start() }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { grundwert = false; zieht = false; x0 = e.x; y0 = e.y; anim(1f) }
        tippen.onTouchEvent(e); if (grundwert) { if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) anim(0f); return true }
        val l = context.dp(14).toFloat(); fun hier() = Math.round(von + (e.x - l) / (width - 2 * l) * (bis - von))
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { val dx = Math.abs(e.x - x0); if (!zieht && dx > schwelle && dx > Math.abs(e.y - y0)) { zieht = true; parent.requestDisallowInterceptTouchEvent(true) }; if (zieht) setzen(hier()) }
            MotionEvent.ACTION_UP -> { anim(0f); if (zieht) fertig(wert) else if (e.eventTime - e.downTime < 350 && Math.abs(e.y - y0) <= schwelle) { setzen(hier()); fertig(wert) } }
            MotionEvent.ACTION_CANCEL -> { anim(0f); if (zieht) fertig(wert) }
        }
        return true
    }
    // TalkBack: als Regler ansagen und schrittweise stellbar
    override fun onInitializeAccessibilityNodeInfo(i: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(i); i.className = "android.widget.SeekBar"; i.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); i.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD) }
    override fun performAccessibilityAction(w: Int, x: android.os.Bundle?): Boolean { val s = maxOf(1, (bis - von) / 20); val n = when (w) { android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> s; android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -s; else -> return super.performAccessibilityAction(w, x) }; setzen(wert + n); fertig(wert); return true }
}

/** Wellenbild des Titels als Sprungleiste. */
class Welle(ctx: Context, private val springen: (Float) -> Unit) : View(ctx) {
    private var daten = ByteArray(0); private var ort = 0f; private var zieht = -1f
    var schleife: Pair<Float, Float>? = null; set(v) { if (field != v) { field = v; invalidate() } }
    var ziehen: ((Float) -> Unit)? = null
    private var kap = emptyList<Kapitel>(); private var kapLang = 0L
    /** Kapitel als kleine Kerben am unteren Rand, Werbung als blasser Streifen. */
    fun kapitel(l: List<Kapitel>, dauer: Long) { if (l !== kap || dauer != kapLang) { kap = l; kapLang = dauer; invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { contentDescription = "Stelle im Titel"; isFocusable = true }
    fun setzen(d: ByteArray?, o: Float) { val n = d ?: ByteArray(0); if (n !== daten || Math.abs(o - ort) * width > 0.4f) { daten = n; ort = o; invalidate() } }
    override fun onMeasure(b: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(b), context.dp(64))
    override fun onDraw(c: Canvas) {
        val o = if (zieht >= 0) zieht else ort; val m = height / 2f; val abstand = context.dp(4).toFloat(); val n = (width / abstand).toInt(); p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = context.dp(2).toFloat()
        schleife?.let { (a, b) -> p.color = 0x22C9A961; c.drawRect(a * width, 0f, b * width, height.toFloat(), p) }
        for (i in 0 until n) { val x = (i + 0.5f) * abstand; val h = if (daten.isEmpty()) context.dp(1.5f).toFloat() else daten[i * daten.size / n] / 127f * (m - context.dp(4))
            p.color = if (x <= o * width) F.GOLD else 0xFF3B3326.toInt(); c.drawLine(x, m - h, x, m + h, p) }
        if (kapLang > 0) for ((i, k) in kap.withIndex()) { val x = k.ms / kapLang.toFloat() * width; if (k.werbung) { p.color = 0x30EFE6D2; c.drawRect(x, 0f, (kap.getOrNull(i + 1)?.ms ?: kapLang) / kapLang.toFloat() * width, height.toFloat(), p) }
            if (k.ms > 0) { p.color = F.MATT; c.drawLine(x, height - context.dp(9).toFloat(), x, height - context.dp(2).toFloat(), p) } }
        p.color = F.HELL; p.strokeWidth = context.dp(if (zieht >= 0) 3 else 2).toFloat(); c.drawLine(o * width, context.dp(4).toFloat(), o * width, height - context.dp(4).toFloat(), p)
    }
    private var x0 = 0f; private var y0 = 0f; private var fest = false; private var gilt = true
    /** Tippen oder zur Seite ziehen springt. Wer hoch- oder runterwischt, will nicht springen: Dann bleibt alles, wie es war. */
    override fun onTouchEvent(e: MotionEvent): Boolean { val x = (e.x / width).coerceIn(0f, 1f); val dx = Math.abs(e.x - x0); val dy = Math.abs(e.y - y0)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { x0 = e.x; y0 = e.y; fest = false; gilt = true } else if (!gilt) return true
        else if (!fest && e.actionMasked == MotionEvent.ACTION_MOVE) { if (dx > context.dp(10) && dx > dy) { fest = true; parent.requestDisallowInterceptTouchEvent(true) } else if (dy > context.dp(24)) { gilt = false; zieht = -1f; ziehen?.invoke(-1f); invalidate(); return true } }
        when (e.actionMasked) { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> { zieht = x; ziehen?.invoke(x) }; MotionEvent.ACTION_UP -> { zieht = -1f; ort = x; springen(x); ziehen?.invoke(-1f) }; MotionEvent.ACTION_CANCEL -> { zieht = -1f; ziehen?.invoke(-1f) } }
        invalidate(); return true }
}

/** Blatt, das von unten hereinkommt – für Menüs und kleine Einstellungen. */
class Blatt(private val a: Activity, titel: String, info: String = "") {
    val d = Dialog(a, android.R.style.Theme_Material_NoActionBar)
    val inhalt = a.senkrecht().apply { setPadding(0, 0, 0, a.dp(12)) }
    init {
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val kopf = a.senkrecht(View(a).apply { background = flaeche(F.LINIE, a.dp(2).toFloat()); layoutParams = lp(a.dp(36), a.dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = a.dp(14) } },
            a.text(titel, 18f, F.HELL, MITTEL, 2)).apply { setPadding(a.dp(20), a.dp(10), a.dp(20), a.dp(10)); if (info.isNotEmpty()) addView(a.text(info, 13f, F.MATT).apply { setLineSpacing(0f, 1.15f) }, lp(VOLL, SOVIEL, o = a.dp(5))) }
        val rolle = object : ScrollView(a) { override fun onMeasure(b: Int, h: Int) { val m = (a.resources.displayMetrics.heightPixels * 0.72f).toInt(); super.onMeasure(b, View.MeasureSpec.makeMeasureSpec(if (View.MeasureSpec.getMode(h) == View.MeasureSpec.UNSPECIFIED) m else minOf(m, View.MeasureSpec.getSize(h)), View.MeasureSpec.AT_MOST)) } }.apply { addView(inhalt); isVerticalScrollBarEnabled = false }
        val r = a.dp(22).toFloat()
        val ganz = a.senkrecht(kopf, rolle).apply { background = GradientDrawable().apply { setColor(F.FLAECHE); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) } }
        // Das Fenster füllt den Bildschirm, das Blatt sitzt unten darin: Nur so ist sicher bekannt, wie hoch die Tastatur ist, und nichts verschwindet dahinter
        ganz.isClickable = true
        // der zweite Tipp eines Doppeltipps soll nicht die Zeile treffen, die gerade erst unter dem Finger erschienen ist
        val huelle = object : android.widget.FrameLayout(a) { private var weg = false
            override fun dispatchTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked == MotionEvent.ACTION_DOWN) weg = android.os.SystemClock.elapsedRealtime() - auf < 280; return weg || super.dispatchTouchEvent(e) } }.apply { addView(ganz, android.widget.FrameLayout.LayoutParams(VOLL, SOVIEL, Gravity.BOTTOM)); setOnClickListener { d.cancel() }; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnApplyWindowInsetsListener { v, i -> val x = raenderAus(i); val u = x[3]; val tastatur = u > a.resources.displayMetrics.heightPixels / 5; v.setPadding(x[0], x[1], x[2], if (tastatur) u else 0); ganz.setPadding(0, 0, 0, if (tastatur) 0 else u); i } }
        d.setContentView(huelle); d.setOnKeyListener { _, _, e -> (a as? MainActivity)?.laut?.taste(e) == true }          // Lautstärketasten wirken auch hier auf die Anlage
        d.window!!.apply { setBackgroundDrawable(ColorDrawable(0)); setLayout(VOLL, VOLL); if (android.os.Build.VERSION.SDK_INT >= 30) setDecorFitsSystemWindows(false); addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); setDimAmount(0.6f); setWindowAnimations(R.style.BlattAnim); navigationBarColor = F.FLAECHE
            @Suppress("DEPRECATION") setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
        d.setCanceledOnTouchOutside(true)
    }
    fun zu() { if (d.isShowing) d.dismiss() }
    private val name = titel; private var auf = 0L
    fun zeigen(): Blatt { val j = android.os.SystemClock.elapsedRealtime(); val o = offen?.get()
        if (a.isFinishing || a.isDestroyed || name == letztes && j - wann < 450 || o != null && o !== this && o.a === a && o.name == name && o.d.isShowing) return this; letztes = name; wann = j; auf = j; d.show(); offen = java.lang.ref.WeakReference(this); return this }
    companion object { private var letztes = ""; private var wann = 0L; private var offen: java.lang.ref.WeakReference<Blatt>? = null; val liegtDa get() = offen?.get()?.d?.isShowing == true }          // ein Doppeltipp soll nicht zwei Blätter übereinander öffnen, auch wenn das Handy gerade lahmt
    fun zeile(bild: Int, s: String, info: String = "", an: Boolean = false, bleibt: Boolean = false, tipp: () -> Unit): Blatt { inhalt.addView(a.menueZeile(bild, s, info, an) { if (!bleibt) zu(); tipp() }); return this }
    fun dazu(v: View, rand: Int = 20): Blatt { inhalt.addView(v, lp(VOLL, SOVIEL, l = a.dp(rand), r = a.dp(rand), o = a.dp(4), u = a.dp(4))); return this }
}

fun Context.menueZeile(bild: Int, s: String, info: String = "", an: Boolean = false, tipp: () -> Unit): View = waagrecht().apply {
    minimumHeight = dp(54); setPadding(dp(20), dp(8), dp(20), dp(8)); background = tippbar(null, 0f); setOnClickListener { tipp() }
    if (bild != 0) addView(ImageView(context).apply { setImageResource(bild); farbe(if (an) F.GOLD else F.MATT) }, lp(dp(22), dp(22), r = dp(18)))
    addView(senkrecht(text(s, 16f, if (an) F.GOLD else F.TEXT, zeilen = 2)).apply { if (info.isNotEmpty()) addView(text(info, 13f, F.MATT).apply { setLineSpacing(0f, 1.1f) }, lp(VOLL, SOVIEL, o = dp(3))) }, lp(0, SOVIEL, 1f))
    if (an) addView(ImageView(context).apply { setImageResource(R.drawable.i_haken); farbe(F.GOLD) }, lp(dp(20), dp(20)))
}

/** Quer legt die Tastatur sonst ein weißes Eingabefeld über die ganze App. */
const val OHNE_VOLLBILD = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI or android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
fun Context.feld(wert: String, hinweis: String, art: Int = InputType.TYPE_CLASS_TEXT) = EditText(this).apply { setText(wert); hint = hinweis; setHintTextColor(0xFF6E6656.toInt()); setTextColor(F.TEXT); textSize = 16f; isSingleLine = true; inputType = art; imeOptions = EditorInfo.IME_ACTION_DONE or OHNE_VOLLBILD
    background = flaeche(F.FLAECHE2, dp(12).toFloat(), F.LINIE, dp(1)); setPadding(dp(14), dp(13), dp(14), dp(13)); highlightColor = 0x55C9A961; if (android.os.Build.VERSION.SDK_INT >= 29) textCursorDrawable = GradientDrawable().apply { setColor(F.GOLD); setSize(dp(2), 0) } }

fun Activity.frage(titel: String, info: String, ja: String, dann: () -> Unit) { val b = Blatt(this, titel, info); b.dazu(waagrecht().apply { addView(knopf("Abbrechen") { b.zu() }, lp(0, SOVIEL, 1f, r = dp(8))); addView(knopf(ja, true) { b.zu(); dann() }, lp(0, SOVIEL, 1f)) }); b.zeigen() }
fun Activity.eingabeFeld(titel: String, wert: String, hinweis: String, dann: (String) -> Unit) { val b = Blatt(this, titel); val f = feld(wert, hinweis); val los = { val s = f.text.toString().trim().take(120); if (s.isEmpty()) f.hint = "Bitte etwas eingeben" else if (b.d.isShowing) { b.zu(); dann(s) } }
    f.setOnEditorActionListener { _, _, _ -> los(); true }; b.dazu(f).dazu(knopf("Fertig", true) { los() }); @Suppress("DEPRECATION") b.d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    // die Tastatur lässt sich erst rufen, wenn das Fenster wirklich vorne ist; vorher verhallt die Bitte
    fun tastatur() { if (b.d.isShowing && f.hasWindowFocus()) { f.requestFocus(); getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0) } }
    f.requestFocus(); f.viewTreeObserver.addOnWindowFocusChangeListener { da -> if (da) f.postDelayed({ tastatur() }, 60) }; b.zeigen(); f.postDelayed({ tastatur() }, 700) }

/** Quadratisches Bild (Cover im Raster). */
class Quadrat(ctx: Context) : ImageView(ctx) { init { scaleType = ScaleType.CENTER_CROP; setBackgroundColor(F.FLAECHE2) }; override fun onMeasure(b: Int, h: Int) = super.onMeasure(b, b) }

fun quellenBild(q: Quelle) = when (q) { Quelle.LOKAL -> R.drawable.i_handy; Quelle.BANDCAMP -> R.drawable.i_platte; Quelle.DRIVE -> R.drawable.i_wolke; Quelle.SERVER -> R.drawable.i_server; Quelle.PODCAST -> R.drawable.i_podcast; Quelle.BUCH -> R.drawable.i_buch }
