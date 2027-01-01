package de.gansklebrig.mukke.pc

import java.awt.*
import java.awt.event.*
import java.awt.geom.*
import javax.swing.*
import javax.swing.Box

object Schrift { private val name = GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet().let { d -> listOf("Segoe UI", "Inter", "Noto Sans", "DejaVu Sans").firstOrNull { it in d } ?: Font.SANS_SERIF }
    private val leichtName = if (name == "Segoe UI") "Segoe UI Light" else name; private val mittelName = if (name == "Segoe UI") "Segoe UI Semibold" else name
    fun n(g: Int) = Font(name, Font.PLAIN, g); fun leicht(g: Int) = Font(leichtName, Font.PLAIN, g); fun mittel(g: Int) = if (mittelName == name) Font(name, Font.BOLD, g) else Font(mittelName, Font.PLAIN, g) }
fun Graphics.fein(): Graphics2D = (create() as Graphics2D).apply { setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON); setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE); setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR); setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON) }
/** Bild in runder Form mit glatten Ecken (ein Zuschnitt über clip() hätte Treppen). */
fun Graphics2D.rund(b: java.awt.image.BufferedImage, x: Double, y: Double, k: Double, ecke: Double) { val alt = paint; paint = TexturePaint(b, Rectangle2D.Double(x, y, k, k)); fill(RoundRectangle2D.Double(x, y, k, k, ecke, ecke)); paint = alt }
fun Graphics2D.gekuerzt(s: String, x: Int, y: Int, breite: Int) { if (breite < 8) return; val f = fontMetrics; if (f.stringWidth(s) <= breite) { drawString(s, x, y); return }; var n = s.length; while (n > 0 && f.stringWidth(s.substring(0, n) + "…") > breite) n -= maxOf(1, n / 12); drawString(s.substring(0, maxOf(0, n)).trimEnd() + "…", x, y) }

/** Dieselben Zeichen wie in der Handy-App: liest deren Vektor-Dateien. */
object Zeichen {
    private class Weg(val p: Path2D, val strich: Float, val fuell: Boolean); private val da = HashMap<String, List<Weg>>()
    private fun laden(n: String): List<Weg> = da.getOrPut(n) { val t = Zeichen::class.java.getResource("/zeichen/$n.xml")?.readText() ?: return@getOrPut emptyList()
        Regex("<path [^>]*/>", RegexOption.DOT_MATCHES_ALL).findAll(t).map { m -> val a = { k: String -> Regex("android:$k=\"([^\"]*)\"").find(m.value)?.groupValues?.get(1) }; Weg(lesen(a("pathData")!!), if (a("strokeColor") != null) a("strokeWidth")?.toFloat() ?: 1f else 0f, a("fillColor").let { it != null && !it.startsWith("#00") }) }.toList() }
    fun malen(g: Graphics2D, n: String, x: Double, y: Double, gross: Double, f: Color) { val h = g.create() as Graphics2D; h.translate(x, y); h.scale(gross / 24, gross / 24); h.color = f; for (w in laden(n)) { if (w.fuell) h.fill(w.p); if (w.strich > 0) { h.stroke = BasicStroke(w.strich, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); h.draw(w.p) } }; h.dispose() }
    fun lesen(d: String): Path2D { val p = Path2D.Double(); val t = Regex("[A-Za-z]|-?(?:\\d*\\.\\d+|\\d+\\.?)(?:e-?\\d+)?").findAll(d).map { it.value }.toList(); var i = 0; var b = ' '; var x = 0.0; var y = 0.0; var sx = 0.0; var sy = 0.0; var kx = 0.0; var ky = 0.0; var vor = ' '
        fun z() = t[i++].toDouble()
        while (i < t.size) { if (t[i][0].isLetter()) b = t[i++][0]; val r = b.isLowerCase(); val ox = if (r) x else 0.0; val oy = if (r) y else 0.0
            when (b.uppercaseChar()) {
                'M' -> { x = ox + z(); y = oy + z(); p.moveTo(x, y); sx = x; sy = y; b = if (r) 'l' else 'L' }
                'L' -> { x = ox + z(); y = oy + z(); p.lineTo(x, y) }; 'H' -> { x = ox + z(); p.lineTo(x, y) }; 'V' -> { y = oy + z(); p.lineTo(x, y) }
                'C' -> { val a = ox + z(); val c = oy + z(); kx = ox + z(); ky = oy + z(); x = ox + z(); y = oy + z(); p.curveTo(a, c, kx, ky, x, y) }
                'S' -> { val a = if (vor in "CS") 2 * x - kx else x; val c = if (vor in "CS") 2 * y - ky else y; kx = ox + z(); ky = oy + z(); val nx = ox + z(); val ny = oy + z(); x = nx; y = ny; p.curveTo(a, c, kx, ky, x, y) }
                'Q' -> { val a = ox + z(); val c = oy + z(); x = ox + z(); y = oy + z(); p.quadTo(a, c, x, y) }
                'A' -> { val rx = z(); val ry = z(); val w = z(); val gr = z() != 0.0; val um = z() != 0.0; val nx = ox + z(); val ny = oy + z(); bogen(p, x, y, rx, ry, w, gr, um, nx, ny); x = nx; y = ny }
                'Z' -> { p.closePath(); x = sx; y = sy }
                else -> return p }; vor = b.uppercaseChar() }
        return p }
    private fun bogen(p: Path2D, x0: Double, y0: Double, rx0: Double, ry0: Double, w: Double, gr: Boolean, um: Boolean, x: Double, y: Double) { if (x0 == x && y0 == y) return; var rx = Math.abs(rx0); var ry = Math.abs(ry0); val f = Math.toRadians(w); val c = Math.cos(f); val s = Math.sin(f); val dx = (x0 - x) / 2; val dy = (y0 - y) / 2; val x1 = c * dx + s * dy; val y1 = -s * dx + c * dy
        val l = x1 * x1 / (rx * rx) + y1 * y1 / (ry * ry); if (l > 1) { rx *= Math.sqrt(l); ry *= Math.sqrt(l) }; val q = Math.sqrt(maxOf(0.0, (rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1) / (rx * rx * y1 * y1 + ry * ry * x1 * x1))) * (if (gr == um) -1 else 1); val cx = q * rx * y1 / ry; val cy = -q * ry * x1 / rx
        val a = Math.atan2((y1 - cy) / ry, (x1 - cx) / rx); var d = Math.atan2((-y1 - cy) / ry, (-x1 - cx) / rx) - a; if (um && d < 0) d += 2 * Math.PI; if (!um && d > 0) d -= 2 * Math.PI
        val arc = Arc2D.Double(-rx, -ry, 2 * rx, 2 * ry, -Math.toDegrees(a), -Math.toDegrees(d), Arc2D.OPEN); val at = AffineTransform.getTranslateInstance(c * cx - s * cy + (x0 + x) / 2, s * cx + c * cy + (y0 + y) / 2); at.rotate(f); p.append(at.createTransformedShape(arc), true) }
}

fun zeile(vararg k: Component, luecke: Int = 0) = JPanel().apply { layout = BoxLayout(this, BoxLayout.X_AXIS); isOpaque = false; for ((i, x) in k.withIndex()) { if (i > 0 && luecke > 0) add(Box.createHorizontalStrut(luecke)); add(x) } }
fun spalte(vararg k: JComponent, luecke: Int = 0) = JPanel().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS); isOpaque = false; for ((i, x) in k.withIndex()) { x.alignmentX = 0f; if (i > 0 && luecke > 0) add(Box.createVerticalStrut(luecke)); add(x) } }
/** Beschriftung mit derselben weichen Schrift wie alles selbst Gezeichnete. */
open class Schild(s: String) : JLabel(s) { override fun paintComponent(g: Graphics) { val h = g.fein(); super.paintComponent(h); h.dispose() }; override fun getPreferredSize(): Dimension = super.getPreferredSize().let { Dimension(it.width * 107 / 100 + 4, it.height) }; override fun getMaximumSize(): Dimension = if (isMaximumSizeSet) super.getMaximumSize() else preferredSize; override fun getMinimumSize(): Dimension = Dimension(20, preferredSize.height) }
fun text(s: String, f: Font = Schrift.n(14), c: Color = C.TEXT): JLabel = Schild(s).apply { font = f; foreground = c }
/** Mehrzeiliger Text, der sich der Breite anpasst. */
fun absatz(s: String, c: Color = C.MATT, breite: Int = 400) = Schild("<html><div style='width:${breite}px'>${s.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>")}</div></html>").apply { font = Schrift.n(13); foreground = c }

open class Flaeche(val hinten: () -> Color = { C.GRUND }) : JPanel() { init { isOpaque = true }; override fun paintComponent(g: Graphics) { g.color = hinten(); g.fillRect(0, 0, width, height) } }

/** Taste mit Zeichen; Tastatur und Vorlesen gehen mit. */
class Taste(zeichen: String, was: String, private val gross: Int = 20, private val kante: Int = 40, /** Statt eines Zeichens */ private val schrift: String = "", private val tun: (MouseEvent?) -> Unit) : JComponent() {
    var zeichen = zeichen; set(v) { if (v != field) { field = v; repaint() } }; var farbe: Color = C.TEXT; set(v) { if (v != field) { field = v; repaint() } }; var gefuellt = false; private var drueber = false; private var weil = 0f; private val t = Timer(15) { e -> weil = (weil + if (drueber) 0.2f else -0.15f).coerceIn(0f, 1f); repaint(); if (weil == 0f || weil == 1f) (e.source as Timer).stop() }
    var was = was; set(v) { field = v; toolTipText = v; getAccessibleContext()?.accessibleName = v }
    init { toolTipText = was; preferredSize = Dimension(kante, kante); minimumSize = preferredSize; maximumSize = preferredSize; isFocusable = true; cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        addMouseListener(object : MouseAdapter() { override fun mouseEntered(e: MouseEvent) { drueber = true; t.start() }; override fun mouseExited(e: MouseEvent) { drueber = false; t.start() }; override fun mouseReleased(e: MouseEvent) { if (SwingUtilities.isLeftMouseButton(e) && contains(e.point)) tun(e) } })
        addFocusListener(object : FocusListener { override fun focusGained(e: FocusEvent) = repaint(); override fun focusLost(e: FocusEvent) = repaint() }); registerKeyboardAction({ tun(null) }, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), WHEN_FOCUSED) }
    override fun getAccessibleContext(): javax.accessibility.AccessibleContext { if (accessibleContext == null) accessibleContext = object : AccessibleJComponent() { override fun getAccessibleRole() = javax.accessibility.AccessibleRole.PUSH_BUTTON }.apply { accessibleName = was }; return accessibleContext }
    override fun paintComponent(g0: Graphics) { val g = g0.fein(); val s = minOf(width, height).toDouble(); val x = (width - s) / 2; val y = (height - s) / 2
        if (gefuellt) { g.color = if (drueber) C.HELL else C.GOLD; g.fill(Ellipse2D.Double(x, y, s, s)) } else if (weil > 0) { g.color = Color(C.GOLD.red, C.GOLD.green, C.GOLD.blue, (28 * weil).toInt()); g.fill(Ellipse2D.Double(x, y, s, s)) }
        if (isFocusOwner) { g.color = C.GOLD; g.draw(Ellipse2D.Double(x + 1, y + 1, s - 3, s - 3)) }; if (schrift.isNotEmpty()) { g.font = Schrift.mittel(12); g.color = farbe; g.drawString(schrift, (width - g.fontMetrics.stringWidth(schrift)) / 2, height / 2 + 4) } else Zeichen.malen(g, zeichen, (width - gross) / 2.0, (height - gross) / 2.0, gross.toDouble(), if (gefuellt) C.GRUND else farbe); g.dispose() }
}
/** Beschrifteter Knopf bzw. Auswahl. */
class Knopf(s: String, private val stark: Boolean = false, private val zeichen: String? = null, private val tun: () -> Unit) : JButton(s) { var an = stark; set(v) { if (v != field) { field = v; repaint() } }; private var drueber = false; var stern = false
    init { font = Schrift.mittel(13); isContentAreaFilled = false; isBorderPainted = false; isFocusPainted = false; isOpaque = false; border = BorderFactory.createEmptyBorder(9, if (zeichen != null) 38 else 18, 9, 18); cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR); addActionListener { tun() }; addMouseListener(object : MouseAdapter() { override fun mouseEntered(e: MouseEvent) { drueber = true; repaint() }; override fun mouseExited(e: MouseEvent) { drueber = false; repaint() } }) }
    override fun paintComponent(g0: Graphics) { val g = g0.fein(); val h = height.toDouble(); g.color = if (an) (if (drueber) C.HELL else C.GOLD) else if (drueber) C.LINIE else C.FLAECHE2; g.fill(RoundRectangle2D.Double(0.0, 0.0, width.toDouble(), h, h, h)); if (isFocusOwner) { g.color = C.GOLD; g.draw(RoundRectangle2D.Double(1.0, 1.0, width - 3.0, h - 3, h, h)) }
        val f = if (an) C.GRUND else if (isEnabled) C.TEXT else C.MATT; if (zeichen != null) Zeichen.malen(g, zeichen, 15.0, (h - 16) / 2, 16.0, f); g.font = font; g.color = f; val m = g.fontMetrics; g.drawString(text, insets.left, ((h - m.height) / 2 + m.ascent).toInt()); g.dispose() } }

/** Fortschrittsbalken; [anteil] kleiner 0 = Ende nicht absehbar, dann wandert er. */
class Balken : JComponent() { private var ist = 0f; private var lauf = 0f; private val t = Timer(33) { ist += (anteil - ist) * 0.15f; lauf = (lauf + 0.012f) % 1.4f; repaint() }; var anteil = 0f; set(v) { if (v >= 0 && field < 0) ist = 0f; field = v }
    init { preferredSize = Dimension(200, 6) }; override fun addNotify() { super.addNotify(); t.start() }; override fun removeNotify() { t.stop(); super.removeNotify() }
    override fun paintComponent(g0: Graphics) { if (!isShowing) return; val g = g0.fein(); val h = height.toDouble(); val w = width.toDouble(); val r = RoundRectangle2D.Double(0.0, 0.0, w, h, h, h); g.color = C.LINIE; g.fill(r); g.clip(r); g.color = C.GOLD; if (anteil >= 0) g.fill(RoundRectangle2D.Double(0.0, 0.0, maxOf(h, w * ist), h, h, h)) else g.fill(RoundRectangle2D.Double((lauf - 0.4) * w, 0.0, w * 0.4, h, h, h)); g.dispose() } }

/** Waagrechter Schieber: ziehen, Mausrad, Pfeiltasten; doppelt klicken = Grundwert. */
class Schieber(private val von: Int, private val bis: Int, wert: Int, private val grund: Int?, private val fertig: (Int) -> Unit) : JComponent() { var wert = wert; set(v) { val n = v.coerceIn(von, bis); if (n != field) { field = n; repaint() } }; private var zieht = false
    init { preferredSize = Dimension(150, 28); minimumSize = Dimension(60, 28); maximumSize = Dimension(400, 28); isFocusable = true; cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        val m = object : MouseAdapter() { private fun hier(e: MouseEvent) { neu(Math.round(von + (e.x - 8f) / (width - 16f) * (bis - von))) }
            override fun mousePressed(e: MouseEvent) { requestFocusInWindow(); if (e.clickCount == 2 && grund != null) neu(grund) else { zieht = true; hier(e) } }; override fun mouseDragged(e: MouseEvent) { if (zieht) hier(e) }; override fun mouseReleased(e: MouseEvent) { zieht = false; repaint() }; override fun mouseWheelMoved(e: MouseWheelEvent) = neu(this@Schieber.wert - e.wheelRotation * maxOf(1, (bis - von) / 25)) }
        addMouseListener(m); addMouseMotionListener(m); addMouseWheelListener(m); for ((k, d) in listOf(KeyEvent.VK_LEFT to -1, KeyEvent.VK_RIGHT to 1)) registerKeyboardAction({ neu(this.wert + d) }, KeyStroke.getKeyStroke(k, 0), WHEN_FOCUSED) }
    private fun neu(v: Int) { val alt = wert; wert = v; if (wert != alt) fertig(wert) }
    override fun paintComponent(g0: Graphics) { val g = g0.fein(); val y = height / 2.0; val x = 8 + (width - 16.0) * (wert - von) / (bis - von); g.stroke = BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g.color = C.LINIE; g.draw(Line2D.Double(8.0, y, width - 8.0, y)); g.color = C.GOLD; g.draw(Line2D.Double(8.0, y, x, y)); g.color = C.HELL; val r = if (zieht || isFocusOwner) 7.0 else 5.5; g.fill(Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r)); g.dispose() } }

/** Dünne Rollleiste in Gold, die nichts verdeckt. */
class Leiste : javax.swing.plaf.basic.BasicScrollBarUI() { override fun createDecreaseButton(o: Int) = nix(); override fun createIncreaseButton(o: Int) = nix(); private fun nix() = JButton().apply { preferredSize = Dimension(0, 0); minimumSize = preferredSize; maximumSize = preferredSize }
    override fun paintTrack(g: Graphics, c: JComponent, r: Rectangle) { g.color = C.GRUND; g.fillRect(r.x, r.y, r.width, r.height) }
    override fun paintThumb(g0: Graphics, c: JComponent, r: Rectangle) { val g = g0.fein(); g.color = if (isDragging || isThumbRollover) C.GOLD else C.LINIE; g.fill(RoundRectangle2D.Double(r.x + 3.0, r.y + 2.0, r.width - 6.0, r.height - 4.0, 6.0, 6.0)); g.dispose() } }
/** Rollbereich mit weichem Mausrad; merkt sich seine Stelle, weil die Ansichten bestehen bleiben. */
class Rollen(v: JComponent) : JScrollPane(v, VERTICAL_SCROLLBAR_AS_NEEDED, HORIZONTAL_SCROLLBAR_NEVER) { private var ziel = -1; private val t = Timer(12) { e -> val b = verticalScrollBar; val d = ziel - b.value; val s = if (Math.abs(d) < 4) d else (d * 0.26).toInt().let { if (it == 0) Integer.signum(d) else it }; val alt = b.value; b.value += s; if (b.value == ziel || b.value == alt) { ziel = -1; (e.source as Timer).stop() } }
    init { border = null; viewport.background = C.GRUND; background = C.GRUND; verticalScrollBar.setUI(Leiste()); verticalScrollBar.preferredSize = Dimension(12, 0); verticalScrollBar.unitIncrement = 40; isWheelScrollingEnabled = false
        addMouseWheelListener { e -> val b = verticalScrollBar; if (!b.isVisible) return@addMouseWheelListener; ziel = ((if (ziel >= 0) ziel else b.value) + (e.preciseWheelRotation * 130).toInt()).coerceIn(0, b.maximum - b.visibleAmount); t.start() } } }

fun menue(vararg e: Pair<String, (() -> Unit)?>) = JPopupMenu().apply { background = C.FLAECHE; border = BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(C.LINIE), BorderFactory.createEmptyBorder(6, 0, 6, 0)); for ((s, f) in e) if (s == "-") add(JSeparator().apply { foreground = C.LINIE; background = C.FLAECHE }) else add(punkt(s, f)) }
fun punkt(s: String, f: (() -> Unit)?) = JMenuItem(s).apply { font = Schrift.n(14); foreground = if (f == null) C.MATT else C.TEXT; background = C.FLAECHE; isOpaque = true; border = BorderFactory.createEmptyBorder(8, 18, 8, 28); isEnabled = f != null; if (f != null) addActionListener { f() } }
fun untermenue(s: String, l: List<Pair<String, () -> Unit>>) = JMenu(s).apply { font = Schrift.n(14); foreground = C.TEXT; background = C.FLAECHE; isOpaque = true; border = BorderFactory.createEmptyBorder(8, 18, 8, 28); popupMenu.background = C.FLAECHE; popupMenu.border = BorderFactory.createLineBorder(C.LINIE); for ((n, f) in l) add(punkt(n, f)) }

fun feld(hinweis: String, wert: String = "", geheim: Boolean = false): JTextField = (if (geheim) object : JPasswordField(wert) { override fun paintComponent(g: Graphics) { rahmen(this, g); super.paintComponent(g); platz(this, g, hinweis, password.isEmpty()) } } else object : JTextField(wert) { override fun paintComponent(g: Graphics) { rahmen(this, g); super.paintComponent(g); platz(this, g, hinweis, text.isEmpty()) } }).apply { font = Schrift.n(14); isOpaque = false; addFocusListener(object : FocusAdapter() { override fun focusGained(e: FocusEvent) = repaint(); override fun focusLost(e: FocusEvent) = repaint() }); foreground = C.TEXT; caretColor = C.GOLD; selectionColor = C.durch(C.GOLD, 90); selectedTextColor = C.TEXT; border = BorderFactory.createEmptyBorder(10, 18, 10, 18); getAccessibleContext().accessibleName = hinweis; maximumSize = Dimension(460, 42); preferredSize = Dimension(360, 42) }
private fun rahmen(f: JTextField, g0: Graphics) { val g = g0.fein(); val h = f.height - 1.0; val r = RoundRectangle2D.Double(0.5, 0.5, f.width - 1.0, h - 0.5, h, h); g.color = C.FLAECHE2; g.fill(r); g.color = if (f.isFocusOwner) C.GOLD else C.LINIE; g.draw(r); g.dispose() }
private fun platz(f: JTextField, g0: Graphics, s: String, leer: Boolean) { if (!leer) return; val g = g0.fein(); g.font = f.font; g.color = C.durch(C.MATT, 190); g.drawString(s, f.insets.left, (f.height - g.fontMetrics.height) / 2 + g.fontMetrics.ascent); g.dispose() }

/** Dunkles Fenster für Fragen und Eingaben. Wartet, bis es zu ist. Ein Klick daneben schließt es wie Esc; nur wer schon etwas eingetippt hat, verliert es nicht: Dann kommt es bloß nach vorn. „bleibt“ am Inhalt: wartet auf ein anderes Programm und geht nur mit seinem Knopf zu. */
private val offeneDialoge = ArrayList<JDialog>()
fun dialog(f: JFrame, titel: String, inhalt: JComponent, vararg knoepfe: Pair<String, () -> Boolean>) { offeneDialoge.removeAll { !it.isDisplayable }; val unter: Window = offeneDialoge.lastOrNull { it.isShowing } ?: f; val d = JDialog(unter, titel, Dialog.ModalityType.MODELESS); d.isUndecorated = true; val zieh = object : MouseAdapter() { var x = 0; var y = 0; override fun mousePressed(e: MouseEvent) { x = e.x; y = e.y }; override fun mouseDragged(e: MouseEvent) { d.setLocation(e.xOnScreen - x, e.yOnScreen - y) } }; d.contentPane = Flaeche { C.FLAECHE }.apply { layout = BorderLayout(); border = BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(C.LINIE), BorderFactory.createEmptyBorder(24, 28, 22, 28)); addMouseListener(zieh); addMouseMotionListener(zieh); add(spalte(text(titel, Schrift.mittel(17), C.HELL), inhalt, luecke = 14), BorderLayout.CENTER)
        val r = zeile(luecke = 0).apply { border = BorderFactory.createEmptyBorder(20, 0, 0, 0); add(Box.createHorizontalGlue()) }; for ((i, k) in knoepfe.withIndex()) { r.add(Box.createHorizontalStrut(10)); val b = Knopf(k.first, i == knoepfe.size - 1) { if (k.second()) d.dispose() }; r.add(b); if (i == knoepfe.size - 1) d.rootPane.defaultButton = b }; add(r, BorderLayout.SOUTH) }
    d.rootPane.registerKeyboardAction({ d.dispose() }, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW); d.pack(); d.isResizable = false; d.setLocationRelativeTo(f)
    fun felder(c: Container): List<javax.swing.text.JTextComponent> = c.components.flatMap { x -> (if (x is javax.swing.text.JTextComponent && x.isEditable) listOf(x) else emptyList()) + (if (x is Container) felder(x) else emptyList()) }
    val vorher = felder(d.contentPane).associateWith { it.text }; val rp = (unter as RootPaneContainer).rootPane; val altes = rp.glassPane; val altSichtbar = altes.isVisible
    // eine unsichtbare Scheibe über dem Fenster darunter: fängt den Klick ab, damit er nicht nebenbei etwas auslöst
    val scheibe = object : JComponent() { }.apply { name = "daneben"; addMouseListener(object : MouseAdapter() { override fun mousePressed(e: MouseEvent) { if (inhalt.getClientProperty("bleibt") == true || felder(d.contentPane).any { it.isShowing && it.text != (vorher[it] ?: "") }) { d.toFront(); d.requestFocus() } else d.dispose() } }); addMouseMotionListener(object : MouseAdapter() { }); addMouseWheelListener { } }
    val warten = Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop(); var zu = false
    d.addWindowListener(object : WindowAdapter() { override fun windowClosed(e: WindowEvent) { if (zu) return; zu = true; offeneDialoge -= d; if (rp.glassPane === scheibe) { rp.glassPane = altes; altes.isVisible = altSichtbar }; warten.exit() } })
    offeneDialoge += d; rp.glassPane = scheibe; scheibe.isVisible = true; d.isVisible = true; if (!zu) warten.enter() }
