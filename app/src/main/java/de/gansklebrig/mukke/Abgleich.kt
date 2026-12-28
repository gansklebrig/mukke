package de.gansklebrig.mukke

/*
 * Abgleich zwischen Geräten (Handy, Windows). Ohne Android, damit beide denselben Code nutzen und er sich testen lässt.
 *
 * Jedes Gerät schreibt nur seine eigene Datei: alles, was es je geändert hat, mit Zeit. Gelesen werden alle; je Schlüssel gilt die neueste
 * Änderung, auch ein „nicht mehr“. So kann nichts gleichzeitig überschrieben werden, und die Reihenfolge des Ankommens ist egal.
 * Änderungen werden nicht mitgeschrieben, sondern gefunden: Vergleich mit dem Stand, den dieses Gerät zuletzt abgeglichen hatte.
 * Lieder heißen überall anders (Android-Nummer, Windows-Pfad), darum reisen Künstler, Name und Länge mit.
 */

/** Ein Lied, wie es über Geräte hinweg heißt. [id] nur, wenn sie überall gleich ist (Bandcamp, Server …), sonst leer. */
data class LiedRef(val id: String, val kuenstler: String, val name: String, val sek: Int) {
    val schluessel: String by lazy(LazyThreadSafetyMode.PUBLICATION) { normName(kuenstler) + "|" + normTitel(name) }          // wird bei jedem Vergleich gebraucht
    fun liste(): List<Any?> = listOf(id, kuenstler, name, sek.toDouble())
    companion object {
        fun aus(x: Any?): LiedRef? = (x as? List<*>)?.takeIf { it.size == 4 }?.let { LiedRef(it[0] as? String ?: "", it[1] as? String ?: "", it[2] as? String ?: return null, (it[3] as? Double ?: 0.0).toInt()) }
        fun von(t: Titel) = LiedRef(if (Sicherungsregeln.bleibtGleich(t.id)) t.id else "", t.kuenstler, t.name, (t.dauerMs / 1000).toInt())
    }
}

/** Ein Wert mit dem Zeitpunkt seiner Änderung; [wert] null = gelöscht. */
data class AbEintrag(val zeit: Long, val wert: Any?)
/** Was ein Gerät geändert hat. */
data class AbStand(val geraet: String, val name: String, val eintraege: Map<String, AbEintrag>)

/** Wo die Dateien liegen (GitHub, im Test ein Speicher). */
interface Ablage {
    /** Dateiname → Fassung (ändert sich mit jedem Schreiben). */
    fun liste(): Map<String, String>
    fun lesen(name: String): String
    fun schreiben(name: String, text: String)
}
/** Der eigene Bestand als flache Liste Schlüssel → Wert, dazu der Weg, fremde Änderungen zu übernehmen. */
interface AbLokal {
    fun stand(): Map<String, Any?>
    /** Wann etwas geändert wurde, falls bekannt (nur für den allerersten Abgleich wichtig). */
    fun zeit(schluessel: String): Long? = null
    /** Vor dem ersten Abgleich: Gleiches zusammenführen (etwa Playlists mit demselben Namen). */
    fun vorbereiten(fremd: Map<String, Any?>) {}
    fun anwenden(neu: Map<String, Any?>)
}

object AbText {
    fun wert(x: Any?): String = when (x) {
        null -> "null"; is String -> Json.text(x); is Boolean -> "$x"; is Double -> if (x == Math.rint(x) && Math.abs(x) < 1e15) "${x.toLong()}" else "$x"; is Number -> wert(x.toDouble())
        is List<*> -> x.joinToString(",", "[", "]") { wert(it) }; is Map<*, *> -> x.entries.joinToString(",", "{", "}") { Json.text(it.key.toString()) + ":" + wert(it.value) }; else -> Json.text(x.toString()) }
    fun schreiben(s: AbStand) = "{\"mukke\":1,\"geraet\":${Json.text(s.geraet)},\"name\":${Json.text(s.name)},\"e\":{\n" + s.eintraege.entries.joinToString(",\n") { (k, e) -> Json.text(k) + ":[${e.zeit}," + wert(e.wert) + "]" } + "\n}}"
    /** null = nicht zu lesen (halb geschrieben, fremde Datei). */
    fun lesen(t: String): AbStand? = try { val m = Json.lesen(t) as Map<*, *>; if ((m["mukke"] as? Double) != 1.0) null else AbStand(m["geraet"] as String, m["name"] as? String ?: "", eintraege(m["e"])) } catch (_: Exception) { null }
    private fun eintraege(x: Any?): Map<String, AbEintrag> { val o = LinkedHashMap<String, AbEintrag>(); for ((k, v) in x as Map<*, *>) { val l = v as? List<*> ?: continue; if (l.size == 2) o[k as String] = AbEintrag((l[0] as? Double ?: continue).toLong(), l[1]) }; return o }
}

class Abgleicher(private val geraet: String, private val name: String, private val lokal: AbLokal, private val uhr: () -> Long = System::currentTimeMillis) {
    private var eigen = LinkedHashMap<String, AbEintrag>()
    /** So sah der eigene Bestand beim letzten Vergleich aus. */
    private var basis: Map<String, Any?> = emptyMap(); private var ersterMal = true
    private val fremd = HashMap<String, Pair<String, AbStand>>()          // Datei → Fassung, Inhalt
    private var ungesendet = false
    /** Andere Geräte, die mitmachen. Nie mit Sperre: Die Oberfläche fragt danach, während ein Durchgang läuft – und der wartet seinerseits auf die Oberfläche. */
    @Volatile var andere: List<String> = emptyList(); private set
    private fun andereMerken() { andere = fremd.values.map { it.second.name } }
    /** Was gerade geschieht und wie weit es ist (0 bis 1); kommt aus dem Hintergrund. */
    @Volatile var schritt: (String, Float) -> Unit = { _, _ -> }

    /** Alles, was einen Neustart überleben muss. */
    @Synchronized fun merken(): String = "{\"eigen\":" + Json.text(AbText.schreiben(AbStand(geraet, name, eigen))) + ",\"basis\":" + AbText.wert(basis) + ",\"neu\":$ungesendet,\"erst\":$ersterMal,\"fremd\":{" +
        fremd.entries.joinToString(",") { (d, p) -> Json.text(d) + ":[" + Json.text(p.first) + "," + Json.text(AbText.schreiben(p.second)) + "]" } + "}}"
    @Synchronized fun erinnern(t: String) { try { val m = Json.lesen(t) as Map<*, *>; eigen = LinkedHashMap(AbText.lesen(m["eigen"] as String)!!.eintraege); @Suppress("UNCHECKED_CAST") run { basis = m["basis"] as Map<String, Any?> }; ungesendet = m["neu"] == true; ersterMal = m["erst"] != false
        for ((d, p) in m["fremd"] as Map<*, *>) { val l = p as List<*>; AbText.lesen(l[1] as String)?.let { fremd[d as String] = Pair(l[0] as String, it) } } } catch (_: Exception) { eigen = LinkedHashMap(); basis = emptyMap(); fremd.clear(); ersterMal = true }; andereMerken() }

    private fun zusammen(): Map<String, AbEintrag> { val o = HashMap<String, Pair<AbEintrag, String>>()
        for ((g, e) in fremd.values.map { Pair(it.second.geraet, it.second.eintraege) } + Pair(geraet, eigen)) for ((k, x) in e) { val da = o[k]; if (da == null || x.zeit > da.first.zeit || x.zeit == da.first.zeit && g > da.second) o[k] = Pair(x, g) }
        return o.mapValues { it.value.first } }

    /** Eigene Änderungen festhalten; braucht kein Netz. true = es gibt welche. */
    @Synchronized fun erfassen(jetzt: Map<String, Any?> = lokal.stand()): Boolean {
        val alle = zusammen(); val nun = maxOf(uhr(), (alle.values.maxOfOrNull { it.zeit } ?: 0L).coerceAtMost(uhr() + 86_400_000) + 1); var neu = false          // geht die Uhr eines Geräts vor, zählt die spätere Änderung trotzdem
        for (k in jetzt.keys + basis.keys) { val w = jetzt[k]; if (w == basis[k]) continue
            val g = alle[k]; if (g != null && g.wert == w) continue          // steht schon genau so da
            eigen[k] = AbEintrag(if (ersterMal) lokal.zeit(k) ?: 1 else nun, w); neu = true }
        basis = jetzt; ersterMal = false; if (neu) ungesendet = true; return neu }

    /** Ein ganzer Durchgang: holen, vergleichen, übernehmen, abgeben. true = hier hat sich etwas geändert. [sichern] läuft, bevor etwas abgegeben wird. */
    @Synchronized fun abgleichen(ort: Ablage, sichern: (String) -> Unit): Boolean {
        schritt("Fragt GitHub", 0.05f); val meine = "geraet-$geraet.json"; val da = ort.liste().filterKeys { it.startsWith("geraet-") && it.endsWith(".json") }
        val offen = da.filter { (d, f) -> d != meine && fremd[d]?.first != f }.entries.toList()
        for ((i, x) in offen.withIndex()) { val (d, f) = x; schritt("Holt die Listen der anderen Geräte", 0.1f + 0.2f * i / offen.size); AbText.lesen(ort.lesen(d))?.let { fremd[d] = Pair(f, it) } }          // halb Geschriebenes: beim nächsten Mal
        fremd.keys.retainAll(da.keys); andereMerken(); schritt("Vergleicht", 0.32f)
        if (ersterMal) lokal.vorbereiten(zusammen().mapValues { it.value.wert })
        val vorher = lokal.stand(); val neues = erfassen(vorher)
        val tun = zusammen().filter { (k, e) -> e.wert != vorher[k] }.mapValues { it.value.wert }
        val still = tun.isEmpty() && offen.isEmpty() && !neues && !ungesendet && meine in da; if (still) return false          // nichts zu tun: dann auch nichts auf die Platte schreiben
        var anders = false
        if (tun.isNotEmpty()) { schritt("Übernimmt ${tun.size} Änderungen", 0.4f); lokal.anwenden(tun); val nachher = lokal.stand(); val b = HashMap(basis)
            // nur was übernommen werden sollte, zählt als abgeglichen: Was der Mensch inzwischen getippt hat, fällt beim nächsten Vergleich auf
            for (k in tun.keys) { if (nachher[k] != vorher[k]) anders = true; if (k in nachher) b[k] = nachher[k] else b.remove(k) }; basis = b }
        sichern(merken())
        if (ungesendet || meine !in da) { schritt("Gibt deine Listen ab", 0.85f); ort.schreiben(meine, AbText.schreiben(AbStand(geraet, name, eigen))); ungesendet = false; sichern(merken()) }
        return anders }
}

/** Der Bestand einer Mukke-App, so weit der Abgleich ihn braucht. */
interface AbBestand {
    fun titel(id: String): Titel?
    /** Die passende eigene Kennung zu einem Lied von anderswo. */
    fun finde(r: LiedRef): String?
    fun herzen(): List<Pair<String, Long>>; fun herz(id: String, an: Boolean, zeit: Long)
    fun alben(): List<Pair<String, Long>>; fun album(schluessel: String, an: Boolean)
    /** Nur eigene Playlists, nicht die von Bandcamp & Co. */
    fun listen(): List<Playliste>; fun listeNeu(name: String, titel: List<String>): Long; fun listeSetzen(nr: Long, name: String, titel: List<String>); fun listeWeg(nr: Long)
    fun stellen(): Map<String, Long>; fun stelle(id: String, ms: Long)
    fun abos(): Map<String, String>; fun abo(adresse: String, an: Boolean)
    fun gehoert(): Set<String>; fun gehoert(id: String, an: Boolean)
    /** Genre von Hand: „Album⇥Genre“ → ja/nein. */
    fun stile(): Map<String, Boolean>; fun stil(k: String, an: Boolean?)
    fun fertig() {}
    /** Viele Änderungen auf einmal (in der Datenbank: ein einziger Vorgang statt Tausender). */
    fun gemeinsam(f: () -> Unit) = f()
}

/** Übersetzt zwischen dem Bestand einer App und den Schlüsseln des Abgleichs. [gemerkt] überlebt Neustarts (siehe [merken]). */
class AbUebersetzer(private val b: AbBestand) : AbLokal {
    /** Eigene Kennung → so heißt das Lied überall. Bleibt auch, wenn die Datei hier fehlt: sonst sähe eine herausgenommene Speicherkarte aus wie „Herz entfernt“. */
    private val namen = HashMap<String, LiedRef>(); private val listenNr = LinkedHashMap<Long, String>()
    /** Wie viel von einem großen Schwung schon übernommen ist (0 bis 1). */
    var fortschritt: (Float) -> Unit = {}
    @Volatile private var herzZeit: Map<String, Long> = emptyMap(); @Volatile private var albumZeit: Map<String, Long> = emptyMap()
    fun merken(): String = AbText.wert(mapOf("namen" to namen.mapValues { it.value.liste() }, "listen" to listenNr.mapKeys { "${it.key}" }))
    fun erinnern(t: String) { try { val m = Json.lesen(t) as Map<*, *>; for ((k, v) in m["namen"] as Map<*, *>) LiedRef.aus(v)?.let { namen[k as String] = it }; for ((k, v) in m["listen"] as Map<*, *>) listenNr[(k as String).toLong()] = v as String } catch (_: Exception) { } }

    private fun ref(id: String): LiedRef? = namen[id] ?: b.titel(id)?.let { LiedRef.von(it) }?.also { namen[id] = it }
    /** Eigene Kennung zu einem Lied; fehlt es hier, ein Platzhalter, damit Playlists beim Zurückschicken vollständig bleiben. */
    private fun hier(r: LiedRef): String { val id = (if (r.id.isNotEmpty() && b.titel(r.id) != null) r.id else b.finde(r)) ?: r.id.ifEmpty { "fern:${r.schluessel}" }; namen[id] = r; return id }
    private fun stelleId(id: String) = if (Sicherungsregeln.bleibtGleich(id)) id else ref(id)?.let { "lied:" + it.schluessel }

    override fun stand(): Map<String, Any?> { val o = LinkedHashMap<String, Any?>()
        val hz = HashMap<String, Long>(); for ((id, z) in b.herzen()) ref(id)?.let { if (o.putIfAbsent("herz/" + it.schluessel, it.liste()) == null) hz[it.schluessel] = z }; herzZeit = hz
        val al = b.alben(); for ((s, _) in al) o["album/$s"] = true; albumZeit = al.toMap()
        for (l in b.listen()) { val nr = listenNr.getOrPut(l.id) { java.util.UUID.randomUUID().toString() }; o["liste/$nr"] = mapOf("n" to l.name, "t" to l.titel.mapNotNull { ref(it)?.liste() }) }
        for ((id, ms) in b.stellen()) if (ms > 0) stelleId(id)?.let { o["stelle/$it"] = ms.toDouble() }
        for (a in b.abos().keys) o["abo/$a"] = true
        for (id in b.gehoert()) o["folge/$id"] = true
        for ((k, an) in b.stile()) o["stil/$k"] = an
        return o }
    /** Aus dem letzten [stand]; einzeln nachzuschlagen wäre bei Tausenden Herzen eine Ewigkeit. */
    override fun zeit(schluessel: String): Long? = when { schluessel.startsWith("herz/") -> herzZeit[schluessel.substring(5)]; schluessel.startsWith("album/") -> albumZeit[schluessel.substring(6)]; else -> null }
    /** Beim ersten Mal: Playlists gleichen Namens sind dieselbe; ihre Titel kommen zusammen. */
    override fun vorbereiten(fremd: Map<String, Any?>) { val da = b.listen().filter { it.id !in listenNr }.associateBy { it.name }
        for ((k, v) in fremd) { if (!k.startsWith("liste/")) continue; val m = v as? Map<*, *> ?: continue; val l = da[m["n"]] ?: continue; val ids = (m["t"] as? List<*>).orEmpty().mapNotNull { LiedRef.aus(it) }.map { hier(it) }
            listenNr[l.id] = k.substring(6); b.listeSetzen(l.id, l.name, ids + l.titel.filter { it !in ids }) } }

    override fun anwenden(neu: Map<String, Any?>) { b.gemeinsam { eintragen(neu) }; b.fertig() }
    private fun eintragen(neu: Map<String, Any?>) { val jeHerz = b.herzen().groupBy({ ref(it.first)?.schluessel }, { it.first }); val jeStelle by lazy(LazyThreadSafetyMode.NONE) { b.stellen().keys.groupBy { stelleId(it) } }; val nrs = b.listen().mapTo(HashSet()) { it.id }; var i = 0
        for ((k, v) in neu) { if (i++ % 50 == 0) fortschritt(i / neu.size.toFloat())
             val rest = k.substringAfter('/'); try { when (k.substringBefore('/')) {
            "herz" -> { val alt = jeHerz[rest] ?: emptyList(); val r = LiedRef.aus(v)
                if (r == null) alt.forEach { b.herz(it, false, 0) } else if (alt.isNotEmpty()) alt.forEach { namen[it] = r } else { val id = (if (r.id.isNotEmpty() && b.titel(r.id) != null) r.id else b.finde(r)); if (id != null) { namen[id] = r; b.herz(id, true, System.currentTimeMillis()) } } }          // fehlt das Lied hier noch, wartet das Herz
            "album" -> b.album(rest, v == true)
            "liste" -> { val nr = listenNr.entries.firstOrNull { it.value == rest }?.key?.takeIf { it in nrs }; val m = v as? Map<*, *>
                if (m == null) { if (nr != null) { b.listeWeg(nr); listenNr.remove(nr) } }
                else { val n = m["n"] as? String ?: "Playlist"; val ids = (m["t"] as? List<*>).orEmpty().mapNotNull { LiedRef.aus(it) }.map { hier(it) }; if (nr != null) b.listeSetzen(nr, n, ids) else listenNr[b.listeNeu(n, ids)] = rest } }
            "stelle" -> { val ms = (v as? Double ?: 0.0).toLong(); if (!rest.startsWith("lied:")) b.stelle(rest, ms) else { val da = jeStelle[rest] ?: emptyList(); if (da.isNotEmpty()) da.forEach { b.stelle(it, ms) } else if (ms > 0) rest.substring(5).let { s -> b.finde(LiedRef("", s.substringBefore('|'), s.substringAfter('|'), 0)) }?.let { b.stelle(it, ms) } } }
            "abo" -> b.abo(rest, v != null)
            "folge" -> b.gehoert(rest, v == true)
            "stil" -> b.stil(rest, v as? Boolean)
        } } catch (_: Exception) { } }          // ein kaputter Eintrag hält den Rest nicht auf
    }
}

/** Playlists enthalten auch Lieder, die es hier nicht gibt; sie sind unsichtbar, dürfen beim Umsortieren aber nicht verrutschen. [von]/[nach] zählen nur Sichtbares. */
fun sichtbarVerschieben(ids: List<String>, da: (String) -> Boolean, von: Int, nach: Int): List<String> { val s = ids.indices.filter { da(ids[it]) }; if (von !in s.indices || nach !in s.indices || von == nach) return ids
    val l = ids.toMutableList(); val x = l.removeAt(s[von]); l.add(s[nach], x); return l }
fun sichtbarEntfernen(ids: List<String>, da: (String) -> Boolean, i: Int, id: String): List<String> { val s = ids.indices.filter { da(ids[it]) }; val l = ids.toMutableList(); val p = s.getOrNull(i); if (p != null && l[p] == id) l.removeAt(p) else l.remove(id); return l }
