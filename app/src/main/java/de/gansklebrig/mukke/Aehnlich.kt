package de.gansklebrig.mukke

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sqrt

/** Ein passender Titel. [wert] 0…1, [grund] kurz und lesbar („Dub, 72 BPM, gleiche Tonart“). */
class Vorschlag(val t: Titel, val wert: Float, val grund: String)

/**
 * Sucht in der eigenen Sammlung, was zu einem oder vielen Titeln passt. Ohne Android, darum testbar.
 * Einmal gebaut (rund eine halbe Sekunde bei 10.000 Titeln), danach beliebig oft gefragt – immer im Hintergrund.
 *
 * Jedes Merkmal zählt nur, wenn es auf beiden Seiten bekannt ist. Unbekanntes zieht also nicht herunter, es macht das Urteil nur
 * unsicherer. Bei gemischten Playlists zählt die Nähe zu den nächsten Titeln und nicht der Durchschnitt, sonst käme bei „halb Ambient,
 * halb Tekk“ etwas dazwischen heraus, das niemand wollte.
 */
class Aehnlich(
    titel: List<Titel>, private val marken: (Titel) -> List<String>, private val angaben: (String) -> Angaben?,
    private val haus: (Titel) -> String = { "" }, verlauf: List<Gehoert> = emptyList(),
    /** Genres aus [Genres]: auch die nach Künstler, Label und Klang erkannten. */ private val genres: (String) -> Set<String> = { emptySet() },
) {
    // ---- Schlagworte: seltene sagen mehr als häufige ----
    private class Marken(val worte: Map<String, String>, val anteil: Map<String, Float>, val roh: List<String>) { var ids = IntArray(0); var gew = FloatArray(0); var laenge = 0f; var nr = 0; var alben = 0 }
    private class Punkt(val t: Titel, val m: Marken, val stile: Int, val bpm: Float, val ohneBeat: Boolean, val ton: String, val lufs: Float, val wer: String, val haus: String, val ort: FloatArray?, val a: Angaben?, val lager: Int)
    private val mass = Klangfarbe.Mass(titel.mapNotNull { angaben(it.id)?.klang })

    private val markenVon = HashMap<String, Marken>(); private val alleMarken = ArrayList<Marken>()
    private val markenJe = HashMap<String, Marken>()
    private val stileVon = HashMap<String, Int>(); private val stilNr = Stile.ALLE.withIndex().associate { (i, s) -> s.name to i }
    private val lagerVon = HashMap<Int, Int>()
    private val nummern = HashMap<String, Int>(); private val idf = ArrayList<Float>()
    private val namen = HashMap<String, String>()
    private val punkte: List<Punkt>
    /** Was in derselben Sitzung nah beieinander lief: Lied-Schlüssel der Reihe nach, null trennt Sitzungen. */
    private val sitzungen: List<String?>
    private val dauerKuenstler = HashMap<String, Long>(); private val dauerGenre = HashMap<String, Long>(); private val dauerAlbum = HashMap<String, Long>(); private val dauerMitte: Long

    init {
        val vor = titel.filter { !it.wort }.map { Pair(it, markeZu(it)) }
        val wieOft = HashMap<String, Int>(); for (m in alleMarken) for (w in m.anteil.keys) wieOft[w] = (wieOft[w] ?: 0) + m.alben
        for ((w, n) in wieOft) { nummern[w] = idf.size; idf += min(5f, ln(1f + markenJe.size / n.toFloat())) }
        alleMarken.forEach { gewichten(it) }
        punkte = vor.map { (t, m) -> punkt(t, m) }

        fun mitte(l: List<Long>): Long = l.sorted()[l.size / 2]
        val lang = vor.mapNotNull { (t, _) -> bekannt(t).takeIf { it in 30_000L..1_200_000L }?.let { Pair(t, it) } }
        lang.groupBy({ normName(it.first.kuenstler) }, { it.second }).forEach { (k, l) -> dauerKuenstler[k] = mitte(l) }
        lang.groupBy({ it.first.genre.lowercase() }, { it.second }).forEach { (k, l) -> if (l.size >= 3) dauerGenre[k] = mitte(l) }
        lang.groupBy({ it.first.albumId }, { it.second }).forEach { (k, l) -> dauerAlbum[k] = mitte(l) }
        dauerMitte = if (lang.size < 5) 270_000L else mitte(lang.map { it.second }).coerceIn(150_000L, 480_000L)

        val nachId = HashMap<String, String>(); for ((t, _) in vor) nachId[t.id] = t.schluessel
        val nachText = HashMap<String, String>(); val s = ArrayList<String?>(); var war = 0L
        for (g in verlauf) { if (g.sek < 30 || g.id.startsWith("pod:") || g.id.startsWith("buch:")) continue
            if (s.isNotEmpty() && g.zeit - g.sek - war > 1800) s += null
            war = g.zeit; val k = nachId[g.id] ?: nachText.getOrPut(g.kuenstler + "|" + g.name) { normName(g.kuenstler) + "|" + normTitel(g.name) }; if (s.lastOrNull() != k) s += k }
        sitzungen = s
    }

    private fun markeZu(t: Titel): Marken = markenJe.getOrPut(t.albumId + "\t" + t.genre) {
        val l = (marken(t) + t.genre).map { it.trim() }.filter { it.isNotEmpty() }; val k = l.map { Stile.marke(it).trim() }.filter { it.isNotEmpty() && it !in ORTE }.distinct().sorted()
        markenVon.getOrPut(k.joinToString("|")) {
            val worte = HashMap<String, String>(); val anteil = HashMap<String, Float>()
            for (r in l) { val x = Stile.marke(r).trim(); if (x.isEmpty() || x in ORTE) continue; worte[x] = r; if (x !in namen) namen[x] = r; anteil[x] = 1f }
            // „dub techno“ und „techno“ haben etwas gemeinsam, auch wenn es zwei verschiedene Schlagworte sind
            for (x in k) if (' ' in x) for (w in x.split(' ')) if (w.length > 1 && w !in FUELL) anteil[w] = maxOf(anteil[w] ?: 0f, 0.5f)
            Marken(worte, anteil, l).also { it.nr = alleMarken.size; alleMarken += it }
        }.also { it.alben++ } }
    private fun gewichten(m: Marken) { val l = m.anteil.entries.mapNotNull { (w, a) -> nummern[w]?.let { Pair(it, a * idf[it]) } }.sortedBy { it.first }; m.ids = IntArray(l.size) { l[it].first }; m.gew = FloatArray(l.size) { l[it].second }; m.laenge = sqrt(m.gew.fold(0f) { s, g -> s + g * g }) }

    private fun punkt(t: Titel, m: Marken): Punkt { val a = angaben(t.id)
        val instr = t.name.contains("instrumental", true)
        val s = if (m.roh.isEmpty() && !instr) 0 else stileVon.getOrPut("${m.nr}|${a?.let { "${(it.bpm / 4).toInt()}/${it.lufs.toInt()}" }}|$instr") { Stile.zuordnen(StilFrage(m.roh, if (instr) t.name else "", a)).fold(0) { x, n -> x or (1 shl (stilNr[n] ?: 0)) } }
        val g = genres(t.id); val s2 = if (s != 0) s else g.fold(0) { x, n -> stilNr[n]?.let { x or (1 shl it) } ?: x }; val lager = if (g.isEmpty() && a == null) lagerVon.getOrPut(m.nr) { Stile.lager(m.roh) } else Stile.lager(Stile.passende(m.roh, a) + g)
        return Punkt(t, m, s2, a?.bpm ?: 0f, a != null && a.bpm <= 0f, a?.tonart ?: "", a?.lufs ?: 0f, normName(t.kuenstler), haus(t), mass.ort(a?.klang), a, lager) }

    /** Titel, die nicht in der Sammlung standen, als sie eingelesen wurde, bekommen nachträglich ihre Gewichte. */
    private fun punktSpaeter(t: Titel): Punkt { val n = alleMarken.size; val m = markeZu(t); if (alleMarken.size > n) gewichten(m); return punkt(t, m) }
    private val nachId by lazy { punkte.associateBy { it.t.id } }

    private fun markenNaehe(a: Marken, b: Marken): Float { if (a === b) return if (a.laenge > 0) 1f else 0f; if (a.laenge <= 0 || b.laenge <= 0) return 0f
        var i = 0; var j = 0; var s = 0f; while (i < a.ids.size && j < b.ids.size) { val d = a.ids[i] - b.ids[j]; if (d == 0) { s += a.gew[i] * b.gew[j]; i++; j++ } else if (d < 0) i++ else j++ }
        return s / (a.laenge * b.laenge) }

    /** Wie gut passen zwei Titel zusammen? Negativ = nichts Greifbares gemeinsam. */
    private fun naehe(v: Punkt, c: Punkt, markenNah: Float): Float {
        var s = VORAB * OFFEN; var g = VORAB; var sinn = false
        val beideMarken = v.m.laenge > 0 && c.m.laenge > 0
        if (beideMarken) { val sicher = min(1f, sqrt(v.m.laenge * c.m.laenge) / 2.5f); s += 3f * sicher * markenNah; g += 3f * sicher; if (markenNah >= 0.15f) sinn = true }
        if (v.stile != 0 && c.stile != 0) { val x = Integer.bitCount(v.stile and c.stile) / Integer.bitCount(v.stile or c.stile).toFloat(); s += 1.5f * x; g += 1.5f; if (x > 0f) sinn = true }
        var ton = 0f; var tempo = 0f
        if (v.bpm > 0 && c.bpm > 0) { tempo = tempoNaehe(v.a!!, c.a!!); s += 1.6f * tempo; g += 1.6f }
        else if (v.ohneBeat && c.ohneBeat) { tempo = 0.7f; s += 1.2f * tempo; g += 1.2f }
        else if (v.ohneBeat && c.bpm > 0 || c.ohneBeat && v.bpm > 0) { s += 0.2f * 1.2f; g += 1.2f }
        if (v.ton.isNotEmpty() && c.ton.isNotEmpty()) { ton = when (tonAbstand(v.ton, c.ton)) { 0 -> 1f; 1 -> 0.8f; else -> 0.25f }; s += 0.8f * ton; g += 0.8f }
        if (v.lufs < 0 && c.lufs < 0) { s += 0.6f * maxOf(0f, 1 - abs(v.lufs - c.lufs) / 12); g += 0.6f }
        var klang = 0f; if (v.ort != null && c.ort != null) { klang = Klangfarbe.naehe(v.ort, c.ort); s += 2f * klang; g += 2f }
        // allein nach Gehör nur, wenn eine Seite gar keine Schlagworte hat: gleiches Tempo macht aus Rock keinen Techno
        // und nur, wenn es auch ähnlich klingt: dieselbe Tonart im doppelten Tempo macht aus Darkpsy keinen RnB
        val gehoert = v.ort != null && c.ort != null
        if (!beideMarken && tempo >= 0.7f && ton >= 0.8f && (if (gehoert) klang >= 0.3f else tempoGleich(v.bpm, c.bpm))) sinn = true
        if (!beideMarken && gehoert && klang >= 0.6f && tempo >= 0.6f) sinn = true
        var w = s / g
        // Was ganz anders klingt, retten auch passende Zahlen nicht
        if (gehoert && klang < 0.25f) w *= min(1f, 0.55f + 1.8f * klang + (if (markenNah >= 0.4f) 0.2f else 0f))
        if (v.lager * c.lager < 0) w *= 0.45f
        val r1 = Klangfarbe.rauteil(v.a?.klang); val r2 = Klangfarbe.rauteil(c.a?.klang); if (r1 >= 0 && r2 >= 0) w *= 1f - 0.6f * min(1f, abs(r1 - r2) / 50f)
        if (v.wer.isNotEmpty() && v.wer == c.wer) { w += 0.12f; if (!beideMarken || markenNah > 0) sinn = true }
        if (v.haus.isNotEmpty() && v.haus == c.haus) w += 0.05f
        return if (sinn) w else -w
    }

    /** Alles, was für eine Vorlage zu einem Titel der Sammlung herauskam. */
    private class Treffer(val p: Punkt, val wert: Float, val richtung: Int, val nah: Int)

    /**
     * Die besten Titel zu [vorlage], beste zuerst. [ohne] = Kennungen, die nicht vorkommen sollen. [listen] = Playlists (ohne die, um die es
     * geht). [jeKuenstler]/[jeAlbum] = höchstens so viele davon; [zaehltMit] zählt dabei schon als genommen.
     */
    @Synchronized fun passend(vorlage: List<Titel>, n: Int, ohne: Set<String> = emptySet(), listen: List<Playliste> = emptyList(), favoriten: Set<String> = emptySet(),
        jeKuenstler: Int = 2, jeAlbum: Int = jeKuenstler, zaehltMit: List<Titel> = emptyList(), wuerfel: java.util.Random? = null, taugt: (Titel) -> Boolean = { true }): List<Vorschlag> {
        val v = auswaehlen(vorlage.filter { !it.wort }).map { nachId[it.id] ?: punktSpaeter(it) }; if (v.isEmpty() || n <= 0) return emptyList()
        val lieder = vorlage.mapTo(HashSet()) { it.schluessel }; val ids = vorlage.mapTo(HashSet()) { it.id }
        val gemeinsam = inListen(lieder, ids, listen); val gehoert = zusammenGehoert(lieder)
        val richtung = richtungen(v)
        val nahe = Array(v.size) { FloatArray(alleMarken.size) { -1f } }
        val treffer = ArrayList<Treffer>()
        for (p in punkte) {
            if (p.t.id in ids || p.t.id in ohne || p.t.schluessel in lieder || !taugt(p.t)) continue
            var a = -9f; var b = -9f; var c = -9f; var i1 = 0; var sinn = false
            for (i in v.indices) { var m = nahe[i][p.m.nr]; if (m < 0) { m = markenNaehe(v[i].m, p.m); nahe[i][p.m.nr] = m }; val r = naehe(v[i], p, m); if (r > 0) sinn = true
                // ein Treffer ohne greifbaren Grund steht hinter jedem mit Grund
                val x = if (r > 0) r else -r * UNKLAR
                if (x > a) { c = b; b = a; a = x; i1 = i } else if (x > b) { c = b; b = x } else if (x > c) c = x }
            val z = 0.2f * (gemeinsam[p.t.schluessel] ?: 0f) + 0.16f * (gehoert[p.t.schluessel] ?: 0f); if (z >= 0.08f) { if (!sinn) a /= UNKLAR; sinn = true }
            val best = a + min(0.25f, z); if (!sinn || best < SCHWELLE) continue
            // nicht nur ein einzelner Ausreißer der Playlist: die nächsten drei zählen mit
            var w = when { v.size >= 3 -> 0.6f * a + 0.25f * b + 0.15f * c; v.size == 2 -> 0.7f * a + 0.3f * b; else -> a } + min(0.25f, z)
            if (p.t.id in favoriten) w += 0.03f; if (wuerfel != null) w += wuerfel.nextFloat() * 0.05f
            treffer += Treffer(p, w, richtung[i1], i1) }
        treffer.sortByDescending { it.wert }
        return ziehen(treffer, richtung, n, jeKuenstler, jeAlbum, zaehltMit).map { x -> Vorschlag(x.p.t, x.wert.coerceIn(0f, 1f), grund(v[x.nah], x.p, gemeinsam[x.p.t.schluessel] ?: 0f, gehoert[x.p.t.schluessel] ?: 0f)) }
    }

    /** Sehr lange Playlists vertritt eine Auswahl, in der jedes Album vorkommt, bevor eines zum zweiten Mal drankommt. */
    private fun auswaehlen(l: List<Titel>): List<Titel> { val x = l.distinctBy { it.schluessel }; if (x.size <= HOECHSTENS) return x
        val je = x.groupBy { it.albumId }.values; val o = ArrayList<Titel>(); var i = 0; while (o.size < x.size) { for (g in je) g.getOrNull(i)?.let { o += it }; i++ }
        return if (je.size < HOECHSTENS) o.take(HOECHSTENS) else List(HOECHSTENS) { o[it * je.size / HOECHSTENS] } }

    /** Welche Geschmacksrichtungen stecken in der Vorlage? Gibt jedem ihrer Titel eine Nummer. */
    private fun richtungen(v: List<Punkt>): IntArray { val kopf = ArrayList<Punkt>(); return IntArray(v.size) { i -> val p = v[i]
        val da = kopf.indices.map { k -> Pair(k, naehe(kopf[k], p, markenNaehe(kopf[k].m, p.m))) }.maxByOrNull { it.second }
        if (da != null && da.second >= 0.45f) da.first else { kopf += p; kopf.size - 1 } } }

    /** Reihum nach Größe der Richtungen, damit bei „drei Viertel Tekk, ein Viertel Ambient“ auch Ambient vorgeschlagen wird. */
    private fun ziehen(l: List<Treffer>, richtung: IntArray, n: Int, jeK: Int, jeA: Int, zaehltMit: List<Titel>): List<Treffer> {
        val anzahl = (richtung.maxOrNull() ?: 0) + 1; val gross = IntArray(anzahl).also { g -> richtung.forEach { g[it]++ } }; val dran = IntArray(anzahl)
        val schlangen = Array(anzahl) { ArrayDeque<Treffer>() }; for (t in l) schlangen[t.richtung].addLast(t)
        val k = HashMap<String, Int>(); val a = HashMap<String, Int>(); val lieder = HashSet<String>()
        for (t in zaehltMit) { k.merge(normName(t.kuenstler), 1, Int::plus); a.merge(albumWort(t), 1, Int::plus); lieder += t.schluessel }
        val o = ArrayList<Treffer>()
        while (o.size < n) {
            for (q in schlangen) while (q.isNotEmpty()) { val t = q.first(); val wer = t.p.wer; if (t.p.t.schluessel in lieder || wer.isNotEmpty() && (k[wer] ?: 0) >= jeK || (a[albumWort(t.p.t)] ?: 0) >= jeA) q.removeFirst() else break }
            val r = schlangen.indices.filter { schlangen[it].isNotEmpty() }.maxByOrNull { gross[it] / (dran[it] + 1f) + schlangen[it].first().wert * 0.01f } ?: break
            val t = schlangen[r].removeFirst(); dran[r]++; o += t; lieder += t.p.t.schluessel; k.merge(t.p.wer, 1, Int::plus); a.merge(albumWort(t.p.t), 1, Int::plus) }
        return o
    }
    /** Lose Dateien bekommen von Android den Ordner als Album; da gibt es nichts zu begrenzen. */
    private fun albumWort(t: Titel) = if (t.album.isEmpty() || t.nr == 0 && t.pfad.endsWith("/${t.album}/${t.pfad.substringAfterLast('/')}")) t.id else t.albumId

    private fun inListen(lieder: Set<String>, ids: Set<String>, listen: List<Playliste>): Map<String, Float> { val o = HashMap<String, Float>()
        for (p in listen) { val l = p.titel.mapNotNull { nachId[it]?.t }; val n = l.count { it.id in ids || it.schluessel in lieder }; if (n == 0 || n == l.size) continue
            val w = min(1f, 2f * n / min(lieder.size, l.size)) * min(1f, sqrt(40f / l.size)); for (s in l.mapTo(HashSet()) { it.schluessel }) o[s] = 1 - (1 - (o[s] ?: 0f)) * (1 - 0.65f * w) }
        return o }
    private fun zusammenGehoert(lieder: Set<String>): Map<String, Float> { val roh = HashMap<String, Float>()
        for (i in sitzungen.indices) { val s = sitzungen[i] ?: continue; if (s !in lieder) continue
            for (richtung in intArrayOf(-1, 1)) for (d in 1..4) { val x = sitzungen.getOrNull(i + richtung * d) ?: break; if (x !in lieder) roh[x] = (roh[x] ?: 0f) + 1f / d } }
        return roh.mapValues { 1 - exp(-it.value / 2f) } }

    private fun grund(v: Punkt, c: Punkt, liste: Float, gehoert: Float): String { val o = ArrayList<String>()
        val gleich = c.m.worte.keys.filter { it in v.m.worte }.maxByOrNull { w -> nummern[w]?.let { idf[it] } ?: 0f }
        val wort = gleich?.let { c.m.worte[it] } ?: Stile.ALLE.indices.firstOrNull { v.stile and c.stile and (1 shl it) != 0 && Stile.ALLE[it].name != "Flow" }?.let { Stile.ALLE[it].name }
            ?: c.m.anteil.keys.filter { it in v.m.anteil }.maxByOrNull { w -> nummern[w]?.let { idf[it] } ?: 0f }?.let { namen[it] ?: it }
        if (wort != null) o += wort.replaceFirstChar { it.uppercase() }
        if (v.bpm > 0 && c.bpm > 0 && tempoNaehe(v.a!!, c.a!!) >= 0.45f) o += "${Math.round(c.bpm)} BPM"
        if (v.ton.isNotEmpty() && c.ton.isNotEmpty()) when (tonAbstand(v.ton, c.ton)) { 0 -> o += "gleiche Tonart"; 1 -> o += "passende Tonart" }
        if (o.size < 3 && gehoert >= 0.35f) o += "oft zusammen gehört"
        if (o.size < 3 && liste >= 0.3f) o += "zusammen in Playlists"
        if (o.size < 3 && v.wer.isNotEmpty() && v.wer == c.wer) o += "gleicher Künstler"
        return o.take(3).joinToString(", ") }

    /** [t] und dahinter bis zu [n] ähnliche Titel. Erst bunt gemischt (wenige je Künstler); reicht das nicht, dürfen es mehr je Künstler sein. */
    fun rundUm(t: Titel, n: Int, listen: List<Playliste> = emptyList(), favoriten: Set<String> = emptySet(), taugt: (Titel) -> Boolean = { true }, wuerfel: java.util.Random = java.util.Random()): List<Titel> {
        var l = emptyList<Titel>(); for (je in intArrayOf(3, 6, n)) { l = passend(listOf(t), n, emptySet(), listen, favoriten, je, maxOf(2, je - 1), listOf(t), wuerfel, taugt).map { it.t }; if (l.size >= n) break }
        return if (l.size < 2) listOf(t) + l else Mischung.flussOrdnen(listOf(t) + l, angaben, t) }

    /** Ein Mix aus [aus], der in sich stimmt. [teil]/[teile] = Richtungen, die etwa gleich oft vorkommen sollen (Flow). */
    fun wuerfeln(aus: List<Titel>, n: Int, herzen: Set<String> = emptySet(), kuerzlich: Set<String> = emptySet(), teil: ((Titel) -> List<Int>)? = null, teile: Int = 0, ordnen: Boolean = true, langes: Boolean = false, w: java.util.Random = java.util.Random()): Wurf {
        val m = HashMap<String, Marken?>(); fun marke(t: Titel) = m.getOrPut(t.albumId + "\t" + t.genre) { markenJe[t.albumId + "\t" + t.genre]?.takeIf { it.laenge > 0 } }
        return Wuerfel(aus.filter { !it.wort }, angaben, { x, y -> val a = marke(x); val b = marke(y); if (a == null || b == null) -1f else markenNaehe(a, b) }, mass, teil, teile, langes, { t -> Stile.lager(Stile.passende(markenJe[t.albumId + "\t" + t.genre]?.roh ?: emptyList(), angaben(t.id)) + genres(t.id)) }).werfen(n, w, herzen, kuerzlich, ordnen) }

    // ---- Eine Stunde dazu ----
    private fun bekannt(t: Titel): Long = if (t.dauerMs > 0) t.dauerMs else (angaben(t.id)?.dauer ?: 0).toLong()
    /** Länge eines Titels; Bandcamp nennt sie erst, wenn das Album eingelesen ist. Bis dahin geschätzt nach Album, Künstler, Genre. */
    fun dauer(t: Titel): Long = bekannt(t).takeIf { it > 0 } ?: dauerAlbum[t.albumId] ?: dauerKuenstler[normName(t.kuenstler)] ?: dauerGenre[t.genre.lowercase()] ?: dauerMitte

    /**
     * Passende Titel, die zusammen möglichst genau [zielMs] lang sind, schon geordnet. [start] steht vorn und zählt mit.
     * [nach] = Titel, an den es anschließt, wenn [start] leer ist. Gibt es zu wenig Passendes, wird es kürzer statt beliebig.
     */
    fun strecke(vorlage: List<Titel>, start: List<Titel>, zielMs: Long, nach: Titel? = null, listen: List<Playliste> = emptyList(), favoriten: Set<String> = emptySet(), wuerfel: java.util.Random? = null): List<Titel> {
        // ein langes Set füllt die Zeit allein; dann kommt die Wunschlänge dahinter
        val vorn = start.sumOf { dauer(it) }; val rest = if (vorn > zielMs * 2 / 3) zielMs else zielMs - vorn; val je = maxOf(2, Math.round(3 * zielMs / 3_600_000f))
        val laengstens = maxOf(rest / 2, 600_000L)
        val vor = passend(vorlage + start, 300, start.mapTo(HashSet()) { it.id }, listen, favoriten, je, je, start, wuerfel) { dauer(it) in 40_000L..laengstens }.map { it.t }
        val wahl = ArrayList<Titel>(); var s = 0L; var i = 0
        while (i < vor.size) { val d = dauer(vor[i]); if (s + d > rest) break; wahl += vor[i++]; s += d }
        // der letzte Schritt: noch einer dazu oder einen der letzten tauschen, je nachdem, was näher an die Wunschlänge kommt
        if (i < vor.size) { val mehr = vor.subList(i, min(vor.size, i + 40)); var best = abs(rest - s); var tat: (() -> Unit)? = null
            mehr.forEachIndexed { k, t -> val d = abs(rest - s - dauer(t)) + k * 1500L; if (d < best) { best = d; tat = { wahl += t } } }
            for (j in maxOf(0, wahl.size - 4) until wahl.size) { val z = dauer(wahl[j]); mehr.forEachIndexed { k, t -> val d = abs(rest - s + z - dauer(t)) + k * 500L + 4000; if (d < best) { best = d; tat = { wahl[j] = t } } } }
            tat?.invoke() }
        val anker = start.lastOrNull() ?: nach ?: return Mischung.flussOrdnen(wahl, angaben)
        val o = if (wahl.size < 2) listOf(anker) + wahl else Mischung.flussOrdnen(listOf(anker) + wahl, angaben, anker)
        return start.dropLast(1) + if (start.isEmpty()) o.drop(1) else o
    }

    companion object {
        private const val VORAB = 1.5f; private const val OFFEN = 0.3f; const val SCHWELLE = 0.4f; private const val UNKLAR = 0.4f; private const val HOECHSTENS = 60
        private val FUELL = setOf("and", "und", "the", "of", "music", "musik", "de", "in", "from", "live")
        /** Bandcamp hängt an jedes Album den Ort – der sagt nichts über den Klang. */
        private val ORTE = setOf("germany", "deutschland", "berlin", "munich", "münchen", "hamburg", "leipzig", "köln", "cologne", "dresden", "frankfurt", "stuttgart", "vienna", "wien", "austria", "österreich", "switzerland", "schweiz", "zürich", "zurich", "france", "paris", "lyon", "italy", "rome", "milan", "spain", "barcelona", "madrid", "portugal", "lisbon", "lisboa", "netherlands", "amsterdam", "rotterdam", "belgium", "brussels", "uk", "united kingdom", "england", "scotland", "london", "bristol", "manchester", "ireland", "dublin", "denmark", "copenhagen", "sweden", "stockholm", "norway", "oslo", "finland", "helsinki", "poland", "warsaw", "czech republic", "prague", "hungary", "budapest", "greece", "athens", "israel", "tel aviv", "russia", "moscow", "ukraine", "kyiv", "usa", "united states", "new york", "brooklyn", "los angeles", "san francisco", "california", "portland", "seattle", "chicago", "canada", "montreal", "toronto", "vancouver", "australia", "melbourne", "sydney", "new zealand", "japan", "tokyo", "india", "goa india", "brazil", "são paulo", "sao paulo", "mexico", "mexico city", "south africa", "cape town", "worldwide", "europe")

        fun istOrt(wort: String) = wort in ORTE
        private fun tempoGleich(a: Float, b: Float) = a <= 0 || b <= 0 || maxOf(a, b) / minOf(a, b) < 1.15f
        /**
         * Wie [tempoNaehe], hört aber nach, ob „doppelt so schnell“ stimmt. 87 und 174 können derselbe Beat sein, einmal halb gezählt: Dann hört man auch
         * gleich viele Schläge. Ein ruhiges Stück mit 90 und ein treibendes mit 180 sind dagegen weit auseinander.
         */
        fun tempoNaehe(a: Angaben, b: Angaben): Float { val n = tempoNaehe(a.bpm, b.bpm); if (maxOf(a.bpm, b.bpm) / minOf(a.bpm, b.bpm) <= 1.42f) return n; val x = a.klang; val y = b.klang; if (x.size < Klangfarbe.N || y.size < Klangfarbe.N) return n * 0.5f
            val d = (abs(x[Klangfarbe.ANSCHLAG] - y[Klangfarbe.ANSCHLAG]) + 0.5f * abs(x[Klangfarbe.SCHLAG] - y[Klangfarbe.SCHLAG])) / 30f; return n * exp(-d * d) }
        /** 1 = gleiches Tempo, 0 = weit weg. Doppelt oder halb so schnell zählt fast wie gleich. */
        fun tempoNaehe(a: Float, b: Float): Float { var v = b / a; var f = 1f; while (v > 1.42f) { v /= 2; f *= 0.9f }; while (v < 0.71f) { v *= 2; f *= 0.9f }; val d = abs(v - 1) * 100 / 7f; return f * exp(-d * d) }
    }
}
