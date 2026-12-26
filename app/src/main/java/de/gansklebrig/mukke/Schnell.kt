package de.gansklebrig.mukke

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.AbsListView
import kotlin.math.abs

/**
 * Schnellblättern für lange Listen und Raster: ein schmaler Griff am rechten Rand, der nur während des Blätterns erscheint.
 * Er nimmt den Tasten darunter (⋮) nie einen Tipp weg: Erst wer ihn wirklich nach oben oder unten zieht, blättert schnell –
 * und zwar vom jetzigen Ort aus, die Liste springt beim Anfassen nicht. (Androids eigenes Schnellblättern tat beides nicht.)
 */
class Schnell(private val l: AbsListView, private val spalten: () -> Int = { 1 }) {
    var an = true
    /** Was beim Ziehen groß danebensteht, etwa der Anfangsbuchstabe; null = nichts. */
    var marke: ((Int) -> String?)? = null
    private val c = l.context; private val hoch = c.dp(52); private val greif = c.dp(36); private val rand = c.dp(4)
    private val schwelle = ViewConfiguration.get(c).scaledTouchSlop
    private var deck = 0f; private var soll = 0f; private var anim: ValueAnimator? = null; private var zustand = AbsListView.OnScrollListener.SCROLL_STATE_IDLE
    private var tief: MotionEvent? = null; private var zieht = false; private var abstand = 0f; private var griff = 0f; private var zeile = 1; private var wort = ""
    private var ortWar = 0f; private var zeitWar = 0L; private var tempo = 0f
    private val stift = Paint(Paint.ANTI_ALIAS_FLAG)
    private val weg: Runnable = Runnable { if (zieht || tief != null) warten() else blenden(0f) }

    init { l.setOnScrollListener(object : AbsListView.OnScrollListener { override fun onScroll(v: AbsListView, e: Int, n: Int, alle: Int) { }; override fun onScrollStateChanged(v: AbsListView, s: Int) { zustand = s } }) }

    private fun reihen() = (l.count + spalten() - 1) / spalten()
    private fun lang(): Boolean { val n = l.childCount; return an && n > 0 && reihen() > 4 * maxOf(1, n / spalten()) }
    private fun zeilenHoehe() = maxOf(1, l.getChildAt(l.childCount - 1)?.height ?: 1)
    /** Oberste sichtbare Reihe, mit Bruchteil. */
    private fun ort(): Float { val k = l.getChildAt(0) ?: return 0f; return l.firstVisiblePosition / spalten() + (l.paddingTop - k.top) / maxOf(1, k.height).toFloat() }
    private fun ortEnde(h: Int) = (reihen() - (l.height - l.paddingTop - l.paddingBottom) / h.toFloat()).coerceAtLeast(0.1f)
    private fun spur() = (l.height - 2 * rand - hoch).coerceAtLeast(1).toFloat()
    private fun griffOben() = if (zieht) griff else rand + spur() * (if (!l.canScrollVertically(1)) 1f else (ort() / ortEnde(zeilenHoehe())).coerceIn(0f, 1f))

    /** Aus onScrollChanged: zeigt den Griff und misst, wie schnell es gerade läuft (dp je Millisekunde). */
    fun gerollt() {
        if (zustand == AbsListView.OnScrollListener.SCROLL_STATE_IDLE && !zieht) { zeitWar = 0; return }
        val j = SystemClock.uptimeMillis(); val o = ort(); val dt = j - zeitWar
        if (zeitWar == 0L || dt >= 8) { tempo = if (zeitWar == 0L || dt > 200) 9f else abs(o - ortWar) * zeilenHoehe() / dt / c.resources.displayMetrics.density; ortWar = o; zeitWar = j }
        if (lang()) { blenden(1f); warten(); if (deck > 0f) l.invalidate() }
    }
    private fun warten() { l.removeCallbacks(weg); l.postDelayed(weg, 1300) }
    private fun blenden(z: Float) { if (soll == z) return; soll = z; anim?.cancel(); anim = ValueAnimator.ofFloat(deck, z).apply { duration = if (z > 0) 90 else 220; addUpdateListener { deck = it.animatedValue as Float; l.invalidate() }; start() } }
    fun ende() { l.removeCallbacks(weg); anim?.cancel(); deck = 0f; soll = 0f; zieht = false; tief?.recycle(); tief = null; zeitWar = 0 }

    /** Steht vor der normalen Berührung der Liste; [weiter] reicht an sie durch. */
    fun beruehrt(e: MotionEvent, weiter: (MotionEvent) -> Boolean): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { tief?.recycle(); tief = null; zieht = false
                val rollt = zustand == AbsListView.OnScrollListener.SCROLL_STATE_FLING; val y = griffOben()
                val drauf = soll == 1f && deck > 0.5f && lang() && e.x >= l.width - greif && e.y in y - c.dp(4)..y + hoch + c.dp(4)
                // Läuft die Liste nur noch langsam aus, zählt der Tipp schon – sonst verschluckt Android ihn zum Anhalten
                if (rollt && (drauf || tempo < 0.12f || SystemClock.uptimeMillis() - zeitWar > 60)) l.smoothScrollBy(0, 0)
                if (drauf) { tief = MotionEvent.obtain(e); l.parent?.requestDisallowInterceptTouchEvent(true); warten(); return true } }
            MotionEvent.ACTION_MOVE -> {
                val t = tief
                if (t != null) { val dx = abs(e.x - t.x); val dy = abs(e.y - t.y); if (dx <= schwelle && dy <= schwelle) return true
                    // ein schneller Schubs ist gewöhnliches Blättern, auch wenn der Daumen zufällig auf dem Griff landet
                    if (dx > dy || e.eventTime - t.eventTime < 70) { tief = null; weiter(t); t.recycle(); return weiter(e) }
                    griff = griffOben(); abstand = e.y - griff; zeile = zeilenHoehe(); zieht = true; wort = ""; t.recycle(); tief = null; l.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
                if (zieht) { griff = (e.y - abstand).coerceIn(rand.toFloat(), rand + spur()); springen((griff - rand) / spur()); return true } }
            MotionEvent.ACTION_UP -> { tief?.let { t -> tief = null; weiter(t); t.recycle(); return weiter(e) }; if (zieht) { zieht = false; warten(); l.invalidate(); return true } }
            MotionEvent.ACTION_CANCEL -> if (tief != null || zieht) { tief?.recycle(); tief = null; zieht = false; warten(); l.invalidate(); return true }
            else -> if (tief != null || zieht) return true
        }
        return weiter(e)
    }
    private fun springen(f: Float) {
        val o = f * ortEnde(zeile); val r = o.toInt(); l.setSelectionFromTop(r * spalten(), -((o - r) * zeile).toInt())
        val w = marke?.invoke((r * spalten()).coerceIn(0, maxOf(0, l.count - 1))) ?: ""; if (w != wort) { if (wort.isNotEmpty()) l.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); wort = w }
        l.invalidate()
    }

    fun malen(z: Canvas) {
        if (deck <= 0f || l.childCount == 0) return
        val y = griffOben(); val b = c.dp(if (zieht) 8 else 5).toFloat(); val x = l.width - c.dp(3).toFloat()
        stift.color = if (zieht) F.HELL else F.GOLD; stift.alpha = (deck * 255).toInt(); z.drawRoundRect(x - b, y, x, y + hoch, b / 2, b / 2, stift)
        if (!zieht || wort.isEmpty()) return
        stift.textSize = 28 * c.resources.displayMetrics.scaledDensity; stift.typeface = MITTEL; stift.textAlign = Paint.Align.CENTER
        val g = c.dp(64).toFloat(); val br = maxOf(g, stift.measureText(wort) + c.dp(32)); val re = l.width - c.dp(60).toFloat(); val m = (y + hoch / 2f).coerceIn(g / 2 + rand, l.height - g / 2 - rand)
        stift.color = F.FLAECHE2; z.drawRoundRect(re - br, m - g / 2, re, m + g / 2, g / 2, g / 2, stift); stift.color = F.HELL; z.drawText(wort, re - br / 2, m - (stift.ascent() + stift.descent()) / 2, stift)
    }
}
