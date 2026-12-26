package de.gansklebrig.mukke

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** Die Plattenkiste: große Cover zum Durchblättern. Wischen = blättern, tippen = öffnen, doppelt tippen = sofort spielen. */
class Kiste(ctx: Context, private val mitte: (Platte?) -> Unit, private val oeffnen: (Platte) -> Unit, private val spielen: (Platte) -> Unit) : View(ctx) {
    private var liste: List<Platte> = emptyList()
    private var ort = 0f                                   // Stelle in der Liste, Bruchteile beim Wischen
    private var gemeldet = -1
    private val roller = OverScroller(ctx)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val dunkel = Paint()
    private val kamera = Camera(); private val m = Matrix(); private val r = RectF()
    private var ziehtNoch = false

    fun setzen(l: List<Platte>) { val j = liste.getOrNull(ort.roundToInt()); if (l == liste) return; liste = l; val i = if (j == null) -1 else l.indexOfFirst { it.haupt.schluessel == j.haupt.schluessel }; ort = (if (i >= 0) i.toFloat() else 0f); gemeldet = -1; melden(); invalidate() }
    fun hin(i: Int) { if (liste.isEmpty()) return; val z = i.coerceIn(liste.indices); if (abs(z - ort) > 12) ort = z - sign(z - ort) * 12; roller.startScroll((ort * EINS).toInt(), 0, ((z - ort) * EINS).toInt(), 0, 650); postInvalidateOnAnimation() }
    val anzahl get() = liste.size
    private fun melden() { val i = ort.roundToInt().coerceIn(0, maxOf(0, liste.size - 1)); if (i != gemeldet) { if (gemeldet >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); gemeldet = i; val x = liste.getOrNull(i); contentDescription = x?.let { "${it.haupt.name} von ${it.haupt.kuenstler}" } ?: "leer"; mitte(x) } }

    private val gesten = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { roller.forceFinished(true); ziehtNoch = true; return true }
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { if (liste.isEmpty()) return true; parent.requestDisallowInterceptTouchEvent(true); ort = (ort + dx / (width * 0.42f)).coerceIn(-0.3f, liste.size - 0.7f); melden(); invalidate(); return true }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean { ziehtNoch = false; val ziel = (ort - vx / (width * 0.42f) * 0.33f).roundToInt().coerceIn(0, maxOf(0, liste.size - 1)); roller.startScroll((ort * EINS).toInt(), 0, ((ziel - ort) * EINS).toInt(), 0, (300 + abs(ziel - ort) * 45).toInt().coerceAtMost(1300)); postInvalidateOnAnimation(); return true }
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { val i = ort.roundToInt(); if (abs(e.x - width / 2) < seite() / 2) liste.getOrNull(i)?.let(oeffnen) else hin(i + if (e.x > width / 2) 1 else -1); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean { if (abs(e.x - width / 2) < seite() / 2) liste.getOrNull(ort.roundToInt())?.let(spielen); return true }
    })
    override fun onTouchEvent(e: MotionEvent): Boolean { val g = gesten.onTouchEvent(e); if ((e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) && ziehtNoch) { ziehtNoch = false; if (roller.isFinished) { val z = ort.roundToInt().coerceIn(0, maxOf(0, liste.size - 1)); roller.startScroll((ort * EINS).toInt(), 0, ((z - ort) * EINS).toInt(), 0, 220); postInvalidateOnAnimation() } }; return g || true }
    override fun computeScroll() { if (roller.computeScrollOffset()) { ort = roller.currX / EINS; melden(); postInvalidateOnAnimation() } }

    private fun seite() = minOf(width * 0.7f, height * 0.78f)
    override fun onDraw(c: Canvas) {
        if (liste.isEmpty()) return
        val s = seite(); val mi = ort.roundToInt()
        for (k in 4 downTo 1) { eins(c, mi - k, s); eins(c, mi + k, s) }
        eins(c, mi, s)
        for (k in 5..9) for (i in intArrayOf(mi + k, mi - k)) liste.getOrNull(i)?.let { if (it.cover.isNotEmpty()) App.bilder.holen(it.cover, 480) { } }        // vorausladen
    }
    private fun eins(c: Canvas, i: Int, s: Float) {
        val pl = liste.getOrNull(i) ?: return; val d = i - ort; val nah = d.coerceIn(-1f, 1f); val fern = d - nah
        val g = s * (1f - 0.2f * abs(nah) - 0.05f * abs(fern)); val x = width / 2f + nah * s * 0.52f + fern * s * 0.17f; val y = height * 0.46f
        val b: Bitmap = App.bilder.da(pl.cover, 480) ?: App.bilder.da(pl.cover, 200) ?: run { if (pl.cover.isNotEmpty()) App.bilder.holen(pl.cover, 480) { invalidate() }; App.bilder.ersatz(pl.haupt.name) }
        kamera.save(); kamera.rotateY(-nah * 48f); kamera.getMatrix(m); kamera.restore()
        c.save(); c.translate(x, y); c.concat(m); r.set(-g / 2, -g / 2, g / 2, g / 2)
        p.alpha = 255; bitmap(c, b)
        val ab = (abs(d) * 95).toInt().coerceAtMost(190); if (ab > 0) { dunkel.color = (ab shl 24) or 0x0B0A08; c.drawRect(r, dunkel) }
        if (abs(d) < 1.2f) { c.save(); c.clipRect(r.left, r.bottom, r.right, r.bottom + g * 0.16f); c.scale(1f, -1f, 0f, r.bottom); p.alpha = 34; bitmap(c, b); c.restore() }       // Spiegelung
        c.restore()
    }
    private val quelle = android.graphics.Rect()
    private fun bitmap(c: Canvas, b: Bitmap) { val k = minOf(b.width, b.height); quelle.set((b.width - k) / 2, (b.height - k) / 2, (b.width + k) / 2, (b.height + k) / 2); c.drawBitmap(b, quelle, r, p) }
    companion object { private const val EINS = 10000f }
}
