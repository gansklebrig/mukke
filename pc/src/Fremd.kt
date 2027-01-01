package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.awt.*
import java.awt.event.*
import javax.swing.*

/** Ein Player, der jemand anderem gehört (SoundCloud, Bandcamp, Nextory) und in Mukke nur bedient wird. */
interface FremdSpieler { val marke: String; val stand: ScHoeren.Stand; fun umschalten(); fun weiter(); fun zurueck(); fun springe(ms: Long); fun fenster(zeigen: Boolean); fun aus() }

/**
 * Welche Quelle den Player rechts gerade füllt: null = Mukke selbst, sonst die, die zuletzt gestartet wurde. Es spielt immer nur eine;
 * die anderen warten in Pause als kleine Karte darüber.
 */
object Fremd { val alle: List<FremdSpieler> = listOf(ScHoeren, BcHoeren, NextoryTon); @Volatile var vorn: FremdSpieler? = null
    /** Oberflächen-Faden, mehrmals in der Sekunde. */
    fun pruefen() { if (Spieler.spielt) vorn = null else alle.firstOrNull { it.stand.spielt }?.let { vorn = it }; if (vorn?.stand?.offen == false) vorn = null }
    /** Was unter dem Titel steht: von wem, oder was gerade klemmt. */
    fun text(s: ScHoeren.Stand, klemmt: Boolean) = s.fehler.ifEmpty { if (!s.bereit) "Lädt …" else if (klemmt) "Startet nicht? Drei Punkte › Fenster zeigen" else s.von } }

fun Fenster.fremdZeigen(q: FremdSpieler) { when (q) { BcHoeren -> BcHoeren.album?.let { bcOeffnen(it) }; ScHoeren -> zeige("soundcloud"); else -> zeige("buecher") } }
fun Fenster.fremdMenue(q: FremdSpieler): JPopupMenu { val s = q.stand; val m: JPopupMenu; val n = BcHoeren.album
    if (q === BcHoeren && n != null) { m = menue("Auf Bandcamp kaufen" to { bcSeite(n) }, (if (Bc.gemerkt(n)) "Nicht mehr merken" else "Merken") to { Bc.merken(n) }, "Album öffnen" to { bcOeffnen(n) }); mehrPunkt(m, n.kuenstler, n.seite); m.addSeparator(); fremdAnlagen().components.toList().forEach { m.add(it) }; m.addSeparator() }
    else if (q === ScHoeren) { m = menue("Auf soundcloud.com öffnen" to { scSeite(ScHoeren.adresse) }, "Auf der WLAN-Anlage hören …" to { scAnlage(this) }); mehrPunkt(m, s.von); m.addSeparator() } else m = JPopupMenu().also { x -> menue().let { x.background = it.background; x.border = it.border } }
    m.add(punkt(if (s.zu) "Fenster von ${q.marke} zeigen" else "Fenster von ${q.marke} weglegen") { q.fenster(s.zu) }); m.add(punkt("${q.marke} schließen") { q.aus() }); return m }
/** Wohin Bandcamp spielt: dieser PC oder eine Anlage, die der Browser erreicht. */
fun Fenster.fremdAnlagen(): JPopupMenu { val m = menue((if (BcHoeren.spieltAuf.isEmpty()) "✓ " else "") + "Auf diesem PC" to { BcHoeren.auf("") }); for (x in BcHoeren.anlagen) m.add(punkt((if (x == BcHoeren.spieltAuf) "✓ " else "") + "Auf „$x“") { BcHoeren.auf(x) }); if (BcHoeren.anlagen.isEmpty()) m.add(punkt("Auf einer WLAN-Anlage …") { bcAnlage(this) }); return m }

/** Zeitleiste einer fremden Quelle: klicken oder ziehen spult. Kennt die Quelle keine Länge, steht nur die Zeit da. */
class FremdZeit : JComponent() { private var zieht = -1f; private fun anteil(e: MouseEvent) = ((e.x - 48f) / maxOf(1f, width - 96f)).coerceIn(0f, 1f); private fun zeit(ms: Long) = (if (ms >= 3600_000) "${ms / 3600_000}:%02d".format(ms / 60000 % 60) else "${ms / 60000}") + ":%02d".format(ms / 1000 % 60)
    init { preferredSize = Dimension(100, 40); minimumSize = Dimension(60, 40); cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR); toolTipText = "Klicken oder ziehen: spulen"; val m = object : MouseAdapter() { override fun mousePressed(e: MouseEvent) { if ((Fremd.vorn?.stand?.dauer ?: 0) > 0) { zieht = anteil(e); repaint() } }; override fun mouseDragged(e: MouseEvent) { if (zieht >= 0) { zieht = anteil(e); repaint() } }
        override fun mouseReleased(e: MouseEvent) { if (zieht >= 0) { Fremd.vorn?.let { q -> q.springe((q.stand.dauer * anteil(e)).toLong()) }; zieht = -1f; repaint() } } }; addMouseListener(m); addMouseMotionListener(m) }
    override fun paintComponent(g0: Graphics) { val s = Fremd.vorn?.stand ?: return; val g = g0.fein(); val a = if (zieht >= 0) zieht else if (s.dauer > 0) (s.ms / s.dauer.toFloat()).coerceIn(0f, 1f) else 0f; val y = height / 2; g.font = Schrift.n(13); g.color = C.MATT; val ms = if (zieht >= 0) (s.dauer * a).toLong() else s.ms
        if (s.dauer <= 0) { if (s.bereit) zeit(ms).let { g.drawString(it, (width - g.fontMetrics.stringWidth(it)) / 2, y + 5) } } else { g.drawString(zeit(ms), 6, y + 5); val r = "-" + zeit(s.dauer - ms); g.drawString(r, width - 6 - g.fontMetrics.stringWidth(r), y + 5); val b = width - 96; g.color = C.LINIE; g.fillRoundRect(48, y - 2, b, 4, 4, 4); g.color = C.GOLD; g.fillRoundRect(48, y - 2, (b * a).toInt(), 4, 4, 4); g.color = C.HELL; g.fillOval(48 + (b * a).toInt() - 5, y - 5, 10, 10) }; g.dispose() } }

/** Mukke wartet, während eine andere Quelle vorn ist: ein Klick, und es geht dort weiter. */
class MukkeKarte : JPanel(BorderLayout(6, 0)) { private val t = wort("", Schrift.mittel(13)) { C.TEXT }; private var war = ""
    init { isOpaque = false; border = BorderFactory.createEmptyBorder(4, 12, 4, 8); add(object : JPanel(BorderLayout()) { init { isOpaque = false; add(wort("Mukke", Schrift.n(11)) { C.GOLD }, BorderLayout.NORTH); add(t, BorderLayout.CENTER) } }, BorderLayout.CENTER); add(Taste("i_play", "In Mukke weiterhören", 16, 34) { Spieler.weiter() }, BorderLayout.EAST); isVisible = false }
    fun neu() { val x = Spieler.titel?.takeIf { Fremd.vorn != null }?.name ?: ""; if (x == war) return; war = x; if (x.isNotEmpty()) t.text = x; isVisible = x.isNotEmpty(); parent?.revalidate() }
    override fun getMinimumSize() = Dimension(60, preferredSize.height)
    override fun paintComponent(g0: Graphics) { val g = g0.fein(); g.color = C.FLAECHE2; g.fillRoundRect(0, 0, width, height, 16, 16); g.dispose() } }

/**
 * Nextory auf dem eigenen Handy, bedient über Androids Medientasten (wie ein Kopfhörer es täte). Mukke liest nur, was das Handy ohnehin anzeigt:
 * Titel, Stelle, spielt oder nicht. Kein Benachrichtigungs-Zugriff, keine Bedienungshilfe, kein Zugriff auf Bücher.
 */
object NextoryTon : FremdSpieler { override val marke = "Nextory"; @Volatile override var stand = ScHoeren.Stand(); private set; @Volatile private var ruheBis = 0L; private var uhr: java.util.concurrent.ScheduledFuture<*>? = null
    private val eil = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mukke-nextory").apply { isDaemon = true } }
    class Lage(val spielt: Boolean, val titel: String, val von: String, val ms: Long, val dran: Boolean)
    /** Liest `dumpsys media_session`; davor steht /proc/uptime. null = Nextory hat (noch) nichts zum Abspielen geöffnet. */
    fun lesen(t: String): Lage? { val seit = t.trimStart().substringBefore(' ').toDoubleOrNull()?.let { (it * 1000).toLong() } ?: 0L; val z = t.lines(); val i = z.indexOfFirst { it.trim() == "package=" + HandyApp.PAKET }; if (i < 0) return null
        val b = z.drop(i + 1).takeWhile { !it.trim().startsWith("package=") }; val st = b.firstOrNull { "state=PlaybackState" in it } ?: return null; val md = b.firstOrNull { it.trim().startsWith("metadata:") }?.substringAfter("description=", "") ?: ""; val spielt = Regex("state=(?:PLAYING\\()?3\\b").containsMatchIn(st.substringAfter("PlaybackState"))
        fun zahl(n: String) = Regex("\\b$n=(-?[\\d.]+)").find(st.substringAfter("PlaybackState"))?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val teile = md.split(", ").filter { it.isNotEmpty() && it != "null" }; val ms = zahl("position").toLong() + if (spielt && seit > 0) ((seit - zahl("updated").toLong()).coerceIn(0, 6 * 3600_000L) * zahl("speed").let { if (it > 0) it else 1.0 }).toLong() else 0L
        return Lage(spielt, teile.firstOrNull() ?: "", teile.drop(1).joinToString(", "), maxOf(0, ms), z.any { "Media button session is" in it && HandyApp.PAKET in it }) }
    /** Das Fenster ist auf. */
    fun an() { stand = ScHoeren.Stand(offen = true, bereit = true, titel = "Nextory", von = "Such dir im Fenster ein Buch aus", folge = true, zu = false); Fremd.vorn = this; if (uhr == null) uhr = eil.scheduleWithFixedDelay({ fragen() }, 2000, 1500, java.util.concurrent.TimeUnit.MILLISECONDS) }
    private fun fragen() { if (!HandyApp.offen) { ende(); return }; if (!stand.offen) return; val l = try { lesen(HandyApp.schale("cat /proc/uptime; dumpsys media_session")) } catch (_: Exception) { null } ?: return; val alt = stand; if (!alt.offen) return; val an = l.spielt && System.currentTimeMillis() > ruheBis
        stand = alt.copy(spielt = an, titel = l.titel.ifEmpty { alt.titel }, von = if (l.titel.isEmpty()) alt.von else l.von, ms = l.ms); if (an && !alt.spielt) { Ort.echo("Nextory spielt"); Ort.oben { if (HandyApp.tonHier && Spieler.spielt) Spieler.pause() } } }
    /** Die Taste geht an das, was am Handy zuletzt spielte. Ist das etwas anderes als Nextory, nichts drücken. */
    private fun taste(n: String) { if (stand.offen) eil.execute { try { if (lesen(HandyApp.schale("cat /proc/uptime; dumpsys media_session"))?.dran == true) HandyApp.schale("cmd media_session dispatch $n") else Ort.oben { Start.fenster.hinweis("Bitte einmal im Nextory-Fenster auf Play drücken") } } catch (_: Exception) { } } }
    override fun umschalten() { if (stand.spielt) { ruheBis = System.currentTimeMillis() + 2500; stand = stand.copy(spielt = false); taste("pause") } else { ruheBis = 0; if (HandyApp.tonHier) Spieler.pause(); ScHoeren.still(); BcHoeren.still(); taste("play") } }
    override fun weiter() = taste("fast-forward"); override fun zurueck() = taste("rewind"); override fun springe(ms: Long) { }
    fun still() { if (stand.offen && stand.spielt && HandyApp.tonHier) umschalten() }
    /** Weglegen: Das Bild geht zu, der Ton läuft weiter. */
    override fun fenster(zeigen: Boolean) { if (!stand.offen) return; stand = stand.copy(zu = !zeigen); eil.execute { try { HandyApp.umschalten(!zeigen) } catch (e: Exception) { Ort.echo("Nextory: $e") } } }
    private fun ende() { uhr?.cancel(false); uhr = null; stand = ScHoeren.Stand() }
    override fun aus() { if (!stand.offen) return; val s = stand.spielt; stand = stand.copy(offen = false, spielt = false); eil.execute { if (s) try { HandyApp.schale("cmd media_session dispatch pause") } catch (_: Exception) { }; HandyApp.beenden(); ende() } } }
