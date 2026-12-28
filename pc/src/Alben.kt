package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.awt.*
import java.awt.event.*
import java.awt.geom.*
import javax.swing.*
import javax.swing.Box

/** Eine Zeile, die sich seitlich schieben lässt (Mausrad, Ziehen), statt die Seite nach unten zu verlängern. An den Rändern läuft sie weich aus. */
class SeitenRolle(private val inhalt: JComponent) : JComponent() { private var x0 = 0; private var ziel = 0; private val t = Timer(12) { e -> val d = ziel - x0; x0 += if (Math.abs(d) < 3) d else (d * 0.28).toInt().let { if (it == 0) Integer.signum(d) else it }; if (x0 == ziel) (e.source as Timer).stop(); doLayout(); repaint() }
    init { add(inhalt); addMouseWheelListener { e -> val weit = inhalt.preferredSize.width - width; if (weit > 0) schieben((e.preciseWheelRotation * 110).toInt()) else parent?.dispatchEvent(SwingUtilities.convertMouseEvent(this, e, parent)) } }
    fun schieben(d: Int) { ziel = (ziel + d).coerceIn(0, maxOf(0, inhalt.preferredSize.width - width)); t.start() }
    override fun doLayout() { val w = inhalt.preferredSize.width; val max = maxOf(0, w - width); if (x0 > max) { x0 = max; ziel = max }; inhalt.setBounds(-x0, 0, maxOf(w, width), height) }
    override fun getPreferredSize() = Dimension(200, inhalt.preferredSize.height); override fun getMinimumSize() = Dimension(60, preferredSize.height); override fun getMaximumSize() = Dimension(Int.MAX_VALUE, preferredSize.height)
    override fun paintChildren(g: Graphics) { super.paintChildren(g); val g2 = g.fein(); val z = C.durch(C.GRUND, 0); if (x0 > 0) { g2.paint = GradientPaint(0f, 0f, C.GRUND, 36f, 0f, z); g2.fillRect(0, 0, 36, height) }; if (x0 < inhalt.preferredSize.width - width) { g2.paint = GradientPaint(width - 36f, 0f, z, width.toFloat(), 0f, C.GRUND); g2.fillRect(width - 36, 0, 36, height) }; g2.dispose() } }

/** Rechts am Rand: A bis Z. Klick oder Ziehen springt; Buchstaben ohne Eintrag sind blass. */
class Buchstaben(private val namen: () -> List<String>, private val springe: (Int) -> Unit) : JComponent() { private var da: Map<Char, Int> = emptyMap(); private var von: List<String>? = null; private var auf = -1
    init { preferredSize = Dimension(24, 100); cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR); toolTipText = "Zum Buchstaben springen"; val m = object : MouseAdapter() { private fun hin(e: MouseEvent) { val i = (e.y * ALLE.length / maxOf(1, height)).coerceIn(ALLE.indices); auf = i; repaint(); val z = (i until ALLE.length).firstNotNullOfOrNull { da[ALLE[it]] } ?: da.values.maxOrNull() ?: return; springe(z) }; override fun mousePressed(e: MouseEvent) = hin(e); override fun mouseDragged(e: MouseEvent) = hin(e); override fun mouseReleased(e: MouseEvent) { auf = -1; repaint() } }; addMouseListener(m); addMouseMotionListener(m) }
    fun neu() { val n = namen(); if (n === von) return; von = n; val h = HashMap<Char, Int>(); n.forEachIndexed { i, s -> h.putIfAbsent(anfang(s), i) }; da = h; isVisible = n.size > 30; repaint() }
    override fun paintComponent(g0: Graphics) { val g = g0.fein(); val h = height / ALLE.length.toDouble(); if (h < 7) { g.dispose(); return }; g.font = Schrift.mittel(if (h < 13) 9 else 11); for ((i, c) in ALLE.withIndex()) { g.color = if (i == auf) C.GOLD else if (c in da) C.MATT else C.LINIE; val s = "$c"; g.drawString(s, (width - g.fontMetrics.stringWidth(s)) / 2, ((i + 0.5) * h + g.font.size * 0.36).toInt()) }; g.dispose() }
    companion object { const val ALLE = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ"; fun anfang(s: String): Char { val c = java.text.Normalizer.normalize(s.trim().take(1), java.text.Normalizer.Form.NFD).uppercase().firstOrNull() ?: '#'; return if (c in 'A'..'Z') c else '#' } } }

/** Was über Alben gesucht und gefiltert werden kann. Gerechnet wird im Hintergrund und nur, wenn sich etwas geändert hat. */
class AlbumAngaben(val stile: Map<String, Set<String>>, val worte: Map<String, List<String>>) {
    /** Knöpfe mit Anzahl: erst die eigenen Genres wie am Handy, dann häufige Schlagworte (Datei, Bandcamp). */
    val knoepfe: List<Pair<String, Int>> = run { val s = stile.values.flatten().groupingBy { it }.eachCount(); val eigene = Stile.ALLE.map { it.name }.filter { it != "Flow" && it in s }.sortedByDescending { s[it] }; val schon = eigene.map { Stile.marke(it).trim() }.toSet()
        val roh = worte.values.flatMap { l -> l.map { Stile.marke(it).trim() }.filter { it.isNotEmpty() && it !in schon }.distinct() }.groupingBy { it }.eachCount().entries.filter { it.value >= 2 || worte.size < 60 }.sortedByDescending { it.value }.take(40).map { it.key.replaceFirstChar(Char::uppercase) to it.value }; eigene.map { it to s[it]!! } + roh }
    fun hat(album: String, knopf: String): Boolean = stile[album]?.contains(knopf) == true || Stile.marke(knopf).trim().let { k -> worte[album]?.any { Stile.marke(it).trim() == k } == true }
    fun text(album: String) = (stile[album] ?: emptySet()).joinToString(" ") + " " + (worte[album] ?: emptyList()).joinToString(" ")
    companion object { val LEER = AlbumAngaben(emptyMap(), emptyMap()); @Volatile var jetzt = LEER; private set; private var fuer: Any? = null; private var laeuft = false
        fun auffrischen(dann: () -> Unit) { val a = Bib.alben; if (fuer === a || laeuft) return; laeuft = true; Ort.im { val n = try { Bib.albumAngaben(a) } finally { laeuft = false }; Ort.oben { fuer = a; jetzt = n; dann() } } } } }

private enum class Folge(val text: String) { KUENSTLER("Künstler"), NAME("Album"), NEU("Neu dazugekommen"), JAHR("Jahr"), GEHOERT("Zuletzt gehört"), LANGE("Lange nicht gehört") }

/** Alben: oben suchen (auch nach Genre), darunter die Genres in einer Zeile, rechts A bis Z. */
internal fun Fenster.albenSeite(): Fenster.Seite { val r = Raster(this); val i = info(); val f = feld("Album, Künstler, Genre oder Jahr").apply { preferredSize = Dimension(270, 40); maximumSize = preferredSize }; val gewaehlt = LinkedHashSet<String>(); val z = zeile(luecke = 0); var gebaut: Any? = null; var folge = Folge.entries.firstOrNull { it.name == Einst.text("albenFolge") } ?: Folge.KUENSTLER; lateinit var zeigen: () -> Unit; val kn = LinkedHashMap<String, Knopf>(); var namen = emptyList<String>(); var gebautVon: Any? = null
    val az = Buchstaben({ namen }) { r.springe(it) }
    val ordnen = Knopf("Nach ${folge.text}") { }; ordnen.addActionListener { menue(*Folge.entries.map { o -> o.text to { folge = o; Einst.setzen("albenFolge", o.name); ordnen.text = "Nach ${o.text}"; ordnen.revalidate(); zeigen() } }.toTypedArray()).show(ordnen, 0, ordnen.height) }
    val groesse = Schieber(110, 300, Einst.zahl("kachel", 178), 178) { Einst.setzen("kachel", it); r.groesse = it }.apply { preferredSize = Dimension(90, 28); toolTipText = "Größe der Cover (doppelt klicken = Grundwert)" }
    val mischen = Knopf("Mischen", true, "i_zufall") { val l = r.alben.flatMap { Bib.titelVon(it) }; if (l.isEmpty()) hinweis("Hier ist nichts zum Abspielen") else Spieler.spiele(l, 0, true) }.apply { toolTipText = "Alles, was gerade zu sehen ist, gemischt spielen" }
    fun tasten() { val a = AlbumAngaben.jetzt; if (gebaut === a) return; gebaut = a; z.removeAll(); kn.clear(); gewaehlt.retainAll(a.knoepfe.map { it.first }.toSet())
        for ((n, zahl) in listOf("Alle" to 0) + a.knoepfe) { val b = Knopf(if (zahl > 0) "$n  $zahl" else n) { }; b.an = if (zahl == 0) gewaehlt.isEmpty() else n in gewaehlt; b.toolTipText = if (zahl == 0) null else "Mit Strg mehrere wählen"; b.addMouseListener(object : MouseAdapter() { override fun mousePressed(e: MouseEvent) { b.putClientProperty("dazu", e.isControlDown) } })
            b.addActionListener { val dazu = b.getClientProperty("dazu") == true; if (zahl == 0) gewaehlt.clear() else if (dazu) { if (!gewaehlt.remove(n)) gewaehlt += n } else { val war = gewaehlt.size == 1 && n in gewaehlt; gewaehlt.clear(); if (!war) gewaehlt += n }; for ((k, x) in kn) x.an = if (k == "Alle") gewaehlt.isEmpty() else k in gewaehlt; zeigen() }; kn[n] = b; z.add(b); z.add(Box.createHorizontalStrut(7)) }; z.revalidate(); z.repaint() }
    var letzte = ""
    zeigen = { val a = AlbumAngaben.jetzt; val q = Suche(f.text); var l = Bib.alben; if (gewaehlt.isNotEmpty()) l = l.filter { p -> gewaehlt.any { a.hat(p.haupt.schluessel, it) } }; if (!q.leer) l = l.filter { q.passt(it.haupt.name, it.haupt.kuenstler, a.text(it.haupt.schluessel), "${it.haupt.jahr}") }
        l = when (folge) { Folge.KUENSTLER -> l; Folge.NAME -> l.sortedBy { it.haupt.name.lowercase() }; Folge.NEU -> l.sortedByDescending { it.hinzu }; Folge.JAHR -> l.sortedByDescending { it.haupt.jahr }; else -> { val w = HashMap<String, Int>(); Bib.zuletzt(5000).forEachIndexed { x, t -> w.putIfAbsent(t.albumId, x) }; val stelle = { p: Platte -> p.alle.mapNotNull { w[it.id] }.minOrNull() ?: Int.MAX_VALUE }; if (folge == Folge.GEHOERT) l.sortedBy(stelle) else l.sortedByDescending(stelle) } }
        val neu = "$gewaehlt|${f.text}|$folge"; r.setzen(l); if (neu != letzte) { if (letzte.isNotEmpty()) r.springe(0); letzte = neu }; if (gebautVon !== l) { gebautVon = l; namen = if (folge == Folge.KUENSTLER) l.map { it.haupt.kuenstler } else if (folge == Folge.NAME) l.map { it.haupt.name } else emptyList(); az.neu() }
        i.text = if (Bib.alben.isEmpty()) (if (Bib.laeuft.isEmpty()) "Noch keine Musik. Einen Ordner fügst du in den Einstellungen hinzu." else Bib.laeuft) else if (l.isEmpty()) "Nichts gefunden" else if (l.size == Bib.alben.size) albenZahl(l.size) else "${l.size} von ${albenZahl(Bib.alben.size)}" }
    val tipp = Timer(140) { zeigen() }.apply { isRepeats = false }; f.document.addDocumentListener(object : javax.swing.event.DocumentListener { override fun insertUpdate(e: javax.swing.event.DocumentEvent) = tipp.restart(); override fun removeUpdate(e: javax.swing.event.DocumentEvent) = tipp.restart(); override fun changedUpdate(e: javax.swing.event.DocumentEvent) { } })
    val oben = JPanel(BorderLayout(0, 12)).apply { isOpaque = false; border = BorderFactory.createEmptyBorder(18, 26, 12, 26); add(JPanel(BorderLayout(16, 0)).apply { isOpaque = false; add(spalte(text("Alben", Schrift.leicht(28), C.HELL), i, luecke = 2), BorderLayout.WEST); add(zeile(Box.createHorizontalGlue(), f, ordnen, groesse, mischen, luecke = 8), BorderLayout.CENTER) }, BorderLayout.NORTH); add(SeitenRolle(z), BorderLayout.CENTER) }
    val v = Flaeche().apply { layout = BorderLayout(); add(oben, BorderLayout.NORTH); add(Rollen(r), BorderLayout.CENTER); add(az.apply { border = null }, BorderLayout.EAST) }; v.putClientProperty("suchen", f)
    v.putClientProperty("genre", { n: String -> gewaehlt.clear(); if (n.isNotEmpty()) gewaehlt += n; for ((k, x) in kn) x.an = if (k == "Alle") gewaehlt.isEmpty() else k in gewaehlt; zeigen(); r.alben.size })
    return Seite("Alben", v) { tasten(); zeigen(); AlbumAngaben.auffrischen { tasten(); zeigen() } } }
