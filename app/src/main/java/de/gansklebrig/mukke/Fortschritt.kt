package de.gansklebrig.mukke

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout

/** Schmale Linie über der Leiste. Ihr Platz ist immer frei gehalten, damit beim Erscheinen nichts verrutscht. */
class FortschrittLinie(c: Context) : View(c) { private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var ziel = -2f; private var ist = 0f
    private val lauf = ValueAnimator.ofFloat(0f, 1f).apply { duration = 1600; repeatCount = ValueAnimator.INFINITE; addUpdateListener { ist += (ziel - ist) * 0.1f; invalidate() } }
    /** null = nichts zu tun. */
    fun zeige(a: Float?) { if (a == null) { ziel = -2f; ist = 0f; lauf.cancel(); invalidate(); return }; ziel = a; if (a >= 0 && ist < 0) ist = 0f; if (!lauf.isStarted && isAttachedToWindow) lauf.start() }
    override fun onDetachedFromWindow() { lauf.cancel(); super.onDetachedFromWindow() }
    override fun onVisibilityAggregated(v: Boolean) { super.onVisibilityAggregated(v); if (!v) lauf.cancel() else if (ziel > -2f && !lauf.isStarted) lauf.start() }
    override fun onDraw(c: Canvas) { if (ziel <= -2f) return; val h = height.toFloat(); p.color = F.LINIE; c.drawRect(0f, 0f, width.toFloat(), h, p); p.color = F.GOLD
        if (ziel >= 0) c.drawRect(0f, 0f, width * ist.coerceIn(0.01f, 1f), h, p) else { val x = (lauf.animatedFraction * 1.4f - 0.4f) * width; c.drawRect(x, 0f, x + width * 0.4f, h, p) } }
}

/** Linie und kurzer Text dazu. Wichtiges bleibt beschriftet, das lange Analysieren meldet sich nur kurz und läuft dann als Linie weiter. */
class FortschrittAnzeige(private val a: MainActivity, private val linie: FortschrittLinie) {
    val schild = a.text("", 12f, F.TEXT).apply { background = flaeche(0xF01F1A12.toInt(), a.dp(14).toFloat(), F.LINIE); setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6)); visibility = View.GONE; maxLines = 1; isFocusable = true; setOnClickListener { laeuftGerade(a) } }
    val platz get() = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = a.dp(8) }
    private var seit = 0L; private var art = ""; private var bald = false; private val neu = Runnable { bald = false; zeichnen() }
    private val melder: () -> Unit = { App.haupt.post { if (!bald) { bald = true; App.haupt.postDelayed(neu, 200) } } }          // höchstens fünfmal je Sekunde
    fun an() { art = ""; Taetigkeit.hoerer = melder; zeichnen() }
    fun aus() { if (Taetigkeit.hoerer === melder) Taetigkeit.hoerer = {}; App.haupt.removeCallbacks(neu); bald = false }
    private fun zeichnen() { val o = Taetigkeit.oben; linie.zeige(o?.anteil); linie.contentDescription = o?.zeile
        if (o == null) { art = ""; if (schild.visibility == View.VISIBLE) schild.animate().alpha(0f).setDuration(200).withEndAction { if (Taetigkeit.oben == null) schild.visibility = View.GONE }.start(); return }
        val j = SystemClock.elapsedRealtime(); if (art != o.art) { art = o.art; seit = j }
        // Was in einer halben Sekunde fertig ist, blitzt nicht auf
        val sichtbar = j - seit > 500 && (o.art != "analyse" || j - seit < 7000); if (sichtbar) { schild.animate().cancel(); schild.alpha = 1f; schild.visibility = View.VISIBLE; if (schild.text.toString() != o.zeile) schild.text = o.zeile } else schild.visibility = View.GONE
        if (j - seit < 7600 && !bald) { bald = true; App.haupt.postDelayed(neu, 550) } }
}

/** Alles, was gerade im Hintergrund läuft, jedes mit eigenem Balken. */
fun laeuftGerade(a: MainActivity) { val b = Blatt(a, "Was gerade läuft", "Du kannst dabei ganz normal Musik hören."); val s = a.senkrecht(); b.dazu(s); val zeilen = LinkedHashMap<String, Pair<android.widget.TextView, FortschrittLinie>>(); val leer = a.text("Gerade läuft nichts im Hintergrund.", 14f, F.MATT); s.addView(leer)
    val t = object : Runnable { override fun run() { if (!b.d.isShowing) return; val l = Taetigkeit.alle; leer.visibility = if (l.isEmpty()) View.VISIBLE else View.GONE
        for (x in l) { val z = zeilen.getOrPut(x.art) { val n = a.text("", 14f, F.TEXT); val li = FortschrittLinie(a); val k = a.senkrecht(n); k.addView(li, lp(VOLL, a.dp(4), o = a.dp(6), u = a.dp(14))); s.addView(k); Pair(n, li) }; z.first.text = x.zeile + (if (x.art == "analyse" && App.analyse.jetzt.isNotEmpty()) "\ngerade: ${App.analyse.jetzt}" else ""); z.second.zeige(x.anteil) }
        for ((k, z) in zeilen) if (l.none { it.art == k } && z.second.tag != "fertig") { z.second.tag = "fertig"; z.first.text = "Fertig"; z.second.zeige(null) } else if (l.any { it.art == k }) z.second.tag = null
        s.postDelayed(this, 300) } }
    b.zeigen(); t.run() }
