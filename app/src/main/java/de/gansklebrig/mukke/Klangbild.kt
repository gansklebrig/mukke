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
 * Das Klangbild: zeichnet live, was gerade zu hören ist. Jedes Bild entsteht aus dem vorigen (leicht gedreht, gezoomt,
 * verblasst) plus einer neuen Spur aus Welle und Spektrum – so ziehen die Formen Schweife. Gerechnet wird in einem
 * Drittel der Auflösung, nur solange das Bild zu sehen ist. Tippen = nächste Art, doppelt tippen = Vollbild.
 */
class Klangbild(ctx: Context, private val motor: Motor, private val gewechselt: (Int) -> Unit, private val voll: () -> Unit) : View(ctx) {
    companion object {
        val ARTEN = listOf("Tunnel", "Mandala", "Wellen", "Funken", "Polarlicht")
        // warm und ohne Blau: Gold, Orange, Rot, Magenta, Grün, Limette
        private val FARBEN = intArrayOf(0xFFFFD27A.toInt(), 0xFFFF8A3D.toInt(), 0xFFFF4D6D.toInt(), 0xFFD94FD6.toInt(), 0xFF5BE584.toInt(), 0xFFC6F25A.toInt())
        private const val N = 1024
    }
    var art = 0; set(v) { field = ((v % ARTEN.size) + ARTEN.size) % ARTEN.size; schrift = 80 }
    private var alt: Bitmap? = null; private var neu: Bitmap? = null; private var cNeu: Canvas? = null; private var cAlt: Canvas? = null
    private val probe = FloatArray(N); private val re = DoubleArray(N); private val im = DoubleArray(N)
    private val fenster = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / N)).toFloat() }
    private val band = FloatArray(24); private val kante = IntArray(25) { (40.0 * 300.0.pow(it / 24.0) / (RATE.toDouble() / N)).toInt().coerceIn(1, N / 2 - 1) }
    private var bass = 0f; private var mitte = 0f; private var hoch = 0f; private var schnitt = 0.05f; private var puls = 0f; private var laut = 0f
    private var t = 0f; private var schrift = 0; private var zuletzt = 0L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val blass = Paint(Paint.FILTER_BITMAP_FLAG); private val gross = Paint(Paint.FILTER_BITMAP_FLAG)
    private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = LICHT }
    private val m = Matrix(); private val weg = Path(); private val ziel = RectF(); private val r = RectF()
    private val fx = FloatArray(160); private val fy = FloatArray(160); private val vx = FloatArray(160); private val vy = FloatArray(160); private val leben = FloatArray(160); private var naechster = 0
    private val wuerfel = java.util.Random()

    private val gesten = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { art += 1; gewechselt(art); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean { voll(); return true }
    })
    init { keepScreenOn = true; contentDescription = "Klangbild. Tippen wechselt die Art, doppelt tippen schaltet Vollbild."; isFocusable = true }
    override fun onTouchEvent(e: MotionEvent) = gesten.onTouchEvent(e)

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
        val jetzt = System.nanoTime(); if (jetzt - zuletzt > 15_000_000L) { zuletzt = jetzt; schritt(); if (schrift > 0) schrift-- }       // höchstens rund 60 Schritte je Sekunde, auch am 120-Hz-Bildschirm
        alt?.let { ziel.set(0f, 0f, width.toFloat(), height.toFloat()); c.drawBitmap(it, null, ziel, gross) }
        if (schrift > 0) { name.textSize = width / 16f; name.color = (minOf(255, schrift * 6) shl 24) or 0xE9D7A5; c.drawText(ARTEN[art], width / 2f, height * 0.93f, name) }
        if (isShown) postInvalidateOnAnimation()
    }
    override fun onWindowVisibilityChanged(s: Int) { super.onWindowVisibilityChanged(s); if (s == VISIBLE) invalidate() }
    override fun onVisibilityChanged(v: View, sichtbar: Int) { super.onVisibilityChanged(v, sichtbar); if (sichtbar == VISIBLE) { schrift = 80; invalidate() } }
}
