package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Woher der Ton eines Titels kommt: Datei auf der Platte oder Adresse im Netz (Hintergrund). */
object Strom {
    fun ordner() = (Einst.text("podOrdner").ifEmpty { null }?.let { File(it) } ?: File(Ort.daten, "Podcasts")).apply { mkdirs() }
    fun datei(t: Titel) = File(ordner(), Rss.kurz(t.id) + "." + (t.pfad.substringBefore('\n').ifEmpty { "mp3" }).filter { it.isLetterOrDigit() }.take(4).ifEmpty { "mp3" })
    fun daheim(t: Titel) = t.quelle == Quelle.LOKAL || t.quelle == Quelle.BUCH || t.wort && datei(t).isFile
    fun adresse(t: Titel): Adresse = when (t.quelle) {
        Quelle.LOKAL, Quelle.BUCH -> Umziehen.hier(t.ort).let { if (File(it).isFile) Adresse(it) else null } ?: throw QuellFehler("die Datei ist nicht da")
        Quelle.PODCAST -> datei(t).let { if (it.isFile) Adresse(it.path) else Adresse(t.ort) }
        Quelle.BANDCAMP -> Bc.adresse(t)
        else -> throw QuellFehler("gibt es am PC noch nicht") }
    private val laedt = ConcurrentHashMap.newKeySet<String>()
    fun laden(l: List<Titel>, fertig: () -> Unit = {}) { val neu = l.filter { it.wort && !daheim(it) && laedt.add(it.id) }; if (neu.isEmpty()) return
        Ort.im { try { for ((i, t) in neu.withIndex()) { val z = datei(t); val teil = File(z.path + ".teil"); val kopf = "Lädt ${t.name}" + if (neu.size > 1) " (${i + 1} von ${neu.size})" else ""; Taetigkeit.setze("laden", kopf)
            if (Netz.laden(Adresse(t.ort), teil) { n, von -> if (von > 0) Taetigkeit.setze("laden", kopf, n / von.toFloat()) }) teil.renameTo(z); laedt -= t.id; Bib.melden() } } catch (e: Exception) { Ort.oben { Spieler.hinweis("Download ging nicht: ${e.message}", null) } } finally { neu.forEach { laedt -= it.id }; Taetigkeit.weg("laden"); Ort.oben(fertig) } } }
    fun loeschen(l: List<Titel>) { for (t in l) if (t.quelle == Quelle.PODCAST) datei(t).delete(); Bib.melden() }
}

/** Podcasts und Hörbücher. Abos, Gehörtes und Stellen stehen in [Bib] und reisen mit dem Abgleich; hier liegt, was man jederzeit neu holen kann. */
object Wort {
    private val datei = File(Ort.daten, "podcasts.json")
    @Volatile var podcasts: List<Podcast> = emptyList(); private set
    @Volatile var regal: List<Podcast> = emptyList(); private set
    @Volatile private var folgen: Map<String, List<Titel>> = emptyMap(); @Volatile private var nachId: Map<String, Titel> = emptyMap(); private val kapitelRoh = ConcurrentHashMap<String, String>()
    @Volatile private var eigene: Map<String, List<Titel>> = emptyMap(); @Volatile private var eigeneNach: Map<String, Titel> = emptyMap()
    /** Hörbücher aus eigenen Dateien; sie werden bei jedem Start neu gelesen, darum nicht mitgespeichert. */
    fun eigeneSetzen(l: Map<String, List<Titel>>) { eigene = l; eigeneNach = l.values.flatten().associateBy { it.id } }
    fun eigeneAlle(): List<Titel> = eigene.values.flatten()
    fun titel(id: String) = nachId[id] ?: eigeneNach[id]; fun folgen(id: String) = folgen[id] ?: eigene[id] ?: emptyList()
    private fun setzen(f: Map<String, List<Titel>>) { folgen = f; nachId = f.values.flatten().associateBy { it.id } }

    private fun pl(p: Podcast) = listOf(p.id, p.name, p.autor, p.adresse, p.cover, p.info, p.stand.toDouble())
    private fun tl(t: Titel) = listOf(t.id, t.name, t.kuenstler, t.album, t.albumId, t.nr.toDouble(), t.dauerMs.toDouble(), t.genre, t.hinzu.toDouble(), t.ort, t.cover, t.pfad)
    private fun s(x: Any?) = x as? String ?: ""; private fun z(x: Any?) = (x as? Double ?: 0.0).toLong()
    fun laden() { try { val m = Json.lesen(datei.readText()) as Map<*, *>; val p = { x: Any? -> (x as List<*>).map { val l = it as List<*>; Podcast(s(l[0]), s(l[1]), s(l[2]), s(l[3]), s(l[4]), s(l[5]), z(l[6])) } }; podcasts = p(m["podcasts"]); regal = p(m["regal"])
        setzen((m["folgen"] as Map<*, *>).entries.associate { (k, v) -> s(k) to (v as List<*>).map { val l = it as List<*>; Titel(s(l[0]), Quelle.PODCAST, s(l[1]), s(l[2]), s(l[3]), s(l[4]), z(l[5]).toInt(), z(l[6]), s(l[7]), 0, z(l[8]), s(l[9]), s(l[10]), s(l[11])) } }); for ((k, v) in m["kapitel"] as Map<*, *>) kapitelRoh[s(k)] = s(v) } catch (_: Exception) { } }
    @Synchronized private fun sichern() { Ort.schreiben(datei, AbText.wert(mapOf("podcasts" to podcasts.map { pl(it) }, "regal" to regal.map { pl(it) }, "folgen" to folgen.mapValues { e -> e.value.map { tl(it) } }, "kapitel" to kapitelRoh.toMap()))) }

    // ---- Podcasts ----
    fun holen(adresse: String): Verzeichnis { val c = Netz.oeffnen(adresse); try { if (c.responseCode != 200) throw QuellFehler("Der Podcast antwortet nicht (${c.responseCode})"); return Rss.lesen(java.io.ByteArrayInputStream(c.inputStream.readNBytes(40_000_000)), adresse) } finally { c.disconnect() } }
    fun suchen(q: String): List<Podcast> { val a = Netz.ruf(Rss.suchAdresse(q, java.util.Locale.getDefault().country)); if (a.code != 200) throw QuellFehler("Die Suche antwortet gerade nicht (${a.code})"); return Rss.suche(a.text) }
    fun abonniert(id: String) = podcasts.any { it.id == id }
    private fun jetzt() = System.currentTimeMillis() / 1000
    @Synchronized private fun dazu(v: Verzeichnis) { val p = v.podcast.copy(stand = jetzt()); podcasts = (podcasts.filter { it.id != p.id } + p).sortedBy { it.name.lowercase() }; val bleibt = folgen(p.id).filter { a -> v.folgen.none { it.id == a.id } && (Bib.stelleVon(a.id) > 0 || Strom.datei(a).isFile) }; setzen(folgen + (p.id to v.folgen + bleibt)); kapitelRoh += v.kapitel }
    fun abonnieren(v: Verzeichnis) { dazu(v); Bib.abo(v.podcast.adresse, true); Bib.eigenesSichern(); Ort.im { sichern() }; Bib.melden() }
    fun abbestellen(p: Podcast) { podcasts = podcasts.filter { it.id != p.id }; setzen(folgen - p.id); Bib.abo(p.adresse, false); Bib.eigenesSichern(); Ort.im { sichern() }; Bib.melden() }
    private val laeuft = java.util.concurrent.atomic.AtomicBoolean(false)
    /** Neues holen, dazu Abos vom Handy übernehmen und dort Abbestelltes entfernen. */
    fun auffrischen(gleich: Boolean = false) { if (!laeuft.compareAndSet(false, true)) return; Ort.im { try {
        val will = Bib.abos().keys.toSet(); val weg = podcasts.filter { it.adresse !in will }; if (weg.isNotEmpty()) synchronized(this) { podcasts = podcasts - weg.toSet(); setzen(folgen - weg.map { it.id }.toSet()) }
        val alt = jetzt() - if (gleich) 60 else 3 * 3600; val l = will.filter { a -> podcasts.none { it.adresse == a && it.stand >= alt } }
        for ((i, a) in l.withIndex()) { Taetigkeit.setze("quelle:PODCAST", "Sieht nach neuen Podcast-Folgen", i / l.size.toFloat()); try { val v = holen(a); dazu(Verzeichnis(v.podcast.copy(adresse = a), v.folgen, v.kapitel)); Bib.melden() } catch (e: Exception) { Ort.echo("Podcast $a: ${e.message}") } }
        if (weg.isNotEmpty() || l.isNotEmpty()) { sichern(); Bib.melden() } } finally { Taetigkeit.weg("quelle:PODCAST"); laeuft.set(false) } } }
    fun neue(): List<Titel> { val ab = jetzt() - 30 * 86400L; val g = Bib.gehoert(); return podcasts.flatMap { p -> folgen(p.id).filter { it.hinzu > ab && it.id !in g }.sortedByDescending { it.hinzu }.take(5) }.sortedByDescending { it.hinzu } }
    fun angefangen(): List<Titel> = Bib.stellen().keys.reversed().mapNotNull { titel(it) }.filter { !it.istKapitel }

    // ---- Hörbücher ----
    fun buecher(): List<Buch> = regal.map { p -> Buch(p.id, p.name, p.autor, p.cover, p.info, folgen(p.id).sortedBy { it.nr }, p.adresse) } + eigene.map { (id, l) -> Buch(id, l[0].album, l[0].kuenstler, "", "", l) }.sortedByDescending { b -> b.kapitel.maxOf { it.hinzu } }
    fun buch(id: String) = buecher().firstOrNull { it.id == id }
    fun buchSuche(q: String, sprache: String, seite: Int): Pair<List<BuchFund>, Boolean> { val a = Netz.ruf(Buecher.suchAdresse(q, sprache, false, seite)); if (a.code != 200) throw QuellFehler("Das Hörbuch-Archiv antwortet gerade nicht (${a.code})"); return Buecher.sucheLesen(a.text, seite) }
    fun buchHolen(k: String): Buch { val a = Netz.ruf(Buecher.buchAdresse(k)); if (a.code != 200) throw QuellFehler("Das Hörbuch-Archiv antwortet gerade nicht (${a.code})"); return Buecher.buchLesen(a.text, k) }
    fun insRegal(b: Buch) { synchronized(this) { regal = listOf(Podcast(b.id, b.name, b.autor, b.seite, b.cover, b.info, jetzt())) + regal.filter { it.id != b.id }; setzen(folgen + (b.id to b.kapitel)) }; Ort.im { sichern() }; Bib.melden() }
    fun ausRegal(b: Buch) { synchronized(this) { regal = regal.filter { it.id != b.id }; setzen(folgen - b.id) }; Ort.im { sichern() }; Bib.melden() }
    fun weiterBei(b: Buch) = Buecher.weiterBei(b.kapitel, Bib.gehoert(), Einst.text("buch:${b.id}")) { Bib.stelleVon(it) }
    fun anteil(b: Buch) = Buecher.anteil(b.kapitel, Bib.gehoert()) { Bib.stelleVon(it) }; fun rest(b: Buch) = Buecher.restMs(b.kapitel, Bib.gehoert()) { Bib.stelleVon(it) }
    fun lief(t: Titel) { if (t.istKapitel) Einst.setzen("buch:${t.albumId}", t.id) }

    // ---- Kapitel (Hintergrund) ----
    fun kapitel(t: Titel): List<Kapitel> { if (t.quelle == Quelle.BANDCAMP) return emptyList(); if (t.quelle == Quelle.BUCH) return if (t.dauerMs < 600_000) emptyList() else Werkzeug.lauf(Werkzeug.ffprobe, "-v", "error", "-show_chapters", "-of", "json", t.ort)?.let { d -> ((Json.lesen(d.toString(Charsets.UTF_8)) as? Map<*, *>)?.get("chapters") as? List<*>).orEmpty().mapIndexedNotNull { i, x -> val m = x as? Map<*, *> ?: return@mapIndexedNotNull null; Kapitel(((s(m["start_time"]).toDoubleOrNull() ?: return@mapIndexedNotNull null) * 1000).toLong(), s((m["tags"] as? Map<*, *>)?.get("title")).ifEmpty { "Kapitel ${i + 1}" }) }.takeIf { it.size > 1 } } ?: emptyList(); if (t.quelle == Quelle.LOKAL) return if (t.dauerMs < 600_000 || !t.ort.endsWith(".mp3", true)) emptyList() else File(t.ort).inputStream().use { Kapitelwerk.ausId3(kopf(it)) }
        val roh = kapitelRoh[t.id]; if (roh != null && !roh.startsWith("~") && !roh.startsWith("@")) return Kapitelwerk.lesen(roh); var l = emptyList<Kapitel>()
        try { if (roh != null && roh.startsWith("@")) l = Kapitelwerk.ausJson(Netz.ruf(roh.substring(1)).text); if (l.isEmpty()) l = if (Strom.datei(t).isFile) Strom.datei(t).inputStream().use { Kapitelwerk.ausId3(kopf(it)) } else Netz.oeffnen(t.ort).let { c -> try { Kapitelwerk.ausId3(kopf(c.inputStream)) } finally { c.disconnect() } } } catch (_: Exception) { }
        if (l.isEmpty() && roh != null && roh.startsWith("~")) l = Kapitelwerk.lesen(roh.substring(1)); if (l.isNotEmpty()) { kapitelRoh[t.id] = Kapitelwerk.schreiben(l) }; return l }
    private fun kopf(e: java.io.InputStream): ByteArray { val a = e.readNBytes(10); val n = Kapitelwerk.id3Laenge(a); return if (n <= 10) ByteArray(0) else a + e.readNBytes(minOf(n - 10, 3_000_000)) }
}

/** Songtexte: neben der Datei, in der Datei, sonst lrclib.net (abschaltbar). Gefundenes bleibt auf der Platte. */
object Texte { private val ordner = File(Ort.daten, "texte").apply { mkdirs() }
    fun holen(t: Titel): Songtext? { if (t.wort) return null; val merk = File(ordner, Rss.kurz(t.schluessel) + ".lrc"); if (merk.isFile) return lrcLesen(merk.readText(), "lrclib.net")
        if (t.quelle == Quelle.LOKAL) { try { File(t.ort.substringBeforeLast('.') + ".lrc").takeIf { it.isFile }?.let { f -> lrcLesen(f.readText(), "Datei")?.let { return it } } } catch (_: Exception) { }; try { File(t.ort).inputStream().buffered().use { eingebetteterText(it) }?.let { s -> lrcLesen(s, "in der Datei")?.let { return it } } } catch (_: Exception) { } }
        if (!Einst.an("textNetz", true)) return null; return LrcLib().suchen(t)?.also { s -> merk.writeText(s.zeilen.joinToString("\n") { (ms, z) -> if (ms >= 0) "[%02d:%02d.%02d]%s".format(ms / 60000, ms / 1000 % 60, ms / 10 % 100, z) else z }) } } }

/** Musik an eine Anlage im WLAN. Der Ton ist derselbe fertig gemischte wie am PC. */
object Anlage {
    @Volatile var box: Box? = null; private set
    @Volatile var gefunden: List<Box> = emptyList(); private set
    @Volatile var mit: List<Box> = emptyList(); private set
    private val eil = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mukke-anlage").apply { isDaemon = true } }          // Befehle streng der Reihe nach
    fun suchen(fertig: () -> Unit) { Ort.im { val l = ArrayList<Box>(); val dazu = { b: Box -> synchronized(l) { if (l.none { it.ort == b.ort }) l += b; gefunden = l.sortedBy { it.name } }; Ort.oben(fertig) }
        // Bekannte zuerst: Die stehen sofort da, auch wenn die Rundfrage nicht durchkommt
        val alt = Einst.text("boxen").split('\n').filter { it.isNotEmpty() }.map { o -> Thread { Dlna.box(o)?.let(dazu) }.apply { isDaemon = true; start() } }
        try { Dlna.suchen(4, ueberall = true, fund = dazu) } catch (_: Exception) { }; for (t in alt) t.join(3500); if (synchronized(l) { l.isEmpty() }) Dlna.anklopfen(fund = dazu)
        val f = synchronized(l) { l.sortedBy { it.name } }; gefunden = f; if (f.isNotEmpty()) Einst.setzen("boxen", (f.map { it.ort } + Einst.text("boxen").split('\n')).filter { it.isNotEmpty() }.distinct().take(12).joinToString("\n")); Ort.oben(fertig) } }
    /** Eigene Adresse in demselben Netz wie die Anlage. */
    private fun eigeneIp(b: Box): String = java.net.DatagramSocket().use { s -> s.connect(java.net.InetSocketAddress(java.net.URI(b.ort).host, 9)); s.localAddress.hostAddress }
    fun starten(b: Box, dann: (String?) -> Unit) { val war = box; eil.execute { val f = try { if (war != null && war.ort != b.ort) Dlna.anhalten(war); val s = Sender(); Spieler.motor.ausgabe(s); Dlna.starten(b, s.adresse(eigeneIp(b))); var n = 0; while (!s.geholt && n++ < 90) Thread.sleep(100); if (!s.geholt) throw Gesperrt(); box = b; mit = emptyList(); stand.clear(); try { val v = Dlna.lautstaerke(b); stand[b.ort] = v; Ort.oben { Start.fenster.lautAnzeigen(v) } } catch (_: Exception) { }; Spieler.motor.laut = 1f; if (!Spieler.spielt) try { Dlna.pause(b) } catch (_: Exception) { }; null } catch (e: Exception) { try { Dlna.anhalten(b) } catch (_: Exception) { }; hierWeiter(); box = null; Ort.echo("Anlage ${b.name}: $e"); if (e is Gesperrt) GESPERRT else "${b.name} nimmt den Ton nicht an. Ist sie an und im selben Netz?" }; Ort.oben { Bib.melden(); dann(f) } } }
    fun zurueck() { val b = box ?: return; box = null; val m = mit; mit = emptyList(); eil.execute { for (x in m) try { Wiim.loesen(x, b) } catch (_: Exception) { }; try { Dlna.anhalten(b) } catch (_: Exception) { }; hierWeiter() } }
    private class Gesperrt : Exception("holt den Ton nicht ab")
    const val GESPERRT = "Die Anlage kommt nicht an Mukke heran. Meist sperrt das die Windows-Firewall."
    private fun hierWeiter() { Spieler.motor.ausgabe(null); val v = Einst.zahl("laut", 80); Spieler.motor.laut = v / 100f; Ort.oben { Start.fenster.lautAnzeigen(v); Bib.melden() } }
    /** Zuletzt bekannte Lautstärke je Anlage. */
    private val stand = ConcurrentHashMap<String, Int>()
    val lautJetzt get() = box?.let { stand[it.ort] }
    /** Der Hauptregler: stellt die Hauptanlage auf [n], gekoppelte gehen von ihrem eigenen Wert aus genauso weit mit. */
    fun alleLaut(n: Int) { val h = box ?: return; val l = (listOf(h) + mit).filter { stand.containsKey(it.ort) }; if (l.isEmpty()) { lautSetzen(h, n); return }; val v = l.map { stand[it.ort]!! }; val um = n - (stand[h.ort] ?: n); for ((i, x) in lautZusammen(v, um).withIndex()) if (x != v[i]) lautSetzen(l[i], x) }
    fun koppeln(x: Box, an: Boolean, dann: (String?) -> Unit) { val h = box ?: return; eil.execute { var vorLaut = -1; val f = try { if (an) { val vor = try { Dlna.lautstaerke(x) } catch (_: Exception) { -1 }; vorLaut = vor; Wiim.koppeln(x, h); if (vor > 0) try { gruppe.stellen(h, mit.filter { it.ort != x.ort } + x, x, vor) } catch (_: Exception) { } } else { Wiim.loesen(x, h); Dlna.anhalten(x) }; if (an && vorLaut > 0) stand[x.ort] = vorLaut else stand.remove(x.ort); mit = if (an) mit.filter { it.ort != x.ort } + x else mit.filter { it.ort != x.ort }; null } catch (e: Exception) { if (an) "${x.name} lässt sich nicht koppeln. Das geht nur zwischen WiiM-Anlagen." else "${x.name} antwortet nicht" }; Ort.oben { Bib.melden(); dann(f) } } }
    fun gruppen() = BoxGruppe.lesen(Einst.text("gruppen")); val zusammen get() = listOfNotNull(box) + mit
    /** Schaltet eine gemerkte Gruppe ein: Eine spielt vor, die anderen kommen dazu, Fremde gehen weg. */
    fun gruppeAn(g: BoxGruppe, dann: (String?) -> Unit) { Ort.im { val da = zusammen + gefunden; val l = g.teile.mapNotNull { (o, n) -> da.firstOrNull { it.ort == o } ?: Dlna.box(o)?.takeIf { it.name == n } ?: da.firstOrNull { it.name == n } }; Ort.oben { if (l.isEmpty()) { dann("Keine Anlage dieser Gruppe antwortet"); return@oben }
        val h = l.firstOrNull { it.ort == box?.ort } ?: l[0]; var fehlt = if (l.size < g.teile.size) "Nicht alle Anlagen der Gruppe antworten" else null
        fun rest(o: List<Pair<Box, Boolean>>) { val (x, an) = o.firstOrNull() ?: run { dann(fehlt); return }; koppeln(x, an) { f -> if (f != null) fehlt = f; rest(o.drop(1)) } }
        val weiter = { rest(mit.filter { m -> l.none { it.ort == m.ort } }.map { it to false } + l.filter { x -> x.ort != h.ort && mit.none { it.ort == x.ort } }.map { it to true }) }; if (box?.ort == h.ort) weiter() else starten(h) { f -> if (f != null) dann(f) else weiter() } } } }
    /** Nach einer Pause ein anderes Lied: frischer Strom, damit die Anlage nicht erst ihren Rest vom alten spielt. */
    fun neuAnsetzen() { val b = box ?: return; val s = Sender(); Spieler.motor.ausgabe(s, true); eil.execute { try { Dlna.starten(b, s.adresse(eigeneIp(b))) } catch (e: Exception) { Ort.echo("Neu ansetzen: $e"); try { Dlna.weiter(b) } catch (_: Exception) { } } } }
    fun halt(an: Boolean) { val b = box ?: return; eil.execute { try { if (an) Dlna.pause(b) else Dlna.weiter(b) } catch (_: Exception) { } } }
    fun laut(b: Box, dann: (Int) -> Unit) = eil.execute { try { val v = if (dabei(b)) gruppe.lesen(box!!, mit)[b.ort] ?: Dlna.lautstaerke(b) else Dlna.lautstaerke(b); stand[b.ort] = v; Ort.oben { dann(v) } } catch (_: Exception) { } }
    private val gruppe = LautGruppe()
    private fun dabei(b: Box) = box.let { h -> h != null && mit.isNotEmpty() && (b.ort == h.ort || mit.any { it.ort == b.ort }) }
    private val soll = ConcurrentHashMap<String, Int>()
    /** Beim Ziehen zählt nur der letzte Wert. */
    fun lautSetzen(b: Box, v: Int) { stand[b.ort] = v; if (b.ort == box?.ort) Start.fenster.lautAnzeigen(v); if (soll.put(b.ort, v) == null) eil.schedule({ soll.remove(b.ort)?.let { try { if (dabei(b)) gruppe.stellen(box!!, mit, b, it) else Dlna.lautstaerkeSetzen(b, it) } catch (_: Exception) { } } }, 60, java.util.concurrent.TimeUnit.MILLISECONDS) }
    init { eil.scheduleWithFixedDelay({ val b = box; if (b != null && Spieler.spielt) try { Spieler.motor.messen(Dlna.stelle(b)) } catch (_: Exception) { } }, 4, 5, java.util.concurrent.TimeUnit.SECONDS) }
}
