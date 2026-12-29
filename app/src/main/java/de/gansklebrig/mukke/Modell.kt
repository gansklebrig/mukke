package de.gansklebrig.mukke

/** Woher Musik kommt. Reihenfolge = welche Fassung bei Doppelten gewinnt (Handy zuerst). */
enum class Quelle(val text: String, val kurz: String) { LOKAL("Handy", "H"), SERVER("Heimserver", "S"), DRIVE("Online-Drive", "D"), BANDCAMP("Bandcamp", "B"), PODCAST("Podcasts", "P"), BUCH("Hörbücher", "A") }
/** Quellen für Musik. Podcasts haben eine eigene Seite und tauchen zwischen der Musik nicht auf. */
val MUSIKQUELLEN = Quelle.entries.filter { it != Quelle.PODCAST && it != Quelle.BUCH }
/** Gesprochenes aus Podcasts und Hörbüchern: nie zwischen der Musik, nie analysiert, Stelle immer gemerkt. */
val Titel.wort: Boolean get() = quelle == Quelle.PODCAST || quelle == Quelle.BUCH

/**
 * Ein Titel. [id] ist über alle Quellen eindeutig („lokal:12“, „bc:991“, „srv:ab“, „dav:/Musik/x.mp3“, „od:…“).
 * [ort] = womit die Quelle ihn wiederfindet (Inhalts-Adresse, Album-Seite, Pfad …). [hinzu] = Sekunden seit 1970.
 */
data class Titel(
    val id: String, val quelle: Quelle, val name: String, val kuenstler: String, val album: String, val albumId: String,
    val nr: Int = 0, val dauerMs: Long = 0, val genre: String = "", val jahr: Int = 0, val hinzu: Long = 0,
    val ort: String = "", val cover: String = "", val pfad: String = "",
) {
    /** Gleicher Titel aus einer anderen Quelle? Gleicher Schlüssel und fast gleiche Länge. */
    val schluessel: String by lazy(LazyThreadSafetyMode.PUBLICATION) { normName(kuenstler) + "|" + normTitel(name) }
}

data class Album(
    val id: String, val quelle: Quelle, val name: String, val kuenstler: String, val cover: String = "", val jahr: Int = 0,
    val hinzu: Long = 0, val genre: String = "", val seite: String = "", val laden: String = "", val titelDa: Boolean = true,
) {
    val schluessel: String by lazy(LazyThreadSafetyMode.PUBLICATION) { normName(kuenstler) + "|" + normTitel(name) }
}

/** Ein Album in der gemeinsamen Ansicht: dieselbe Platte aus mehreren Quellen ist ein Eintrag. */
data class Platte(val haupt: Album, val alle: List<Album>) {
    val quellen: List<Quelle> get() = alle.map { it.quelle }.distinct().sortedBy { it.ordinal }
    val hinzu: Long get() = alle.maxOf { it.hinzu }
    val genre: String get() = alle.firstOrNull { it.genre.isNotEmpty() }?.genre ?: ""
    val cover: String get() = haupt.cover.ifEmpty { alle.firstOrNull { it.cover.isNotEmpty() }?.cover ?: "" }
}

data class Playliste(val id: Long, val name: String, val herkunft: String, val titel: List<String>)

fun normName(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }
/** Wie [normName], aber ohne Zusätze wie „(Remastered)“ oder „feat. …“, die je Quelle anders geschrieben sind. */
fun normTitel(s: String): String {
    val k = s.replace(Regex("(?i)[(\\[](feat|ft|remaster|bonus|explicit|24.?bit)[^)\\]]*[)\\]]"), "").replace(Regex("(?i)\\s(feat|ft)\\.\\s.*$"), "")
    return normName(k).ifEmpty { normName(s).ifEmpty { s.trim() } }
}
fun sauberName(s: String, laenge: Int = 90): String =
    s.replace(Regex("[<>:\"/\\\\|?*\\u0000-\\u001f]"), "_").trim(' ', '.').take(laenge).trimEnd(' ', '.').ifEmpty { "Unbenannt" }

val AUDIO_ENDUNGEN = setOf("mp3", "flac", "wav", "ogg", "m4a", "aac", "opus", "oga", "mka")

/**
 * Reihenfolge der Playlists: zuerst die oft gespielten (ab drei Starts in 90 Tagen, höchstens vier), danach die neuesten
 * zuerst – eigene vor übernommenen. Rückgabe: die Reihenfolge und welche davon „oft gespielt“ sind.
 */
fun listenOrdnen(l: List<Playliste>, laeufe: Map<Long, Int>): Pair<List<Playliste>, Set<Long>> {
    val oft = l.filter { (laeufe[it.id] ?: 0) >= 3 }.sortedByDescending { laeufe[it.id] }.take(4)
    fun gruppe(p: Playliste) = if (p.herkunft == "eigen") 0 else if (p.herkunft.startsWith("bandcamp:")) 1 else 2
    fun alter(p: Playliste) = if (gruppe(p) == 1) p.herkunft.substringAfter(':').toLongOrNull() ?: p.id else p.id
    val ids = oft.mapTo(HashSet()) { it.id }
    return Pair(oft + l.filter { it.id !in ids }.sortedWith(compareBy<Playliste> { gruppe(it) }.thenByDescending { alter(it) }), ids)
}

/** Welche von [neu] in einer Playlist mit [drin] noch fehlen – dasselbe Lied aus einer anderen Quelle zählt als vorhanden. */
fun nochNichtDrin(drin: List<Titel>, neu: List<Titel>): List<Titel> { val ids = drin.mapTo(HashSet()) { it.id }; val lieder = drin.mapTo(HashSet()) { it.schluessel }; return neu.filter { ids.add(it.id) && lieder.add(it.schluessel) } }

enum class Geste { NICHTS, PLAY, WEITER, ZURUECK, ENTSPERREN }
/**
 * Gesten auf dem Sperrbildschirm: zwei Finger nach unten, ein gezeichnetes > oder <, ein Finger nach oben. Im Zweifel nichts –
 * lieber eine Geste wiederholen als einen Titel verlieren. [px] = Bildpunkte je dp.
 */
fun gesteLesen(x: List<Float>, y: List<Float>, finger: Int, px: Float): Geste {
    if (x.size < 2) return Geste.NICHTS
    val dx = (x.last() - x[0]) / px; val dy = (y.last() - y[0]) / px
    if (finger == 2) return if (dy > 70 && dy > 1.5f * Math.abs(dx)) Geste.PLAY else Geste.NICHTS
    if (finger != 1) return Geste.NICHTS
    val rechts = (x.max() - x[0]) / px; val rechtsZurueck = (x.max() - x.last()) / px; val links = (x[0] - x.min()) / px; val linksZurueck = (x.last() - x.min()) / px
    if (Math.abs(dy) > 45) {                                          // ein Pfeil geht hin und zurück und dabei auf- oder abwärts
        if (rechts > 45 && rechtsZurueck > 45 && links < 30) return Geste.WEITER
        if (links > 45 && linksZurueck > 45 && rechts < 30) return Geste.ZURUECK
    }
    return if (dy < -110 && -dy > 1.5f * Math.abs(dx)) Geste.ENTSPERREN else Geste.NICHTS
}

/** Dateiendung, die ein fremdes Gerät nennt, nur übernehmen, wenn es eine bekannte Musik-Endung ist – nie Pfadteile. */
fun sichereEndung(e: String): String = e.trim().lowercase().takeIf { it in AUDIO_ENDUNGEN || it == "aif" || it == "aiff" } ?: "mp3"

/** Adresse im eigenen Netz (oder Tailscale)? Dort darf unverschlüsselt gesprochen werden. */
fun imHeimnetz(url: String): Boolean {
    val h = try { java.net.URI(url).host } catch (_: Exception) { null } ?: return false
    if (h == "localhost" || h.endsWith(".local") || h.endsWith(".fritz.box") || h.endsWith(".lan") || h.endsWith(".ts.net") || !h.contains('.')) return true
    val t = h.split('.').map { it.toIntOrNull() ?: return false }; if (t.size != 4 || t.any { it !in 0..255 }) return false
    return t[0] == 10 || t[0] == 127 || (t[0] == 192 && t[1] == 168) || (t[0] == 172 && t[1] in 16..31) || (t[0] == 100 && t[1] in 64..127) || (t[0] == 169 && t[1] == 254)
}
/** Echter, verschlüsselter Link zu Bandcamp? */
fun bandcampLink(s: String): Boolean = try { java.net.URI(s.trim()).let { it.scheme == "https" && it.userInfo == null && (it.host == "bandcamp.com" || it.host?.endsWith(".bandcamp.com") == true) } } catch (_: Exception) { false }

/** Passwörter nie unverschlüsselt durchs offene Internet schicken. */
fun nurSicher(url: String) { if (!url.startsWith("https://") && !imHeimnetz(url)) throw QuellFehler("Unverschlüsselt geht nur im Heimnetz – bitte eine Adresse mit https:// nehmen") }

/** Gleiche Platten aus verschiedenen Quellen zusammenlegen; die Fassung mit der besten Quelle steht vorn. */
fun zusammenlegen(alben: List<Album>, schluessel: (Album) -> String = { it.schluessel }): List<Platte> = alben.groupBy(schluessel).values.map { l ->
    val s = l.sortedBy { it.quelle.ordinal }; Platte(s[0], s)
}

/** Doppelte Titel weglassen: gleicher Künstler + Name und höchstens 4 s Unterschied → nur die beste Quelle bleibt. */
fun ohneDoppelte(titel: List<Titel>): List<Titel> {
    val da = HashMap<String, MutableList<Titel>>()
    val weg = HashSet<String>()
    for (t in titel.sortedBy { it.quelle.ordinal }) {
        val l = da.getOrPut(t.schluessel) { mutableListOf() }
        if (l.any { it.quelle != t.quelle && (it.dauerMs == 0L || t.dauerMs == 0L || kotlin.math.abs(it.dauerMs - t.dauerMs) < 4000) }) weg += t.id else l += t
    }
    return titel.filter { it.id !in weg }
}

/** Alle Wörter müssen irgendwo vorkommen (Umlaute und Groß/Klein egal). */
class Suche(frage: String) {
    private val worte = falten(frage).split(' ').filter { it.isNotEmpty() }
    val leer: Boolean get() = worte.isEmpty()
    fun passt(vararg felder: String): Boolean { val s = falten(felder.joinToString(" ")); return worte.all { s.contains(it) } }
    private fun falten(s: String) = java.text.Normalizer.normalize(s.lowercase().replace("ß", "ss"), java.text.Normalizer.Form.NFD).filter { it.code < 0x300 || it.code > 0x36f }
}

enum class Wiederholung { AUS, ALLE, EINS }

/** Die Warteschlange: Reihenfolge, Zufall, Wiederholung, „als Nächstes“. Hält nur Titel, kennt keinen Ton. */
class Warteschlange {
    private var liste = ArrayList<Titel>()
    private var ordnung = ArrayList<Titel>()      // ursprüngliche Reihenfolge (für Zufall aus)
    var stelle = -1; private set
    var zufall = false; private set
    var wiederholung = Wiederholung.AUS
    val titel: List<Titel> get() = liste
    val jetzt: Titel? get() = liste.getOrNull(stelle)

    fun setzen(neu: List<Titel>, start: Int, zufallAn: Boolean = zufall, wuerfel: java.util.Random = java.util.Random()) {
        ordnung = ArrayList(neu); liste = ArrayList(neu); stelle = if (neu.isEmpty()) -1 else start.coerceIn(0, neu.size - 1); zufall = false
        if (zufallAn) mischen(true, wuerfel)
    }

    /** Alles, was nötig ist, um genau hierher zurückzukommen (für „Rückgängig“). */
    class Stand(val liste: List<Titel>, val ordnung: List<Titel>, val stelle: Int, val zufall: Boolean)
    fun stand() = Stand(ArrayList(liste), ArrayList(ordnung), stelle, zufall)
    fun zurueckZu(s: Stand) { liste = ArrayList(s.liste); ordnung = ArrayList(s.ordnung); stelle = s.stelle; zufall = s.zufall }

    /** Dieselben Lieder an einem anderen Ort: Reihenfolge und Stelle bleiben. */
    fun ersetzen(f: (Titel) -> Titel) { liste = liste.mapTo(ArrayList(liste.size), f); ordnung = ordnung.mapTo(ArrayList(ordnung.size), f) }
    fun mischen(an: Boolean, wuerfel: java.util.Random = java.util.Random()) {
        if (an == zufall && !an) return
        val j = jetzt
        if (an) {
            val rest = ArrayList(liste); if (stelle >= 0) rest.removeAt(stelle)
            rest.shuffle(wuerfel)
            liste = ArrayList<Titel>().apply { if (j != null) add(j); addAll(rest) }
            stelle = if (j != null) 0 else -1
        } else { liste = ArrayList(ordnung); stelle = liste.indexOfFirst { it.id == j?.id }.let { if (it < 0 && liste.isNotEmpty()) 0 else it } }
        zufall = an
    }

    /** Stelle, die von allein als Nächstes kommt (-1 = Schluss). */
    fun naechsteStelle(vonHand: Boolean = false): Int = when {
        liste.isEmpty() -> -1
        jetzt?.istKapitel == true -> if (stelle + 1 < liste.size) stelle + 1 else -1          // ein Buch läuft der Reihe nach und hört am Ende auf
        wiederholung == Wiederholung.EINS && !vonHand -> stelle
        stelle + 1 < liste.size -> stelle + 1
        wiederholung == Wiederholung.ALLE || (vonHand && wiederholung == Wiederholung.EINS) -> 0
        else -> -1
    }
    val kommt: Titel? get() = liste.getOrNull(naechsteStelle())

    fun gehe(i: Int) { if (i in liste.indices) stelle = i }
    fun weiter(vonHand: Boolean): Boolean { val n = naechsteStelle(vonHand); if (n < 0) return false; stelle = n; return true }
    fun zurueck(): Boolean { if (stelle > 0) { stelle--; return true }; if (wiederholung == Wiederholung.ALLE && liste.isNotEmpty()) { stelle = liste.size - 1; return true }; return false }

    fun alsNaechstes(neu: List<Titel>) { liste.addAll(stelle + 1, neu); val o = ordnung.indexOfFirst { it.id == jetzt?.id }; ordnung.addAll(o + 1, neu); if (stelle < 0) stelle = 0 }
    fun ansEnde(neu: List<Titel>) { liste.addAll(neu); ordnung.addAll(neu); if (stelle < 0 && liste.isNotEmpty()) stelle = 0 }
    fun entfernen(i: Int) {
        if (i !in liste.indices) return
        val t = liste.removeAt(i); ordnung.indexOfFirst { it.id == t.id }.let { if (it >= 0) ordnung.removeAt(it) }
        if (i < stelle) stelle-- else if (stelle >= liste.size) stelle = liste.size - 1
    }
    fun verschieben(von: Int, nach: Int) {
        if (von !in liste.indices || nach !in liste.indices || von == nach) return
        val t = liste.removeAt(von); liste.add(nach, t)
        stelle = when { stelle == von -> nach; von < stelle && nach >= stelle -> stelle - 1; von > stelle && nach <= stelle -> stelle + 1; else -> stelle }
        if (!zufall) ordnung = ArrayList(liste)
    }
}

/** Selbst zusammengestellte Mischungen nach Tempo, Tonart und Genre. */
object Mischung {
    data class Stimmung(val name: String, val info: String, val passt: (Titel, Angaben?) -> Boolean)
    private fun g(t: Titel, vararg w: String) = w.any { t.genre.lowercase().contains(it) }
    val STIMMUNGEN = listOf(
        Stimmung("Schweben", "ruhig, flächig, ohne harten Beat") { t, a -> g(t, "ambient", "drone", "meditat", "new age", "downtempo", "chill") || (a != null && a.bpm == 0f && a.lufs < -13f) },
        Stimmung("Fließen", "entspannter Beat bis 110 BPM") { _, a -> a != null && a.bpm in 60f..110f },
        Stimmung("Tanzen", "110 bis 138 BPM") { _, a -> a != null && a.bpm > 110f && a.bpm <= 138f },
        Stimmung("Abheben", "schneller als 138 BPM") { t, a -> (a != null && a.bpm > 138f) || (a == null && g(t, "psy", "tekk", "hardtek", "core")) },
    )

    /** Ordnet Titel so, dass Tempo und Tonart von einem zum nächsten möglichst gut passen (gierig, mit etwas Zufall am Anfang). */
    fun flussOrdnen(titel: List<Titel>, angaben: (String) -> Angaben?, start: Titel? = null): List<Titel> {
        if (titel.size < 3) return titel
        val rest = ArrayList(titel); val aus = ArrayList<Titel>()
        var j = start ?: rest[0]; rest.removeAll { it.id == j.id }; aus += j
        while (rest.isNotEmpty()) {
            val a = angaben(j.id)
            val n = rest.minByOrNull { kosten(j, a, it, angaben(it.id)) }!!
            rest.remove(n); aus += n; j = n
        }
        return aus
    }

    fun kosten(j: Titel, a: Angaben?, t: Titel, b: Angaben?): Double {
        if (a == null || b == null) return 6.0 + (if (j.genre.isNotEmpty() && j.genre == t.genre) -2 else 0)
        var k = 0.0
        if (a.bpm > 0 && b.bpm > 0) { var v = b.bpm / a.bpm.toDouble(); if (v > 1.7) v /= 2; if (v < 0.6) v *= 2; k += minOf(8.0, kotlin.math.abs(v - 1) * 80) } else if ((a.bpm > 0) != (b.bpm > 0)) k += 5
        k += when (tonAbstand(a.tonart, b.tonart)) { 0 -> 0.0; 1 -> 0.7; else -> 3.0 }
        k += kotlin.math.abs(a.lufs - b.lufs) * 0.15
        if (j.genre.isNotEmpty() && j.genre == t.genre) k -= 1
        if (j.kuenstler == t.kuenstler) k += 1.2
        return k
    }

    /** Titel, die gut zum laufenden passen – beste zuerst. */
    fun passendZu(j: Titel, alle: List<Titel>, angaben: (String) -> Angaben?): List<Titel> {
        val a = angaben(j.id) ?: return emptyList()
        return alle.filter { it.id != j.id && it.schluessel != j.schluessel }.mapNotNull { t -> angaben(t.id)?.let { Pair(t, kosten(j, a, t, it)) } }
            .filter { it.second < 5 }.sortedBy { it.second }.take(60).map { it.first }
    }
}

/**
 * Lautstärke in halben Prozent ([v] = 0…200), obwohl Android nur grobe Stufen kennt: die nächsthöhere Stufe, dazu ein Faktor ≤ 1,
 * mit dem Mukke selbst leiser spielt. [db] = wie laut eine Stufe ist (vom Handy, null = sagt es nicht).
 */
fun feinLaut(v: Int, stufen: Int, db: (Int) -> Float?): Pair<Int, Float> {
    if (v <= 0 || stufen <= 0) return Pair(0, 1f)
    val i = ((v * stufen + 199) / 200).coerceAtMost(stufen); val anteil = (v * stufen / 200f - (i - 1)).coerceIn(0f, 1f)
    if (anteil >= 0.999f) return Pair(i, 1f)
    if (i == 1) return Pair(1, anteil)                     // unter der leisesten Stufe geht es gleichmäßig bis zur Stille
    val u = db(i - 1); val o = db(i); val sprung = if (u != null && o != null && u.isFinite() && o.isFinite() && o - u in 0.01f..15f) o - u else 40f / stufen
    return Pair(i, Math.pow(10.0, -sprung * (1 - anteil) / 20.0).toFloat())
}
/** Wie weit ein Finger für einen Schritt wandert (in dp): langsam ziehen = fein, schnell = grob. [tempo] in dp je ms. */
fun lautWeg(tempo: Float, fein: Float, grob: Float): Float = fein + (grob - fein) * ((tempo - 0.25f) / 0.9f).coerceIn(0f, 1f)

/** Mehrere Lautsprecher zusammen lauter oder leiser: jeder von seinem eigenen Wert aus, der Unterschied bleibt. [um] zählt ab [v]; 0…100 ist das Ende. */
fun lautZusammen(v: List<Int>, um: Int): List<Int> = v.map { (it + um).coerceIn(0, 100) }
/** Wie weit es gemeinsam geht: hoch, bis der lauteste voll ist (sonst holten die leisen auf), runter, bis alle still sind. */
fun lautSpanne(v: List<Int>): IntRange = if (v.isEmpty()) 0..0 else -maxOf(0, v.max())..maxOf(0, 100 - v.max())

/** Was sich Mukke zu einem Ausgang merkt. [laut] = halbe Prozent beim Handy, 0…100 bei Anlagen, -1 = noch nichts. Klang in dB. */
data class Ausgang(val laut: Int = -1, val bass: Int = 0, val mitte: Int = 0, val hoehen: Int = 0)
object Ausgaenge {
    fun lesen(s: String): LinkedHashMap<String, Ausgang> { val m = LinkedHashMap<String, Ausgang>(); for (z in s.split('\n')) { val t = z.split('\t'); if (t.size == 5) { val n = t.drop(1).map { it.toIntOrNull() ?: 0 }; m[t[0]] = Ausgang(n[0].coerceIn(-1, 200), n[1].coerceIn(-12, 12), n[2].coerceIn(-12, 12), n[3].coerceIn(-12, 12)) } }; return m }
    /** Der zuletzt geänderte steht vorn, mehr als 40 braucht niemand. */
    fun setzen(s: String, wer: String, a: Ausgang): String { val m = lesen(s); m.remove(wer); return (listOf(wer to a) + m.entries.map { it.key to it.value }).take(40).joinToString("\n") { (k, x) -> "$k\t${x.laut}\t${x.bass}\t${x.mitte}\t${x.hoehen}" } }
    fun schluessel(art: String, name: String) = "$art:${name.replace('\t', ' ').replace('\n', ' ').trim()}"
}
/** Reihen in der gewünschten Folge; was in [folge] nicht vorkommt, bleibt hinter seinem bisherigen Vorgänger. */
fun reihenOrdnen(da: List<String>, folge: List<String>): List<String> { val o = folge.filter { it in da }.distinct().toMutableList(); for ((i, n) in da.withIndex()) if (n !in o) { val v = da.take(i).lastOrNull { it in o }; o.add(if (v == null) 0 else o.indexOf(v) + 1, n) }; return o }

/** Die öffentliche Bandcamp-Seite zu einem Lied, sonst null. Liegt es als Datei da und ist zugleich ein Kauf, kommt sie vom Album. Nie Ton-Adressen, eigene Server oder Zugangsdaten. */
fun bandcampLink(t: Titel, p: Platte?): String? { val gut = Regex("https://[^/?#@]+/(album|track)/[^?#]+"); return (listOf(if (t.quelle == Quelle.BANDCAMP) t.ort else "") + (p?.alle ?: emptyList()).filter { it.quelle == Quelle.BANDCAMP }.map { it.seite }).firstOrNull { gut.matches(it) } }
/** Text zum Verschicken: was es ist, darunter je Album ein Link. */
fun linkText(l: List<Pair<Titel, String>>): String = l.groupBy { it.second }.entries.joinToString("\n\n") { (u, x) -> (if (x.size <= 5) x.joinToString("\n") { "${it.first.kuenstler} – ${it.first.name}" } else "${x[0].first.kuenstler} – ${x[0].first.album}") + "\n" + u }
