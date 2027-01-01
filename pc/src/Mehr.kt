package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.awt.*
import java.awt.event.*
import javax.swing.*
import javax.swing.Box

/*
 * „Mehr von …“: Von jedem Album, Lied, Podcast und Hörbuch führt das Menü zu dem, der es gemacht hat. Ziel ist immer eine Seite je Person:
 * „wer:“ für Musik (eigene Sammlung, darunter was es auf Bandcamp sonst noch gibt), „podcastwer:“ und „buecherwer:“ für Gesprochenes.
 */

/** Woher ein Name kam: seine Seite bei Bandcamp, damit dort nicht erst gesucht werden muss. */
private val werSeite = java.util.concurrent.ConcurrentHashMap<String, String>()
private class Dort(val seine: List<BcNeu>, val rest: List<BcNeu>, val seite: String, val fehler: String = "")
private val werDort = java.util.concurrent.ConcurrentHashMap<String, Dort>()

internal fun mehrText(n: String) = "Mehr von ${if (n.length > 32) n.take(31) + "…" else n}"
/** Eintrag „Mehr von …“ für Musik. [seite] = eine Bandcamp-Adresse, falls bekannt. */
internal fun Fenster.mehrPunkt(m: JPopupMenu, name: String, seite: String = "") { if (normName(name).isEmpty()) return; m.add(punkt(mehrText(name)) { kuenstlerMit(name, seite) }) }
internal fun Fenster.kuenstlerMit(name: String, seite: String = "") { bcHaus(seite)?.let { werSeite.putIfAbsent(normName(name), it) }; kuenstler(name) }
/** Folge oder Kapitel: zum Podcast oder Buch und zu dem, der dahintersteht. */
internal fun Fenster.wortPunkte(m: JPopupMenu, t: Titel, oeffnen: Boolean = true) {
    if (oeffnen) m.add(punkt(if (t.istKapitel) "Hörbuch öffnen" else "Podcast öffnen") { zeige((if (t.istKapitel) "buch:" else "podcast:") + t.albumId) })
    autorPunkt(m, if (t.istKapitel) t.kuenstler else Wort.podcasts.firstOrNull { it.id == t.albumId }?.autor ?: "", t.istKapitel) }
internal fun Fenster.autorPunkt(m: JPopupMenu, autor: String, buch: Boolean) { if (normName(autor).isNotEmpty()) m.add(punkt(mehrText(autor)) { autorZeigen(autor, buch) }) }
internal fun Fenster.autorZeigen(autor: String, buch: Boolean) = zeige((if (buch) "buecherwer:" else "podcastwer:") + autor)
/** Name unter der Überschrift, der zur Person führt. */
internal fun werZeile(s: String, tun: () -> Unit) = text(s, Schrift.n(15), C.GOLD).apply { if (normName(s).isNotEmpty()) { cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR); toolTipText = mehrText(s); addMouseListener(object : MouseAdapter() { override fun mouseReleased(e: MouseEvent) { if (SwingUtilities.isLeftMouseButton(e)) tun() } }) } }

/** Derselbe Name? „A & B“ zählt für beide; einzelne Worte mitten im Namen zählen nicht. */
private val TEILER = Regex("(?i)\\s+(?:feat\\.?|ft\\.?|vs\\.?|x|and|und|&)\\s+|\\s*[,;/]\\s*")
internal fun istVon(wer: String, n: String) = normName(wer) == n || wer.split(TEILER).any { normName(it) == n }

/** Alles von jemandem: erst die eigene Sammlung, dann was es auf Bandcamp noch gibt. */
internal fun Fenster.werSeite(name: String): Fenster.Seite { val n = normName(name); val r = Raster(this); val l = TitelTafel(this); val i = info()
    val g = BcGitter(this); val g2 = BcGitter(this); val k1 = wort("Mehr auf Bandcamp", Schrift.mittel(17)) { C.TEXT }; val k2 = wort("Auf derselben Bandcamp-Seite", Schrift.mittel(17)) { C.TEXT }; val stand = wort("", Schrift.n(13)); var laeuft = false; var bcAdresse = ""
    val dort = spalte(k1.apply { border = luft(22, 10) }, stand, g, k2.apply { border = luft(18, 10) }, g2).apply { border = BorderFactory.createEmptyBorder(0, 26, 40, 26) }
    val mischen = Knopf("Gemischt", true, "i_zufall") { Spieler.spiele(l.titel, 0, true) }; val bc = Knopf("Auf Bandcamp ansehen") { if (bcAdresse.isNotEmpty()) bcSeite(BcNeu("band-0", name, name, "", bcAdresse)) }.apply { isVisible = false }; val sc = Knopf("Auf SoundCloud suchen") { scSuchen(name) }
    fun zeigen(d: Dort) { val da = { x: BcNeu -> Bc.gekauft(x) }; val a = d.seine.filterNot(da); val b = d.rest.filterNot(da); g.setzen(a); g2.setzen(b); k2.isVisible = b.isNotEmpty(); g2.isVisible = b.isNotEmpty(); stand.text = d.fehler.ifEmpty { if (a.isNotEmpty() || b.isNotEmpty()) "" else if (d.seine.isNotEmpty()) "Du hast schon alles" else "Nichts unter diesem Namen gefunden" }; stand.isVisible = stand.text.isNotEmpty(); bcAdresse = d.seite; bc.isVisible = d.seite.isNotEmpty() }
    fun holen() { werDort[n]?.let { zeigen(it); return }; if (laeuft) return; laeuft = true; stand.text = "Sieht auf Bandcamp nach …"; stand.isVisible = true; k2.isVisible = false; g2.isVisible = false
        val bekannt = werSeite[n] ?: Bib.alleAlben.filter { istVon(it.haupt.kuenstler, n) }.firstNotNullOfOrNull { p -> p.alle.firstNotNullOfOrNull { bcHaus(it.seite) } }
        stoebern.execute { val d = try { bandcampVon(n, name, bekannt) } catch (_: Exception) { Dort(emptyList(), emptyList(), bekannt ?: "", "Bandcamp antwortet gerade nicht") }; if (d.fehler.isEmpty()) werDort[n] = d; Ort.oben { laeuft = false; zeigen(d) } } }
    return Seite(name, seite(kopf(name, i, mischen, bc, sc), Breite(JPanel(BorderLayout()).apply { isOpaque = false; add(r, BorderLayout.NORTH); add(l, BorderLayout.CENTER); add(dort, BorderLayout.SOUTH) }))) {
        val t = Bib.musik.filter { istVon(it.kuenstler, n) }; val in_ = t.mapTo(HashSet()) { it.albumId }; r.setzen(Bib.alben.filter { p -> istVon(p.haupt.kuenstler, n) || p.alle.any { it.id in in_ } }); l.setzen(t.sortedWith(compareBy({ it.album }, { it.nr }))); mischen.isVisible = t.isNotEmpty(); sc.isVisible = Sc.verbunden
        i.text = if (t.isEmpty() && r.alben.isEmpty()) "Noch nichts davon in deiner Sammlung" else "${albenZahl(r.alben.size)} · ${titelZahl(t.size)}"; holen(); g.repaint(); g2.repaint() } }
/** Ohne bekannte Seite zählt nur, was genau so heißt: lieber nichts als der Falsche. */
private fun bandcampVon(n: String, name: String, bekannt: String?): Dort { var haus = bekannt; var lose = emptyList<BcNeu>()
    if (haus == null) { val f = Bc.offen.suchen(name); haus = f.firstOrNull { it.id.startsWith("band-") && normName(it.titel) == n }?.seite; lose = f.filter { !it.id.startsWith("band-") && istVon(it.kuenstler, n) } }
    if (haus == null) return Dort(lose, emptyList(), ""); val (seine, rest) = Bc.offen.angebot(haus).partition { istVon(it.kuenstler, n) }; return Dort(seine.ifEmpty { lose }, rest, haus) }

/** Podcasts oder Hörbücher von jemandem: erst die eigenen, dann was die Suche findet. */
internal fun Fenster.autorSeite(autor: String, buch: Boolean): Fenster.Seite { val n = normName(autor); val i = info(); val kMehr = text("Mehr davon", Schrift.mittel(17), C.TEXT).apply { border = luft(20, 10) }; val stand = text("Sucht …", Schrift.n(13), C.MATT); var da = false
    val menue = { k: Kachel, eigen: Boolean -> menue("Öffnen" to { if (eigen) zeige((if (buch) "buch:" else "podcast:") + k.id) else if (buch) buchOeffnen(k.id, k.name) else podcastOeffnen(k.id, k.name) }) }
    val eigene = Kacheln({ zeige((if (buch) "buch:" else "podcast:") + it.id) }) { menue(it, true) }; val mehr = Kacheln({ if (buch) buchOeffnen(it.id, it.name) else podcastOeffnen(it.id, it.name) }) { menue(it, false).also { m -> if (normName(it.unter) != n) autorPunkt(m, it.unter, buch) } }
    fun holen() { da = true; stand.text = "Sucht …"; stand.isVisible = true; Ort.im { var f = ""; val l = try { if (buch) Wort.buchSuche(autor, "", 1).first.map { Kachel(it.kennung, it.name, it.autor, it.cover) } else Wort.suchen(autor).map { Kachel(it.adresse, it.name, it.autor, it.cover) } } catch (e: Exception) { f = (e as? QuellFehler)?.message ?: "Die Suche antwortet gerade nicht"; emptyList() }
        val genau = l.filter { istVon(it.unter, n) || normName(it.unter).contains(n) }; val eig = if (buch) Wort.buecher().mapTo(HashSet()) { it.id } else Wort.podcasts.mapTo(HashSet()) { it.adresse }; val z = (genau.ifEmpty { l }).filter { (if (buch) Buecher.kennung(it.id) else it.id) !in eig }
        Ort.oben { da = f.isEmpty(); mehr.setzen(z); kMehr.text = if (genau.isEmpty() && z.isNotEmpty()) "Nichts Weiteres von $autor, aber das passt zum Namen" else "Mehr davon"; stand.text = f.ifEmpty { if (z.isEmpty()) "Sonst ist nichts zu finden" else "" }; stand.isVisible = stand.text.isNotEmpty() } } }
    return Seite(autor, seite(kopf(autor, i), Breite(spalte(eigene, kMehr, stand, mehr).apply { border = BorderFactory.createEmptyBorder(0, 26, 30, 26) }))) {
        val e = if (buch) Wort.buecher().filter { istVon(it.autor, n) }.map { Kachel(it.id, it.name, it.autor, it.cover, Wort.anteil(it), if (it.eigen) it.kapitel.firstOrNull() else null) } else Wort.podcasts.filter { istVon(it.autor, n) }.map { Kachel(it.id, it.name, it.autor, it.cover) }
        eigene.setzen(e); i.text = if (e.isEmpty()) "" else if (buch) (if (e.size == 1) "1 Buch in deinem Regal" else "${e.size} Bücher in deinem Regal") else "${e.size} abonniert"; if (!da) holen() } }

// ---- 20 Sekunden vor und zurück ----
const val SPRUNG = 20_000L
/** Spult, was gerade vorn ist. Schnelles Mehrfachtippen zählt zusammen, auch wenn die Quelle ihre Stelle erst später meldet. */
object Spulen { private var ziel = 0L; private var wann = 0L; private var wer: Any? = null
    fun um(ms: Long) { val q = Fremd.vorn; if (q === NextoryTon) { if (ms > 0) q.weiter() else q.zurueck(); return }; val was: Any? = if (q != null) q to q.stand.titel else Spieler.titel?.id ?: return; val jetzt = System.currentTimeMillis()
        val von = if (was == wer && jetzt - wann < 1500) ziel else q?.stand?.ms ?: Spieler.positionMs; val d = q?.stand?.dauer ?: Spieler.dauerMs; ziel = (von + ms).coerceIn(0, if (d > 0) maxOf(0, d - 500) else Long.MAX_VALUE); wer = was; wann = jetzt; if (q != null) q.springe(ziel) else Spieler.springe(ziel) } }
fun sprungTaste(vor: Boolean, kante: Int = 34) = Taste("", if (vor) "20 Sekunden vor (Pfeil rechts)" else "20 Sekunden zurück (Pfeil links)", 18, kante, if (vor) "+20" else "−20") { Spulen.um(if (vor) SPRUNG else -SPRUNG) }
