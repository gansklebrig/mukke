package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import javax.sound.sampled.*

/** Ein geöffnetes Stück: ffmpeg rechnet es in 48 kHz Stereo um, der Rest ist derselbe Ton-Kern wie auf dem Handy. */
class PcSpur(val titel: Titel, abFrame: Long, gain: Float, /** nur Gesprochenes: ffmpeg spult schneller, ohne dass die Stimme piepst; Frames zählen im fertigen Ton */ val tempo: Float = 1f, private val fehler: (PcSpur, String) -> Unit) {
    private val ring = RingStrom(RATE * 14); @Volatile private var zu = false; private var p: Process? = null
    val stimme = Stimme(ring, abFrame, gain, this); val gesamt: Long get() = ring.gesamt
    init { Thread({ var n = abFrame
        try { val los = { dekodieren(Strom.adresse(titel), abFrame, { p = it; !zu }, tempo) { b, k -> n += k; ring.schreiben(b, k) } }; los(); if (!zu && n == abFrame && Bc.verwerfen(titel)) los(); if (!zu && n == abFrame && abFrame == 0L) throw IllegalStateException("leer") } catch (e: Exception) { if (!zu && n == abFrame) fehler(this, if (e is QuellFehler) e.message!! else if (Strom.daheim(titel)) "lässt sich nicht abspielen" else "kommt gerade nicht durch das Netz") }
        ring.beenden(n) }, "mukke-dekoder").apply { isDaemon = true; start() } }
    fun schliessen() { if (zu) return; zu = true; ring.schliessen(); p?.destroyForcibly() }
}
/** Liest [datei] ab [abFrame]; [stueck] liefert false = aufhören. */
fun dekodieren(q: Adresse, abFrame: Long, laeuft: (Process) -> Boolean, tempo: Float = 1f, stueck: (FloatArray, Int) -> Boolean) {
    val b = ArrayList<String>().apply { add(Werkzeug.ffmpeg); addAll(listOf("-v", "error", "-nostdin", "-threads", "1")); if (abFrame > 0) addAll(listOf("-ss", "%.6f".format(java.util.Locale.ROOT, abFrame * tempo / RATE.toDouble()))); if (q.url.startsWith("http")) { addAll(listOf("-user_agent", Netz.AGENT, "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "8", "-rw_timeout", "20000000")); if (q.kopf.isNotEmpty()) addAll(listOf("-headers", q.kopf.entries.joinToString("") { "${it.key}: ${it.value}\r\n" })) }; addAll(listOf("-i", q.url, "-map", "0:a:0")); if (tempo != 1f) addAll(listOf("-af", "atempo=$tempo")); addAll(listOf("-ac", "2", "-ar", "$RATE", "-f", "f32le", "-")) }
    val p = ProcessBuilder(b).redirectError(ProcessBuilder.Redirect.DISCARD).start(); p.outputStream.close()
    try { val ein = p.inputStream; val roh = ByteArray(8192 * 8); val f = FloatArray(8192 * 2); val bb = java.nio.ByteBuffer.wrap(roh).order(java.nio.ByteOrder.LITTLE_ENDIAN); var da = 0
        while (laeuft(p)) { val k = ein.read(roh, da, roh.size - da); if (k < 0) break; da += k; val n = da / 8; if (n == 0) continue; bb.clear(); bb.asFloatBuffer().get(f, 0, n * 2); if (!stueck(f, n)) break; System.arraycopy(roh, n * 8, roh, 0, da - n * 8); da -= n * 8 }
    } finally { p.destroyForcibly() } }

/** Ton-Faden: holt vom Mischer und gibt an Windows. Ohne Tongerät läuft er stumm im selben Takt weiter. */
class PcMotor(private val ereignis: (Ereignis, PcSpur?) -> Unit) {
    private val m = Mischer(); private val auftraege = ConcurrentLinkedQueue<() -> Unit>(); private val riegel = Object()
    @Volatile var spielt = false; private set
    @Volatile var positionMs = 0L; private set
    @Volatile var inBlende = false; private set
    /** 0…1, gehört nur zu Mukke; die Windows-Lautstärke bleibt, wie sie ist. */
    @Volatile var laut = 1f
    @Volatile var geraet = ""; set(v) { field = v; neuesGeraet = true }
    @Volatile private var neuesGeraet = false
    /** Die letzten Spitzenwerte für die Anzeige. */
    @Volatile var pegel = 0f; private set
    // ---- Anlage im WLAN ----
    private var hoertBis = 0L; @Volatile private var netz: Sender? = null; private var frisch = NetzUhr(); @Volatile private var verzugMs = 4500
    /** [warten] = erst losspielen, wenn die Anlage zuhört; sonst fehlt der Anfang des Lieds. */
    fun ausgabe(s: Sender?, warten: Boolean = false) = auftrag { hoertBis = if (warten) System.nanoTime() + 9_000_000_000L else 0L; netz?.takeIf { it !== s }?.schliessen(); netz = s; frisch = NetzUhr(); linie?.flush() }
    /** [sek] = so weit ist die Anlage; der Rest liegt noch in ihrem Vorrat. */
    fun messen(sek: Int) { val s = netz ?: return; val v = s.gesendet * 1000 / RATE - sek * 1000L - 500; if (sek > 0 && v in 0..20_000) verzugMs = ((verzugMs * 3L + v) / 4).toInt() }
    /** Kleiner als 1 beim Einschlafen. */
    @Volatile var daempfung = 1f
    val nacht = Nachtbremse()
    // ---- Die letzten Sekunden fürs Klangbild ----
    private val bild = FloatArray(1 shl 18); @Volatile private var bildPos = 0L; @Volatile private var bildNach = 0L; @Volatile private var bildZeit = 0L
    fun bildLesen(z: FloatArray): Boolean { val seit = ((System.nanoTime() - bildZeit) * RATE / 1_000_000_000L).coerceIn(0, RATE / 4L); val ab = minOf(bildPos, bildPos - bildNach + seit) - z.size; if (ab < 0 || !spielt) { z.fill(0f); return false }; for (i in z.indices) z[i] = bild[((ab + i) and (bild.size - 1L)).toInt()]; return true }
    private var linie: SourceDataLine? = null; private var stummSeit = 0L; private var lautIst = 1f; private var faden = 0f
    fun klang(bass: Int, mitte: Int, hoehen: Int) { m.klang.let { it.bass = bass.toFloat(); it.mitte = mitte.toFloat(); it.hoehen = hoehen.toFloat() } }
    /** Was der Ton-Kern gerade wirklich spielt; null = nichts. */
    @Volatile private var dran: PcSpur? = null
    /** Alle Aufträge sind durch, und trotzdem läuft etwas anderes als [s] (oder gar nichts). */
    fun verloren(s: PcSpur) = auftraege.isEmpty() && dran !== s
    private val offen = arrayOfNulls<PcSpur>(3)
    /** Merkt, was läuft, und schließt Stücke, die der Mischer losgelassen hat – sonst bliebe nach jedem Umschalten ein ffmpeg übrig. */
    private fun nachsehen() { val a = m.laufend?.kennung as? PcSpur; val b = m.naechste?.kennung as? PcSpur; val c = m.rest?.kennung as? PcSpur; dran = m.gilt?.kennung as? PcSpur
        for (i in 0..2) offen[i]?.let { if (it !== a && it !== b && it !== c) it.schliessen() }; offen[0] = a; offen[1] = b; offen[2] = c }
    private fun auftrag(f: () -> Unit) { auftraege += f; synchronized(riegel) { riegel.notifyAll() } }
    fun starten(s: PcSpur, an: Boolean) = auftrag { jetzt(s, an) }
    private fun jetzt(s: PcSpur, an: Boolean) { val war = listOf(m.laufend, m.naechste, m.rest); m.starten(s.stimme, if (s.stimme.pos > 0) 1500 else 240); war.forEach { (it?.kennung as? PcSpur)?.takeIf { x -> x !== s }?.schliessen() }; still(); faden = 0f; positionMs = (s.stimme.pos * s.tempo * 1000 / RATE).toLong(); spielt = an; inBlende = false }
    fun wechseln(s: PcSpur, planen: (PcSpur, Long) -> Plan) = auftrag { val h = m.laufend?.kennung as? PcSpur
        if (!spielt || h == null || h.titel.id == s.titel.id) { jetzt(s, true); return@auftrag }; val altRest = m.rest?.kennung as? PcSpur; val offen = if (m.wartet) m.naechste?.kennung as? PcSpur else null
        val a = m.platzMachen()!!; if (altRest !== m.rest?.kennung) altRest?.schliessen(); offen?.schliessen(); m.wechseln(s.stimme, planen(a.kennung as PcSpur, (a.pos * 1000 / RATE).toLong())); inBlende = true; positionMs = (s.stimme.pos * 1000 / RATE).toLong() }
    fun vormerken(s: PcSpur?, p: Plan?) = auftrag { val alt = m.naechste?.kennung as? PcSpur; if (m.inBlende || m.wartet) s?.takeIf { it !== alt }?.schliessen() else { m.vormerken(s?.stimme, p); if (alt !== s) alt?.schliessen() } }
    fun gain(s: PcSpur, g: Float) = auftrag { s.stimme.gain = g }
    fun pause() = auftrag { spielt = false; m.abkuerzen() }; fun weiter() = auftrag { spielt = true }
    fun halt() = auftrag { spielt = false; listOf(m.laufend, m.naechste, m.rest).forEach { (it?.kennung as? PcSpur)?.schliessen() }; m.starten(null); linie?.flush() }

    /** Wirft weg, was Windows noch nicht gespielt hat: Nach einer Pause darf nie ein Rest vom alten Lied kommen. */
    private fun still() { linie?.let { it.stop(); it.flush(); it.start() } }
    private val format = AudioFormat(RATE.toFloat(), 16, 2, true, false)
    private fun oeffnen(): SourceDataLine? { val info = DataLine.Info(SourceDataLine::class.java, format)
        for (mi in AudioSystem.getMixerInfo().filter { it.name == geraet } + listOf(null)) try { val l = (if (mi == null) AudioSystem.getLine(info) else AudioSystem.getMixer(mi).getLine(info)) as SourceDataLine; l.open(format, RATE / 5 * 4); l.start(); return l } catch (_: Exception) { }
        return null }
    fun geraete(): List<String> = AudioSystem.getMixerInfo().filter { try { AudioSystem.getMixer(it).isLineSupported(DataLine.Info(SourceDataLine::class.java, format)) } catch (_: Exception) { false } }.map { it.name }.distinct()

    init { Thread({ while (true) try { runde() } catch (e: Throwable) { e.printStackTrace(); linie?.close(); linie = null; Thread.sleep(300) } }, "mukke-ton").apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() } }
    private val puf = FloatArray(960 * 2); private val netzB = FloatArray(960 * 2); private val roh = ByteArray(960 * 4); private var versucht = 0L; private var uhr = 0L; private val melde = ArrayList<Ereignis>()
    private fun runde() {
        while (true) { val f = auftraege.peek() ?: break; try { f() } finally { auftraege.poll(); nachsehen() } }
        if (neuesGeraet) { neuesGeraet = false; linie?.close(); linie = null; versucht = 0 }
        if (!spielt && faden <= 0f) { if (netz != null) frisch.anhalten(System.nanoTime()); synchronized(riegel) { if (auftraege.isEmpty()) riegel.wait(200) }; uhr = 0; pegel = 0f; return }
        if (linie == null && System.currentTimeMillis() - versucht > 3000) { versucht = System.currentTimeMillis(); linie = oeffnen() }
        if (hoertBis > 0) { val z = netz; if (z == null || z.anzahl > 0 || System.nanoTime() > hoertBis) hoertBis = 0L else { Thread.sleep(10); return } }
        melde.clear(); val wer = { m.gilt?.kennung as? PcSpur }; val n = m.rendern(puf, 960) { e -> if (e == Ereignis.UEBERGANG_BEGINNT) inBlende = true; if (e == Ereignis.UEBERGANG_FERTIG) inBlende = false; if (e != Ereignis.PUFFERT) { val w = wer(); ereignis(e, w) } }; nachsehen()
        if (n == 0) { if (m.laufend == null) { spielt = false; faden = 0f } else Thread.sleep(5); return }
        // Pause und Weiter ohne Knacken: kurz aus- und einblenden
        nacht.lauf(puf, n); val ziel = if (spielt) 1f else 0f; val l2 = laut * laut; var sp = 0f
        for (i in 0 until n) { faden = (faden + (if (ziel > faden) 1 else -1) / 1200f).coerceIn(0f, 1f); lautIst += (l2 - lautIst) * 0.002f; val g = faden * (if (netz != null) 1f else lautIst) * daempfung; netzB[2 * i] = puf[2 * i] * g; netzB[2 * i + 1] = puf[2 * i + 1] * g
            for (c in 0..1) { val x = puf[2 * i + c]; if (x > sp) sp = x; val v = (x * g * 32767f + (Math.random() - Math.random()).toFloat() * 0.5f).toInt().coerceIn(-32768, 32767); roh[4 * i + 2 * c] = v.toByte(); roh[4 * i + 2 * c + 1] = (v shr 8).toByte() } }
        pegel = maxOf(sp, pegel * 0.93f); val nz = netz; val l = if (nz != null) null else linie; val bp = bildPos; for (i in 0 until n) bild[((bp + i) and (bild.size - 1L)).toInt()] = (puf[2 * i] + puf[2 * i + 1]) * 0.5f; bildPos = bp + n
        if (nz != null) { val u = frisch; if (u.steht) u.weiter(System.nanoTime()); u.beginnen(System.nanoTime()); nz.geben(netzB, n); u.geben(n); val v = u.vorausMs(System.nanoTime()); if (v > 0) Thread.sleep(v) }
        else if (l != null) { var ab = 0; while (ab < n * 4) { val k = l.write(roh, ab, n * 4 - ab); if (k <= 0) { l.close(); linie = null; break }; ab += k } }
        else { val j = System.nanoTime(); if (uhr == 0L || j - uhr > 500_000_000L) uhr = j; uhr += n * 1_000_000_000L / RATE; val v = (uhr - System.nanoTime()) / 1_000_000; if (v > 0) Thread.sleep(v) }
        val nach = if (nz != null) verzugMs * RATE / 1000 else l?.let { x -> (x.bufferSize - x.available()) / 4 } ?: 0; bildNach = nach.toLong(); bildZeit = System.nanoTime()
        m.gilt?.let { positionMs = ((it.pos - nach).coerceAtLeast(0.0) * ((it.kennung as? PcSpur)?.tempo ?: 1f) * 1000 / RATE).toLong() }
        if (!spielt && faden <= 0f && l != null) { val bis = System.nanoTime() + 1_000_000_000L; while (l.available() < l.bufferSize && System.nanoTime() < bis && auftraege.isEmpty()) Thread.sleep(8); if (auftraege.isEmpty()) still() }
    }
}

/** Ablauf: Warteschlange, Übergänge, Hörzeit, gemerkte Stellen. Nur auf dem Oberflächen-Faden. */
object Spieler {
    val schlange = Warteschlange(); val motor = PcMotor { e, s -> Ort.oben { ereignis(e, s) } }
    var titel: Titel? = null; private set
    var spielt = false; private set
    val hoerer = ArrayList<() -> Unit>(); var hinweis: (String, (() -> Unit)?) -> Unit = { _, _ -> }
    private var spur: PcSpur? = null; private var naechste: PcSpur? = null; private var naechsteId = ""; private var marke = 0; private var pech = 0; private var gehoertMs = 0L; private var zuletzt = 0L; private var wartetPos = 0L
    val positionMs get() = if (spur == null) wartetPos else motor.positionMs
    val dauerMs: Long get() = spur?.let { s -> s.gesamt.takeIf { it > 0 }?.let { (it * s.tempo * 1000 / RATE).toLong() } } ?: titel?.dauerMs ?: 0
    private fun melden() = hoerer.toList().forEach { it() }

    fun beginnen() { motor.nacht.an = Einst.an("nacht", false); motor.laut = Einst.zahl("laut", 80) / 100f; motor.geraet = Einst.text("geraet"); motor.klang(Einst.zahl("bass", 0), Einst.zahl("mitte", 0), Einst.zahl("hoehen", 0))
        val l = Einst.text("schlange").split('\n').mapNotNull { Bib.wo(it) ?: Bib.titel["datei:$it"] }; if (l.isNotEmpty()) { schlange.setzen(l, Einst.zahl("schlangeStelle", 0), false); titel = schlange.jetzt; wartetPos = Einst.zahl("schlangeMs", 0).toLong() }
        javax.swing.Timer(250) { takt() }.start() }
    fun sichern() { Einst.setzen("schlange", schlange.titel.take(3000).joinToString("\n") { it.id }); Einst.setzen("schlangeStelle", schlange.stelle.coerceAtLeast(0)); Einst.setzen("schlangeMs", positionMs.toInt()); titel?.let { merke(it) } }

    fun spiele(alle: List<Titel>, i: Int = 0, mischen: Boolean = false) { val l = if (mischen) Stile.ohneWeg(alle, Bib.weg) else alle; if (l.isEmpty()) return; if (Bc.aufloesen(l) { n -> spiele(n, n.indexOfFirst { it.id == l.getOrNull(i)?.id }.coerceAtLeast(0), mischen) }) return; nachtSetzen(Nacht.ist(l)); val start = if (mischen) (l.indices).random() else i; schlange.setzen(l, start, mischen); pech = 0; starten(null, true) }
    /** Läuft ein Schlaf-Mix? Dann bleibt es leise, bis bewusst etwas anderes gestartet wird. */
    val nacht get() = motor.nacht.an
    private fun nachtSetzen(an: Boolean) { if (an && !nacht) hinweis("Schlaf-Mix: bleibt durchgehend leise", null); motor.nacht.an = an; Einst.setzen("nacht", an) }
    private fun nachtPruefen() { if (!nacht && schlange.stelle >= 0 && Nacht.ist(schlange.titel.drop(schlange.stelle))) nachtSetzen(true) }
    /** Was noch kommt, durch [l] ersetzen; das Laufende läuft weiter. */
    fun danach(l: List<Titel>) { val j = schlange.jetzt ?: return; if (Bc.aufloesen(l) { danach(it) }) return; val w = schlange.wiederholung; schlange.setzen(listOf(j) + l.filter { it.id != j.id }, 0, false); schlange.wiederholung = w; neuPlanen(); melden() }
    fun umschalten() { if (spielt) pause() else weiter() }
    private var pauseSeit = 0L
    fun pause() { if (spielt) pauseSeit = System.nanoTime(); spielt = false; motor.pause(); Anlage.halt(true); sichern(); melden() }
    fun weiter() { if (titel == null) return; if (spur == null) starten(wartetPos.takeIf { it > 0 }, true) else { spielt = true; motor.weiter(); Anlage.halt(false); melden() } }
    fun naechster() { if (schlange.weiter(true)) starten(null, true) }
    fun zurueck() { if (positionMs > 4000) springe(0) else if (schlange.zurueck()) starten(null, true) else springe(0) }
    fun gehe(i: Int) { pech = 0; schlange.gehe(i); starten(null, true) }
    fun springe(ms: Long) { if (titel == null) return; val d = dauerMs; starten(ms.coerceIn(0, maxOf(0, d - 500)), spielt, true) }
    fun mischen() { schlange.mischen(!schlange.zufall); neuPlanen(); melden() }
    fun wiederholen() { schlange.wiederholung = Wiederholung.entries[(schlange.wiederholung.ordinal + 1) % 3]; neuPlanen(); melden() }
    /** Direkt nach dem laufenden Titel oder ganz hinten. */
    fun dazu(l: List<Titel>, gleich: Boolean) { if (l.isEmpty() || Bc.aufloesen(l) { dazu(it, gleich) }) return; if (titel == null) { spiele(l); return }; if (gleich) schlange.alsNaechstes(l) else schlange.ansEnde(l); neuPlanen(); melden() }
    /** Ein Album wurde ausgeblendet: Was davon noch kommt, fliegt hinaus. Das Laufende darf zu Ende spielen. */
    fun ohneAlbum(ids: Set<String>) { val i = schlange.titel.indices.filter { it > schlange.stelle && schlange.titel[it].albumId in ids }; if (i.isEmpty()) return; for (x in i.reversed()) schlange.entfernen(x); neuPlanen(); melden() }
    fun entfernen(i: Int) { if (i == schlange.stelle) return; schlange.entfernen(i); neuPlanen(); melden() }
    fun verschieben(von: Int, nach: Int) { schlange.verschieben(von, nach); neuPlanen(); melden() }
    fun neuPlanen() { if (!motor.inBlende) { naechste = null; naechsteId = ""; motor.vormerken(null, null) } }

    /** Die Dateien liegen woanders: Was läuft, spielt vom neuen Ort weiter und gibt die alte Datei frei. */
    fun umziehen(f: (Titel) -> Titel, von: String) { val t = titel; val betroffen = t != null && spur != null && (Umzug.liegtIn(t.ort, von, !Ort.windows) || t.quelle == Quelle.PODCAST); schlange.ersetzen(f); val ms = positionMs; titel = t?.let(f); neuPlanen(); if (betroffen) starten(ms, spielt, true); sichern(); melden() }
    private fun merke(t: Titel) { if (t.wort) { val p = positionMs; if (p > folgeFertigAb(dauerMs)) Bib.gehoertSetzen(t, true) else if (p > 10_000) Bib.setzeStelle(t.id, p); return }; if (t.dauerMs < Einst.zahl("merkenAbMin", 15) * 60_000L) return; val p = positionMs; Bib.setzeStelle(t.id, if (p < 60_000 || p > dauerMs - 60_000) 0 else p) }
    private fun zuEnde(t: Titel) { if (t.wort) Bib.gehoertSetzen(t, true); Bib.setzeStelle(t.id, 0) }
    private fun tempo(t: Titel) = if (t.wort) Einst.zahl("podTempo", 100) / 100f else 1f
    fun tempoNeu() { val t = titel ?: return; if (t.wort && spur != null) springe(positionMs) }
    private fun abschliessen() { val t = titel ?: return; val s = (gehoertMs / 1000).toInt(); if (s >= 30 || t.dauerMs in 1..60_000 && s * 2000 > t.dauerMs) Bib.gehoertDazu(t, s); gehoertMs = 0 }
    private fun gain(t: Titel): Float { if (t.wort) return 1f; if (nacht) return Nacht.gain(Bib.angaben(t.id)); if (!Einst.an("gleichLaut", true)) return 1f; val l = Bib.angaben(t.id)?.lufs ?: return 1f; return if (l >= 0f) 1f else dbZuFaktor((Einst.zahl("zielLaut", -14) - l).coerceIn(-14f, 9f)) }
    private fun starten(ab: Long?, an: Boolean, sprung: Boolean = false) { val t = schlange.jetzt ?: return; nachtPruefen(); val n = ++marke; val stand = !spielt && System.nanoTime() - pauseSeit > 1_000_000_000L
        if (!sprung) { titel?.let { if (spur != null) merke(it) }; abschliessen() }; var pos = ab
        if (pos == null) Bib.stelleVon(t.id).let { if (it > 0 && (t.wort || t.dauerMs >= Einst.zahl("merkenAbMin", 15) * 60_000L)) { pos = maxOf(0, it - 3000); hinweis("Weiter bei ${zeit(it)}", null) } }
        titel = t; spielt = an; naechste = null; naechsteId = ""; motor.vormerken(null, null)
        val anfang = if (pos == null && Einst.blende.art != BlendArt.AUS) (Bib.angaben(t.id)?.anfang ?: 0).let { if (it > 800) it - 100L else 0L } else 0L
        Wort.lief(t); val s = PcSpur(t, (maxOf(pos ?: 0, anfang) * RATE / 1000 / tempo(t)).toLong(), gain(t), tempo(t)) { x, f -> Ort.oben { if (x === spur) fehler(t, f) else if (x === naechste) neuPlanen() } }; spur = s; wartetPos = pos ?: 0
        if (an && stand && box()) Anlage.neuAnsetzen()          // in der Anlage liegen noch Sekunden vom alten Lied
        if (an && !stand && !sprung && n > 1 && !t.wort && Einst.an("weichWechseln", true)) motor.wechseln(s) { alt, ms -> planenUmschalten(Einst.blende, Bib.angaben(alt.titel.id), Bib.angaben(t.id), ms, s.stimme.pos.toLong(), pos == null) } else motor.starten(s, an)
        Ort.echo("Spielt ${t.name} ab ${pos ?: 0}"); Ansehen.vorziehen(t); if (box() && an && !stand) Anlage.halt(false); melden() }
    private fun box() = Anlage.box != null
    private fun fehler(t: Titel, f: String) { hinweis("${t.name}: $f", null); if (++pech < 5 && spielt && schlange.weiter(true)) starten(null, true) else { spielt = false; spur = null; motor.halt(); melden() } }

    /** Endet ein Lied genau dann, wenn das vorbereitete nächste ausfällt oder getauscht wird, wartet sonst jeder auf den anderen: Stille, und angezeigt bleibt das alte. */
    private var verlorenSeit = 0
    private fun aufholen() { val s = spur; if (!spielt || s == null || !motor.verloren(s)) { verlorenSeit = 0; return }; if (++verlorenSeit < 3) return; verlorenSeit = 0; Ort.echo("Ton-Kern war weiter als ${s.titel.name}"); naechste = null; naechsteId = ""; ereignis(Ereignis.ENDE, s) }
    private fun takt() { val j = System.currentTimeMillis(); aufholen(); if (spielt) { BcHoeren.still(); ScHoeren.still(); NextoryTon.still() }; schlafPruefen(j); if (spielt && positionMs / 15_000 != merkTakt) { merkTakt = positionMs / 15_000; titel?.takeIf { it.wort }?.let { merke(it) } }; if (spielt && positionMs > 5000) pech = 0; if (spielt && zuletzt > 0) { gehoertMs += (j - zuletzt).coerceAtMost(1000); vorbereiten() }; zuletzt = j; if (spielt) for (h in uhr.toList()) h() }
    private var merkTakt = 0L
    // ---- Einschlafen ----
    var schlafBis = 0L; private set
    var schlafNachTitel = false; private set
    /** Minuten; 0 = aus, -1 = nach diesem Titel. */
    fun schlafen(min: Int) { motor.daempfung = 1f; schlafNachTitel = min == -1; schlafBis = if (min > 0) System.currentTimeMillis() + min * 60_000L else 0; hinweis(if (min > 0) "Die Musik blendet in $min Minuten aus" else if (min < 0) "Pause nach diesem Titel" else "Einschlaf-Timer aus", null); melden() }
    private fun schlafPruefen(j: Long) { if (schlafBis <= 0) return; val r = schlafBis - j; motor.daempfung = if (r < 45_000) (r / 45_000f).coerceIn(0f, 1f).let { it * it } else 1f; if (r <= 0) { schlafBis = 0; if (spielt) pause(); javax.swing.Timer(1500) { motor.daempfung = 1f }.apply { isRepeats = false; start() } } }
    /** Nur für Anzeigen, die mit der Zeit laufen. */
    val uhr = ArrayList<() -> Unit>()
    private fun vorbereiten() { val j = titel ?: return; val s = spur ?: return; val n = schlange.kommt ?: return; if (motor.inBlende) return; val rest = dauerMs - positionMs; val b = Einst.blende; if (positionMs > 3000) Ansehen.vorziehen(n)
        if (rest > (b.sekunden + 14) * 1000L || naechsteId == n.id || dauerMs <= 0) return; naechsteId = n.id; val a = Bib.angaben(j.id)
        var p = if (j.wort || n.wort) null else planen(b, a, Bib.angaben(n.id), dauerMs, j.albumId == n.albumId && n.nr == j.nr + 1)
        if (p != null && p.dauer > 0 && a != null && s.gesamt > 0) { val d = s.gesamt - a.dauer.toLong() * RATE / 1000; if (Math.abs(d) > RATE / 20) p = p.copy(startA = p.startA + d) }
        val hier = positionMs * RATE / 1000 + RATE; val ende = dauerMs * RATE / 1000; if (p != null && p.dauer > 0 && p.startA < hier) p = if (ende - hier < RATE / 2) Plan(0, 0, p.startB) else Plan(hier, minOf(p.dauer.toLong(), ende - hier).toInt(), p.startB, grund = "gekürzt")
        val plan = p ?: Plan(0, 0); val sp = PcSpur(n, plan.startB, gain(n), tempo(n)) { x, _ -> Ort.oben { if (x === naechste) { naechste = null; motor.vormerken(null, null); Ort.echo("Lässt sich nicht vorbereiten: ${n.name}") } } }; naechste = sp; motor.vormerken(sp, plan); Ort.echo("Geplant ${plan.grund} ${plan.dauer * 1000L / RATE} ms bei ${plan.startA * 1000 / RATE}") }
    private fun ereignis(e: Ereignis, s: PcSpur?) { when (e) {
        Ereignis.WECHSEL -> { if (s == null || s !== naechste) return; titel?.let { zuEnde(it) }; abschliessen(); Wort.lief(s.titel); if (schlange.kommt?.id == s.titel.id) schlange.weiter(false); spur = s; titel = s.titel; naechste = null; naechsteId = ""; pech = 0; Ort.echo("Wechsel ${s.titel.name}"); if (schlafNachTitel) { schlafNachTitel = false; pause(); hinweis("Gute Nacht", null) }; melden() }
        Ereignis.ENDE -> { if (s != null && s !== spur) return; if (naechste != null) return; titel?.let { zuEnde(it) }; abschliessen(); if (schlafNachTitel) { schlafNachTitel = false; spielt = false; spur = null; wartetPos = 0; melden(); return }; if (spielt && schlange.weiter(false)) starten(null, true) else { spielt = false; spur = null; wartetPos = 0; Ort.echo("Ende"); melden() } }
        else -> { } } }
    fun angabenDa(t: Titel) { spur?.takeIf { it.titel.id == t.id }?.let { motor.gain(it, gain(t)) }; if (naechsteId.isNotEmpty() && t.id == naechsteId && dauerMs - positionMs > (Einst.blende.sekunden + 4) * 1000L) neuPlanen(); melden() }
}
fun zeit(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

/** Sieht Lieder im Hintergrund an (Tempo, Tonart, Lautheit) – Grundlage für gute Übergänge und die Genre-Knöpfe. */
object Ansehen {
    private val vorn = java.util.concurrent.LinkedBlockingDeque<Titel>(); private val pech = ConcurrentHashMap.newKeySet<String>(); private val dran = ConcurrentHashMap.newKeySet<String>(); private val arbeiter = java.util.concurrent.atomic.AtomicInteger(); private val erledigt = java.util.concurrent.atomic.AtomicInteger()
    /** „Schnell“ nimmt fast alle Kerne, „Schonend“ einen halben. Läuft Musik, bleibt auch bei „Schnell“ die Hälfte frei. */
    val schnell get() = scan || Einst.text("analyseArt", "schonend") == "schnell"
    /** Die ganze Sammlung in einem Rutsch, mit fast allen Kernen. Geht nach einem Neustart weiter, bis alles fertig ist. */
    val scan get() = Einst.an("scan", false); private var scanAb = 0L; private var scanWar = 0
    fun alles(mit: List<Titel> = emptyList()) { Einst.setzen("scan", true); scanAb = System.currentTimeMillis(); scanWar = erledigt.get(); wuenschen(mit); anstossen() }
    fun scanAus() { Einst.setzen("scan", false); vorn.clear() }
    fun fertigeZahl() = erledigt.get(); fun offeneZahl() = offen() + vorn.size
    private fun restZeit(rest: Int): String { val n = erledigt.get() - scanWar; if (!scan || n < 12 || scanAb == 0L) return ""; val min = (System.currentTimeMillis() - scanAb) * rest / n / 60_000; return if (min < 2) ", gleich fertig" else if (min < 90) ", noch etwa $min Min" else ", noch etwa ${(min + 30) / 60} Std" }
    private fun soll(): Int { val k = Runtime.getRuntime().availableProcessors(); return if (!schnell) 1 else if (Spieler.spielt) (k / 2).coerceIn(1, 8) else (k - 1).coerceIn(1, 12) }
    /** Mit der jetzigen Fassung angehört? Was eine ältere wusste, gilt weiter, bis der Titel wieder dran war. */
    private fun kennt(t: Titel) = !veraltet(Bib.angaben(t.id), t.quelle == Quelle.LOKAL)
    private fun fehlt(t: Titel) = t.quelle == Quelle.LOKAL && t.id !in pech && !kennt(t)
    private fun offen(): Int = Bib.titel.values.count { fehlt(it) }
    /** Diese Titel nebenbei vor allen anderen: aus ihnen wurde eben gewürfelt. */
    @Volatile private var bald: List<Titel> = emptyList()
    fun zuerst(l: List<Titel>) { bald = l.filter { fehlt(it) }; if (bald.isNotEmpty()) anstossen() }
    fun wuenschen(l: List<Titel>) { for (t in l) if (!kennt(t) && t.id !in pech && vorn.none { it.id == t.id }) vorn.addLast(t); if (l.isNotEmpty()) anstossen() }
    fun vorziehen(t: Titel) { if (t.wort || kennt(t) || t.id in pech || vorn.peekFirst()?.id == t.id) return; vorn.addFirst(t); anstossen() }
    @Synchronized fun anstossen() { while (arbeiter.get() < soll()) { arbeiter.incrementAndGet(); Thread({ try { lauf() } finally { arbeiter.decrementAndGet() } }, "mukke-analyse").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() } } }
    /** Nächster Titel; jeder nur einmal, auch wenn mehrere zugleich fragen. */
    @Synchronized private fun nimm(): Pair<Titel, Boolean>? { while (true) { val t = vorn.pollFirst() ?: break; if (!kennt(t) && dran.add(t.id)) return Pair(t, true) }
        if (Umziehen.laeuft || !Einst.an("analyse", true) && !scan || arbeiter.get() > soll()) return null; val taugt = { t: Titel -> fehlt(t) && t.id !in dran && !Bib.nurCloud(java.io.File(t.ort)) }; return (bald.firstOrNull(taugt) ?: Bib.titel.values.firstOrNull { Bib.angaben(it.id) == null && taugt(it) } ?: Bib.titel.values.firstOrNull(taugt))?.also { dran += it.id }?.let { Pair(it, false) } }
    private fun lauf() { while (true) { val (t, eilt) = nimm() ?: break
        val rest = (offen() + vorn.size).coerceAtLeast(1); if (scan && scanAb == 0L) { scanAb = System.currentTimeMillis(); scanWar = erledigt.get() }; val f = erledigt.get(); Taetigkeit.setze("analyse", "Analysiert Songs: ${f + 1} von ${f + rest}${restZeit(rest)}", f / (f + rest).toFloat())
        try { val a = Analyse(t.dauerMs, TempoHinweis.aus(t.name, Bib.marken(t))); var n = 0L; var ab = System.nanoTime(); var seit = 0L
            dekodieren(if (t.quelle == Quelle.BANDCAMP) BcPuffer.holen(t) else Strom.adresse(t), 0, { true }) { b, k -> a.dazu(b, k); n += k; seit += k; if (seit > RATE * 2) { seit = 0; if (!schnell) Ort.rast(ab, if (eilt) 0.5 else if (Spieler.spielt) 5.0 else 3.0); ab = System.nanoTime() }; true }
            if (n < RATE * 3) throw IllegalStateException(); Bib.angabenSetzen(t, a.fertig()); erledigt.incrementAndGet(); Ort.oben { Spieler.angabenDa(t) } } catch (_: Exception) { pech += t.id } finally { dran -= t.id } }
        if (arbeiter.get() <= 1) { if (scan && offen() == 0 && vorn.isEmpty()) { Einst.setzen("scan", false); val g = Bib.genresRechnen(); Abgleichen.analysenFertig(); Ort.oben { Spieler.hinweis("Alles analysiert: ${g.je.size - g.offen} von ${g.je.size} Songs haben ein Genre", null); Bib.melden() } }; erledigt.set(0); scanAb = 0; scanWar = 0; Taetigkeit.weg("analyse") } }
}
