package de.gansklebrig.mukke

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Die Bilder des Rückblicks. Gezeichnet wird immer auf einer 360 Einheiten breiten Fläche, egal wie groß der Bildschirm ist:
 * Was hier passt, passt überall. Jede Szene misst ihre Texte beim Bauen aus und legt beim Zeichnen nichts Großes mehr an.
 * Nur android.graphics, kein View: So lässt sich jede Szene auch fürs Teilen in ein Bild zeichnen.
 */
internal const val RB = 360f
internal object Rf {
    const val NACHT = 0xFF0B0A08.toInt(); const val KNOCHEN = 0xFFF1E7D3.toInt(); const val GOLD = 0xFFD2AE5C.toInt(); const val BERNSTEIN = 0xFFF0A63A.toInt()
    const val GLUT = 0xFFDE4F25.toInt(); const val KUPFER = 0xFFA85A2C.toInt(); const val WEIN = 0xFF561019.toInt(); const val HOLZ = 0xFF3A2415.toInt()
    val BLOCK: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL); val SCHMAL: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    val KLAR: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); val KURSIV: Typeface = Typeface.create("serif", Typeface.ITALIC)
    val MONATE = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")
    val TAGE = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")
}
private fun deck(f: Int, a: Float) = (f and 0xFFFFFF) or (((f ushr 24) * a.coerceIn(0f, 1f)).toInt() shl 24)
private fun misch(a: Int, b: Int, x: Float): Int { val g = x.coerceIn(0f, 1f); fun k(s: Int) = ((a ushr s and 255) + ((b ushr s and 255) - (a ushr s and 255)) * g).toInt() and 255
    return (k(24) shl 24) or (k(16) shl 16) or (k(8) shl 8) or k(0) }
/** 0 → 1 ab [ab] in [d] Sekunden, vorn schnell, hinten sanft. */
private fun ein(t: Float, ab: Float, d: Float = 0.8f): Float { val x = ((t - ab) / d).coerceIn(0f, 1f); val y = 1 - x; return 1 - y * y * y }
/** Wie [ein], schwingt aber etwas über. */
private fun feder(t: Float, ab: Float, d: Float = 0.9f): Float { val x = ((t - ab) / d).coerceIn(0f, 1f); return if (x >= 1f) 1f else (1 - 2.0.pow(-9.0 * x) * cos(x * PI * 2.2)).toFloat() }
private fun datum(t: LocalDate) = "${t.dayOfMonth}.\u00A0${Rf.MONATE[t.monthValue - 1]}"
private fun mal(n: Int) = "${Rueckblick.zahl(n.toLong())}-mal"
private fun geld(x: Double): String = if (x >= 1000) Rueckblick.zahl(Math.round(x)) + " €" else "%.2f €".format(java.util.Locale.GERMAN, x)
/** „3 Künstler“, „1 Album“: ohne „1 Alben“. */
private fun viele(n: Int, eins: String, mehr: String) = if (n == 1) "1 $eins" else "${Rueckblick.zahl(n.toLong())} $mehr"

/** Ein Cover, mittig auf ein Quadrat beschnitten. */
internal class Bild(val b: Bitmap) { val q = min(b.width, b.height); val aus = Rect((b.width - q) / 2, (b.height - q) / 2, (b.width + q) / 2, (b.height + q) / 2) }

/** Alles, was die Szenen brauchen. [schrift] = wie viel größer kleine Texte sein sollen. */
internal class RbDaten(val r: Rueckblick, val wand: List<Bild>, val held: Bild, val lied: Bild, val alben: List<Bild>, val welle: ByteArray, var preis: Int, val handpan: String, val schrift: Float, val jetzt: Long)

/** Text, einmal umbrochen und eingepasst: erst kleiner, dann mit „…“, nie über den Rand. */
internal class Satz(text: String, groesse: Float, private val breite: Float, schrift: Typeface = Typeface.DEFAULT, max: Int = 1, val farbe: Int = Rf.KNOCHEN, private val lage: Paint.Align = Paint.Align.LEFT, private val abstand: Float = 1.3f, eng: Float = 0f, kleinst: Float = 0.5f) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = schrift; textAlign = lage; letterSpacing = eng; color = farbe }
    val zeilen: List<String>; private val zh: Float
    init { var g = groesse; var z = brechen(text, g, false); while ((z.size > max || z.any { p.measureText(it) > breite }) && g > groesse * kleinst) { g *= 0.95f; z = brechen(text, g, false) }
        if (z.size > max || z.any { p.measureText(it) > breite }) { z = brechen(text, g, true); if (z.size > max) { var l = z[max - 1]; while (l.isNotEmpty() && p.measureText("$l…") > breite) l = l.dropLast(1); z = z.take(max - 1) + (l.trimEnd() + "…") } }
        zeilen = z; zh = g * abstand }
    val gross get() = p.textSize
    val hoehe: Float get() = if (zeilen.isEmpty()) 0f else zh * (zeilen.size - 1) + gross * 1.12f
    val weite: Float = zeilen.maxOfOrNull { p.measureText(it) } ?: 0f
    private fun brechen(ganz: String, g: Float, hart: Boolean): List<String> { p.textSize = g; return ganz.replace(PAAR, "$1\u00A0$2").split('\n').flatMap { absatz(it, hart) } }
    private companion object { /** „26 %“ und „8 Std“ bleiben beisammen. */ val PAAR = Regex("(\\d) (Std|Min|%|€|BPM|Uhr|US-Cent)"); val LUECKE = Regex("\\s+|(?<=\\p{L}[-–/])(?=\\p{L})") }
    private fun absatz(s: String, hart: Boolean): List<String> { val o = ArrayList<String>(); var z = ""
        for (w0 in s.trim().split(LUECKE).filter { it.isNotEmpty() }) { var w = w0; val v = if (z.isEmpty()) w else if (z.last() in "-–/" && !s.contains("$z $w") && !s.contains(z.takeLast(4) + " " + w)) z + w else "$z $w"
            if (p.measureText(v) <= breite || z.isEmpty() && !hart) { z = v; continue }
            if (z.isNotEmpty()) o += z
            if (hart) while (p.measureText(w) > breite && w.length > 1) { var n = w.length - 1; while (n > 1 && p.measureText(w.substring(0, n)) > breite) n--; o += w.substring(0, n); w = w.substring(n) }
            z = w }
        if (z.isNotEmpty()) o += z; return o }
    private fun grund(i: Int, y: Float) = y + i * zh + gross * 0.88f
    /** [y] = Oberkante. */
    fun malen(c: Canvas, x: Float, y: Float, a: Float = 1f) { if (a <= 0f) return; p.color = deck(farbe, a); for (i in zeilen.indices) c.drawText(zeilen[i], x, grund(i, y), p) }
    /** Zeile für Zeile aus einem Schlitz nach oben. */
    fun steigen(c: Canvas, x: Float, y: Float, t: Float, ab: Float) { p.color = farbe
        for (i in zeilen.indices) { val e = ein(t, ab + i * 0.09f, 0.7f); if (e <= 0f) continue; val g = grund(i, y); if (e >= 1f) { c.drawText(zeilen[i], x, g, p); continue }
            c.save(); c.clipRect(0f, g - gross * 1.05f, RB, g + gross * 0.3f); c.drawText(zeilen[i], x, g + (1 - e) * gross * 1.35f, p); c.restore() } }
}

/** Zahl, die hochzählt; der Text entsteht nur neu, wenn sich die Zahl ändert. */
internal class Zaehler(private val ziel: Long, groesse: Float, breite: Float, val farbe: Int, lage: Paint.Align = Paint.Align.LEFT, schrift: Typeface = Rf.BLOCK, private val dran: String = "") {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = schrift; textAlign = lage; color = farbe; letterSpacing = -0.03f; textSize = groesse; while (measureText(Rueckblick.zahl(ziel) + dran) > breite && textSize > 8f) textSize *= 0.96f }
    private var war = -1L; private var s = ""
    val hoehe get() = p.textSize * 0.80f
    /** [y] = Oberkante der Ziffern. */
    fun malen(c: Canvas, x: Float, y: Float, anteil: Float, a: Float = 1f) { val n = if (anteil >= 1f) ziel else (ziel * anteil.toDouble()).toLong(); if (n != war) { war = n; s = Rueckblick.zahl(n) + dran }; p.color = deck(farbe, a); c.drawText(s, x, y + p.textSize * 0.75f, p) }
}

internal abstract class Szene(val d: RbDaten, val h: Float, val oben: Float, val unten: Float) {
    abstract val name: String
    /** Für die Vorlesefunktion: derselbe Inhalt als Text. */
    abstract val sagt: String
    open val dauer = 8f
    /** Heller Grund? Dann sind Striche und Knöpfe darüber dunkel. */
    open val hell = false
    abstract fun malen(c: Canvas, t: Float)
    protected val r get() = d.r
    protected val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); protected val f = RectF()
    protected val rand = 24f; protected val voll = RB - 2 * rand
    protected fun klein(s: String, farbe: Int = Rf.KNOCHEN, max: Int = 3, breite: Float = voll, lage: Paint.Align = Paint.Align.LEFT, g: Float = 15f, schrift: Typeface = Typeface.DEFAULT) = Satz(s, g * d.schrift, breite, schrift, max, farbe, lage, 1.32f)
    /** Steht oben links neben den Knöpfen; der Platz rechts gehört Teilen und Schließen. */
    protected fun kopf(s: String, farbe: Int = Rf.KNOCHEN) = Satz(s, 18f * min(1.1f, d.schrift), 232f, Rf.KLAR, 2, farbe, abstand = 1.15f)
    protected val drunter get() = oben + 54f
    protected fun fuellen(farbe: Int): Paint { p.shader = null; p.style = Paint.Style.FILL; p.color = farbe; return p }
    protected fun strich(farbe: Int, dick: Float, rund: Boolean = true): Paint { p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = dick; p.strokeCap = if (rund) Paint.Cap.ROUND else Paint.Cap.BUTT; p.color = farbe; return p }
    protected fun bild(c: Canvas, b: Bild, l: Float, o: Float, s: Float, a: Float = 1f) { p.shader = null; p.style = Paint.Style.FILL; p.color = deck(-1, a); f.set(l, o, l + s, o + s); c.drawBitmap(b.b, b.aus, f, p) }
    protected fun verlauf(y0: Float, y1: Float, vararg farben: Int) = Paint().apply { shader = LinearGradient(0f, y0, 0f, y1, farben, null, Shader.TileMode.CLAMP) }
    protected fun schein(x: Float, y: Float, radius: Float, innen: Int, aussen: Int) = Paint(Paint.DITHER_FLAG).apply { shader = RadialGradient(x, y, radius, innen, aussen, Shader.TileMode.CLAMP) }
    protected fun grund(c: Canvas, q: Paint) = c.drawRect(0f, 0f, RB, h, q)
    /** Rundes Etikett aus einem Cover, gezeichnet um den Nullpunkt. */
    protected fun etikett(b: Bild, radius: Float) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = BitmapShader(b.b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setTranslate(-b.b.width / 2f, -b.b.height / 2f); postScale(2 * radius / b.q, 2 * radius / b.q) }) } }
}

/** Bauplan einer Szene: Höhe, oberer und unterer Rand für den Inhalt. [knopf] = unten braucht es Platz für Knöpfe. */
internal class SzBau(val knopf: Boolean, val f: (Float, Float, Float) -> Szene)
/** Alle Szenen, zu denen es genug zu erzählen gibt. Was leer oder peinlich wäre, fehlt einfach. */
internal fun rbSzenen(d: RbDaten): List<SzBau> { val r = d.r; val o = ArrayList<SzBau>()
    fun wenn(b: Boolean, knopf: Boolean = false, f: (Float, Float, Float) -> Szene) { if (b) o += SzBau(knopf, f) }
    wenn(true, true) { h, a, u -> SzAuftakt(d, h, a, u) }
    wenn(r.minuten >= 1) { h, a, u -> SzMinuten(d, h, a, u) }
    wenn(r.sek >= 1800) { h, a, u -> SzUhr(d, h, a, u) }
    wenn(r.tage.size >= 3) { h, a, u -> SzKalender(d, h, a, u) }
    wenn(r.topKuenstler.size >= 3) { h, a, u -> SzKuenstler(d, h, a, u) }
    wenn(r.topKuenstler.isNotEmpty() && r.topKuenstler[0].sek >= 600) { h, a, u -> SzHeld(d, h, a, u) }
    wenn(r.topLieder.isNotEmpty() && r.topLieder[0].mal >= 2) { h, a, u -> SzLied(d, h, a, u) }
    wenn(r.topAlben.size >= 3) { h, a, u -> SzAlben(d, h, a, u) }
    wenn(r.genres.size >= 3 && r.sek >= 3600) { h, a, u -> SzGenres(d, h, a, u) }
    wenn(r.tonarten.size >= 3 && r.bpm > 0) { h, a, u -> SzKlang(d, h, a, u) }
    wenn(SzRekorde.kacheln(r).size >= 2) { h, a, u -> SzRekorde(d, h, a, u) }
    wenn(r.kaeufeGesamt >= 3 && r.kaeufeJeJahr.isNotEmpty()) { h, a, u -> SzSammlung(d, h, a, u) }
    wenn(r.kaeufeGesamt >= 1 && r.streams >= 10, true) { h, a, u -> SzMuenzen(d, h, a, u) }
    wenn(r.kaeufeGesamt >= 1, true) { h, a, u -> SzPunkte(d, h, a, u) }
    wenn(SzDuenen.kurve(d).first.count { it > 0 } >= 3) { h, a, u -> SzDuenen(d, h, a, u) }
    wenn(r.sek >= 3600) { h, a, u -> SzTyp(d, h, a, u) }
    wenn(true, true) { h, a, u -> SzSchluss(d, h, a, u) }
    return o }

// ------------------------------------------------------------------ 1 Auftakt: die eigene Plattenwand zieht vorbei
internal class SzAuftakt(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Auftakt"; override val dauer = 7f
    private val jahr = r.titel.length == 4 && r.titel.all { it.isDigit() }
    private val vor = klein("Dein Rückblick", Rf.KNOCHEN, 1, g = 20f, schrift = Rf.KLAR)
    private val gross = Satz(r.titel, if (jahr) 150f else 74f, voll + 8, if (jahr) Rf.BLOCK else Rf.SCHMAL, 3, Rf.GOLD, abstand = 0.92f, eng = if (jahr) -0.05f else -0.01f)
    private val nach = Satz("Nichts gemietet.\nAlles deins.", 27f, voll, Rf.KURSIV, 2, Rf.KNOCHEN)
    override val sagt = "Dein Rückblick: ${r.titel}. Nichts gemietet. Alles deins."
    private val yN = u - 14 - nach.hoehe; private val yG = yN - 14 - gross.hoehe; private val yV = yG - 8 - vor.hoehe
    private val dunkel = verlauf(yV - 190, yV + 40, deck(Rf.NACHT, 0f), deck(Rf.NACHT, 0.55f), Rf.NACHT); private val decke = verlauf(0f, o + 60, deck(Rf.NACHT, 0.85f), deck(Rf.NACHT, 0f))
    override fun malen(c: Canvas, t: Float) { c.drawColor(Rf.NACHT); val s = 104f; val g = 7f; val n = d.wand.size
        c.save(); c.translate(RB / 2, h * 0.34f); c.rotate(-13f); val zoom = 1.25f - 0.25f * ein(t, 0f, 2.2f); c.scale(zoom, zoom); val weit = s + g; val reihen = (h / weit / 2).toInt() + 2
        for (z in -reihen..reihen) { val weg = (t * 15f + 400f) * (if (z and 1 == 0) 1 else -1) + z * 37f; val erst = Math.floor(((-RB * 0.85f - weg) / weit).toDouble()).toInt(); val a = ein(t, 0.05f * (z + reihen), 0.9f)
            var i = erst; while (i * weit + weg < RB * 0.85f) { val k = Math.floorMod(i + z * 5, n); bild(c, d.wand[k], i * weit + weg, z * weit - s / 2, s, a); i++ } }
        c.restore(); grund(c, decke); c.drawRect(0f, yV - 190, RB, h, dunkel)
        vor.malen(c, rand, yV, ein(t, 0.5f)); gross.steigen(c, rand - 5, yG, t, 0.7f); nach.malen(c, rand, yN, ein(t, 1.7f, 1.2f)) }
}

// ------------------------------------------------------------------ 2 Minuten: Sonnenblume aus lauter Viertelstunden
internal class SzMinuten(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Minuten"; override val dauer = 9f
    private val je = if (r.minuten <= 600) 1 else if (r.minuten <= 60_000) 15 else 60
    private val n = max(1, r.minuten / je)
    private val kopf = kopf("So lange lief bei dir Musik", Rf.NACHT); private val innen = 84f
    private val zahl = Zaehler(r.minuten.toLong(), 62f, 2 * innen - 34, Rf.NACHT, Paint.Align.CENTER); private val wort = Satz(if (r.minuten == 1) "Minute" else "Minuten", 19f, 150f, Rf.KLAR, 1, Rf.NACHT, Paint.Align.CENTER)
    private val punkt = klein("Jeder Punkt ist " + (if (je == 1) "eine Minute" else if (je == 15) "eine Viertelstunde" else "eine Stunde") + (if (r.minuten >= 120) ", zusammen ${Rueckblick.dauer(r.sek)}" else ""), Rf.NACHT, 2, g = 13.5f)
    private val vergleich = Rueckblick.vergleiche(r.minuten).let { v -> if (r.gesprochenSek >= 1800) v.take(2) + "Dazu ${Rueckblick.dauer(r.gesprochenSek)} Podcasts und Hörbücher" else v.take(3) }.map { klein(it, Rf.NACHT, 2, schrift = Rf.KLAR) }
    override val sagt = "Bei dir lief ${viele(r.minuten, "Minute", "Minuten")} Musik. " + Rueckblick.vergleiche(r.minuten).joinToString(". ")
    private val yT: Float; private var mitte: Float; private val gr: Array<FloatArray>; private val bis: Array<IntArray>; private val dick: Float
    init { yT = u - 6 - punkt.hoehe - vergleich.sumOf { it.hoehe + 13.0 }.toFloat(); val r1 = min(236f, (yT - 10 - (o + 44)) / 2); mitte = yT - 12 - r1
        val c = min(if (n < 60) 20f else 13f, sqrt((r1 * r1 - innen * innen) / n)); val n0 = innen * innen / (c * c); dick = min(if (n < 60) 16f else 9f, c * 1.32f); if (n < 200) mitte = (yT + o + 44) / 2; val f3 = arrayOf(intArrayOf(0, 1, 2, 3, 4), intArrayOf(5, 6, 7, 8), intArrayOf(9, 10, 11, 12))
        val ort = Array(3) { ArrayList<Float>() }; bis = Array(3) { IntArray(n + 1) }
        for (i in 0 until n) { val w = i * 2.399963f; val rr = c * sqrt(i + n0); val g = f3.indexOfFirst { i % 13 in it }; ort[g].add(cos(w) * rr); ort[g].add(sin(w) * rr); for (k in 0..2) bis[k][i + 1] = bis[k][i] + if (k == g) 1 else 0 }
        gr = Array(3) { ort[it].toFloatArray() } }
    private val farben = intArrayOf(0xFF2B0A05.toInt(), Rf.KNOCHEN, 0xFFFFC46B.toInt())
    private val hinten = schein(RB / 2, mitte, h * 0.62f, 0xFFF06A30.toInt(), 0xFFC23A17.toInt())
    override val hell = true
    override fun malen(c: Canvas, t: Float) { grund(c, hinten); val x = ein(t, 0.3f, 3.2f); val m = (n * x).toInt().coerceIn(if (t > 0.3f) 1 else 0, n)
        c.save(); c.translate(RB / 2, mitte); c.rotate(t * 5f - 40 * (1 - x)); p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = dick
        for (g in 0..2) { p.color = farben[g]; c.drawPoints(gr[g], 0, bis[g][m] * 2, p) }; c.restore()
        kopf.malen(c, rand, oben + 8, ein(t, 0f)); zahl.malen(c, RB / 2, mitte - 14 - zahl.hoehe / 2, x); wort.malen(c, RB / 2, mitte + zahl.hoehe / 2 - 6, 1f)
        var y = yT; for ((i, v) in vergleich.withIndex()) { val a = ein(t, 2.4f + i * 0.9f); v.malen(c, rand + (1 - a) * 30, y, a); y += v.hoehe + 13 }; punkt.malen(c, rand, y, 0.75f * ein(t, 1f)) }
}

// ------------------------------------------------------------------ 3 Tagesuhr
internal class SzUhr(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Tagesuhr"
    private val st = r.spitzeStunde; private val mx = max(1, r.stunden.max()); private val wmx = max(1, r.wochentage.max())
    private val kopf = kopf("Wann du hörst"); private val gross = Satz("$st Uhr", 60f, 98f, Rf.BLOCK, 1, Rf.KNOCHEN, Paint.Align.CENTER, eng = -0.03f)
    private val satz = Satz(when (st) { in 5..9 -> "Musik ist dein Frühstück."; in 10..13 -> "Vormittags läuft es am besten."; in 14..17 -> "Der Nachmittag gehört der Musik."; in 18..21 -> "Feierabend heißt Musik an."; else -> "Wenn andere schlafen, hörst du Musik." }, 27f, voll, Rf.SCHMAL, 2, Rf.BERNSTEIN, abstand = 1.08f)
    private val unter = klein("Am meisten zwischen $st und ${(st + 1) % 24} Uhr, und am liebsten am ${Rf.TAGE[r.spitzeTag]}.", max = 2)
    override val sagt = "Wann du hörst: am meisten zwischen $st und ${(st + 1) % 24} Uhr, am liebsten am ${Rf.TAGE[r.spitzeTag]}."
    private val buch = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Rf.KLAR; textSize = 13f }
    private val yW = u - 22; private val yU = yW - 58 - unter.hoehe; private val yS = yU - 8 - satz.hoehe
    private val rad = min(166f, (yS - 14 - drunter) / 2); private val mitte = (yS - 10 + drunter) / 2 - 4; private val nabe = 62f
    private val himmel = verlauf(0f, h, 0xFF1A0B0E.toInt(), 0xFF3B1014.toInt(), 0xFF120908.toInt()); private val glut = schein(RB / 2, mitte, rad * 1.25f, 0x55F0A63A, 0x00F0A63A)
    private fun farbe(i: Int) = if (i == st) Rf.KNOCHEN else { val hell = (0.5f - 0.5f * cos((i - 1) / 24f * 2 * PI.toFloat())).pow(1.2f); misch(0xFFB03A22.toInt(), 0xFFF5B548.toInt(), hell) }
    override fun malen(c: Canvas, t: Float) { grund(c, himmel); grund(c, glut); kopf.malen(c, rand, oben + 8, ein(t, 0f)); val zeiger = 24 * ein(t, 0.3f, 2.4f)
        c.save(); c.translate(RB / 2, mitte)
        for (i in 0..23) { c.save(); c.rotate(i * 15f + 7.5f); val e = if (zeiger > i) feder(zeiger - i, 0f, 4f) else 0f; val l = (rad - 16 - nabe) * r.stunden[i] / mx * e
            c.drawLine(0f, -nabe, 0f, -(rad - 16), strich(0x14F1E7D3, 11f)); if (r.stunden[i] > 0 && e > 0) { val puls = if (i == st) 1 + 0.03f * sin(t * 3f) else 1f; c.drawLine(0f, -nabe, 0f, -nabe - max(0.5f, l * puls), strich(farbe(i), 11f)) }; c.restore() }
        buch.color = deck(Rf.KNOCHEN, 0.6f); for (i in 0..3) { val w = i * PI.toFloat() / 2; c.drawText(ZIFFER[i], sin(w) * (rad - 1), -cos(w) * (rad - 1) + 4.5f, buch) }
        if (zeiger < 23.9f) { c.rotate(zeiger * 15f); c.drawLine(0f, 0f, 0f, -rad + 8, strich(Rf.KNOCHEN, 1.5f)) }; c.restore()
        if (zeiger >= 23.9f || t > 2f) gross.malen(c, RB / 2, mitte - gross.gross * 0.56f, ein(t, 2.1f, 0.6f))
        satz.steigen(c, rand, yS, t, 1.9f); unter.malen(c, rand, yU, ein(t, 2.4f))
        for (i in 0..6) { val x = rand + (i + 0.5f) * voll / 7; val e = feder(t, 2.5f + i * 0.07f); val q = r.wochentage[i] / wmx.toFloat(); val g = i == r.spitzeTag; if (q > 0) c.drawLine(x, yW - 4, x, yW - 4 - 30 * q * max(0f, e), strich(if (g) Rf.BERNSTEIN else 0xFF8A3A26.toInt(), 13f)); buch.color = deck(if (g) Rf.BERNSTEIN else Rf.KNOCHEN, 0.85f * ein(t, 2.4f)); c.drawText(TAG[i], x, yW + 18, buch) } }
    private companion object { val ZIFFER = arrayOf("0", "6", "12", "18"); val TAG = arrayOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So") }
}

// ------------------------------------------------------------------ 4 Kalender auf Papier
internal class SzKalender(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Kalender"; override val hell = true
    private val tage = r.tage.filterValues { it >= 60 }.ifEmpty { r.tage }; private val stark = LocalDate.ofEpochDay(r.staerkster.first); private val mx = max(1, r.staerkster.second)
    private val serie: LongRange = run { var best = 0L..0L; var ab = 0L; var vor = Long.MIN_VALUE; for (t in tage.keys) { if (t != vor + 1) ab = t; vor = t; if (t - ab > best.last - best.first || best.last == 0L) best = ab..t }; best }
    private val lang = (serie.last - serie.first + 1).toInt(); private val mitSerie = lang >= 3
    private val kopf = kopf(if (mitSerie) "Deine längste Serie" else "Dein Kalender", 0xFF3A2A18.toInt())
    private val zahl = Zaehler((if (mitSerie) lang else r.tage.size).toLong(), 104f, 190f, Rf.GLUT); private val wort = Satz(if (mitSerie) "Tage am Stück" else "Tage mit Musik", 30f, 130f, Rf.SCHMAL, 2, Rf.NACHT, abstand = 1.0f)
    private val fuss = klein("Dein stärkster Tag war der ${datum(stark)}: ${Rueckblick.dauer(mx)}" + if (r.staerksterAlbum.isNotEmpty()) ", vor allem mit „${r.staerksterAlbum}“." else ".", Rf.NACHT, 3)
    private val insgesamt = klein("Musik an ${viele(r.tage.size, "Tag", "Tagen")}. Je größer der Punkt, desto mehr.", 0xFF6B5638.toInt(), 2, g = 13f)
    override val sagt = (if (mitSerie) "Deine längste Serie: $lang Tage am Stück mit Musik. " else "") + "Musik an ${r.tage.size} Tagen. Stärkster Tag: ${datum(stark)} mit ${Rueckblick.dauer(mx)}."
    private class Punkt(val x: Float, val y: Float, val tag: Long, val sek: Int, val ab: Float)
    private val punkte = ArrayList<Punkt>(); private val worte = ArrayList<Triple<String, Float, Float>>(); private val gr: Float; private val yR = drunter + zahl.hoehe + 24; private val yF = u - 4 - fuss.hoehe; private val yI = yF - 10 - insgesamt.hoehe
    init { val erst = LocalDate.ofEpochDay(tage.keys.first()); val letzt = LocalDate.ofEpochDay(tage.keys.last()); val platz = yI - 16 - yR
        if (letzt.toEpochDay() - erst.toEpochDay() <= 62) { val ab = erst.toEpochDay() - (erst.dayOfWeek.value - 1); val wochen = ((letzt.toEpochDay() - ab) / 7 + 1).toInt(); val w = (voll - 34) / 7; val hh = min(w, (platz - 18) / wochen); gr = min(w, hh) / 2 - 2
            for (i in 0..6) worte += Triple(listOf("M", "D", "M", "D", "F", "S", "S")[i], rand + 34 + (i + 0.5f) * w, yR + 8); var mon = 0
            for (k in 0 until wochen * 7) { val t = ab + k; val z = k / 7; val y = yR + 18 + (z + 0.5f) * hh; val l = LocalDate.ofEpochDay(t); if (k % 7 == 0 && l.plusDays(6).monthValue != mon) { mon = l.plusDays(6).monthValue; worte += Triple(Rf.MONATE[mon - 1].take(3), rand + 10, y + 4) }; punkte += Punkt(rand + 34 + (k % 7 + 0.5f) * w, y, t, tage[t] ?: 0, z * 0.12f + (k % 7) * 0.03f) }
        } else { val mE = maxOf(erst.withDayOfMonth(1), letzt.withDayOfMonth(1).minusMonths(11)); val n = ((letzt.year - mE.year) * 12 + letzt.monthValue - mE.monthValue) + 1; val w = (voll - 30) / 31; val hh = min(39f, platz / n); gr = min(w * 0.95f, hh / 2 - 1)
            for (m in 0 until n) { val a = mE.plusMonths(m.toLong()); val y = yR + (m + 0.5f) * hh; worte += Triple(Rf.MONATE[a.monthValue - 1].take(3), rand + 10, y + 4); for (t in 0 until a.lengthOfMonth()) { val e = a.toEpochDay() + t; punkte += Punkt(rand + 34 + (t + 0.5f) * w, y, e, tage[e] ?: 0, m * 0.11f + t * 0.012f) } } } }
    private val buch = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Rf.KLAR; textSize = 12f; color = 0xFF6B5638.toInt() }
    private val papier = verlauf(0f, h, 0xFFF6EEDD.toInt(), 0xFFE8D9BC.toInt())
    override fun malen(c: Canvas, t: Float) { grund(c, papier); kopf.malen(c, rand, oben + 8, ein(t, 0f)); val z = ein(t, 0.4f, 1.6f); zahl.malen(c, rand - 4, drunter, z); val breit = zahl.p.measureText(Rueckblick.zahl((if (mitSerie) lang else r.tage.size).toLong())); wort.malen(c, rand + breit + 10, drunter + (zahl.hoehe - wort.hoehe) / 2, ein(t, 0.8f))
        for ((s, x, y) in worte) c.drawText(s, x, y, buch)
        for (q in punkte) if (mitSerie && q.tag in serie) { val e = ein(t, 2.2f + (q.tag - serie.first) * 0.03f, 0.3f); if (e > 0) { fuellen(deck(0xFFF0A63A.toInt(), 0.55f * e)); val b = gr * 1.04f; val hh = gr * 1.04f; c.drawRect(q.x - b - (if (gr > 9) 1.6f else 0f), q.y - hh, q.x + b + (if (gr > 9) 1.6f else 0f), q.y + hh, p) } }
        for (q in punkte) { val e = feder(t, 0.4f + q.ab, 0.7f); if (e <= 0) continue; if (q.sek == 0) { c.drawCircle(q.x, q.y, 1.1f, fuellen(0x55503A20)); continue }
            val g = max(1.6f, gr * sqrt(q.sek / mx.toFloat())) * e; val s = q.tag == r.staerkster.first; c.drawCircle(q.x, q.y, if (s) max(g, gr) else g, fuellen(if (s) Rf.GLUT else Rf.NACHT))
            if (s && t > 3f) { val w = ((t - 3f) % 2f) / 2f; c.drawCircle(q.x, q.y, gr + w * 16, strich(deck(Rf.GLUT, 1 - w), 1.6f)) } }
        insgesamt.malen(c, rand, yI, ein(t, 1.6f)); fuss.malen(c, rand, yF, ein(t, 3f)) }
}

// ------------------------------------------------------------------ 5 Top-Künstler: Farbbänder quer über den ganzen Bildschirm
internal class SzKuenstler(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Künstler"; override val dauer = 9f
    private val l = r.topKuenstler.take(5); private val kopf = kopf("Deine Künstler")
    private val unter = klein("${viele(r.kuenstlerZahl, "Künstler", "Künstler")} insgesamt" + if (r.neueKuenstler > 0) ", davon ${r.neueKuenstler} zum ersten Mal" else "", deck(Rf.KNOCHEN, 0.8f), 2)
    override val sagt = "Deine Künstler: " + l.withIndex().joinToString(", ") { "${it.index + 1}. ${it.value.name} mit ${Rueckblick.dauer(it.value.sek)}" }
    private val farben = intArrayOf(Rf.GOLD, Rf.BERNSTEIN, Rf.GLUT, Rf.KUPFER, 0xFF7A1B24.toInt()); private val tinte = intArrayOf(Rf.NACHT, Rf.NACHT, Rf.NACHT, Rf.NACHT, Rf.KNOCHEN)
    private val yA = drunter + 4; private val yE = u - 14 - unter.hoehe; private val teil = (yE - yA) / (l.size + 0.6f)
    private val hoehen = FloatArray(l.size) { if (it == 0) teil * 1.6f else teil }
    private inner class Band(val i: Int) { val x = l[i]; private val g = if (i == 0) 46f else 31f; private fun s(f: Int): Satz { fun mit(q: Float) = Satz(x.name, q, 262f, Rf.SCHMAL, 2, f, abstand = 0.98f, eng = -0.01f, kleinst = 0.6f)
            val hh = hoehen[i] - 24 * d.schrift; val a = mit(min(g, hoehen[i] * 0.46f)); return if (a.hoehe > hh) mit(hh / 2.15f) else a }
        val drin = s(tinte[i]); val draus = s(farben[i].let { if (i == 4) 0xFFC24A4A.toInt() else it })
        val zD = klein(Rueckblick.dauer(x.sek), deck(tinte[i], 0.75f), 1, 262f, g = 13f); val zA = klein(Rueckblick.dauer(x.sek), deck(Rf.KNOCHEN, 0.7f), 1, 262f, g = 13f); val nr = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Rf.BLOCK; textSize = min(40f, hoehen[i] * 0.6f); textAlign = Paint.Align.CENTER } }
    private val baender = l.indices.map { Band(it) }
    override fun malen(c: Canvas, t: Float) { c.drawColor(Rf.NACHT); kopf.malen(c, rand, oben + 8, ein(t, 0f)); var y = yA
        for ((i, b) in baender.withIndex()) { val ab = 0.4f + (l.size - 1 - i) * 0.55f + if (i == 0) 0.35f else 0f; val e = ein(t, ab, 1.1f); val hh = hoehen[i]; val ende = RB * b.x.sek / max(1, l[0].sek) * e
            if (e > 0) { val ty = y + (hh - b.drin.hoehe - b.zD.hoehe) / 2; c.drawRect(0f, y, ende, y + hh - 3, fuellen(farben[i]))
                fun inhalt(drin: Boolean) { val a = ein(t, ab + 0.1f, 0.5f); b.nr.color = deck(if (drin) tinte[i] else farben[i], 0.9f * a); c.drawText(ZIFFER[i], 38f, y + hh / 2 + b.nr.textSize * 0.34f, b.nr); (if (drin) b.drin else b.draus).malen(c, 74f, ty, a); (if (drin) b.zD else b.zA).malen(c, 74f, ty + b.drin.hoehe, a) }
                // der Name wechselt genau an der Kante des Bandes die Farbe
                c.save(); c.clipRect(ende, y, RB, y + hh); inhalt(false); c.restore(); c.save(); c.clipRect(0f, y, ende, y + hh); inhalt(true); c.restore() }
            y += hh }
        unter.malen(c, rand, yE + 10, ein(t, 3.2f)) }
    private companion object { val ZIFFER = arrayOf("1", "2", "3", "4", "5") }
}

// ------------------------------------------------------------------ 6 Künstler Nr. 1: Gold, Schwarz, eine drehende Platte
internal class SzHeld(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Nummer 1"; override val hell = true
    private val x = r.topKuenstler[0]; private val teil = Math.round(x.sek * 100f / max(1, r.sek)); private val kopf = kopf("Deine Nummer 1", Rf.NACHT)
    private val wer = Satz(x.name, 74f, voll + 6, Rf.SCHMAL, 3, Rf.NACHT, abstand = 0.94f, eng = -0.02f, kleinst = 0.4f)
    private val wie = klein("${Rueckblick.dauer(x.sek)} zusammen verbracht" + (if (teil in 1..99) ". Das sind $teil % deiner ganzen Hörzeit." else "."), Rf.NACHT, 2, g = 17f, schrift = Rf.KLAR)
    override val sagt = "Deine Nummer 1: ${x.name}, ${Rueckblick.dauer(x.sek)}, $teil Prozent deiner Hörzeit."
    private val yW = u - 8 - wie.hoehe; private val yN = yW - 14 - wer.hoehe; private val platte = min(246f, (yN - 4 - (o + 38)) / 2); private val px = RB - platte * 0.6f; private val py = yN - 4 - platte
    private val label = etikett(d.held, platte * 0.36f); private val boden = verlauf(0f, h, 0xFFE6C878.toInt(), 0xFFC79A3E.toInt())
    private val glanz = Path().apply { for (w in floatArrayOf(-52f, 128f)) { moveTo(0f, 0f); for (k in 0..6) { val a = (w + k * 4.5f) * PI.toFloat() / 180; lineTo(cos(a) * platte * 0.97f, sin(a) * platte * 0.97f) }; close() } }
    override fun malen(c: Canvas, t: Float) { grund(c, boden); val e = ein(t, 0.1f, 1.3f)
        for (i in 1..7) c.drawCircle(px, py, platte + i * 34 * e, strich(deck(0xFF7A5516.toInt(), 0.26f - i * 0.03f), 1.4f))
        c.save(); c.translate(px + (1 - e) * 340, py); c.save(); c.rotate(t * 70f + (1 - e) * 240); c.drawCircle(0f, 0f, platte, fuellen(0xFF14110D.toInt())); var q = platte * 0.42f; while (q < platte * 0.96f) { c.drawCircle(0f, 0f, q, strich(if ((q * 10).toInt() % 7 < 2) 0x38E9D7A5 else 0x18E9D7A5, 0.8f)); q += 4.6f }
        c.drawCircle(0f, 0f, platte * 0.36f, label); c.drawCircle(0f, 0f, 5f, fuellen(0xFFD8B768.toInt())); c.restore(); c.drawPath(glanz, fuellen(0x16FFF3D0)); c.restore()
        kopf.malen(c, rand, oben + 8, ein(t, 0f)); wer.steigen(c, rand - 3, yN, t, 0.9f); wie.malen(c, rand, yW, ein(t, 1.8f)) }
}

// ------------------------------------------------------------------ 7 Top-Lied: die echte Wellenform als Strahlenkranz
internal class SzLied(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Lied"; override val dauer = 9f
    private val x = r.topLieder[0]; private val rest = r.topLieder.drop(1).take(4).filter { it.mal >= 1 }; private val kopf = kopf("Dein Lied")
    private val lied = Satz(x.name, 38f, voll, Rf.SCHMAL, 2, Rf.KNOCHEN, abstand = 1.0f, eng = -0.01f); private val wer = klein("${x.wer}, ${mal(x.mal)} gehört", Rf.BERNSTEIN, 1, g = 16f, schrift = Rf.KLAR)
    private val liste = rest.mapIndexed { i, y -> Triple(klein("${i + 2}", deck(Rf.KNOCHEN, 0.6f), 1, 20f, g = 14.5f), klein("${y.name} · ${y.wer}", Rf.KNOCHEN, 1, voll - 78, g = 14.5f), klein("${y.mal}×", Rf.BERNSTEIN, 1, 50f, Paint.Align.RIGHT, 14.5f)) }
    override val sagt = "Dein Lied: „${x.name}“ von ${x.wer}, ${mal(x.mal)} gehört." + if (rest.isEmpty()) "" else " Danach: " + rest.joinToString(", ") { it.name }
    private val zh = 24f * d.schrift; private val yL = u - 4 - rest.size * zh; private val yW = yL - (if (rest.isEmpty()) 4 else 16) - wer.hoehe; private val yT = yW - 4 - lied.hoehe
    private val aussen = min(172f, (yT - 10 - (o + 40)) / 2); private val mitte = (yT - 10 + o + 44) / 2; private val innen = aussen * 0.56f; private val cover = etikett(d.lied, innen - 8)
    private val n = 132; private val strahl = FloatArray(n) { i -> val w = d.welle; if (w.isEmpty()) -1f else { var m = 0; val a = i * w.size / n; for (k in a..max(a, (i + 1) * w.size / n - 1)) m = max(m, abs(w[min(k, w.size - 1)].toInt())); m / 127f } }.also { a -> val m = a.max(); if (m > 0) for (i in a.indices) a[i] = max(0.05f, a[i] / m) }
    private val boden = verlauf(0f, h, 0xFF3A0A12.toInt(), 0xFF6A1420.toInt(), 0xFF2A070C.toInt()); private val glut = schein(RB / 2, mitte, aussen * 1.5f, 0x66DE4F25, 0x00DE4F25)
    override fun malen(c: Canvas, t: Float) { grund(c, boden); grund(c, glut); kopf.malen(c, rand, oben + 8, ein(t, 0f)); val lauf = ((t - 1.5f) / (dauer - 2f)).coerceIn(0f, 1f)
        c.save(); c.translate(RB / 2, mitte); val dick = 2 * PI.toFloat() * innen / n * 0.55f
        for (i in 0 until n) { val e = feder(t, 0.3f + i * 0.008f, 0.8f); c.save(); c.rotate(i * 360f / n); val s = strahl[i]; if (s >= 0) { val atmen = 1 + 0.06f * sin(t * 5 + i * 0.35f); c.drawLine(0f, -innen, 0f, -innen - (aussen - innen) * s * max(0f, e) * atmen, strich(if (i < lauf * n) 0xFFFFC46B.toInt() else 0xFF9A4A2C.toInt(), dick)) } else c.drawCircle(0f, -innen - 5 - 9 * (0.5f + 0.5f * sin(i * 6 * 2 * PI.toFloat() / n + t * 2)), 1.6f * e, fuellen(0xFFFFC46B.toInt())); c.restore() }
        val e = feder(t, 0.1f, 1f); c.scale(max(0.01f, e), max(0.01f, e)); c.drawCircle(0f, 0f, innen - 8, cover); c.restore()
        lied.steigen(c, rand, yT, t, 0.9f); wer.malen(c, rand, yW, ein(t, 1.4f))
        for ((i, z) in liste.withIndex()) { val a = ein(t, 2.2f + i * 0.2f); val y = yL + i * zh; z.first.malen(c, rand, y, a); z.second.malen(c, rand + 22 + (1 - a) * 24, y, a); z.third.malen(c, RB - rand, y, a) } }
}

// ------------------------------------------------------------------ 8 Top-Alben: Fächer über der Plattenkiste
internal class SzAlben(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Alben"; override val dauer = 9f
    private val l = r.topAlben.take(min(5, d.alben.size)); private val kopf = kopf("Aus deiner Plattenkiste")
    override val sagt = "Deine Alben: " + l.withIndex().joinToString(", ") { "${it.index + 1}. ${it.value.name} von ${it.value.wer}" }
    private val brett = min(52f * min(1.15f, d.schrift), (u - drunter) * 0.095f); private val yK = u - l.size * brett - 4
    private val zeilen = l.mapIndexed { i, x -> Triple(Satz("${i + 1}", 25f, 26f, Rf.BLOCK, 1, 0xFFE7B45F.toInt(), Paint.Align.CENTER), Satz(x.name, 18f * min(1.1f, d.schrift), voll - 112, Rf.SCHMAL, 1, Rf.KNOCHEN, kleinst = 0.75f), klein(x.wer, 0xFFD0B48C.toInt(), 1, voll - 112, g = 12.5f)) }
    private val zeit = l.map { klein(Rueckblick.dauer(it.sek), 0xFFE7B45F.toInt(), 1, 84f, Paint.Align.RIGHT, 12.5f) }
    private val s = min(214f, (yK - drunter) * 0.72f); private val hinten = verlauf(0f, h, 0xFF4A2A12.toInt(), 0xFF1C0F08.toInt()); private val licht = schein(RB / 2, yK - s * 0.7f, 260f, 0x70F0A63A, 0x00F0A63A)
    private val holz = Array(3) { i -> LinearGradient(0f, 0f, RB, 0f, intArrayOf(misch(0xFF6B4020.toInt(), 0xFF54301A.toInt(), i / 2f), misch(0xFF7D4D27.toInt(), 0xFF653C1F.toInt(), i / 2f), 0xFF4E2C15.toInt()), null, Shader.TileMode.CLAMP) }
    // hinten zuerst, die Nummer 1 zuletzt: Winkel und Höhe je Platz
    private val folge = intArrayOf(4, 3, 2, 1, 0); private val winkel = floatArrayOf(0f, -17f, 17f, -33f, 33f)
    override fun malen(c: Canvas, t: Float) { grund(c, hinten); grund(c, licht)
        for (i in folge) if (i < l.size) { val e = feder(t, 0.4f + (4 - i) * 0.32f, 1.1f); if (t < 0.4f + (4 - i) * 0.32f) continue; val g = s * (if (i == 0) 1f else if (i < 3) 0.86f else 0.74f); val hoch = (if (i == 0) s * 0.94f else if (i < 3) s * 0.98f else s * 0.93f)
            c.save(); c.translate(RB / 2, yK + 40); c.rotate(winkel[i] * e + sin(t * 0.9f + i) * 0.7f); c.translate(0f, (1 - e) * (hoch + 60)); c.drawRect(-g / 2 + 4, -hoch - 40 + 5, g / 2 + 5, -hoch - 40 + g + 6, fuellen(0x50000000)); bild(c, d.alben[i], -g / 2, -hoch - 40, g); c.drawRect(-g / 2, -hoch - 40, g / 2, -hoch - 40 + g, strich(0x40FFE9C0, 0.8f, false)); c.restore() }
        for (i in l.indices) { val y = yK + i * brett; p.style = Paint.Style.FILL; p.color = -1; p.shader = holz[i % 3]; c.drawRect(0f, y, RB, if (i == l.size - 1) h else y + brett, p); p.shader = null; c.drawRect(0f, y, RB, y + 1.2f, fuellen(0x40FFD9A0)); c.drawRect(0f, y + brett - 2.5f, RB, y + brett, fuellen(0x66000000)); for (k in 0..2) c.drawLine(12f + k * 60, y + brett * (0.24f + k * 0.22f), 150f + k * 95, y + brett * (0.27f + k * 0.22f), strich(0x16000000, 1.2f)); c.drawCircle(7f, y + brett / 2, 2f, fuellen(0x80000000.toInt())); c.drawCircle(RB - 7, y + brett / 2, 2f, fuellen(0x80000000.toInt()))
            val a = ein(t, 0.9f + (4 - i) * 0.32f); val (nr, na, we) = zeilen[i]; val ty = y + (brett - na.hoehe - we.hoehe) / 2; nr.malen(c, rand + 10, y + (brett - nr.gross * 1.12f) / 2, a); na.malen(c, rand + 34, ty, a); we.malen(c, rand + 34, ty + na.hoehe + 0.5f, a); zeit[i].malen(c, RB - rand + 4, y + (brett - zeit[i].hoehe) / 2, a) }
        kopf.malen(c, rand, oben + 8, ein(t, 0f)) }
}

// ------------------------------------------------------------------ 9 Genres: Gesteinsschichten
internal class SzGenres(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Genres"
    private val l = r.genres.take(6); private val sum = max(1, r.genres.sumOf { it.second }); private val kopf = kopf("Deine Schichten")
    override val sagt = "Deine Genres: " + l.joinToString(", ") { "${it.first} ${Math.round(it.second * 100f / sum)} Prozent" }
    private val farben = intArrayOf(Rf.KNOCHEN, Rf.BERNSTEIN, Rf.GLUT, 0xFF8E1F25.toInt(), Rf.KUPFER, 0xFF4A2A18.toInt()); private val tinte = intArrayOf(Rf.NACHT, Rf.NACHT, Rf.NACHT, Rf.KNOCHEN, Rf.NACHT, Rf.KNOCHEN)
    private val yA = drunter + 16; private val yE = u; private val dicken: FloatArray; private val kanten = FloatArray(l.size)
    init { val s = l.sumOf { it.second }.toFloat(); val min = 50f; val frei = yE - yA - min * l.size; dicken = FloatArray(l.size) { min + frei * l[it].second / s }; var y = yA; for (i in l.indices) { kanten[i] = y; y += dicken[i] } }
    private val worte = l.mapIndexed { i, x -> Pair(Satz(x.first.replaceFirstChar { it.uppercase() }, min(58f, dicken[i] * 0.5f), voll - 66, Rf.BLOCK, if (dicken[i] > 130) 2 else 1, tinte[i], abstand = 0.98f, eng = -0.03f), Satz(Math.round(x.second * 100f / sum).let { if (it == 0) "<1" else "$it" } + " %", 19f, 60f, Rf.SCHMAL, 1, tinte[i], Paint.Align.RIGHT)) }
    private val wege = Array(l.size) { Path() }
    override fun malen(c: Canvas, t: Float) { c.drawColor(Rf.NACHT); kopf.malen(c, rand, oben + 8, ein(t, 0f))
        for (i in l.indices) { val e = ein(t, 0.2f + (l.size - 1 - i) * 0.16f, 1.2f); val y = kanten[i] + (1 - e) * (h - kanten[i] + 30); val w = wege[i]; w.rewind(); w.moveTo(0f, h + 5); val amp = 5f + (1 - e) * 26
            var x = 0f; while (x <= RB) { w.lineTo(x, y + sin(x * 0.017f + i * 1.9f + t * 0.8f) * amp + sin(x * 0.041f - t * 0.6f + i) * amp * 0.35f); x += 9f }; w.lineTo(RB, h + 5); w.close(); c.drawPath(w, fuellen(farben[i]))
            val (n, z) = worte[i]; val ty = y + (dicken[i] - n.hoehe) / 2 + 2; n.malen(c, rand - 2, ty, e); z.malen(c, RB - rand + 6, y + (dicken[i] - z.hoehe) / 2 + 2, e) } }
}

// ------------------------------------------------------------------ 10 Klang: Quintenzirkel mit Herzschlag
internal class SzKlang(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Klang"; override val dauer = 9f
    private val kopf = kopf("So klingst du"); private val bpm = Math.round(r.bpm); private val mx = max(1, r.tonarten.values.max()); private val felder = HashMap<String, Float>().apply { for ((k, v) in r.tonarten) camelot(k).let { if (it.isNotEmpty()) merge(it, v / mx.toFloat(), Float::plus) } }
    private val ton = Satz("Am liebsten " + tonartText(r.tonart), 31f, voll, Rf.SCHMAL, 1, Rf.BERNSTEIN); private val schlag: Satz = klein("${Rueckblick.zahl(r.schlaege)} Schläge hast du insgesamt gehört. Im Schnitt $bpm in der Minute, und genau so schnell pocht es hier.", max = 3)
    private val hand = if (d.handpan.isNotEmpty() && r.handpan > 0) klein("Bei ${r.handpan} % deiner Hörzeit passt deine Handpan in ${tonartText(d.handpan)} dazu.", 0xFFFFC46B.toInt(), 2) else null
    override val sagt = "So klingst du: am liebsten ${tonartText(r.tonart)}, im Schnitt $bpm Schläge in der Minute." + if (hand != null) " Bei ${r.handpan} Prozent passt deine Handpan dazu." else ""
    private val yH = u - 4 - (hand?.hoehe ?: 0f); private val yS = yH - (if (hand == null) 0f else 10f) - schlag.hoehe; private val yT = yS - 6 - ton.hoehe
    private val rad = min(164f, (yT - 16 - drunter) / 2); private val mitte = yT - 14 - rad; private val r1 = rad * 0.72f; private val r2 = rad * 0.44f
    private val zahl = Zaehler(bpm.toLong(), 50f, r2 * 1.3f, Rf.NACHT, Paint.Align.CENTER); private val wort = Satz("BPM", 13f, 60f, Rf.KLAR, 1, Rf.NACHT, Paint.Align.CENTER)
    private val buch = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Rf.KLAR; textSize = rad * 0.088f }
    private class Feld(val wo: Path, val x: Float, val y: Float, val wort: String, val w: Float, val passt: Boolean, val i: Int)
    private val namen = arrayOf("C", "Cis", "D", "Es", "E", "F", "Fis", "G", "Gis", "A", "B", "H"); private val roh = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val teile: List<Feld> = (0..11).flatMap { n -> listOf("", "m").map { m -> val k = roh[n] + m; val cam = camelot(k); val nr = cam.dropLast(1).toInt() % 12; val a = nr * 30f - 105f; val (ri, ra) = if (m == "") Pair(r1, rad) else Pair(r2, r1)
        val w = Path().apply { arcTo(-ra + 1, -ra + 1, ra - 1, ra - 1, a + 0.7f, 28.6f, true); arcTo(-ri - 1, -ri - 1, ri + 1, ri + 1, a + 29.3f, -28.6f, false); close() }; val q = (a + 15) * PI.toFloat() / 180; val rm = (ri + ra) / 2
        Feld(w, cos(q) * rm, sin(q) * rm + rad * 0.031f, if (m == "") namen[n] else namen[n].lowercase(), felder[cam] ?: 0f, d.handpan.isNotEmpty() && tonAbstand(d.handpan, k) <= 1, nr) } }
    private val boden = schein(RB / 2, mitte, h * 0.7f, 0xFF3A2010.toInt(), 0xFF0E0906.toInt())
    override fun malen(c: Canvas, t: Float) { grund(c, boden); kopf.malen(c, rand, oben + 8, ein(t, 0f)); val takt = t * r.bpm / 60f; val ph = takt - Math.floor(takt.toDouble()).toFloat(); val puls = exp(-ph * 5f)
        c.save(); c.translate(RB / 2, mitte)
        c.save(); c.clipRect(-RB, -mitte + oben + 34, RB, yT - mitte - 2); for (k in 0..2) { val w = (ph + k) / 3f; c.drawCircle(0f, 0f, rad + w * 90, strich(deck(Rf.BERNSTEIN, 0.4f * (1 - w)), 2f)) }; c.restore()
        c.save(); c.rotate(-40 * (1 - ein(t, 0.2f, 2f)))
        for (q in teile) { val e = ein(t, 0.3f + q.i * 0.07f, 0.7f); val a = sqrt(q.w); c.drawPath(q.wo, fuellen(misch(0xFF241A11.toInt(), if (a < 0.6f) misch(0xFF5A1B14.toInt(), Rf.GLUT, a / 0.6f) else misch(Rf.GLUT, 0xFFFFC04D.toInt(), (a - 0.6f) / 0.4f), if (q.w > 0) e else 0f)))
            if (q.passt && hand != null && t > 3f) c.drawPath(q.wo, strich(deck(Rf.KNOCHEN, 0.85f * ein(t, 3f)), 1.8f)); buch.color = deck(if (a > 0.6f && e > 0.5f) Rf.NACHT else Rf.KNOCHEN, if (q.w > 0) 1f else 0.4f); c.drawText(q.wort, q.x, q.y, buch) }
        c.restore(); val m = 1 + 0.07f * puls; c.scale(m, m); c.drawCircle(0f, 0f, r2 - 5, fuellen(misch(Rf.GOLD, 0xFFFFD98A.toInt(), puls))); c.restore()
        zahl.malen(c, RB / 2, mitte - zahl.hoehe / 2 - 7, ein(t, 0.3f, 1.4f)); wort.malen(c, RB / 2, mitte + zahl.hoehe / 2 - 3)
        ton.steigen(c, rand, yT, t, 1.4f); schlag.malen(c, rand, yS, ein(t, 2f)); hand?.malen(c, rand, yH, ein(t, 3f)) }
}

// ------------------------------------------------------------------ 11 Rekorde: Kacheln, die sich im echten Tempo bewegen
internal class SzRekorde(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    class Kachel(val art: Int, val was: String, val zahl: String, val info: String, val x: Float)
    companion object { fun kacheln(r: Rueckblick): List<Kachel> { val o = ArrayList<Kachel>()
        if (r.sitzung.second >= 1200) o += Kachel(0, "Längste Sitzung", Rueckblick.dauer(r.sitzung.second), "am ${datum(java.time.Instant.ofEpochSecond(r.sitzung.first).atZone(java.time.ZoneId.systemDefault()).toLocalDate())}", r.sitzung.second.toFloat())
        r.schleife?.let { o += Kachel(1, "In Schleife", "${it.second.let { _ -> it.first.mal }}×", "„${it.first.name}“ an einem Tag", it.first.mal.toFloat()) }
        val s = r.schnell; val l = r.langsam; if (s != null && l != null && s.second - l.second >= 8) { o += Kachel(2, "Schnellstes Lied", "${Math.round(s.second)} BPM", "„${s.first.name}“", s.second); o += Kachel(3, "Langsamstes Lied", "${Math.round(l.second)} BPM", "„${l.first.name}“", l.second) }
        return o } }
    override val name = "Rekorde"; override val dauer = 9f
    private val l = kacheln(r); private val kopf = kopf("Deine Rekorde"); override val sagt = "Deine Rekorde: " + l.joinToString(". ") { "${it.was}: ${it.zahl}, ${it.info}" }
    private val farben = intArrayOf(Rf.GOLD, Rf.GLUT, Rf.KNOCHEN, 0xFF7A1B24.toInt()); private val tinte = intArrayOf(Rf.NACHT, Rf.NACHT, Rf.NACHT, Rf.KNOCHEN); private val yA = drunter
    private inner class Feld(val k: Kachel, val l: Float, val o: Float, val b: Float, val hh: Float) { val f = tinte[k.art]; val was = klein(k.was, f, 2, b - 28, g = 14f, schrift = Rf.KLAR); val zahl = Satz(k.zahl, if (b > 200) 58f else 42f, b - 28, Rf.SCHMAL, 2, f, abstand = 0.95f, eng = -0.02f); val info = klein(k.info, f, if (hh > 220) 3 else 2, b - 28, g = 13f) }
    private val felder: List<Feld> = run { val m = (u - yA); when (l.size) { 4 -> l.mapIndexed { i, k -> Feld(k, (i % 2) * 180f, yA + (i / 2) * m / 2, 180f, m / 2) }; 3 -> l.mapIndexed { i, k -> if (i == 0) Feld(k, 0f, yA, 360f, m / 2) else Feld(k, (i - 1) * 180f, yA + m / 2, 180f, m / 2) }; else -> l.mapIndexed { i, k -> Feld(k, 0f, yA + i * m / l.size, 360f, m / l.size) } } }
    private val spirale = Path()
    private fun figur(c: Canvas, q: Feld, x: Float, y: Float, g: Float, t: Float) { val f = deck(q.f, 0.92f); when (q.k.art) {
        0 -> { val e = ein(t, 0.6f, 2.4f); f0(c, x, y, g, f, e, t) }
        1 -> { val n = min(9, q.k.x.toInt()); spirale.rewind(); val bis = (n * 40 * ein(t, 0.6f, 2.6f)).toInt(); for (i in 0..bis) { val w = i / 40f * 2 * PI.toFloat() + t * 1.6f; val rr = g * (0.16f + 0.8f * i / (n * 40f)); if (i == 0) spirale.moveTo(x + cos(w) * rr, y + sin(w) * rr) else spirale.lineTo(x + cos(w) * rr, y + sin(w) * rr) }; c.drawPath(spirale, strich(f, g * 0.42f / n)) }
        else -> { val w = 27f * sin(t * q.k.x / 60f * PI.toFloat()); val fuss = y + g * 0.82f; spirale.rewind(); spirale.moveTo(x - g * 0.62f, fuss); spirale.lineTo(x - g * 0.26f, y - g * 0.86f); spirale.lineTo(x + g * 0.26f, y - g * 0.86f); spirale.lineTo(x + g * 0.62f, fuss); spirale.close(); c.drawPath(spirale, strich(deck(q.f, 0.35f), 2.5f)); c.save(); c.rotate(w, x, fuss - 6); c.drawLine(x, fuss - 6, x, y - g * 0.98f, strich(f, 3.5f)); val z = y - g * (if (q.k.art == 2) 0.12f else 0.58f); c.drawRect(x - g * 0.13f, z - g * 0.1f, x + g * 0.13f, z + g * 0.1f, fuellen(f)); c.restore(); c.drawCircle(x, fuss - 6, 5f, fuellen(f)) } } }
    /** Stunden als Bogen: ein voller Kreis sind zwölf Stunden. */
    private fun f0(c: Canvas, x: Float, y: Float, g: Float, f: Int, e: Float, t: Float) { val s = l[0].x / 43200f; c.drawCircle(x, y, g * 0.8f, strich(deck(f, 0.22f), g * 0.2f)); c.drawArc(x - g * 0.8f, y - g * 0.8f, x + g * 0.8f, y + g * 0.8f, -90f, 359.9f * min(1f, s) * e, false, strich(f, g * 0.2f)); val w = (min(1f, s) * e * 2 * PI).toFloat(); c.drawLine(x, y, x + sin(w) * g * 0.5f, y - cos(w) * g * 0.5f, strich(f, 3.5f)); c.drawLine(x, y, x + sin(w * 12) * g * 0.34f, y - cos(w * 12) * g * 0.34f, strich(f, 2.5f)); c.drawCircle(x, y, 4f, fuellen(f)) }
    override fun malen(c: Canvas, t: Float) { c.drawColor(Rf.NACHT); kopf.malen(c, rand, oben + 8, ein(t, 0f))
        for ((i, q) in felder.withIndex()) { val e = ein(t, 0.15f + i * 0.18f, 0.8f); if (e <= 0) continue; val dy = (1 - e) * 70; val bis = if (q.o + q.hh >= unten - 1) h else q.o + q.hh; c.save(); c.clipRect(q.l, q.o, q.l + q.b, bis); c.drawRect(q.l, q.o + (1 - e) * q.hh, q.l + q.b, bis, fuellen(farben[q.k.art]))
            val ab = 0.45f + i * 0.18f; val a = ein(t, ab); q.was.malen(c, q.l + 14, q.o + 13 + dy, a); val yI = q.o + q.hh - 12 - q.info.hoehe; val yZ = yI - 3 - q.zahl.hoehe; q.zahl.malen(c, q.l + 14, yZ + dy, a); q.info.malen(c, q.l + 14, yI + dy, a)
            val yO = q.o + 13 + q.was.hoehe + 6; if (q.b > 200) { val g = min(80f, (q.hh - 30) / 2); figur(c, q, q.l + q.b - g - 18, q.o + 12 + g + 4, min(g, (yZ - q.o - 6) / 2).coerceAtLeast(26f), t) } else { val g = min(70f, (yZ - 4 - yO) / 2); if (g > 14) figur(c, q, q.l + q.b / 2, (yO + yZ - 4) / 2, g, t) }; c.restore() } }
}

// ------------------------------------------------------------------ 12 Sammlung: gestapelte Plattenrücken je Jahr
internal class SzSammlung(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Sammlung"; override val dauer = 9f
    private val jahre: List<Pair<String, Int>> = r.kaeufeJeJahr.let { l -> if (l.size <= 9) l.map { Pair("${it.first}", it.second) } else listOf(Pair("bis ’${l[l.size - 9].first % 100}", l.dropLast(8).sumOf { it.second })) + l.takeLast(8).map { Pair("${it.first}", it.second) } }.let { l -> if (l.size > 6) l.map { (a, b) -> Pair(if (a.length == 4) "’" + a.takeLast(2) else a, b) } else l }
    private val kopf = kopf("Deine Sammlung"); private val zahl = Zaehler(r.kaeufeGesamt.toLong(), 92f, voll, Rf.GOLD); private val wort = Satz("Alben gekauft statt gemietet", 25f, voll, Rf.SCHMAL, 1, Rf.KNOCHEN)
    private val neu = r.kaeufe.size; private val fuss = klein(listOfNotNull(if (neu > 0 && neu < r.kaeufeGesamt) "${viele(neu, "Album ist", "Alben sind")} neu dazugekommen." else null, if (r.nieGehoert > 0) "${viele(r.nieGehoert, "Album hast", "Alben hast")} du in Mukke noch nie angehört. Da wartet noch was." else null).joinToString(" ").ifEmpty { "Jede Platte hat Künstler und Label direkt unterstützt." }, max = 3)
    override val sagt = "Deine Sammlung: ${viele(r.kaeufeGesamt, "Album", "Alben")}. " + jahre.joinToString(", ") { "${it.first}: ${it.second}" } + if (r.nieGehoert > 0) ". ${r.nieGehoert} noch nie in Mukke gehört." else ""
    private val yF = u - 4 - fuss.hoehe; private val yB = yF - 40; private val yZ = drunter; private val yW = yZ + zahl.hoehe + 8; private val yS = yW + wort.hoehe + 28; private val hoch = yB - yS; private val mx = jahre.maxOf { it.second }
    private val je = max(1, Math.ceil(mx / (hoch / 2.2)).toInt()); private val dick = min(if (mx <= 12) 24f else 11f, hoch / Math.ceil(mx / je.toDouble()).toFloat()); private val br = min(64f, voll / jahre.size)
    private val farben = intArrayOf(Rf.GOLD, Rf.GLUT, Rf.KNOCHEN, 0xFF8E1F25.toInt(), Rf.BERNSTEIN, Rf.KUPFER, 0xFFD9C08A.toInt(), 0xFF5E3A22.toInt()); private val buch = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Rf.KLAR; textSize = 13f }
    private val boden = verlauf(0f, h, 0xFF120E09.toInt(), 0xFF2A1A0E.toInt()); private val x0 = (RB - br * jahre.size) / 2; private val anzahl = jahre.map { "${it.second}" }
    override fun malen(c: Canvas, t: Float) { grund(c, boden); kopf.malen(c, rand, oben + 8, ein(t, 0f)); zahl.malen(c, rand - 4, yZ, ein(t, 0.4f, 2.6f)); wort.malen(c, rand, yW, ein(t, 0.8f))
        for ((i, x) in jahre.withIndex()) { val n = Math.ceil(x.second / je.toDouble()).toInt(); val l = x0 + i * br + 3; val b = br - 6
            for (k in 0 until n) { val ab = 0.5f + i * 0.12f + k * (2.2f / max(24, n)); val e = ((t - ab) / 0.4f).coerceIn(0f, 1f); if (e <= 0) break; val y = yB - (k + 1) * dick - (1 - e * e) * 120; val w = ((k * 73 + i * 151 + 11) * 7919 ushr 5) and 7; val vs = (Math.floorMod(k * 13 + i * 7, 5) - 2) * 0.8f; c.drawRect(l + vs, y, l + b + vs, y + dick - (if (dick > 4) 1f else 0.5f), fuellen(deck(farben[w], e))); if (dick > 5) c.drawRect(l + vs + 4, y + dick * 0.36f, l + vs + 4 + b * (0.25f + w * 0.05f), y + dick * 0.52f, fuellen(0x50000000)) }
            val fertig = ein(t, 0.5f + i * 0.12f + 2.3f, 0.5f); buch.color = deck(Rf.KNOCHEN, fertig); c.drawText(anzahl[i], l + b / 2, yB - n * dick - 8, buch); buch.color = deck(Rf.KNOCHEN, 0.7f); buch.textSize = if (x.first.length > 4) 11f else 13f; c.drawText(x.first, l + b / 2, yB + 20, buch); buch.textSize = 13f }
        c.drawRect(0f, yB, RB, yB + 3, fuellen(Rf.KUPFER)); fuss.malen(c, rand, yF, ein(t, 3f)) }
}

// ------------------------------------------------------------------ 13 Streaming gegen Kaufen: zwei Münzen, flächentreu
internal class SzMuenzen(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Streaming gegen Kaufen"; override val dauer = 12f; override val hell = true
    private val zeit = r.kaeufe.isNotEmpty(); private val kauf = if (zeit) r.kaeufe.size else r.kaeufeGesamt; private val a = Rueckblick.streamGeld(r.streams); private val b = Rueckblick.kaufGeld(kauf, d.preis)
    private val kopf = kopf("Was beim Künstler ankommt", Rf.NACHT)
    private val tA = Satz(geld(a), 44f, 210f, Rf.BLOCK, 1, Rf.NACHT, eng = -0.03f); private val iA = klein("So viel gäbe es ungefähr, wenn du deine ${Rueckblick.zahl(r.streams.toLong())} gehörten Lieder gestreamt hättest.", Rf.NACHT, 3, voll, g = 14.5f)
    private val iB = klein(if (zeit) "So viel kam ungefähr an, weil du ${viele(kauf, "Album", "Alben")} gekauft hast." else "So viel kam ungefähr durch deine ganze Sammlung an: ${viele(kauf, "gekauftes Album", "gekaufte Alben")}.", Rf.NACHT, 3, voll, g = 14.5f, schrift = Rf.KLAR)
    private val fuss = Satz("Geschätzt: Streaming etwa 0,3 bis 0,5 US-Cent je Stream (Stand 2026), gerechnet mit 0,4. Bandcamp: im Schnitt 82 % an Künstler oder Label, laut Bandcamp. Beides, bevor Label oder Vertrieb ihren Teil nehmen. US-Cent und Cent vereinfacht gleichgesetzt.", 10.5f * min(1.1f, d.schrift), voll, Typeface.DEFAULT, 6, 0xCC2B1405.toInt(), abstand = 1.3f)
    override val sagt = "Was bei den Künstlern ankommt. Gestreamt gäbe es für ${r.streams} Lieder etwa ${geld(a)}. Durch ${viele(kauf, "gekauftes Album", "gekaufte Alben")} kamen etwa ${geld(b)} an. " + fuss.zeilen.joinToString(" ")
    private val yF = u - fuss.hoehe; private val yB = yF - 14 - iB.hoehe; private val yA = drunter + 2; private val yI = yA + tA.hoehe + 2; private val yM = yI + iA.hoehe + 12
    private val gross = max(a, b); private val rG = min(150f, (yB - 12 - yM) / 2); private val rB = max(3f, (rG * sqrt(b / gross)).toFloat()); private val rA = max(1.5f, (rG * sqrt(a / gross)).toFloat()); private val my = (yB - 6 + yM) / 2
    // die kleine Münze liegt neben ihrem Betrag, die große in der Mitte
    private val eng = rA > 34; private val ax = if (eng) RB - rand - min(rA, 60f) else RB - rand - rA - 4; private val tB = Satz(geld(b), 58f, max(70f, rB * 1.6f), Rf.BLOCK, 1, Rf.KNOCHEN, Paint.Align.CENTER, eng = -0.03f)
    private val boden = verlauf(0f, h, 0xFFF4B04A.toInt(), 0xFFE27A2C.toInt())
    private fun muenze(c: Canvas, x: Float, y: Float, q: Float, grund: Int, rille: Int) { if (q < 0.5f) return; c.drawCircle(x + q * 0.03f + 2, y + q * 0.05f + 3, q, fuellen(0x33000000)); c.drawCircle(x, y, q, fuellen(grund)); if (q < 12) return; c.drawCircle(x, y, q * 0.88f, strich(rille, max(0.8f, q * 0.012f)))
        val n = 72; val s = strich(rille, max(0.8f, q * 0.016f)); for (i in 0 until n) { val w = i * 2 * PI.toFloat() / n; c.drawLine(x + cos(w) * q * 0.925f, y + sin(w) * q * 0.925f, x + cos(w) * q * 0.975f, y + sin(w) * q * 0.975f, s) } }
    override fun malen(c: Canvas, t: Float) { grund(c, boden); kopf.malen(c, rand, oben + 8, ein(t, 0f)); tA.steigen(c, rand - 2, yA, t, 0.4f); iA.malen(c, rand, yI, ein(t, 0.7f))
        val fa = fall(t, 0.5f); val fb = fall(t, 2.2f)
        if (t > 2.2f) { muenze(c, if (eng) RB * 0.34f else RB / 2, my - (1 - fb) * h, rB, 0xFF1B130B.toInt(), 0xFFD2AE5C.toInt()); tB.malen(c, if (eng) RB * 0.34f else RB / 2, my - tB.gross * 0.56f, ein(t, 3f, 0.5f)); iB.malen(c, rand, yB, ein(t, 3.1f)) }
        if (t > 0.5f) muenze(c, if (eng) RB * 0.78f else rand + tA.weite + 16 + rA, (if (eng) my + rB - rA else yA + tA.gross * 0.58f) - (1 - fa) * h * 0.5f, rA, 0xFF8A3A16.toInt(), 0xFFF1E7D3.toInt())
        fuss.malen(c, rand, yF, ein(t, 1.2f)) }
    /** Fällt und springt noch zweimal kurz auf. */
    private fun fall(t: Float, ab: Float): Float { var x = ((t - ab) / 1.1f).coerceIn(0f, 1f); return if (x < 0.3636f) 7.5625f * x * x else if (x < 0.7272f) { x -= 0.5454f; 1 - (1 - (7.5625f * x * x + 0.75f)) * 0.35f } else if (x < 0.909f) { x -= 0.818f; 1 - (1 - (7.5625f * x * x + 0.9375f)) * 0.35f } else 1f }
}

// ------------------------------------------------------------------ 14 Ein Album in Streams: genau so viele Punkte
internal class SzPunkte(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Ein Album in Streams"; override val dauer = 10f
    private val n = Rueckblick.streamsJeKauf(d.preis); private val kopf = kopf("Ein Album für ${d.preis} €")
    private val zahl = Zaehler(n.toLong(), 82f, voll - 4, Rf.GLUT); private val wort = Satz("Streams bringen gleich viel", 25f, voll, Rf.SCHMAL, 1, Rf.KNOCHEN)
    private val oft = Math.round(n / 10f); private val satz = klein("Ein Album mit zehn Liedern müsstest du dafür ${mal(oft)} ganz durchhören. Jeder Punkt hier ist ein Stream.", max = 3)
    private val fuss = Satz("Songs unter 1.000 Streams im Jahr bekommen bei Spotify seit 2024 nichts. Geschätzt: 0,4 US-Cent je Stream (etwa 0,3 bis 0,5; Stand 2026); Bandcamp: im Schnitt 82 % an Künstler oder Label, laut Bandcamp. Beides, bevor Label oder Vertrieb ihren Teil nehmen. US-Cent und Cent vereinfacht gleichgesetzt.", 10.5f * min(1.1f, d.schrift), voll, Typeface.DEFAULT, 7, 0xB3F1E7D3.toInt())
    override val sagt = "Ein Album für ${d.preis} Euro bringt etwa so viel wie ${Rueckblick.zahl(n.toLong())} Streams. " + satz.zeilen.joinToString(" ") + " " + fuss.zeilen.joinToString(" ")
    private val yZ = drunter; private val yW = yZ + zahl.hoehe + 7; private val yA = yW + wort.hoehe + 14; private val yF = u - fuss.hoehe; private val yS = yF - 10 - satz.hoehe; private val yE = yS - 14
    private val sp: Int; private val zelle: Float; private val orte: FloatArray
    init { var s = sqrt((voll + 8) * (yE - yA) / n); var k = ((voll + 8) / s).toInt(); while (Math.ceil(n / k.toDouble()) * ((voll + 8) / k) > yE - yA) k++; sp = k; s = (voll + 8) / k; zelle = s; orte = FloatArray(n * 2) { i -> val j = i / 2; if (i % 2 == 0) rand - 4 + (j % k + 0.5f) * s else yA + (j / k + 0.5f) * s } }
    private val boden = verlauf(0f, h, 0xFF0B0A08.toInt(), 0xFF1D0F0A.toInt())
    override fun malen(c: Canvas, t: Float) { grund(c, boden); kopf.malen(c, rand, oben + 8, ein(t, 0f)); val x = ((t - 0.5f) / 4f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }; val m = (n * x).toInt(); zahl.malen(c, rand - 3, yZ, x); wort.malen(c, rand, yW, ein(t, 0.8f))
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = zelle * 0.62f; p.color = 0xFFEBDCC0.toInt(); c.drawPoints(orte, 0, m * 2, p)
        val kopfN = min(m, sp); if (x < 1f && m > 0) { p.color = Rf.GLUT; p.strokeWidth = zelle * 0.9f; c.drawPoints(orte, (m - kopfN) * 2, kopfN * 2, p) }
        else if (x >= 1f) { val welle = ((t - 4.5f) * 0.35f % 1.4f) * (n / sp + 6); p.color = Rf.BERNSTEIN; for (k in 0..2) { val z = (welle - k * 2).toInt(); if (z >= 0 && (z + 1) * sp <= n) { p.strokeWidth = zelle * (0.86f - k * 0.08f); c.drawPoints(orte, z * sp * 2, sp * 2, p) } } }
        satz.malen(c, rand, yS, ein(t, 3.6f)); fuss.malen(c, rand, yF, ein(t, 1.5f)) }
}

// ------------------------------------------------------------------ 15 Verlauf: Dünen im Abendlicht
internal class SzDuenen(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    companion object {
        /** Hörzeit je Monat; reicht der Zeitraum dafür nicht, je Woche. Dazu die Beschriftung. */
        fun kurve(d: RbDaten): Pair<List<Int>, List<String>> { val r = d.r; val a = r.monate.indexOfFirst { it > 0 }; val b = r.monate.indexOfLast { it > 0 }
            if (r.bis - r.von > 200 * 86400L && r.monate.count { it > 0 } >= 3) return Pair((a..b).map { r.monate[it] }, (a..b).map { Rf.MONATE[it].take(3) })
            if (r.tage.isEmpty()) return Pair(emptyList(), emptyList()); val e = r.tage.keys.last(); val s = r.tage.keys.first(); val w = min(9, ((e - s) / 7).toInt() + 1); val v = IntArray(w); for ((t, x) in r.tage) { val i = w - 1 - ((e - t) / 7).toInt(); if (i >= 0) v[i] += x }
            return Pair(v.toList(), (0 until w).map { val l = LocalDate.ofEpochDay(e - (w - 1 - it) * 7L - 6); "${l.dayOfMonth}.${l.monthValue}." }) }
    }
    override val name = "Verlauf"; private val k = kurve(d); private val v = k.first; private val n = v.size; private val monate = k.second[0].last() != '.'; private val hoch = v.indices.maxByOrNull { v[it] } ?: 0; private val mx = max(1, v.max())
    private val alt = r.davorSek; private val vergleich = alt >= 3600 && r.sek >= 3600; private val proz = Math.round((r.sek - alt) * 100.0 / max(1, alt)).toInt(); private val wovor = if (r.titel.toIntOrNull() != null) "gegenüber ${r.titel.toInt() - 1}" else "gegenüber der Zeit davor"
    private val kopf = kopf(if (vergleich) "Damals und jetzt" else "Auf und ab"); private val spitze = if (monate) Rf.MONATE.first { it.startsWith(k.second[hoch]) } else ""
    private val gross = Satz(if (!vergleich) (if (monate) spitze else Rueckblick.dauer(mx)) else if (proz >= 200) "${"%.1f".format(java.util.Locale.GERMAN, r.sek / alt.toDouble()).removeSuffix(",0")}× so viel" else if (abs(proz) < 5) "Gleich viel" else "${if (proz > 0) "+" else "−"}${abs(proz)} %", 78f, voll + 6, Rf.BLOCK, 1, Rf.KNOCHEN, eng = -0.04f)
    private val unter = klein((if (vergleich) (if (proz >= 200) "Musik wie in der Zeit davor. " else if (abs(proz) < 5) "Musik wie in der Zeit davor. " else "Musik $wovor. ") else "") + if (monate) (if (vergleich) "Dein stärkster Monat war der $spitze" else "war dein stärkster Monat") + " mit ${Rueckblick.dauer(mx)}." else (if (vergleich) "Deine stärkste Woche hatte ${Rueckblick.dauer(mx)}." else "in deiner stärksten Woche, ab dem ${k.second[hoch]}"), g = 17f, schrift = Rf.KLAR, max = 3)
    override val sagt = "${kopf.zeilen.joinToString(" ")}: ${gross.zeilen.joinToString(" ")} ${unter.zeilen.joinToString(" ")}"
    private val yG = drunter; private val yU = yG + gross.hoehe - 4; private val yT = yU + unter.hoehe + 96; private val yB = u - 34; private val hub = yB - yT
    private val himmel = verlauf(0f, yB, 0xFF3D0C16.toInt(), 0xFFA32B1C.toInt(), 0xFFEB7A2B.toInt(), 0xFFF9BE5C.toInt())
    private fun xx(i: Float) = if (n == 1) RB / 2 else rand + 8 + i * (voll - 16) / (n - 1)
    /** Der Kamm, weich von Monat zu Monat. */
    private val duene = Path().apply { fun y(i: Int) = yB - hub * (0.1f + 0.9f * v[i.coerceIn(0, n - 1)] / mx)
        moveTo(-10f, h + 9); lineTo(-10f, y(0) + 12); lineTo(xx(0f), y(0)); for (i in 0 until n - 1) for (j in 1..12) { val q = j / 12f; val g = q * q * (3 - 2 * q); lineTo(xx(i + q), y(i) + (y(i + 1) - y(i)) * g) }; lineTo(RB + 10, y(n - 1) + 12); lineTo(RB + 10, h + 9); close() }
    private val fern = Array(2) { q -> Path().apply { moveTo(-60f, h); var x = -60f; while (x <= RB + 60) { lineTo(x, yB - hub * (0.42f - q * 0.16f) - sin(x * (0.011f + q * 0.005f) + q * 2.1f) * hub * 0.13f); x += 10 }; lineTo(RB + 60, h); close() } }
    // Himmel und Dünen einmal gemalt, dann nur noch geschoben. Der Verlauf direkt unter den Dünen gezeichnet reißt den Grafiktreiber
    // des Emulators mit (jeder Teil für sich geht) – darum auch der Himmel als fertiges Bild.
    private val himmelBild = android.graphics.Bitmap.createBitmap(64, (h * 1.8f).toInt(), android.graphics.Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.scale(64 / RB, 1.8f); himmel.isDither = true; grund(c, himmel) }
    private val ganz = RectF(0f, 0f, RB, h)
    private val wo = RectF(-62f, 0f, RB + 62, h + 10); private val blatt = Paint(Paint.FILTER_BITMAP_FLAG)
    private val ebenen = Array(3) { q -> val m = 1.8f; android.graphics.Bitmap.createBitmap((wo.width() * m).toInt(), (wo.height() * m).toInt(), android.graphics.Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.scale(m, m); c.translate(62f, 0f); val x = Paint(Paint.ANTI_ALIAS_FLAG)
        if (q < 2) { x.color = if (q == 0) 0xFFB8441F.toInt() else 0xFF7A2418.toInt(); c.drawPath(fern[q], x) } else { x.shader = LinearGradient(0f, yT, 0f, yB, 0xFF3A1210.toInt(), 0xFF140807.toInt(), Shader.TileMode.CLAMP); c.drawPath(duene, x) } } }
    private val buch = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Rf.KLAR; textSize = min(13f, voll / n * 0.44f).coerceAtLeast(9f) }
    override fun malen(c: Canvas, t: Float) { c.drawBitmap(himmelBild, null, ganz, blatt); val e = ein(t, 0.4f, 2f); val sx = xx(hoch.toFloat()); val sy = yT - 2 + (1 - e) * hub
        c.drawCircle(sx, sy, 58f, fuellen(0x30FFF0C8)); c.drawCircle(sx, sy, 38f, fuellen(0xFFFFEBC0.toInt()))
        for (q in 0..1) { c.save(); c.translate(sin(t * 0.25f + q) * 14, (1 - ein(t, 0.1f + q * 0.15f, 1.4f)) * 160); c.drawBitmap(ebenen[q], null, wo, blatt); c.restore() }
        c.save(); c.translate(0f, (1 - e) * (h - yT)); c.drawBitmap(ebenen[2], null, wo, blatt); c.restore()
        kopf.malen(c, rand, oben + 8, ein(t, 0f)); gross.steigen(c, rand - 4, yG, t, 0.6f); unter.malen(c, rand, yU, ein(t, 1.1f))
        val jede = if (n <= 12) 1 else 2; for (i in 0 until n step jede) { buch.color = deck(if (i == hoch) Rf.BERNSTEIN else Rf.KNOCHEN, 0.9f * ein(t, 1.4f + i * 0.05f)); c.drawText(k.second[i], xx(i.toFloat()), yB + 24, buch) } }
}

// ------------------------------------------------------------------ 16 Hörtyp als Sammelkarte
internal class SzTyp(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Hörtyp"; override val dauer = 9f
    private val typ = r.typ; private val kopf = kopf("Dein Hörtyp"); override val sagt = "Dein Hörtyp: ${typ.first}. ${typ.second}"
    private val kb = min(304f, (u - drunter - 10) / 1.54f); private val kh = kb * 1.5f; private val my = (drunter + u) / 2
    private val s = kb / 272f; private val innen = 236f; private val bildH = 178f
    private val titel = Satz(typ.first, 35f, innen, Rf.SCHMAL, 2, Rf.NACHT, abstand = 0.98f, eng = -0.01f); private val warum = Satz(typ.second, 14f, innen, Typeface.DEFAULT, 3, 0xFF3A2A18.toInt(), abstand = 1.25f)
    private val werte = listOfNotNull(Pair(Rueckblick.zahl(Math.round(r.stundenZahl).toLong()), if (Math.round(r.stundenZahl) == 1) "Stunde" else "Stunden"), Pair("${r.kuenstlerZahl}", "Künstler"), if (r.bpm > 0) Pair("${Math.round(r.bpm)}", "BPM") else Pair("${r.albenZahl}", if (r.albenZahl == 1) "Album" else "Alben")).map { (a, b) -> Pair(Satz(a, 23f, 72f, Rf.BLOCK, 1, Rf.NACHT, Paint.Align.CENTER, eng = -0.02f), Satz(b, 12f, 72f, Rf.KLAR, 1, 0xFF6B4A18.toInt(), Paint.Align.CENTER)) }
    private val art = when { typ.first.startsWith("Mitternacht") -> 0; typ.first.startsWith("Morgen") -> 1; typ.first.startsWith("Abend") -> 2; else -> 3 }; private val was = typ.first.substringAfter('-')
    private val nr = Satz(r.titel, 13f, 120f, Rf.KLAR, 1, 0xFF6B4A18.toInt())
    private val himmel = Paint().apply { shader = LinearGradient(0f, 0f, 0f, bildH, when (art) { 0 -> intArrayOf(0xFF14090C.toInt(), 0xFF5A1420.toInt()); 1 -> intArrayOf(0xFFB8441F.toInt(), 0xFFFFD48A.toInt()); 2 -> intArrayOf(0xFF4A0F1A.toInt(), 0xFFF08A34.toInt()); else -> intArrayOf(0xFFE9862F.toInt(), 0xFFFFE0A0.toInt()) }, null, Shader.TileMode.CLAMP) }
    private val streif = Paint().apply { shader = LinearGradient(0f, 0f, 70f, 0f, intArrayOf(0x00FFFFFF, 0x50FFF6DC, 0x00FFFFFF), null, Shader.TileMode.CLAMP) }; private val strahl = Path(); private val fenster = Path().apply { addRoundRect(0f, 0f, innen, bildH, 10f, 10f, Path.Direction.CW) }; private val rahmen = Path().apply { addRoundRect(0f, 0f, 272f, 408f, 20f, 20f, Path.Direction.CW) }
    init { for (i in 0..11) { val a = i * PI.toFloat() / 6; strahl.moveTo(0f, 0f); strahl.lineTo(cos(a) * 700, sin(a) * 700); strahl.lineTo(cos(a + 0.26f) * 700, sin(a + 0.26f) * 700); strahl.close() } }
    private fun illu(c: Canvas, t: Float) { c.save(); c.clipPath(fenster); c.drawRect(0f, 0f, innen, bildH, himmel); val cx = innen / 2
        when (art) { 0 -> { for (i in 0..26) c.drawCircle(Math.floorMod(i * 97, 236).toFloat(), Math.floorMod(i * 53, 120).toFloat(), 0.8f + (i % 3) * 0.5f, fuellen(deck(Rf.KNOCHEN, 0.45f + 0.5f * abs(sin(t * 1.5f + i))))); c.drawCircle(178f, 46f, 26f, fuellen(0xFFFFEBC0.toInt())); c.drawCircle(189f, 39f, 23f, fuellen(0xFF240C11.toInt())) }
            1 -> { for (i in 0..8) { c.save(); c.rotate(-80f + i * 20f, cx, 150f); c.drawLine(cx, 60f - 6 * sin(t * 2 + i), cx, 38f, strich(0xB0FFF0C8.toInt(), 4f)); c.restore() }; c.drawCircle(cx, 150f, 68f, fuellen(0xFFFFF0C8.toInt())) }
            2 -> { c.drawCircle(cx, 104f, 66f, fuellen(0xFFFFC46B.toInt())); for (i in 0..5) c.drawRect(0f, 104f + i * 12, innen, 107f + i * 13f, fuellen(0xFFC9602C.toInt())) }
            else -> { c.drawCircle(cx, 66f, 40f, fuellen(0xFFFFF6DC.toInt())); for (i in 0..11) { c.save(); c.rotate(i * 30f + t * 8, cx, 66f); c.drawLine(cx, 14f, cx, 4f, strich(0xFFFFF6DC.toInt(), 4f)); c.restore() } } }
        // unten steht, was für ein Typ: eine schwarze Figur, die sich bewegt
        val f = 0xFF120B08.toInt(); when (was) {
            "Tänzer" -> for (i in 0..22) { val hh = 18 + 46 * abs(sin(t * 4 + i * 0.7f)) * (0.5f + 0.5f * sin(i * 1.3f)); c.drawRect(i * 10.4f + 1.5f, bildH - hh, i * 10.4f + 9f, bildH, fuellen(f)) }
            "Schweber" -> { c.drawPath(huegel(t), fuellen(f)); for (i in 0..4) c.drawCircle(30f + i * 45, 104f + sin(t * 1.1f + i * 1.4f) * 12, 7f + (i % 3) * 5f, strich(f, 3f)) }
            "Entdecker" -> { c.drawPath(huegel(0f), fuellen(f)); c.save(); c.translate(cx, 96f); c.rotate(24f + sin(t * 1.4f) * 12); c.drawCircle(0f, 0f, 38f, fuellen(f)); c.drawCircle(0f, 0f, 32f, strich(Rf.GOLD, 2f)); nadel.rewind(); nadel.moveTo(0f, -27f); nadel.lineTo(7f, 0f); nadel.lineTo(-7f, 0f); nadel.close(); c.drawPath(nadel, fuellen(Rf.GLUT)); c.rotate(180f); c.drawPath(nadel, fuellen(Rf.KNOCHEN)); c.restore() }
            "Marathoni" -> for (i in 0..4) c.drawLine(-10f, bildH - 8 - i * 14f + i * i, innen + 10, bildH - 26 - i * 14f + i * i * 1.5f, strich(f, 7f - i))
            "Treue" -> { c.drawPath(huegel(0f), fuellen(f)); c.save(); c.translate(cx, 88f); val m = 1 + 0.06f * sin(t * 5); c.scale(m, m); nadel.rewind(); nadel.moveTo(0f, 38f); nadel.cubicTo(-62f, -4f, -36f, -46f, 0f, -18f); nadel.cubicTo(36f, -46f, 62f, -4f, 0f, 38f); nadel.close(); c.drawPath(nadel, fuellen(f)); c.restore() }
            else -> { c.save(); c.translate(cx, bildH + 10); c.drawCircle(0f, 0f, 86f, fuellen(f)); for (i in 0..5) c.drawCircle(0f, 0f, 38f + i * 8, strich(0x40E9D7A5, 1f)); c.rotate(t * 40); c.drawCircle(0f, 0f, 27f, fuellen(Rf.GLUT)); c.drawLine(0f, -12f, 0f, -22f, strich(Rf.KNOCHEN, 3f)); c.restore() } }
        c.restore() }
    private val nadel = Path(); private val berg = Path(); private fun huegel(t: Float): Path { berg.rewind(); berg.moveTo(0f, bildH); var x = 0f; while (x <= innen) { berg.lineTo(x, 146f - sin(x * 0.021f + t * 0.3f) * 14 - sin(x * 0.05f) * 4); x += 8 }; berg.lineTo(innen, bildH); berg.close(); return berg }
    private val hinten = schein(RB / 2, my, h * 0.6f, 0xFF8E1F25.toInt(), 0xFF2A070C.toInt())
    override fun malen(c: Canvas, t: Float) { grund(c, hinten); c.save(); c.translate(RB / 2, my); c.rotate(t * 4); c.drawPath(strahl, fuellen(0x1EF0A63A)); c.restore(); kopf.malen(c, rand, oben + 8, ein(t, 0f))
        // die Karte dreht sich um ihre Hochachse herein und wiegt dann leicht hin und her
        val dreh = (1 - ein(t, 0.3f, 1.5f)) * 540; val w = cos(dreh * PI.toFloat() / 180); val vorn = w > 0; c.save(); c.translate(RB / 2, my + (1 - ein(t, 0.2f, 1f)) * h); c.rotate(sin(t * 1.1f) * 2.2f - 1.5f); c.scale(max(0.02f, abs(w)) * s, s); c.translate(-136f, -204f)
        c.drawRoundRect(5f, 10f, 281f, 420f, 20f, 20f, fuellen(0x66000000)); c.drawPath(rahmen, fuellen(if (vorn) 0xFFD9B45E.toInt() else 0xFF1B130B.toInt())); c.drawRoundRect(7f, 7f, 265f, 401f, 14f, 14f, if (vorn) fuellen(0xFFF3E6C8.toInt()) else strich(Rf.GOLD, 2f))
        if (vorn) { c.save(); c.translate(18f, 18f); illu(c, t); nr.malen(c, 0f, bildH + 9); titel.malen(c, -1f, bildH + 26); warum.malen(c, 0f, bildH + 30 + titel.hoehe); c.restore()
            c.drawRect(18f, 340f, 254f, 341.2f, fuellen(0x806B4A18.toInt())); for ((i, x) in werte.withIndex()) { x.first.malen(c, 57f + i * 79, 349f); x.second.malen(c, 57f + i * 79, 376f) }
            c.save(); c.clipPath(rahmen); c.translate(((t * 0.32f) % 1.6f) * 420 - 160, 0f); c.skew(-0.35f, 0f); c.drawRect(0f, 0f, 70f, 420f, streif); c.restore() }
        else { for (i in 1..6) c.drawCircle(136f, 204f, i * 17f, strich(0x90D2AE5C.toInt(), 1.5f)) }
        c.restore() }
}

// ------------------------------------------------------------------ Schluss: alles auf einem Plakat
internal class SzSchluss(d: RbDaten, h: Float, o: Float, u: Float) : Szene(d, h, o, u) {
    override val name = "Schluss"; override val hell = true; override val dauer = 6f
    private val jahr = r.titel.length == 4; private val titel = Satz(r.titel, if (jahr) 96f else 46f, 236f, Rf.BLOCK, 2, Rf.NACHT, abstand = 0.95f, eng = -0.05f)
    private val zahl = Zaehler(r.minuten.toLong(), 46f, 176f, Rf.GLUT); private val wort = klein(if (r.minuten == 1) "Minute Musik" else "Minuten Musik", Rf.NACHT, 1, 170f, g = 14f, schrift = Rf.KLAR)
    private val nK = max(0, min(5, r.topKuenstler.size)); private val nL = max(0, min(5, r.topLieder.size)); private val sp = (voll - 18) / 2
    private val k1 = klein("Künstler", Rf.GLUT, 1, sp, g = 14f, schrift = Rf.KLAR); private val k2 = klein("Lieder", Rf.GLUT, 1, sp, g = 14f, schrift = Rf.KLAR)
    private fun zeile(i: Int, s: String) = Satz("${i + 1}  $s", 15f * min(1.12f, d.schrift), sp, if (i == 0) Rf.KLAR else Typeface.DEFAULT, 1, Rf.NACHT, kleinst = 1f)
    private val a = r.topKuenstler.take(nK).mapIndexed { i, x -> zeile(i, x.name) }; private val b = r.topLieder.take(nL).mapIndexed { i, x -> zeile(i, x.name) }
    private val unten1 = listOfNotNull(if (r.sek >= 3600) r.typ.first else null, r.genres.firstOrNull()?.first?.let { "Am liebsten ${it.replaceFirstChar { c -> c.uppercase() }}" }, if (r.kaeufeGesamt > 0) "${viele(r.kaeufeGesamt, "Album", "Alben")} gekauft statt gemietet" else null).map { Satz(it, 19f, voll, Rf.SCHMAL, 1, Rf.NACHT) }
    override val sagt = "Dein Rückblick auf einen Blick: ${r.titel}, ${viele(r.minuten, "Minute", "Minuten")} Musik. Künstler: " + r.topKuenstler.take(5).joinToString(", ") { it.name } + ". Lieder: " + r.topLieder.take(5).joinToString(", ") { it.name } + "."
    private val zh = min(23f * min(1.12f, d.schrift), 26f); private val yU = u - 4 - unten1.size * 25; private val yL = yU - 14 - max(nK, nL) * zh - 24; private val yM = yL - 16 - max(56f, zahl.hoehe + wort.hoehe + 4); private val yT = o + 6
    // was zwischen Titel und Zahlen frei bleibt, füllen die Cover
    private val yC = yT + titel.hoehe + 6; private val frei = yM - 14 - yC; private val cover = d.alben.ifEmpty { d.wand }.take(4); private val papier = verlauf(0f, h, 0xFFF6EEDD.toInt(), 0xFFEBD9B4.toInt())
    override fun malen(c: Canvas, t: Float) { grund(c, papier); titel.steigen(c, rand - 5, yT, t, 0.1f)
        // viel Platz: ein großes Cover und drei daneben; wenig Platz: ein schmales Band
        if (frei >= 130 && cover.size >= 4) { val g = min(frei, 268f); val y = yC + (frei - g) * 0.4f; for (i in 0..3) { val e = ein(t, 0.3f + i * 0.12f); val l = if (i == 0) 0f else g + 3; val o = if (i == 0) y else y + (i - 1) * g / 3 + (if (i > 1) 1.5f else 0f); val b = if (i == 0) g else RB - g - 3; val hh = if (i == 0) g else g / 3 - 1.5f; val s = max(b, hh); c.save(); c.clipRect(l, o, l + b * e, o + hh); bild(c, cover[i], l + (b - s) / 2, o + (hh - s) / 2, s); c.restore() } }
        else if (frei > 40) { val n = cover.size; val b = RB / n; val hh = min(frei, if (n == 1) 300f else b); for (i in 0 until n) { val e = ein(t, 0.3f + i * 0.1f); c.save(); c.clipRect(i * b, yC, (i + 1) * b + 0.5f, yC + hh * e); bild(c, cover[i], i * b, yC + (hh - max(b, hh)) / 2, max(b, hh)); c.restore() } }
        zahl.malen(c, rand - 2, yM, ein(t, 0.6f, 1.4f)); wort.malen(c, rand, yM + zahl.hoehe + 3, ein(t, 0.9f))
        if (nK > 0) k1.malen(c, rand, yL, ein(t, 1f)); if (nL > 0) k2.malen(c, rand + sp + 18, yL, ein(t, 1f))
        for (i in a.indices) a[i].malen(c, rand, yL + 22 + i * zh, ein(t, 1.1f + i * 0.08f)); for (i in b.indices) b[i].malen(c, rand + sp + 18, yL + 22 + i * zh, ein(t, 1.2f + i * 0.08f))
        if (unten1.isNotEmpty()) c.drawRect(rand, yU - 9, rand + voll * ein(t, 1.3f, 1f), yU - 7.5f, fuellen(Rf.NACHT)); for ((i, x) in unten1.withIndex()) x.malen(c, rand, yU + i * 25, ein(t, 1.6f + i * 0.12f)) }
}
