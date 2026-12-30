package de.gansklebrig.mukke

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.widget.Toast
import java.util.concurrent.CopyOnWriteArrayList

/** Der Spieler: weiß, was läuft und was kommt, und lässt den [Motor] arbeiten. Alles auf dem Haupt-Faden. */
class Spieler(private val ctx: Context) {
    val schlange = Warteschlange()
    val motor = Motor(ctx) { e, s -> App.haupt.post { ereignis(e, s) } }.also { it.nacht.an = App.einst.nacht }
    val hoerer = CopyOnWriteArrayList<() -> Unit>()
    private val am = ctx.getSystemService(AudioManager::class.java)
    private val e get() = App.einst

    var titel: Titel? = null; private set
    var spielt = false; private set
    var laedt = false; private set
    /** Grund des letzten geplanten Übergangs, für die Anzeige. */
    var uebergang = ""; private set
    var hinweis: String? = null
    var box: Box? = null; private set
    private var spur: Spur? = null
    private var naechste: Spur? = null; private var naechsteId = ""
    private var marke = 0
    private var pechFolge = 0
    private var gehoertMs = 0L; private var gehoertBis = 0L; private var tickAlt = 0L; private var gezaehlt = false
    private var wartetPos = 0L                    // Stelle, falls noch nichts geöffnet ist
    private val stroeme = LinkedHashMap<String, StromDatei>()

    init {
        motor.schleifeSprung = { a -> starten(a, true) }
    }

    /** Der halbsekündliche Takt läuft nur, wenn etwas spielt oder die App offen ist. */
    private var taktAn = false
    private val takt = object : Runnable { override fun run() { tick(); if (spielt || laedt || zeiger != null) App.haupt.postDelayed(this, 500) else { taktAn = false; App.echo("Takt aus") } } }
    private fun taktWecken() { if (!taktAn && (spielt || laedt || zeiger != null)) { taktAn = true; App.haupt.post(takt) } }

    fun melden() { taktWecken(); hoerer.forEach { it() } }

    val dauerMs: Long get() { val t = titel ?: return 0; val s = spur?.takeIf { it.titel.id == t.id }; if (s != null && s.gesamt > 0) return s.gesamt * 1000 / RATE
        // Podcast-Verzeichnisse nennen oft gar keine Länge oder eine ohne die eingesetzte Werbung
        val datei = (s?.laenge ?: 0) * 1000 / RATE; return if (t.wort) maxOf(t.dauerMs, datei) else t.dauerMs.takeIf { it > 0 } ?: App.bib.angaben(t.id)?.dauer?.toLong()?.takeIf { it > 0 } ?: datei }
    val positionMs: Long get() = if (spur == null || laedt) wartetPos else motor.positionMs

    // ---- Bedienen ----
    fun spiele(alle: List<Titel>, start: Int = 0, zufall: Boolean = false) { val liste = if (zufall) Stile.ohneWeg(alle, App.bib.weg) else alle
        if (liste.isEmpty()) { hinweis("Hier ist noch nichts drin"); return }
        // Doppeltipp: dasselbe nochmal innerhalb eines Augenblicks ist nie gemeint
        val jetzt = android.os.SystemClock.elapsedRealtime(); val was = "${liste.size}|${liste[start.coerceIn(liste.indices)].id}|$zufall"; if (was == startWas && jetzt - startZeit < 700) return; startWas = was; startZeit = jetzt
        val rueck = if (handarbeit && schlange.titel.size - schlange.stelle > 1) sichern() else null; handarbeit = false
        schlange.setzen(liste, if (zufall) (liste.indices).random() else start, zufall); e.zufall = zufall
        nachtSetzen(Nacht.ist(liste)); pechFolge = 0; starten(null, true)
        if (rueck != null) hinweis("Deine Warteschlange wurde ersetzt", rueck)
    }
    private var startWas = ""; private var startZeit = 0L
    // ---- Schutz vor versehentlichem Tippen: Stand merken und mit „Rückgängig“ genau dorthin zurück ----
    /** true, sobald die Warteschlange von Hand zusammengestellt wurde – dann ist sie es wert, zurückgeholt zu werden. */
    private var handarbeit = false
    private fun sichern(): () -> Unit { val s = schlange.stand(); val h = handarbeit; val ms = positionMs; val lief = spielt || laedt; val na = e.nacht; return { schlange.zurueckZu(s); if (na != e.nacht) nachtSetzen(na); e.zufall = s.zufall; handarbeit = h; pechFolge = 0; starten(ms.takeIf { it > 1500 }, lief) } }
    /** In langen Sets ist ein Fehltipp teuer: anbieten, an die alte Stelle zurückzugehen. */
    private fun langerSprung(f: () -> Unit) { val t = titel; val ms = positionMs; val lang = zeiger != null && t != null && dauerMs >= 10 * 60_000L && ms > 60_000; val r = if (lang) sichern() else null
        f(); if (r != null && (titel?.id != t?.id || Math.abs(wartetPos - ms) > 60_000)) hinweis("Du warst bei ${zeitText(ms)}", r) }
    fun springeVonHand(ms: Long) = langerSprung { springe(ms) }
    fun gehe(i: Int) { pechFolge = 0; schlange.gehe(i); starten(null, true) }
    fun umschalten() { if (spielt) pause() else weiter() }
    fun weiter() {
        val t = titel ?: schlange.jetzt ?: return
        if (spur == null && !laedt) { starten(wartetPos.takeIf { it > 0 && t.id == titel?.id }, true); return }
        if (!fokus()) return
        schlafVorbei()
        if (laedt) { startSpielen = true; spielt = true; Dienst.sicherstellen(ctx); melden(); boxWeiter(); return }          // wird gerade geöffnet: es spielt, sobald es da ist
        spielt = true; motor.spielen(); Dienst.sicherstellen(ctx); melden(); boxWeiter()
    }
    private fun boxWeiter(neu: Boolean = false) {
        boxDa = android.os.SystemClock.elapsedRealtime(); if (boxVerloren) { boxVerloren = false; box?.let { ausgeben(it); return } }
        // nach kurzer Pause macht die Anlage einfach weiter; nach langer hat sie die Verbindung meist abgebaut, dann neu starten
        box?.let { b -> if (motor.netzStill) { motor.netzStill = false; val aus = android.os.SystemClock.elapsedRealtime() - boxPause
            // ein anderes Lied nach einer Pause: In der Anlage liegen noch Sekunden vom alten, die will niemand mehr hören
            if (neu && aus > 1000) { motor.ausgabe(Sender()); ausgeben(b) } else if (aus > 25_000) ausgeben(b) else App.im { try { Dlna.weiter(b); zweitBox?.let { Dlna.weiter(it) } } catch (_: Exception) { App.haupt.post { if (box == b) ausgeben(b) } } } } }
    }
    fun pause(vonHand: Boolean = true) { if (vonHand) fokusWieder = false; if (!spielt) return; spielt = false; if (laedt) startSpielen = false; motor.pause(); merken(); melden()
        // die Anlage selbst anhalten: sonst spielt sie erst ihren Vorrat von einigen Sekunden zu Ende
        box?.let { b -> motor.netzStill = true; boxPause = android.os.SystemClock.elapsedRealtime(); App.im { try { Dlna.pause(b); zweitBox?.let { Dlna.pause(it) } } catch (_: Exception) { motor.netzStill = false } } } }
    fun naechster() = langerSprung { if (schlange.weiter(true)) starten(null, spielt || laedt) else hinweis("Das war der letzte Titel") }
    fun zurueck() = langerSprung { if (positionMs > 4000 || !schlange.zurueck()) springe(0) else starten(null, spielt || laedt) }
    fun springe(ms: Long, vonHand: Boolean = true) {
        val d = dauerMs; val z = if (d > 0) ms.coerceIn(0, (d - 500).coerceAtLeast(0)) else ms.coerceAtLeast(0)          // Länge unbekannt: nicht an den Anfang werfen
        if (titel == null) return
        if (vonHand) werbungLassen(z)
        starten(z, spielt || laedt, nurSprung = true)
    }
    /** Ein Stück vor oder zurück im laufenden Titel. */
    fun spule(ms: Long) { if (titel != null) springe(positionMs + ms) }
    // ---- Kapitel ----
    var kapitel: List<Kapitel> = emptyList(); private set
    private var kapitelVon = ""; private var kapitelNr = -1; private val lassen = HashSet<Long>()
    val kapitelJetzt: Kapitel? get() = kapitel.getOrNull(Kapitelwerk.bei(kapitel, positionMs))
    private fun kapitelHolen(t: Titel) { if (kapitelVon == t.id) return; kapitelVon = t.id; kapitel = emptyList(); kapitelNr = -1; lassen.clear()
        if (!t.wort && t.quelle != Quelle.LOKAL) return
        App.im { val l = App.podcasts.kapitel(t); if (l.size > 1) App.haupt.post { if (kapitelVon == t.id) { kapitel = l; App.echo("Kapitel ${t.name}: ${l.size}"); melden() } } } }
    /** Wer von Hand in eine Werbung springt, will sie hören. */
    private fun werbungLassen(ms: Long) { var i = Kapitelwerk.bei(kapitel, ms); while (i >= 0 && kapitel.getOrNull(i)?.werbung == true) lassen += kapitel[i++].ms }
    private fun kapitelPruefen() { if (kapitel.isEmpty()) return; val p = positionMs
        if (e.werbungWeg) Kapitelwerk.nachWerbung(kapitel, p, lassen)?.let { z -> springe(z, false); hinweis("Werbung übersprungen") { springe(p) }; return }
        val n = Kapitelwerk.bei(kapitel, p); if (n != kapitelNr) { kapitelNr = n; melden() } }

    // ---- Je Ausgang merken: Lautstärke und Klang ----
    private var ausgangJetzt = ""; private var ausgangSeit = 0L; private var ausgangOffen = false; private var lautZuletzt = -1; private var lautSeit = 0L
    private fun ausgangWer(): String = box?.let { Ausgaenge.schluessel("box", it.name) } ?: geraet().let { g -> when (g?.type) { null -> "handy:Lautsprecher"; AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 -> Ausgaenge.schluessel("bt", "${g.productName}"); AudioDeviceInfo.TYPE_USB_HEADSET -> Ausgaenge.schluessel("usb", "${g.productName}"); else -> "kabel:Kopfhörer" } }
    private fun klangWer() = if (e.ausgangMerken) ausgangWer() else "alle:Alle"
    @Synchronized private fun ausgangSichern(wer: String, f: (Ausgang) -> Ausgang) { val alt = Ausgaenge.lesen(e.ausgaenge)[wer] ?: Ausgang(); val neu = f(alt); if (neu != alt) e.ausgaenge = Ausgaenge.setzen(e.ausgaenge, wer, neu) }
    val klang: Ausgang get() = Ausgaenge.lesen(e.ausgaenge)[klangWer()] ?: Ausgang()
    fun klangSetzen(bass: Int, mitte: Int, hoehen: Int, merken: Boolean = true) { motor.klang(bass, mitte, hoehen); if (merken) { ausgangSichern(klangWer()) { it.copy(bass = bass, mitte = mitte, hoehen = hoehen) }; App.echo("Klang ${klangWer()} $bass $mitte $hoehen"); melden() } }
    fun klangLaden() { klang.let { motor.klang(it.bass, it.mitte, it.hoehen) } }
    /** Lautstärke einer Anlage stellen und merken (Hintergrund). */
    private val gruppe = LautGruppe()
    /** Stellt eine Anlage. Gehört sie zur gekoppelten Gruppe, bleiben die anderen auf ihrem eigenen Wert. */
    fun boxLaut(b: Box, v: Int) { val h = box; val m = mitspieler; if (h != null && m.isNotEmpty() && (b.ort == h.ort || m.any { it.ort == b.ort })) gruppe.stellen(h, m, b, v) else Dlna.lautstaerkeSetzen(b, v); boxLautMerken(b, v) }
    /** Wie laut die Anlagen gerade sind; wer nicht antwortet, fehlt (Hintergrund). */
    fun boxenLaut(l: List<Box>): Map<String, Int> { val h = box; val m = mitspieler; val g = if (h != null && m.isNotEmpty()) gruppe.lesen(h, m) else emptyMap(); val o = HashMap<String, Int>(); for (b in l) (g[b.ort] ?: try { Dlna.lautstaerke(b) } catch (_: Exception) { null })?.let { o[b.ort] = it }; return o }
    private fun boxLautMerken(b: Box, v: Int) { if (e.ausgangMerken && v in 1..100) ausgangSichern(Ausgaenge.schluessel("box", b.name)) { it.copy(laut = v) } }
    private fun ausgangPruefen(jetzt: Long) {
        val k = ausgangWer()
        if (k != ausgangJetzt) { val war = ausgangJetzt.ifEmpty { e.ausgangZuletzt }; ausgangJetzt = k; ausgangSeit = jetzt; lautZuletzt = -1; ausgangOffen = k != war && box == null && !k.startsWith("handy:"); if (k != war) e.ausgangZuletzt = k; klangLaden(); melden() }
        // Android braucht nach dem Verbinden einen Augenblick, bis seine eigene Lautstärke steht
        if (!e.ausgangMerken || !spielt || box != null || jetzt - ausgangSeit < 1500) return
        val v = handyLaut()
        if (ausgangOffen) { ausgangOffen = false; val g = Ausgaenge.lesen(e.ausgaenge)[k]?.laut ?: -1
            if (g > 0 && kotlin.math.abs(g - v) >= 2) { handyLautSetzen(g); hinweis("${lokalName()}: Lautstärke ${g / 2} % wie beim letzten Mal") { handyLautSetzen(v) } }; return }
        if (v != lautZuletzt) { lautZuletzt = v; lautSeit = jetzt } else if (lautSeit > 0 && jetzt - lautSeit > 2500) { lautSeit = 0; if (v > 0) ausgangSichern(k) { it.copy(laut = v) } }
    }

    /** Kapitel laufen immer der Reihe nach; Zufall und Wiederholen gelten nur für Musik. */
    private fun imBuch(): Boolean { val b = titel?.istKapitel == true; if (b) hinweis("Hörbücher laufen immer der Reihe nach"); return b }
    fun mischen(an: Boolean) { if (imBuch()) return; schlange.mischen(an); e.zufall = an; naechstesNeu(); melden() }
    fun wiederholen() { if (imBuch()) return; schlange.wiederholung = Wiederholung.entries[(schlange.wiederholung.ordinal + 1) % 3]; e.wiederholung = schlange.wiederholung.name; naechstesNeu(); melden() }
    private var dazuWas = ""; private var dazuZeit = 0L
    private fun doppelt(l: List<Titel>): Boolean { val j = android.os.SystemClock.elapsedRealtime(); val w = l.joinToString("|") { it.id }; val d = w == dazuWas && j - dazuZeit < 700; dazuWas = w; dazuZeit = j; return d || l.isEmpty() }
    /** Ein Album wurde ausgeblendet: Was davon noch kommt, fliegt aus der Warteschlange. Das Laufende darf zu Ende spielen. */
    fun ohneAlbum(ids: Set<String>) { val i = schlange.titel.indices.filter { it > schlange.stelle && schlange.titel[it].albumId in ids }; if (i.isEmpty()) return; for (x in i.reversed()) schlange.entfernen(x); naechstesNeu(); melden() }
    fun alsNaechstes(l: List<Titel>) { if (doppelt(l)) return; handarbeit = true; val leer = schlange.jetzt == null; schlange.alsNaechstes(l); naechstesNeu(); if (leer) starten(null, true) else hinweis(if (l.size == 1) "Kommt als Nächstes" else "${l.size} Titel kommen als Nächstes"); melden() }
    /** Einmal Schlaf-Mix, bleibt es leise, bis bewusst etwas anderes gestartet wird – auch wenn dahinter noch Lautes in der Schlange steht. */
    private fun nachtSetzen(an: Boolean) { if (e.nacht != an) App.echo("Nacht $an"); e.nacht = an; motor.nacht.an = an; if (an) hinweis("Schlaf-Mix: bleibt durchgehend leise") }
    /** Der Mix wurde hinten angehängt und ist jetzt dran. */
    private fun nachtPruefen() { if (!e.nacht && schlange.stelle >= 0 && Nacht.ist(schlange.titel.drop(schlange.stelle))) { nachtSetzen(true); spur?.let { motor.gain(it, gain(it.titel)) } } }
    fun ansEnde(l: List<Titel>) { if (doppelt(l)) return; handarbeit = true; val leer = schlange.jetzt == null; schlange.ansEnde(l); naechstesNeu(); if (leer) starten(null, true) else hinweis(if (l.size == 1) "„${l[0].name}“ kommt ans Ende der Warteschlange" else "${l.size} Titel ans Ende der Warteschlange gestellt") { endeWeg(l) }; melden() }
    private fun endeWeg(l: List<Titel>) { val t = schlange.titel; if (t.size > l.size && schlange.stelle < t.size - l.size && t.takeLast(l.size).map { it.id } == l.map { it.id }) { repeat(l.size) { schlange.entfernen(schlange.titel.size - 1) }; naechstesNeu(); melden() } }
    fun entfernen(i: Int) { val t = schlange.titel.getOrNull(i) ?: return; val war = schlange.stelle == i; schlange.entfernen(i); if (war) { if (schlange.jetzt != null) starten(null, spielt) else halt() } else naechstesNeu(); melden()
        if (!war || schlange.jetzt != null) hinweis("„${t.name}“ aus der Warteschlange genommen") { schlange.ansEnde(listOf(t)); schlange.verschieben(schlange.titel.size - 1, i.coerceAtMost(schlange.titel.size - 1)); naechstesNeu(); melden() } }
    fun verschieben(a: Int, b: Int) { handarbeit = true; schlange.verschieben(a, b); naechstesNeu(); melden() }
    /** Was noch kommt, durch [l] ersetzen. */
    fun danach(l: List<Titel>) { val j = schlange.jetzt ?: return; val s = schlange.stand(); val w = schlange.wiederholung; schlange.setzen(listOf(j) + l.filter { it.id != j.id }, 0, false); schlange.wiederholung = w; e.zufall = false; naechstesNeu(); hinweis("${l.size} passende Titel kommen danach") { ordnungZurueck(s, j) }; melden() }
    private fun ordnungZurueck(s: Warteschlange.Stand, j: Titel) { if (schlange.jetzt?.id == j.id) { schlange.zurueckZu(s); e.zufall = s.zufall; naechstesNeu(); melden() } else hinweis("Inzwischen läuft schon der nächste Titel") }
    /** Den Rest der Warteschlange nach Tempo und Tonart ordnen. */
    fun flussOrdnen() { val j = schlange.jetzt ?: return; val rest = schlange.titel.drop(schlange.stelle + 1); App.im { val o = Mischung.flussOrdnen(listOf(j) + rest, { App.bib.angaben(it) }, j); App.oben { if (schlange.jetzt?.id != j.id) return@oben; val s = schlange.stand(); schlange.setzen(o, 0, false); e.zufall = false; naechstesNeu(); hinweis("Nach Tempo und Tonart geordnet") { ordnungZurueck(s, j) }; melden() } } }
    fun halt() { marke++; spielt = false; laedt = false; motor.halt(); spur = null; naechste = null; naechsteId = ""; titel = schlange.jetzt; wartetPos = 0; melden() }
    /** Nach geänderten Einstellungen: Übergang neu planen. */
    fun naechstesNeu() { if (motor.inBlende) return; if (naechsteId.isNotEmpty()) { naechsteId = ""; naechste = null; motor.vormerken(null, null) }; uebergang = ""; vorladenId = "" }
    fun lautstaerkeNeu() { spur?.let { motor.gain(it, gain(it.titel)) }; naechstesNeu() }

    /** Die offene App zeigt Hinweise selbst an (mit „Rückgängig“, wenn es eins gibt); sonst als Toast. */
    var zeiger: ((String, (() -> Unit)?) -> Unit)? = null; set(v) { field = v; taktWecken() }
    fun hinweis(s: String, rueck: (() -> Unit)? = null) { hinweis = s; App.echo("Hinweis $s"); zeiger?.let { it(s, rueck) } ?: Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show() }

    // ---- Öffnen ----
    private var startSpielen = true

    private fun eingabe(t: Titel): Eingabe {
        App.bib.offlineDatei(t)?.let { return Eingabe.Datei(it) }
        App.bib.zwilling(t)?.let { return Eingabe.Inhalt(Uri.parse(it.ort)) }
        Puffer.vorhanden(t.id)?.let { return Eingabe.Datei(it) }
        synchronized(stroeme) {
            stroeme[t.id]?.let { if (it.offen) return Eingabe.Strom(it); stroeme.remove(t.id); it.close() }
            if (!App.quellen.netzDa()) throw QuellFehler("Kein Netz – „${t.name}“ ist nicht auf dem Handy")
            if (e.streamWlan && !App.quellen.wlan()) throw QuellFehler("Streamen ist auf WLAN begrenzt (Einstellungen)")
            val s = StromDatei(Puffer.datei(t.id), { neu -> App.quellen.strom(t, neu) }) { Puffer.aufraeumen(); App.analyse.vorziehen(t) }
            stroeme[t.id] = s
            while (stroeme.size > 3) { val k = stroeme.keys.first { it != titel?.id && it != t.id }; stroeme.remove(k)?.close() }
            return Eingabe.Strom(s)
        }
    }

    private fun gain(t: Titel): Float {
        if (e.nacht) return Nacht.gain(App.bib.angaben(t.id))
        if (!e.gleichLaut) return 1f
        val a = App.bib.angaben(t.id) ?: return 1f
        var l = a.lufs
        // läuft ein Album am Stück, bleibt sein innerer Lautstärke-Verlauf erhalten
        val i = schlange.titel.indexOfFirst { it.id == t.id }
        if (listOf(schlange.titel.getOrNull(i - 1), schlange.titel.getOrNull(i + 1)).any { it != null && it.albumId == t.albumId }) {
            val w = App.bib.alben[t.albumId]?.let { App.bib.titelVon(it) }?.mapNotNull { App.bib.angaben(it.id)?.lufs }?.filter { it < 0 } ?: emptyList(); if (w.size > 1) l = w.average().toFloat()
        }
        return if (l >= 0f) 1f else dbZuFaktor((e.zielLaut - l).coerceIn(-14f, 9f))
    }

    /** Öffnet den aktuellen Titel der Schlange. [ab] null = von vorn (oder gemerkte Stelle). */
    private fun starten(ab: Long?, spielen: Boolean, nurSprung: Boolean = false) {
        val t = schlange.jetzt ?: return
        val m = ++marke
        if (spielen && !spielt) schlafVorbei()
        if (!nurSprung) { if (!laedt && spur?.titel?.id == titel?.id) titel?.let { stelleMerken(it) }; abschliessen(); motor.schleifeA = -1; motor.schleifeB = -1; gehoertMs = 0; gezaehlt = false }
        var pos = ab
        if (pos == null && merkt(t)) App.bib.stelle(t.id).let { if (it > merkenVon(t)) { pos = it - 3000; hinweis("Weiter bei ${zeitText(it)}") } }
        nachtPruefen(); kapitelHolen(t); titel = t; laedt = true; startSpielen = spielen; spielt = spielen; wartetPos = pos ?: 0
        naechste = null; naechsteId = ""; uebergang = ""; vorladenId = ""; motor.vormerken(null, null)
        if (spielen) { if (!fokus()) { spielt = false; startSpielen = false }; Dienst.sicherstellen(ctx); if (spielt) boxWeiter(true) }
        melden()
        App.eilig.execute {
            try {
                val e = eingabe(t); val anfang = if (pos == null && this.e.blende.art != BlendArt.AUS) (App.bib.angaben(t.id)?.anfang ?: 0).let { if (it > 800) it - 100L else 0L } else 0L
                val s = Spur(t, e, maxOf(pos ?: 0, anfang) * RATE / 1000, gain(t), m) { sp, f -> App.haupt.post { gescheitert(sp, f) } }
                App.haupt.post {
                    if (m != marke) { s.schliessen(); return@post }
                    spur = s; laedt = false; s.fehlschlag?.let { gescheitert(s, it); return@post }; tempoPassend()
                    if (startSpielen && !nurSprung && this.e.weichWechseln) motor.wechseln(s) { alt, ms -> if (t.wort || alt.titel.wort) Plan(0, RATE * 3 / 4, s.stimme.pos.toLong(), grund = "Gesprochenes") else planenUmschalten(this.e.blende, App.bib.angaben(alt.titel.id), App.bib.angaben(t.id), ms, s.stimme.pos.toLong(), pos == null) }
                    else motor.starten(s, startSpielen)
                    App.echo("Spielt ${t.name} ab ${pos ?: 0}"); App.podcasts.buchLief(t); App.analyse.vorziehen(t); melden(); merken()
                }
            } catch (x: Exception) { App.haupt.post { if (m == marke) { laedt = false; fehler(t, x.message ?: "lässt sich nicht öffnen") } } }
        }
    }

    private fun gescheitert(s: Spur, f: String) { if (s === spur) fehler(s.titel, f) else if (s === naechste) { naechste = null; motor.vormerken(null, null) } }          // am Ende des laufenden Titels wird er nochmal versucht
    private fun fehler(t: Titel, f: String) {
        hinweis("${t.name}: $f")
        // Podcast oder Hörbuch mittendrin: stehen bleiben statt zur nächsten Folge zu springen
        if (++pechFolge < 4 && spielt && !(t.wort && wartetPos > 0) && (if (App.quellen.netzDa()) schlange.weiter(true) else ohneNetzWeiter())) starten(null, true) else { spielt = false; motor.halt(); spur = null; fokusLos(); melden() }
    }
    /** Ohne Netz zum nächsten Titel, der auf dem Handy liegt. */
    private fun ohneNetzWeiter(): Boolean { val i = (schlange.stelle + 1 until schlange.titel.size).firstOrNull { val x = schlange.titel[it]; App.bib.istOffline(x) || Puffer.vorhanden(x.id) != null } ?: return false; schlange.gehe(i); return true }
    /** Netz weg oder Datei fort, mitten im Titel: nochmal versuchen, sonst genau hier anhalten. */
    private fun abgerissen(t: Titel) {
        val p = positionMs; App.echo("Abgerissen ${t.name} bei $p"); stelleMerken(t)
        if (spielt && App.quellen.netzDa() && ++pechFolge < 4) { starten(p, true, nurSprung = true); return }
        if (!t.wort && spielt && ohneNetzWeiter()) { hinweis("Verbindung weg – weiter mit Musik vom Handy"); starten(null, true); return }
        abschliessen(); spielt = false; motor.halt(); spur = null; wartetPos = p; fokusLos(); hinweis("„${t.name}“ ist bei ${zeitText(p)} abgerissen – Play macht dort weiter"); merken(); melden()
    }

    // ---- Übergang vorbereiten ----
    private var vorladenId = ""

    private fun vorbereiten() {
        val j = titel ?: return; val s = spur ?: return; val n = schlange.kommt ?: return
        if (motor.inBlende) return; val rest = dauerMs - positionMs
        if (vorladenId != n.id) {                                     // früh: Netz-Titel holen und beide ansehen
            if (positionMs < 3000 && rest > 40_000) return
            vorladenId = n.id
            if (n.quelle != Quelle.LOKAL && App.bib.zwilling(n) == null) App.eilig.execute { try { eingabe(n) } catch (_: Exception) { } }
            App.analyse.vorziehen(n)
        }
        if (rest > (e.blendSekunden + 14) * 1000L || naechsteId == n.id || dauerMs <= 0) return
        if (s.gesamt < 0 && rest > e.blendSekunden * 1000L + 2500) return          // gleich kennt der Dekoder das genaue Ende
        naechsteId = n.id; val m = marke
        val a = App.bib.angaben(j.id); val b = App.bib.angaben(n.id)
        val folge = j.albumId == n.albumId && n.nr == j.nr + 1
        var p = if (j.wort || n.wort) null else planen(e.blende, a, b, dauerMs, folge)
        // der Dekoder zählt vom Sprungpunkt aus: liegt das echte Ende woanders als in der Analyse, mitziehen
        if (p != null && p.dauer > 0 && a != null && s.gesamt > 0) { val d = s.gesamt - a.dauer.toLong() * RATE / 1000; if (kotlin.math.abs(d) > RATE / 20) p = p.copy(startA = p.startA + d) }
        // zu spät dran (z. B. kurz vor Schluss gesprungen): sofort und kürzer blenden statt am Beat vorbei
        val hier = positionMs * RATE / 1000 + RATE; val ende = dauerMs * RATE / 1000
        if (p != null && p.dauer > 0 && p.startA < hier) p = if (ende - hier < RATE / 2) Plan(0, 0, p.startB) else Plan(hier, minOf(p.dauer.toLong(), ende - hier).toInt(), p.startB, grund = "gekürzt")
        val plan = p ?: Plan(0, 0)
        App.eilig.execute {
            try {
                val sp = Spur(n, eingabe(n), plan.startB, gain(n), m) { x, f -> App.haupt.post { gescheitert(x, f) } }
                App.haupt.post { if (m != marke || naechsteId != n.id || sp.fehlschlag != null) sp.schliessen() else { naechste = sp; uebergang = plan.grund; motor.vormerken(sp, plan); App.echo("Geplant ${plan.grund} ${plan.dauer * 1000L / RATE} ms bei ${plan.startA * 1000 / RATE}") ; melden() } }
            } catch (x: Exception) { android.util.Log.w("Mukke", "Vorbereiten ${n.name}", x) }          // bleibt in der Warteschlange; an der Reihe wird er nochmal versucht
        }
    }

    /** Die Analyse des laufenden oder nächsten Titels ist fertig: Lautstärke angleichen, Übergang ggf. klüger planen. */
    fun angabenDa(t: Titel) {
        spur?.takeIf { it.titel.id == t.id }?.let { motor.gain(it, gain(t)) }
        if (!motor.inBlende && naechsteId.isNotEmpty() && (t.id == naechsteId || t.id == titel?.id) && dauerMs - positionMs > (e.blendSekunden + 4) * 1000L) { naechsteId = ""; naechste = null; motor.vormerken(null, null) }
        melden()
    }

    private fun ereignis(e: Ereignis, s: Spur?) {
        when (e) {
            Ereignis.WECHSEL -> {
                if (s == null || s !== naechste) return
                titel?.takeIf { it.wort && spur?.abgerissen != true }?.let { fertigGehoert(it) }          // von allein zu Ende gelaufen
                abschliessen()
                if (schlange.kommt?.id == s.titel.id) schlange.weiter(false)
                kapitelHolen(s.titel); spur = s; titel = s.titel; naechste = null; naechsteId = ""; gehoertMs = 0; gezaehlt = false; pechFolge = 0; tempoPassend()
                App.echo("Wechsel ${s.titel.name} ($uebergang)"); App.podcasts.buchLief(s.titel); uebergang = ""
                if (schlafNachTitel) { schlafNachTitel = false; pause(); hinweis("Gute Nacht") }
                merken(); melden()
            }
            Ereignis.ENDE -> {
                if (laedt || s != null && s !== spur) return                  // inzwischen etwas anderes gewählt: das Ende des alten zählt nicht mehr
                val t = titel; if (t != null && spur?.abgerissen == true) { abgerissen(t); return }
                t?.takeIf { it.wort }?.let { fertigGehoert(it) }; abschliessen(); val schlaf = schlafNachTitel; schlafNachTitel = false
                if (naechste == null) { if (schlange.kommt != null && spielt) { schlange.weiter(false); starten(if (schlange.jetzt?.istKapitel == true) 0 else null, !schlaf); if (schlaf) hinweis("Gute Nacht") } else { spielt = false; spur = null; wartetPos = 0; fokusLos(); App.echo("Ende"); melden() } } }
            else -> melden()
        }
    }

    // ---- Statistik, gemerkte Stelle, Einschlafen ----
    // Lautstärke des Handys in halben Prozent: Stufe von Android plus Feinanteil im eigenen Ton
    private var feinWert = -1; private var feinStufe = -1; private var feinGeraet = -1
    private fun stufe() = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    /** Lautstärketaste gedrückt oder anderer Kopfhörer: dann gilt wieder allein, was Android anzeigt. */
    private fun feinPruefen() { if (feinWert >= 0 && (stufe() != feinStufe || (geraet()?.id ?: -1) != feinGeraet)) { feinWert = -1; motor.fein = 1f } }
    fun handyLaut(): Int { feinPruefen(); return if (feinWert >= 0) feinWert else Math.round(stufe() * 200f / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)) }
    fun handyLautSetzen(v: Int) {
        val art = geraet()?.type ?: AudioDeviceInfo.TYPE_BUILTIN_SPEAKER; val war = stufe()
        val (i, f) = feinLaut(v.coerceIn(0, 200), am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) { try { am.getStreamVolumeDb(AudioManager.STREAM_MUSIC, it, art) } catch (_: Exception) { null } }
        if (i >= war) motor.fein = f          // erst leiser, dann die Stufe hoch (und umgekehrt): so wird es zwischendrin nie zu laut
        if (i != war) am.setStreamVolume(AudioManager.STREAM_MUSIC, i, 0)
        motor.fein = f; feinWert = v; feinStufe = stufe(); feinGeraet = geraet()?.id ?: -1
        if (feinStufe != i) { feinWert = -1; motor.fein = 1f }          // Android hat etwas anderes daraus gemacht (z. B. Gehörschutz)
    }
    /** Endet ein Titel genau dann, wenn der vorbereitete nächste ausfällt oder getauscht wird, wartet sonst jeder auf den anderen: Stille, und angezeigt bleibt der alte. */
    private var verlorenSeit = 0
    private fun aufholen() {
        val s = spur; if (!spielt || laedt || s == null || !motor.verloren(s)) { verlorenSeit = 0; return }
        if (++verlorenSeit < 3) return
        verlorenSeit = 0; App.echo("Ton-Kern war weiter als ${s.titel.name}"); naechste = null; naechsteId = ""; ereignis(Ereignis.ENDE, s)
    }
    private fun tick() {
        aufholen()
        val t = titel; val jetzt = android.os.SystemClock.elapsedRealtime(); val d = jetzt - tickAlt; tickAlt = jetzt
        feinPruefen(); ausgangPruefen(jetzt)
        if (!spielt || laedt || t == null) return
        if (d in 1..2000 && !motor.puffert) { gehoertMs += d; gehoertBis = System.currentTimeMillis() / 1000 }
        if (!gezaehlt && gehoertMs > 30_000) { gezaehlt = true; if (t.quelle == Quelle.SERVER) App.im { App.quellen.server()?.gehoert(t.ort) } }
        if (jetzt / 10_000 != (jetzt - d) / 10_000) { merken(); if (positionMs - wartetPos > 30_000) pechFolge = 0 }
        if (schlafBis > 0) {
            val rest = schlafBis - System.currentTimeMillis()
            motor.daempfung = if (rest < 45_000) (rest / 45_000f).coerceIn(0f, 1f).let { it * it } else 1f
            if (rest <= 0) { schlafBis = 0; pause(); App.haupt.postDelayed({ motor.daempfung = 1f }, 1500); App.echo("Einschlaf-Pause") ; melden() }
        }
        boxMessen(); vorbereiten(); kapitelPruefen()
    }
    private fun abschliessen() {
        val t = titel ?: return; val s = (gehoertMs / 1000).toInt(); val bis = gehoertBis; gehoertMs = 0; e.offenGehoert = ""
        if (s >= 20) App.merken { App.db.gehoert(t, s, bis); App.bib.melden() }
        if (merkt(t) && !t.wort && spur?.titel?.id == t.id) { val p = motor.positionMs; if (p > t.dauerMs * 95 / 100) App.bib.stelleSetzen(t.id, 0) }
    }
    // Musik erst ab der eingestellten Länge, Podcasts immer
    private fun merkt(t: Titel) = t.wort || e.stelleMerken && t.dauerMs >= e.merkenAbMin * 60_000L
    private fun merkenVon(t: Titel) = if (t.wort) 10_000L else 60_000L
    private fun fertigAb(t: Titel) = if (t.wort) folgeFertigAb(dauerMs) else t.dauerMs * 95 / 100
    /** Podcasts laufen im eingestellten Tempo, alles andere unverändert. Das Üben-Tempo bei Musik bleibt unangetastet. */
    private var podLief = false
    fun tempoPassend() { val t = titel ?: return; val pod = t.wort; if (pod) motor.tempoSetzen(e.podTempo / 100f) else if (podLief) motor.tempoSetzen(1f); podLief = pod }
    private fun stelleMerken(t: Titel) { if (!merkt(t)) return; val p = positionMs
        if (p > fertigAb(t)) fertigGehoert(t) else if (p > merkenVon(t)) App.bib.stelleSetzen(t.id, p) }
    private fun fertigGehoert(t: Titel) { if (t.wort) App.podcasts.gehoertSetzen(t, true); App.bib.stelleSetzen(t.id, 0) }
    private fun merken() {
        val t = titel ?: return
        if (!laedt) stelleMerken(t)
        val ab = (schlange.stelle - 500).coerceIn(0, maxOf(0, schlange.titel.size - 3000))          // bei riesigen Schlangen der Teil um die laufende Stelle
        e.schlange = schlange.titel.drop(ab).take(3000).joinToString("\n") { it.id }; e.schlangeOrt = schlange.stelle - ab; e.schlangeMs = positionMs.toInt()
        e.offenGehoert = if (gehoertMs >= 20_000) "${t.id}\t${gehoertMs / 1000}\t$gehoertBis" else ""
    }
    /** Nach dem Start der App: wo war ich? */
    /** Nach einem Umzug: dieselben Lieder mit neuer Kennung; was gerade klingt, klingt weiter. */
    fun umziehen(f: (String) -> Titel?) { schlange.ersetzen { f(it.id) ?: it }; titel = titel?.let { f(it.id) ?: it }; naechstesNeu(); melden() }
    fun wiederherstellen() {
        if (schlange.jetzt != null || e.schlange.isEmpty()) return
        val ids = e.schlange.split('\n'); val l = App.bib.finden(ids); val j = ids.getOrNull(e.schlangeOrt)
        if (l.isEmpty()) return
        schlange.setzen(l, App.bib.finden(ids.take(e.schlangeOrt.coerceAtLeast(0))).size, false); schlange.wiederholung = Wiederholung.entries.firstOrNull { it.name == e.wiederholung } ?: Wiederholung.AUS
        titel = schlange.jetzt; wartetPos = if (titel?.id == j) e.schlangeMs.toLong() else 0; titel?.let { kapitelHolen(it) }; melden()
    }

    var schlafBis = 0L; private set
    var schlafNachTitel = false; private set
    /** Der Timer lief ab, während ohnehin Pause war: beim nächsten Abspielen nicht gleich wieder anhalten. */
    private fun schlafVorbei() { if (schlafBis in 1 until System.currentTimeMillis()) { schlafBis = 0; motor.daempfung = 1f } }
    /** [minuten] 0 = aus, -1 = nach diesem Titel. */
    fun schlafen(minuten: Int) { motor.daempfung = 1f; schlafNachTitel = minuten == -1; schlafBis = if (minuten > 0) System.currentTimeMillis() + minuten * 60_000L else 0
        hinweis(when { minuten > 0 -> "Die Musik blendet in $minuten Minuten aus"; minuten == -1 -> "Pause nach diesem Titel"; else -> "Einschlaf-Timer aus" }); melden() }

    // ---- Anlage im Heimnetz ----
    /** Anlagen, die über Mukke zur laufenden dazugekoppelt wurden. */
    var mitspieler: List<Box> = emptyList(); private set
    fun koppeln(b: Box, an: Boolean, fertig: (Boolean) -> Unit = {}) {
        val h = box ?: return; if (an) { boxMerken(b); eingeschaltet(b, true) }
        App.im {
            val f = try { if (an) { val vor = try { Dlna.lautstaerke(b) } catch (_: Exception) { -1 }; Wiim.koppeln(b, h); if (vor > 0) try { gruppe.stellen(h, mitspieler.filter { it.ort != b.ort } + b, b, vor) } catch (_: Exception) { } } else { Wiim.loesen(b, h); Dlna.anhalten(b); if (Dlna.spielt(b) != true) eingeschaltet(b, false) }; null } catch (x: Exception) { if (an) "${b.name} lässt sich nicht koppeln. Das geht nur zwischen WiiM-Anlagen." else "${b.name} antwortet nicht. Unter „Anlage“ kannst du es nochmal versuchen." }
            if (an && f != null && Dlna.spielt(b) != true) eingeschaltet(b, false)
            App.haupt.post { if (f == null) { mitspieler = if (an) mitspieler.filter { it.ort != b.ort } + b else mitspieler.filter { it.ort != b.ort }; hinweis(if (an) "${b.name} spielt mit" else "${b.name} ist wieder für sich") } else hinweis(f); fertig(f == null); melden() }
        }
    }
    // ---- Welche Anlagen gibt es, welche hat Mukke angemacht? Steht in den Einstellungen und übersteht so auch einen Neustart der App ----
    fun bekannteBoxen(): List<Box> = e.boxen.split('\n').mapNotNull { z -> z.split('\t').takeIf { it.size == 4 }?.let { Box(it[0], it[1], it[2], it[3]) } }
    @Synchronized fun boxMerken(b: Box) { val l = (listOf(b.copy(name = b.name.replace('\t', ' ').replace('\n', ' '))) + bekannteBoxen().filter { it.ort != b.ort }).take(20); val t = l.joinToString("\n") { "${it.name}\t${it.abspielen}\t${it.lautstaerke}\t${it.ort}" }; if (t != e.boxen) e.boxen = t }
    @Synchronized fun eingeschaltet(b: Box, an: Boolean) { val l = e.boxenAn.split('\n').filter { it.isNotEmpty() && it != b.ort }; e.boxenAn = (if (an) l + b.ort else l).joinToString("\n") }
    /** Hat Mukke angemacht, führt sie aber gerade nicht: Verbindung verloren, App neu gestartet … */
    fun verwaiste(): List<Box> { val da = (listOfNotNull(box, zweitBox) + mitspieler).mapTo(HashSet()) { it.ort }; val an = e.boxenAn.split('\n').toSet(); return bekannteBoxen().filter { it.ort in an && it.ort !in da } }
    /** Schaltet Anlagen ab und hakt nach, bis sie wirklich still sind. */
    fun abschalten(l: List<Box>, fertig: (Boolean) -> Unit = {}) { if (l.isEmpty()) return
        App.im { val stur = l.filter { b -> val ok = Wiim.abschalten(b); if (ok) eingeschaltet(b, false); !ok }
            App.haupt.post { hinweis(if (stur.isEmpty()) (if (l.size == 1) "${l[0].name} ist aus" else "Alle Anlagen sind aus") else "${stur.joinToString { it.name }} antwortet nicht. Unter „Anlage“ kannst du es nochmal versuchen."); fertig(stur.isEmpty()); melden() } } }
    fun allesAus() { val l = (listOfNotNull(box, zweitBox) + mitspieler + verwaiste()).distinctBy { it.ort }; if (spielt) pause(); if (box != null) ausgeben(null, still = true); abschalten(l) }
    private var boxZaehler = 0; private val fehlt = HashMap<String, Int>()
    /** Fragt die Hauptanlage, wer wirklich mitspielt – auch wenn unterwegs eine Antwort verloren ging oder die WiiM-App etwas geändert hat. */
    private fun gruppePruefen(h: Box) { val ips = Wiim.mitspielerOderNull(h) ?: return; val kenn = bekannteBoxen()
        val da = ips.mapNotNull { ip -> (mitspieler + kenn).firstOrNull { Wiim.ip(it) == ip } ?: Dlna.box("http://$ip:49152/description.xml")?.also { boxMerken(it) } }
        App.haupt.post { if (box != h) return@post; val orte = da.mapTo(HashSet()) { it.ort }; for (m in mitspieler) fehlt[m.ort] = if (m.ort in orte) 0 else (fehlt[m.ort] ?: 0) + 1
            val neu = (mitspieler.filter { (fehlt[it.ort] ?: 0) < 2 } + da).distinctBy { it.ort }.filter { it.ort != h.ort && it.ort != zweitBox?.ort }; if (neu != mitspieler) { mitspieler = neu; melden() } } }

    // ---- Mehrere Wege zugleich: Handy/Bluetooth oder eine getrennt beschickte zweite Anlage ----
    /** Zweite Anlage mit eigenem Strom und eigenem Versatz (nicht über die WiiM-Kopplung). */
    var zweitBox: Box? = null; private set
    var zweitVersatzMs = 0; private set
    private fun merkName(art: String): String = "$art|${box?.name}|${if (art == "lokal") lokalName() else zweitBox?.name}".replace('=', ' ').replace('\n', ' ')
    private fun gemerkt(art: String): Int? { val n = merkName(art) + "="; return e.gleichlauf.split('\n').firstOrNull { it.startsWith(n) }?.substring(n.length)?.toIntOrNull() }
    private fun versatzMerken(art: String, ms: Int) { val n = merkName(art) + "="; e.gleichlauf = (listOf("$n$ms") + e.gleichlauf.split('\n').filter { it.isNotEmpty() && !it.startsWith(n) }).take(30).joinToString("\n") }
    fun lokalName(): String = geraet()?.productName?.toString() ?: "Handy"
    /** Handy, Kopfhörer oder Bluetooth-Box spielen zusätzlich zur Anlage. */
    fun lokal(an: Boolean) {
        if (an && box == null) return
        motor.lokal(an); if (an) { motor.lokalVerzug(gemerkt("lokal") ?: (motor.netzVerzugMs - NetzUhr.VORLAUF.toInt())); hinweis("${lokalName()} spielt mit – unter „Gleichlauf“ abstimmen") } else hinweis("Nur noch auf ${box?.name}"); melden()
    }
    fun lokalVersatz(ms: Int) { motor.lokalVerzug(ms); versatzMerken("lokal", motor.lokalVerzugMs) }
    private fun zweitVerteilen() { motor.sender?.let { it.versatzSetzen(0, maxOf(0, -zweitVersatzMs)); it.versatzSetzen(1, maxOf(0, zweitVersatzMs)) } }
    fun zweitVersatz(ms: Int) { zweitVersatzMs = ms.coerceIn(-3000, 3000); zweitVerteilen(); versatzMerken("zweit", zweitVersatzMs) }
    fun zweitDazu(b: Box) {
        val s = motor.sender ?: return; if (box == null) return
        zweitBox = b; boxMerken(b); eingeschaltet(b, true); zweitVersatzMs = gemerkt("zweit") ?: 0; zweitVerteilen(); melden()
        App.im { try { val ip = App.quellen.eigeneIp() ?: throw java.io.IOException("Kein WLAN"); Dlna.starten(b, s.adresse(ip, 1)); App.haupt.post { hinweis("${b.name} spielt mit – unter „Gleichlauf“ abstimmen") } }
            catch (x: Exception) { App.haupt.post { if (zweitBox == b) { zweitBox = null; zweitVersatzMs = 0; zweitVerteilen() }; hinweis("${b.name} antwortet nicht"); melden() } } }
    }
    fun zweitWeg() { val b = zweitBox ?: return; zweitBox = null; zweitVersatzMs = 0; zweitVerteilen(); abschalten(listOf(b)); melden() }
    /** Testton statt Musik; danach geht die Musik dort weiter, wo sie war. */
    fun testton(art: Int) { if (box == null) return; if (art != 0 && motor.netzStill) { motor.netzStill = false; val b = box!!; App.im { try { Dlna.weiter(b); zweitBox?.let { Dlna.weiter(it) } } catch (_: Exception) { } } }
        if (art != 0) Dienst.sicherstellen(ctx); motor.testtonSetzen(art); if (art == 0 && !spielt && box != null && !motor.netzStill) { val b = box!!; motor.netzStill = true; boxPause = android.os.SystemClock.elapsedRealtime(); App.im { try { Dlna.pause(b); zweitBox?.let { Dlna.pause(it) } } catch (_: Exception) { motor.netzStill = false } } } }

    private var boxFrage = 0L; private var boxPause = 0L; private var boxDa = 0L; private var boxVerloren = false; private val boxFragt = java.util.concurrent.atomic.AtomicBoolean(false); @Volatile private var wahlNr = 0
    /** Misst, wie weit die Anlage hinter dem Handy ist, damit Anzeige und Klangbild zum Gehörten passen. */
    private fun boxMessen() {
        val b = box ?: return; val jetzt = android.os.SystemClock.elapsedRealtime(); if (jetzt - boxFrage < 4000) return; boxFrage = jetzt
        if (motor.netzStill || (motor.sender?.anzahl ?: 1) > 0) boxDa = jetzt
        else if (jetzt - boxDa > 45_000) { boxVerloren = true; pause(); hinweis("${b.name} ist nicht mehr erreichbar – Wiedergabe angehalten"); return }          // sonst liefe die Warteschlange stundenlang ins Leere
        if (!boxFragt.compareAndSet(false, true)) return                      // antwortet sie nicht, nicht immer mehr Fragen anstauen
        val gruppe = ++boxZaehler % 5 == 0
        App.lang { try { if (gruppe) { gruppePruefen(b); if (b.lautstaerke.isNotEmpty()) try { boxLautMerken(b, Dlna.lautstaerke(b)) } catch (_: Exception) { } }
            val s = Dlna.stelle(b); val g = motor.sender?.gesendet ?: return@lang; if (s > 3) { val v = g * 1000 / RATE - s * 1000L - 500; if (v in 300..12000) motor.netzVerzugMs = ((motor.netzVerzugMs * 3 + v) / 4).toInt() } } catch (_: Exception) { } finally { boxFragt.set(false) } }
    }

    fun gruppen() = BoxGruppe.lesen(e.boxGruppen)
    /** Schaltet eine gemerkte Gruppe ein: Eine spielt vor, die anderen kommen dazu, Fremde gehen weg. */
    fun gruppeAn(g: BoxGruppe) { val l = g.finden(bekannteBoxen()); if (l.isEmpty()) { hinweis("Diese Anlagen kennt Mukke gerade nicht"); return }; val h = l.firstOrNull { it.ort == box?.ort } ?: l[0]
        fun rest(o: List<Pair<Box, Boolean>>) { val (x, an) = o.firstOrNull() ?: run { hinweis("${g.name} spielt"); return }; if (box?.ort == h.ort) koppeln(x, an) { rest(o.drop(1)) } }
        val dann = { rest(mitspieler.filter { m -> l.none { it.ort == m.ort } }.map { it to false } + l.filter { x -> x.ort != h.ort && mitspieler.none { it.ort == x.ort } }.map { it to true }) }; if (box?.ort == h.ort) dann() else ausgeben(h, dann = dann) }
    fun ausgeben(b: Box?, still: Boolean = false, dann: () -> Unit = {}) {
        val nr = ++wahlNr; boxDa = android.os.SystemClock.elapsedRealtime(); boxVerloren = false
        val alt = box; val mit = mitspieler; val gleich = alt != null && alt.ort == b?.ort; box = b; motor.netzStill = false
        val zweit = zweitBox; val lokalWar = gleich && motor.lokalAn; val lokalMs = motor.lokalVerzugMs
        if (!gleich) { mitspieler = emptyList(); motor.netzVerzugMs = 4500; if (zweit != null) { zweitBox = null; zweitVersatzMs = 0; } }
        // alles, was bisher spielte und nicht weiterspielen soll, sicher abschalten
        if (!gleich && !still) abschalten((listOfNotNull(alt, zweit) + mit).filter { it.ort != b?.ort }.distinctBy { it.ort })
        if (b == null) { motor.ausgabe(null); melden(); return }
        boxMerken(b); eingeschaltet(b, true)
        App.lang {
            try {
                val ip = App.quellen.eigeneIp() ?: throw java.io.IOException("Kein WLAN")
                if (mit.any { it.ort == b.ort }) { try { Wiim.befehl(Wiim.ip(b), "multiroom:Ungroup") } catch (_: Exception) { }; Thread.sleep(1500) }          // war bisher Mitspieler: erst eigenständig werden lassen
                // erst leiser oder lauter stellen, dann spielen
                val soll = if (e.ausgangMerken && !gleich && b.lautstaerke.isNotEmpty()) Ausgaenge.lesen(e.ausgaenge)[Ausgaenge.schluessel("box", b.name)]?.laut ?: -1 else -1; var war = -1
                if (soll > 0) try { war = Dlna.lautstaerke(b); if (war == soll) war = -1 else Dlna.lautstaerkeSetzen(b, soll) } catch (_: Exception) { war = -1 }
                if (nr != wahlNr) return@lang                                  // inzwischen etwas anderes gewählt
                val s = Sender(); motor.ausgabe(s); Dlna.starten(b, s.adresse(ip)); if (gleich) App.haupt.post { if (zweit != null) zweitDazu(zweit); if (lokalWar) { motor.lokal(true); motor.lokalVerzug(lokalMs) } }
                App.haupt.post { if (war >= 0) hinweis("Spielt auf ${b.name} · Lautstärke $soll wie beim letzten Mal") { App.im { try { boxLaut(b, war) } catch (_: Exception) { } } } else hinweis("Spielt auf ${b.name}"); Dienst.sicherstellen(ctx); if (nr == wahlNr) dann() }
            } catch (x: Exception) { App.haupt.post { if (nr != wahlNr) return@post; box = null; zweitBox = null; motor.ausgabe(null); hinweis("${b.name} antwortet nicht: ${x.message}"); melden() } }
        }
        melden()
    }

    // ---- Audio-Fokus ----
    /** Angehalten, weil jemand anruft oder eine Ansage läuft – danach geht es von allein weiter. */
    val kommtWieder: Boolean get() = fokusWieder
    private var fokusWieder = false; private var hatFokus = false
    private val anfrage = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        .setAcceptsDelayedFocusGain(false).setOnAudioFocusChangeListener({ c ->
            when (c) {
                AudioManager.AUDIOFOCUS_LOSS -> { hatFokus = false; if (box == null) pause() }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> if (box != null) motor.lokalLaut(0f) else if (c != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) { } else if (spielt && box == null) { pause(false); fokusWieder = true }
                AudioManager.AUDIOFOCUS_GAIN -> if (box != null) motor.lokalLaut(1f) else if (fokusWieder) { fokusWieder = false; weiter() }
            } }, App.haupt).build()
    private fun fokus(): Boolean { if (hatFokus) return true; hatFokus = am.requestAudioFocus(anfrage) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED; if (!hatFokus) hinweis("Gerade nutzt eine andere App den Ton"); return hatFokus }
    private fun fokusLos() { am.abandonAudioFocusRequest(anfrage); hatFokus = false }
    // Bluetooth weg: nicht plötzlich über den Handy-Lautsprecher weiterspielen
    fun kopfhoererAb() { if (box == null && spielt) pause() else if (box != null && motor.lokalAn) lokal(false) }
    fun ausgangName(): String = box?.let { b -> b.name + (zweitBox?.let { " + ${it.name}" } ?: "") + (if (motor.lokalAn) " + ${lokalName()}" else "") } ?: lokalName()
    private fun geraet() = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, 26 /* BLE */) }
}

fun zeitText(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
