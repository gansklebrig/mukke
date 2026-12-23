package de.gansklebrig.mukke

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Das Klangbild. Ab Android 13 rechnet die Grafikkarte für jeden Bildpunkt eine „Welt“ (Nebel, Tunnel, Mandala, Dünen,
 * Polarlicht), die stetig weiterzieht: Die Lautstärke treibt die Fahrt, der Bass das Atmen, das Spektrum formt Ringe,
 * Kämme und Vorhänge, die Höhen das Funkeln. Alles ist geglättet (schnell rauf, langsam runter), nichts springt.
 * Gerechnet wird in halber Auflösung und nur, solange das Bild zu sehen ist. Tippen = nächste Welt, doppelt = Vollbild.
 */
class Klangbild(ctx: Context, private val motor: Motor, private val gewechselt: (Int) -> Unit, private val voll: () -> Unit) : android.widget.FrameLayout(ctx) {
    companion object { val ARTEN = listOf("Nebel", "Tunnel", "Mandala", "Dünen", "Polarlicht"); private const val N = 2048 }
    /** Wischen: 1 = nächster Titel, -1 = voriger, 0 = nach unten (schließen). */
    var wisch: ((Int) -> Unit)? = null
    var art = 0; set(v) { field = ((v % ARTEN.size) + ARTEN.size) % ARTEN.size; schrift = 90; alt?.art = field; schild.invalidate() }
    private var schrift = 0
    private val alt: KlangAlt? = if (android.os.Build.VERSION.SDK_INT < 33) KlangAlt(ctx, motor) else null
    private val welt: View? = if (alt == null) Welt() else null
    private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = LICHT }
    private val schild = object : View(ctx) { override fun onDraw(c: Canvas) { if (schrift > 0) { schrift--; name.textSize = width / 17f; name.color = (minOf(255, schrift * 5) shl 24) or 0xE9D7A5; c.drawText(ARTEN[art], width / 2f, height * 0.94f, name); postInvalidateOnAnimation() } } }
    private val gesten = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { art += 1; gewechselt(art); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean { voll(); return true }
        override fun onFling(x: MotionEvent?, y: MotionEvent, vx: Float, vy: Float): Boolean { if (Math.abs(vx) > Math.abs(vy) * 1.5f && Math.abs(vx) > 900) wisch?.invoke(if (vx < 0) 1 else -1) else if (vy > 900 && vy > Math.abs(vx) * 1.5f) wisch?.invoke(0); return true }
    })
    init { keepScreenOn = true; contentDescription = "Klangbild. Tippen wechselt die Welt, doppelt tippen schaltet Vollbild."; isFocusable = true; setBackgroundColor(Color.BLACK)
        alt?.let { addView(it, LayoutParams(-1, -1)) }
        welt?.let { it.pivotX = 0f; it.pivotY = 0f; it.scaleX = 2f; it.scaleY = 2f; it.setLayerType(LAYER_TYPE_HARDWARE, null); addView(it) }
        addView(schild, LayoutParams(-1, -1)) }
    override fun onInterceptTouchEvent(e: MotionEvent) = true
    override fun onTouchEvent(e: MotionEvent) = gesten.onTouchEvent(e)
    override fun onMeasure(b: Int, h: Int) { super.onMeasure(b, h); welt?.measure(MeasureSpec.makeMeasureSpec((measuredWidth + 1) / 2, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((measuredHeight + 1) / 2, MeasureSpec.EXACTLY)) }
    override fun onLayout(ch: Boolean, l: Int, o: Int, r: Int, u: Int) { super.onLayout(ch, l, o, r, u); welt?.layout(0, 0, (r - l + 1) / 2, (u - o + 1) / 2) }
    override fun onVisibilityChanged(v: View, sichtbar: Int) { super.onVisibilityChanged(v, sichtbar); if (sichtbar == VISIBLE) { schrift = 90; schild.invalidate(); welt?.invalidate() } }

    // ---- Zuhören: Spektrum in 16 Bändern, geglättet und auf die Lautstärke des Stücks eingepegelt ----
    private val probe = FloatArray(N); private val re = DoubleArray(N); private val im = DoubleArray(N)
    private val fenster = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / N)).toFloat() }
    private val kante = IntArray(17) { (35.0 * 400.0.pow(it / 16.0) / (RATE.toDouble() / N)).toInt().coerceIn(1, N / 2 - 1) }
    private val band = FloatArray(16); private var spitze = 0.05f
    private var bass = 0f; private var mitte = 0f; private var hoch = 0f; private var laut = 0f; private var puls = 0f; private var bassRuhe = 0f
    private var fahrt = 0f; private var dreh = 0f; private var farbe = 0f; private var uhr = 0L

    private fun hoeren(dt: Float) {
        val da = motor.bildLesen(probe)
        for (i in 0 until N) { re[i] = (probe[i] * fenster[i]).toDouble(); im[i] = 0.0 }
        fft(re, im)
        val rauf = 1f - Math.exp(-dt / 0.045).toFloat(); val runter = 1f - Math.exp(-dt / 0.28).toFloat(); var hoechst = 0f; val roh = FloatArray(16)
        for (k in 0 until 16) { var e = 0.0; val von = kante[k]; val bis = maxOf(von + 1, kante[k + 1]); for (i in von until bis) e += re[i] * re[i] + im[i] * im[i]
            roh[k] = (sqrt(sqrt(e / (bis - von))) * (1.0 + k * 0.09)).toFloat(); if (roh[k] > hoechst) hoechst = roh[k] }
        // einpegeln: leise und laute Stücke füllen das Bild gleich; die Spitze sinkt nur langsam
        spitze = if (hoechst > spitze) spitze + (hoechst - spitze) * 0.3f else maxOf(0.6f, spitze - spitze * dt * 0.08f)
        for (k in 0 until 16) { val v = if (da) (roh[k] / spitze).coerceIn(0f, 1f).let { it * it } else 0f; band[k] += (v - band[k]) * (if (v > band[k]) rauf else runter) }
        val b = (band[0] + band[1] + band[2] + band[3]) / 4; val m = (band[5] + band[6] + band[7] + band[8] + band[9] + band[10]) / 6; val h = (band[12] + band[13] + band[14] + band[15]) / 4
        bass = b; mitte = m; hoch = h; laut += ((band.sum() / 16f) - laut) * runter
        bassRuhe += (b - bassRuhe) * (1f - Math.exp(-dt / 0.6).toFloat())
        val schlag = ((b - bassRuhe * 1.15f) * 3f).coerceIn(0f, 1f); puls = if (schlag > puls) puls + (schlag - puls) * rauf else puls * Math.exp(-dt / 0.22).toFloat()
        fahrt += dt * (0.10f + laut * 1.5f + puls * 0.25f); dreh += dt * (0.03f + mitte * 0.5f); farbe += dt * (0.006f + hoch * 0.06f)
        if (fahrt > 4000f) fahrt -= 4000f; if (dreh > 4000f) dreh -= 4000f
    }

    /** Die Welten selbst; eigene Klasse, damit ältere Android-Fassungen RuntimeShader nie zu sehen bekommen. */
    private inner class Welt : View(context) {
        private val farbstift = Paint(); private val schatten = arrayOfNulls<android.graphics.RuntimeShader>(ARTEN.size); private val kaputt = BooleanArray(ARTEN.size)
        private fun holen(i: Int): android.graphics.RuntimeShader? { if (kaputt[i]) return null
            return schatten[i] ?: try { android.graphics.RuntimeShader(Welten.KOPF + Welten.ALLE[i]).also { schatten[i] = it; App.echo("Klangbild ${ARTEN[i]} bereit") } } catch (e: Throwable) { kaputt[i] = true; App.echo("Klangbild Fehler ${ARTEN[i]}: ${e.message?.take(300)}"); null } }
        override fun onDraw(c: Canvas) {
            val jetzt = System.nanoTime(); val dt = if (uhr == 0L) 0.016f else ((jetzt - uhr) / 1e9f).coerceIn(0.001f, 0.1f); uhr = jetzt
            hoeren(dt)
            val s = holen(art)
            if (s == null) c.drawColor(Color.BLACK) else try {
                s.setFloatUniform("R", width.toFloat(), height.toFloat()); s.setFloatUniform("F", fahrt); s.setFloatUniform("D", dreh); s.setFloatUniform("C", farbe)
                s.setFloatUniform("B", bass); s.setFloatUniform("M", mitte); s.setFloatUniform("H", hoch); s.setFloatUniform("P", puls); s.setFloatUniform("L", laut); s.setFloatUniform("S", band)
                farbstift.shader = s; c.drawPaint(farbstift)
            } catch (e: Throwable) { kaputt[art] = true; App.echo("Klangbild Fehler ${ARTEN[art]}: ${e.message?.take(300)}") }
            if (this@Klangbild.isShown) postInvalidateOnAnimation()
        }
        override fun onWindowVisibilityChanged(s: Int) { super.onWindowVisibilityChanged(s); uhr = 0; if (s == VISIBLE) invalidate() }
    }
}

/**
 * Einfache Fassung für Android 10 bis 12: zeichnet live, was gerade zu hören ist. Jedes Bild entsteht aus dem vorigen (leicht gedreht, gezoomt,
 * verblasst) plus einer neuen Spur aus Welle und Spektrum – so ziehen die Formen Schweife. Gerechnet wird in einem
 * Drittel der Auflösung, nur solange das Bild zu sehen ist. Tippen = nächste Art, doppelt tippen = Vollbild.
 */
class KlangAlt(ctx: Context, private val motor: Motor) : View(ctx) {
    companion object {
        val ARTEN = listOf("Tunnel", "Mandala", "Wellen", "Funken", "Polarlicht")          // einfache Fassung für Android vor 13
        // warm und ohne Blau: Gold, Orange, Rot, Magenta, Grün, Limette
        private val FARBEN = intArrayOf(0xFFFFD27A.toInt(), 0xFFFF8A3D.toInt(), 0xFFFF4D6D.toInt(), 0xFFD94FD6.toInt(), 0xFF5BE584.toInt(), 0xFFC6F25A.toInt())
        private const val N = 1024
    }
    var art = 0; set(v) { field = ((v % ARTEN.size) + ARTEN.size) % ARTEN.size }
    private var alt: Bitmap? = null; private var neu: Bitmap? = null; private var cNeu: Canvas? = null; private var cAlt: Canvas? = null
    private val probe = FloatArray(N); private val re = DoubleArray(N); private val im = DoubleArray(N)
    private val fenster = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / N)).toFloat() }
    private val band = FloatArray(24); private val kante = IntArray(25) { (40.0 * 300.0.pow(it / 24.0) / (RATE.toDouble() / N)).toInt().coerceIn(1, N / 2 - 1) }
    private var bass = 0f; private var mitte = 0f; private var hoch = 0f; private var schnitt = 0.05f; private var puls = 0f; private var laut = 0f
    private var t = 0f; private var zuletzt = 0L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val blass = Paint(Paint.FILTER_BITMAP_FLAG); private val gross = Paint(Paint.FILTER_BITMAP_FLAG)
    private val m = Matrix(); private val weg = Path(); private val ziel = RectF(); private val r = RectF()
    private val fx = FloatArray(160); private val fy = FloatArray(160); private val vx = FloatArray(160); private val vy = FloatArray(160); private val leben = FloatArray(160); private var naechster = 0
    private val wuerfel = java.util.Random()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w <= 0 || h <= 0) return
        val bw = (w / 3).coerceAtLeast(96); val bh = (h / 3).coerceAtLeast(96)
        alt = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also { cAlt = Canvas(it); it.eraseColor(Color.BLACK) }
        neu = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also { cNeu = Canvas(it); it.eraseColor(Color.BLACK) }
    }

    private fun farbe(x: Float, deck: Int = 255): Int {
        val f = (x - Math.floor(x.toDouble()).toFloat()) * FARBEN.size; val i = f.toInt() % FARBEN.size; val g = f - f.toInt(); val a = FARBEN[i]; val b = FARBEN[(i + 1) % FARBEN.size]
        fun k(s: Int) = ((a shr s and 255) + ((b shr s and 255) - (a shr s and 255)) * g).toInt()
        return (deck shl 24) or (k(16) shl 16) or (k(8) shl 8) or k(0)
    }

    private fun hoeren() {
        motor.bildLesen(probe)
        var s = 0f
        for (i in 0 until N) { s += probe[i] * probe[i]; re[i] = (probe[i] * fenster[i]).toDouble(); im[i] = 0.0 }
        fft(re, im)
        laut += (sqrt(s / N) - laut) * 0.3f
        for (k in 0 until 24) {
            var hoechst = 0.0; for (i in kante[k]..maxOf(kante[k], kante[k + 1] - 1)) { val e = re[i] * re[i] + im[i] * im[i]; if (e > hoechst) hoechst = e }
            val v = sqrt(sqrt(hoechst).toFloat() / 256f * (1f + k * 0.35f)).coerceAtMost(1f)
            band[k] += (v - band[k]) * (if (v > band[k]) 0.6f else 0.14f)
        }
        bass = (band[0] + band[1] + band[2] + band[3] + band[4]) / 5; mitte = (8..15).sumOf { band[it].toDouble() }.toFloat() / 8; hoch = (17..23).sumOf { band[it].toDouble() }.toFloat() / 7
        if (bass > schnitt * 1.3f && bass > 0.14f && puls < 0.5f) puls = 1f else puls *= 0.9f
        schnitt += (bass - schnitt) * 0.06f
    }

    private fun schritt() {
        val a = alt ?: return; val b = neu ?: return; val c = cNeu ?: return
        val w = b.width.toFloat(); val h = b.height.toFloat(); val cx = w / 2; val cy = h / 2; val kurz = min(w, h)
        hoeren(); t += 0.0025f + laut * 0.018f
        c.drawColor(Color.BLACK, PorterDuff.Mode.SRC); m.reset()
        when (art) {
            0 -> { val z = 1.035f + puls * 0.04f; m.postScale(z, z, cx, cy); m.postRotate(0.5f + mitte * 1.4f, cx, cy); blass.alpha = 232 }
            1 -> { val z = 0.982f - puls * 0.012f; m.postScale(z, z, cx, cy); m.postRotate(-0.9f - hoch, cx, cy); blass.alpha = 238 }
            2 -> { m.postScale(1.004f, 1.03f + puls * 0.035f, cx, cy); blass.alpha = 226 }
            3 -> { m.postScale(1.02f, 1.02f, cx, cy); m.postRotate(0.25f, cx, cy); blass.alpha = 212 }
            else -> { m.postTranslate(sin(t * 9f) * 0.7f, -1.1f - bass * 2.2f); blass.alpha = 240 }
        }
        c.drawBitmap(a, m, blass)
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        if (laut < 0.004f) { p.strokeWidth = 1.2f; p.color = farbe(t, 70); c.drawCircle(cx, cy, kurz * (0.2f + sin(t * 30f) * 0.012f), p) }       // ohne Musik: nur ein ruhiger Ring
        else when (art) {
            0 -> { weg.rewind(); val r0 = kurz * (0.15f + bass * 0.1f)
                for (i in 0..96) { val w2 = i / 96f * 2f * PI.toFloat(); val rad = r0 * (1f + probe[(i % 96) * 10] * 0.9f); val x = cx + cos(w2) * rad; val y = cy + sin(w2) * rad; if (i == 0) weg.moveTo(x, y) else weg.lineTo(x, y) }
                p.strokeWidth = 1.4f + puls * 2.2f; p.color = farbe(t); c.drawPath(weg, p)
                if (puls > 0.9f) { p.style = Paint.Style.FILL; p.color = farbe(t + 0.3f, 90); c.drawCircle(cx, cy, r0 * 0.5f, p) } }
            1 -> { p.strokeWidth = 1.3f
                for (s in 0 until 6) for (seite in intArrayOf(-1, 1)) { weg.rewind()
                    for (i in 0..40) { val rad = i / 40f * kurz * 0.5f; val w2 = t * 2f + s * PI.toFloat() / 3f + seite * (0.05f + probe[i * 12] * 0.5f + band[(i * 23) / 40] * 0.25f); val x = cx + cos(w2) * rad; val y = cy + sin(w2) * rad; if (i == 0) weg.moveTo(x, y) else weg.lineTo(x, y) }
                    p.color = farbe(t + s * 0.04f, 220); c.drawPath(weg, p) } }
            2 -> for (l in 0 until 3) { weg.rewind()
                for (i in 0..128) { val x = i / 128f * w; val y = cy + probe[(i * 7 + l * 40) % N] * h * (0.16f + l * 0.07f) * (1f + bass); if (i == 0) weg.moveTo(x, y) else weg.lineTo(x, y) }
                p.strokeWidth = 1.5f - l * 0.3f; p.color = farbe(t + l * 0.13f, 255 - l * 50); c.drawPath(weg, p) }
            3 -> { val wieviele = if (puls > 0.95f) 26 else if (hoch > 0.25f) 2 else 0
                repeat(wieviele) { val i = naechster; naechster = (naechster + 1) % fx.size; val w2 = wuerfel.nextFloat() * 2f * PI.toFloat(); val v = (0.6f + wuerfel.nextFloat() * 2.6f) * (0.5f + bass * 1.6f); fx[i] = cx; fy[i] = cy; vx[i] = cos(w2) * v; vy[i] = sin(w2) * v; leben[i] = 1f }
                p.style = Paint.Style.FILL
                for (i in fx.indices) { if (leben[i] <= 0f) continue; fx[i] += vx[i]; fy[i] += vy[i]; leben[i] -= 0.016f; p.color = farbe(t + i * 0.004f, (leben[i] * 255).toInt().coerceIn(0, 255)); c.drawCircle(fx[i], fy[i], 1.1f + mitte * 1.6f, p) } }
            else -> { p.style = Paint.Style.FILL
                for (k in 0 until 24) { val x = (k + 0.5f) / 24f * w; val hoehe = band[k] * h * 0.42f; if (hoehe < 1f) continue; r.set(x - w / 60f, h - hoehe, x + w / 60f, h); p.color = farbe(t + k * 0.018f, 105); c.drawRoundRect(r, w / 60f, w / 60f, p) } }
        }
        alt = b; neu = a; val x = cAlt; cAlt = cNeu; cNeu = x
    }

    override fun onDraw(c: Canvas) {
        val jetzt = System.nanoTime(); if (jetzt - zuletzt > 15_000_000L) { zuletzt = jetzt; schritt() }       // höchstens rund 60 Schritte je Sekunde, auch am 120-Hz-Bildschirm
        alt?.let { ziel.set(0f, 0f, width.toFloat(), height.toFloat()); c.drawBitmap(it, null, ziel, gross) }
        if (isShown) postInvalidateOnAnimation()
    }
    override fun onWindowVisibilityChanged(s: Int) { super.onWindowVisibilityChanged(s); if (s == VISIBLE) invalidate() }
    override fun onVisibilityChanged(v: View, sichtbar: Int) { super.onVisibilityChanged(v, sichtbar); if (sichtbar == VISIBLE) invalidate() }
}
