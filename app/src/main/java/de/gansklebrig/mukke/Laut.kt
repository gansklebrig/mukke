package de.gansklebrig.mukke

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.media.AudioManager
import android.os.SystemClock
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Große Zahl, solange die Lautstärke verstellt wird. [oben]: im oberen Viertel, damit sie auch über einem offenen Blatt zu sehen ist. */
class LautBild(c: Context, private val oben: Boolean = false) : View(c) {
    private var v = 0; private var bis = 100; private var wo = ""
    private val p = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = LICHT }
    init { visibility = GONE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun zeigen(v: Int, bis: Int, wo: String) { this.v = v; this.bis = maxOf(1, bis); this.wo = wo; visibility = VISIBLE; invalidate() }
    override fun onDraw(c: Canvas) {
        val h = context.dp(82).toFloat(); val x = width / 2f; val y = if (oben) maxOf(h + context.dp(44), height * 0.17f) else height / 2f; val r = context.dp(28).toFloat()
        p.textSize = context.dp(14).toFloat(); val b = (p.measureText(wo) / 2 + context.dp(24)).coerceIn(context.dp(118).toFloat(), maxOf(context.dp(118).toFloat(), width / 2f - context.dp(12))); val zeile = TextUtils.ellipsize(wo, p, 2 * b - context.dp(36), TextUtils.TruncateAt.END).toString()
        p.style = Paint.Style.FILL; p.color = 0xF215120D.toInt(); c.drawRoundRect(x - b, y - h, x + b, y + h, r, r, p)
        p.color = F.GOLD; p.textSize = context.dp(52).toFloat(); c.drawText((if (bis == 200) "${v / 2},${if (v % 2 == 1) 5 else 0}" else "$v") + " %", x, y + context.dp(8), p); p.color = F.HELL; p.textSize = context.dp(14).toFloat(); c.drawText(zeile, x, y + context.dp(34), p)
        val l = x - b + context.dp(24); val w = 2 * b - context.dp(48); p.strokeWidth = context.dp(4).toFloat(); p.strokeCap = Paint.Cap.ROUND; val z = y + context.dp(56); p.color = F.LINIE; c.drawLine(l, z, l + w, z, p); p.color = F.GOLD; if (v > 0) c.drawLine(l, z, l + w * v / bis, z, p)
    }
}

/** Schmale Leiste rechts neben dem Cover: zeigt, wie laut es ist, und lässt sich ziehen (die Berührung liest [MainActivity]). */
class LautStrich(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    var stand = -1f; set(v) { if (v != field) { field = v; contentDescription = if (v < 0) "Lautstärke" else "Lautstärke ${Math.round(v * 100)} Prozent"; invalidate() } }
    init { contentDescription = "Lautstärke" }
    override fun onDraw(c: Canvas) {
        val h = minOf(height * 0.72f, context.dp(230).toFloat()); val x = width / 2f; val u = (height + h) / 2; p.strokeWidth = context.dp(4).toFloat(); p.color = F.LINIE; c.drawLine(x, u - h, x, u, p)
        if (stand >= 0) { val y = u - h * stand.coerceIn(0f, 1f); p.color = F.GOLD; if (stand > 0) c.drawLine(x, u, x, y, p); p.color = F.HELL; c.drawCircle(x, y, context.dp(5).toFloat(), p) }
    }
}

/**
 * Lautstärke mit dem Finger oder den Tasten des Handys. Spielt eine Anlage, gilt es für sie und alle, die mitspielen – jeder von seinem
 * eigenen Wert aus. Ohne Anlage stellt der Finger das Handy (feiner als Androids Stufen), die Tasten bleiben Android überlassen.
 */
class LautGriff(private val a: Activity, private val bild: LautBild? = null, private val sichtbar: () -> Boolean = { true }) {
    private class Teil(val wer: String, val name: String, val wert: Int, val setzen: (Int) -> Int)
    private companion object { const val NICHTS = Int.MIN_VALUE
        /** Zuletzt gestellt: was das Gerät daraus gemacht hat und was gemeint war. So bleibt der Unterschied auch über den Anschlag hinaus erhalten. */
        val gemeint = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>() }
    private val sp get() = App.spieler; private val am = a.getSystemService(AudioManager::class.java)
    private var offen = false; private var nr = 0; private var fuer = ""; private var teile = emptyList<Teil>(); private var spanne = 0..0; private var um = 0; private var wartet = 0; private var handy = -1
    /** Zuletzt bekannte Lautstärke der Anlage: damit die Anzeige sofort da ist und nicht erst nach ihrer Antwort. */
    private var stand = -1; private var standVon = ""
    private var y0 = 0f; private var zeit0 = 0L; private var rest = 0f
    private val soll = AtomicInteger(NICHTS); private val laeuft = AtomicBoolean(false)
    /** Meldet jeden neuen Stand, je Anlage (Adresse) bzw. "" für den Hauptausgang, 0…1. */
    var melden: ((String, Float) -> Unit)? = null
    private val zu = Runnable { offen = false; nr++; bild?.visibility = View.GONE }
    /** Jemand anderes hat gestellt (Regler im Blatt „Anlage“): beim nächsten Mal neu nachsehen. */
    fun vergessen() { gemeint.clear(); App.haupt.post { App.haupt.removeCallbacks(zu); zu.run() } }

    private fun werSpielt() = sp.box?.let { b -> (listOfNotNull(b, sp.zweitBox) + sp.mitspieler).joinToString(" ") { it.ort } + sp.motor.lokalAn } ?: ""
    private fun beginnen() { App.haupt.removeCallbacks(zu); val w = werSpielt(); if (offen && w == fuer) { if (sp.box == null) handy = sp.handyLaut(); return }
        offen = true; fuer = w; um = 0; wartet = 0; teile = emptyList(); handy = -1; soll.set(NICHTS); val n = ++nr; val b = sp.box
        if (b == null) { handy = sp.handyLaut(); return }; if (standVon != b.ort) stand = -1
        val alle = (listOfNotNull(b, sp.zweitBox) + sp.mitspieler).filter { it.lautstaerke.isNotEmpty() }.distinctBy { it.ort }; val lokal = sp.motor.lokalAn; val lokalName = sp.lokalName()
        App.im { val l = ArrayList<Teil>(); val ist = sp.boxenLaut(alle); App.echo("Gelesen " + alle.joinToString { "${it.name} ${ist[it.ort]}" })
            for (x in alle) try { l += Teil(x.ort, x.name, gewollt(x.ort, ist[x.ort] ?: continue)) { v -> sp.boxLaut(x, v); App.echo("Lautstärke ${x.name} $v"); v } } catch (_: Exception) { }
            if (lokal && l.isNotEmpty()) l += Teil("handy", lokalName, gewollt("handy", handyProzent())) { v -> am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(v * stufen() / 100f), 0); handyProzent() }
            App.haupt.post { if (n != nr) return@post; if (l.isEmpty()) { sp.hinweis("${b.name} antwortet nicht"); zu.run(); return@post }
                teile = l; spanne = lautSpanne(l.map { it.wert }); val s = wartet; wartet = 0; if (s != 0) stellen(s) else malen() } } }
    private fun stufen() = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    private fun handyProzent() = Math.round(am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / stufen())
    private fun gewollt(wer: String, ist: Int) = gemeint[wer]?.takeIf { it.first == ist }?.second ?: ist

    private fun stellen(schritte: Int) {
        if (sp.box == null) { val n = (handy + schritte).coerceIn(0, 200); if (n != handy) { handy = n; tick(); sp.handyLautSetzen(n); App.echo("Lautstärke Handy ${n / 2f} fein ${sp.motor.fein}") }; malen(); return }
        if (teile.isEmpty()) { wartet += schritte; if (stand >= 0) wartet = wartet.coerceIn(-stand, 100 - stand); tick(); malen(); return }          // die Anlage hat noch nicht geantwortet: schon zeigen, was kommt, und nachholen, sobald sie es tut
        val n = (um + schritte).coerceIn(spanne); if (n != um) { um = n; tick(); soll.set(n); senden() }; malen() }
    private fun senden() { if (!laeuft.compareAndSet(false, true)) return; val l = teile; val w = l.map { it.wert }
        App.im { try { while (true) { val d = soll.getAndSet(NICHTS); if (d == NICHTS) break; val neu = lautZusammen(w, d)
            for ((i, t) in l.withIndex()) try { gemeint[t.wer] = Pair(t.setzen(neu[i]), w[i] + d) } catch (_: Exception) { }
            Thread.sleep(60) } } finally { laeuft.set(false); if (soll.get() != NICHTS) App.haupt.post { if (soll.get() != NICHTS) senden() } } } }
    private fun tick() { a.window.decorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    private fun malen() {
        if (handy >= 0 && sp.box == null) { melden?.invoke("", handy / 200f); if (sichtbar()) bild?.zeigen(handy, 200, sp.lokalName()); return }
        val b = sp.box ?: return; if (teile.isEmpty()) { if (stand >= 0) { val v = (stand + wartet).coerceIn(0, 100); melden?.invoke("", v / 100f); if (sichtbar()) bild?.zeigen(v, 100, b.name) }; return }
        val neu = lautZusammen(teile.map { it.wert }, um); stand = neu[0]; standVon = b.ort; melden?.invoke("", neu[0] / 100f); for ((i, t) in teile.withIndex()) melden?.invoke(t.wer, neu[i] / 100f)
        if (sichtbar()) bild?.zeigen(neu[0], 100, if (teile.size == 1) teile[0].name else teile.indices.joinToString("  ·  ") { "${teile[it].name} ${neu[it]}" }) }

    // ---- Finger ----
    fun anfangen(y: Float) { y0 = y; rest = 0f; zeit0 = SystemClock.uptimeMillis(); beginnen(); malen() }
    /** Kleinster Schritt: beim Handy ein halbes Prozent, bei Anlagen 1 (feiner nehmen sie es nicht an). Langsam ziehen = Schritt für Schritt, schnell = weiter. */
    fun ziehen(y: Float, zeit: Long) { val weg = (y0 - y) / a.resources.displayMetrics.density; val dauer = (zeit - zeit0).coerceIn(1, 1000); y0 = y; zeit0 = zeit
        rest += weg / (if (sp.box == null) lautWeg(Math.abs(weg) / dauer, 7f, 2f) else lautWeg(Math.abs(weg) / dauer, 12f, 7f)); val s = rest.toInt(); rest -= s; if (s != 0) stellen(s) }
    fun fertig() { App.haupt.removeCallbacks(zu); App.haupt.postDelayed(zu, 700) }

    // ---- Tasten: nur wenn eine Anlage spielt, sonst macht Android das selbst ----
    fun taste(e: KeyEvent): Boolean { val r = when (e.keyCode) { KeyEvent.KEYCODE_VOLUME_UP -> 1; KeyEvent.KEYCODE_VOLUME_DOWN -> -1; else -> return false }
        val b = sp.box ?: return false; if (b.lautstaerke.isEmpty() || am.mode != AudioManager.MODE_NORMAL || ScPlayer.aktiv?.spielt == true) return false          // Anruf oder SoundCloud: das kommt aus dem Handy
        if (e.action == KeyEvent.ACTION_DOWN) { beginnen(); stellen(r) }; App.haupt.removeCallbacks(zu); App.haupt.postDelayed(zu, 1400); return true }

    /** Für die Leiste im Spieler: wie laut es gerade ist, ohne etwas zu verstellen. */
    fun nachsehen() { if (offen) return; val b = sp.box; if (b == null) { melden?.invoke("", sp.handyLaut() / 200f); return }; if (b.lautstaerke.isEmpty()) return; val n = nr
        App.im { try { val v = Dlna.lautstaerke(b); App.haupt.post { if (!offen && n == nr && sp.box === b) { stand = v; standVon = b.ort; melden?.invoke("", v / 100f) } } } catch (_: Exception) { } } }
}
