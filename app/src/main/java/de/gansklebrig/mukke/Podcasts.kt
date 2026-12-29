package de.gansklebrig.mukke

import android.util.Log
import java.io.File

/** Abonnierte Podcasts. Die Folgen liegen als Titel in der [Bibliothek], bleiben aber aus den Musiklisten heraus. */
class Podcasts {
    @Volatile var abos: List<Podcast> = emptyList(); private set
    /** Gespeicherte Hörbücher aus dem freien Archiv. */
    @Volatile var regal: List<Podcast> = emptyList(); private set
    @Volatile var gehoert: Set<String> = emptySet(); private set
    @Volatile var laeuft = false; private set
    private val bib get() = App.bib; private val db get() = App.db

    /** Einmal beim Start (Hintergrund): lesen und Folgen wegräumen, die zu nichts mehr gehören. */
    fun gehoertNeu() { gehoert = db.gehoerteFolgen() }
    fun laden() { val p = db.podcasts(); abos = p.filter { !it.istBuch }; regal = p.filter { it.istBuch }; gehoert = db.gehoerteFolgen(); db.folgenAufraeumen(App.einst.schlange.split('\n').filter { it.startsWith("pod:") }) }

    fun abonniert(id: String) = abos.any { it.id == id }
    fun folgen(id: String): List<Titel> = bib.titel.values.filter { it.quelle == Quelle.PODCAST && it.albumId == id }.sortedByDescending { it.hinzu }

    private var neuVon: Any? = null; private var neuGehoert: Any? = null; private var neuListe = emptyList<Titel>()
    /** Ungehörte Folgen der letzten 30 Tage aus allen Abos, je Podcast höchstens fünf. Angefangene stehen vorn. */
    @Synchronized fun neue(): List<Titel> {
        if (neuVon !== bib.titel || neuGehoert !== gehoert) { val ab = System.currentTimeMillis() / 1000 - 30 * 86400L; val da = abos.mapTo(HashSet()) { it.id }
            neuListe = bib.titel.values.filter { it.quelle == Quelle.PODCAST && it.albumId in da && it.hinzu > ab && it.id !in gehoert }.groupBy { it.albumId }.values.flatMap { l -> l.sortedByDescending { it.hinzu }.take(5) }.sortedByDescending { it.hinzu }; neuVon = bib.titel; neuGehoert = gehoert }
        return neuListe
    }
    fun angefangen(): List<Titel> = bib.offeneStellen().map { it.first }.filter { it.quelle == Quelle.PODCAST && !it.albumId.startsWith(Buecher.VORSATZ) }

    // ---- Netz (Hintergrund) ----
    fun holen(adresse: String): Verzeichnis { val c = Netz.oeffnen(adresse); try { val k = c.responseCode; if (k != 200) throw QuellFehler("Der Podcast antwortet nicht ($k)")
        return Rss.lesen(Gedeckelt(c.inputStream.buffered()), adresse) } finally { c.disconnect() } }
    /** Kein Verzeichnis ist größer als 40 MB; danach ist Schluss, statt den Speicher zu füllen. */
    private class Gedeckelt(e: java.io.InputStream) : java.io.FilterInputStream(e) { private var n = 0L
        override fun read(): Int = if (n > 40_000_000) -1 else super.read().also { if (it >= 0) n++ }
        override fun read(b: ByteArray, o: Int, l: Int): Int = if (n > 40_000_000) -1 else super.read(b, o, l).also { if (it > 0) n += it } }
    fun suchen(s: String): List<Podcast> { val a = Netz.ruf(Rss.suchAdresse(s, java.util.Locale.getDefault().country)); if (a.code == 403 || a.code == 429) throw QuellFehler("Die Suche ist kurz überlastet – in einer Minute nochmal"); if (a.code != 200) throw QuellFehler("Die Suche antwortet nicht (${a.code})"); return Rss.suche(a.text) }

    private fun jetzt() = System.currentTimeMillis() / 1000
    @Synchronized private fun abosAendern(f: (List<Podcast>) -> List<Podcast>) { abos = f(abos) }
    fun abonnieren(v: Verzeichnis) { val p = v.podcast.copy(stand = jetzt()); abosAendern { l -> (l.filter { it.id != p.id } + p).sortedBy { it.name.lowercase() } }; App.im { db.podcast(p); bib.folgen(p.id, v.folgen); db.kapitelSetzen(v.kapitel, true); App.echo("Podcast ${p.name} ${v.folgen.size} Folgen"); bib.melden(); if (App.quellen.wlan()) vonAllein() }; bib.melden() }
    fun abbestellen(p: Podcast) { abosAendern { l -> l.filter { it.id != p.id } }; neuVon = null; App.im { db.podcastWeg(p.id); bib.melden() }; bib.melden() }

    /** Nach neuen Folgen sehen. Ohne [gleich] nur, was länger als drei Stunden her ist. */
    fun auffrischen(gleich: Boolean = false, fertig: (Int) -> Unit = {}) { App.lang { val n = nachsehen(gleich); if (App.quellen.wlan()) vonAllein(); App.oben { fertig(n) } } }
    /** Wartet (Hintergrund-Faden); gibt die Zahl der neuen Folgen zurück. */
    fun nachsehen(gleich: Boolean): Int {
        val alt = jetzt() - if (gleich) 60 else 3 * 3600; val l = abos.filter { it.stand < alt }
        synchronized(this) { if (laeuft || l.isEmpty() || !App.quellen.netzDa()) return 0; laeuft = true }
        bib.melden(); var n = 0
        try { for (p in l) try { val v = holen(p.adresse); val vorher = folgen(p.id).mapTo(HashSet()) { it.id }; n += v.folgen.count { it.id !in vorher }; if (!abonniert(p.id)) continue
            db.kapitelSetzen(v.kapitel, true)
            val x = v.podcast.copy(stand = jetzt()); abosAendern { l -> l.map { if (it.id == x.id) x else it } }; db.podcast(x); if (!abonniert(p.id)) { db.podcastWeg(p.id); continue }; if (v.folgen.toSet() != folgen(p.id).toSet()) bib.folgen(p.id, v.folgen) } catch (e: Exception) { Log.w("Mukke", "Podcast ${p.name}", e) } }
        finally { laeuft = false; bib.melden() }
        return n
    }

    // ---- Von allein aufs Handy ----
    private fun zeilen(s: String) = s.split('\n').filter { it.isNotEmpty() }
    /** Von Mukke selbst geladen (nicht vom Nutzer): Nur das darf auch von allein wieder verschwinden. */
    fun auto(): Set<String> = zeilen(App.einst.podAuto).toHashSet()
    fun laedtVonAllein(id: String) = App.einst.podLaden && id !in App.einst.podLadenAus.split(',')
    fun vonAlleinSetzen(id: String, an: Boolean) { val e = App.einst; val l = e.podLadenAus.split(',').filter { it.isNotEmpty() && it != id }; e.podLadenAus = (if (an) l else l + id).joinToString(","); if (an) { e.podLaden = true; App.im { if (App.quellen.wlan()) vonAllein() } }; bib.melden() }
    /** Neue Folgen vormerken, Gehörtes löschen (Hintergrund, nur im WLAN rufen). [starten] = den Lade-Dienst anwerfen. */
    fun vonAllein(starten: Boolean = true): Boolean = synchronized(riegelAllein) { vonAlleinGleich(starten) }
    private val riegelAllein = Any()
    private fun vonAlleinGleich(starten: Boolean): Boolean {
        val e = App.einst; if (!e.podLaden) return false
        val f = abos.filter { laedtVonAllein(it.id) }.associate { p -> p.id to folgen(p.id) }; val auto = auto(); val alle = f.values.flatten()
        val reihe = e.schlange.split('\n'); val jetzt = reihe.getOrNull(e.schlangeOrt); val halten = reihe.filterTo(HashSet()) { it == jetzt || it !in gehoert }; for (t in alle) if (bib.stelle(t.id) > 0 || bib.istFavorit(t)) halten += t.id
        val (laden, weg) = autoPlan(f, gehoert, (alle.filter { bib.istOffline(it) }.map { it.id } + auto.filter { a -> bib.titel[a]?.let { bib.istOffline(it) } == true }).toHashSet(), auto, zeilen(e.podNicht).toHashSet(), halten, e.podLadenZahl, jetzt())
        for (i in weg) { val t = bib.titel[i] ?: continue; bib.offlineDatei(t)?.delete(); bib.offlineWeg(i); App.echo("Von allein gelöscht ${t.name}") }
        if (weg.isNotEmpty() || laden.isNotEmpty()) { e.podAuto = (zeilen(e.podAuto).filter { it !in weg && (bib.titel[it] != null) } + laden.map { it.id }).distinct().takeLast(500).joinToString("\n"); bib.melden() }
        if (laden.isNotEmpty()) { App.echo("Von allein laden ${laden.joinToString { it.name }}"); App.lader.vormerken(laden); if (starten) App.lader.starten() }
        return laden.isNotEmpty()
    }

    // ---- Kapitel ----
    /** Kapitel einer Folge oder eines langen eigenen Titels (Hintergrund): aus dem Verzeichnis, sonst aus der MP3 selbst, sonst aus der Beschreibung. */
    fun kapitel(t: Titel): List<Kapitel> {
        if (t.quelle == Quelle.BUCH && t.pfad.substringAfterLast('.').lowercase() in setOf("m4b", "m4a", "mp4")) return App.ctx.contentResolver.openFileDescriptor(android.net.Uri.parse(t.ort), "r")?.use { d -> java.io.FileInputStream(d.fileDescriptor).channel.let { c -> M4bKapitel.lesen(c.size()) { ab, n -> val b = java.nio.ByteBuffer.allocate(n); c.read(b, ab); b.array().copyOf(b.position()) } } } ?: emptyList()
        if (t.quelle == Quelle.LOKAL || t.quelle == Quelle.BUCH) return if (t.dauerMs < 10 * 60_000) emptyList() else App.ctx.contentResolver.openInputStream(android.net.Uri.parse(t.ort))?.use { Kapitelwerk.ausId3(kopf(it)) } ?: emptyList()
        if (t.quelle != Quelle.PODCAST) return emptyList()
        val roh = db.kapitel(t.id); if (roh != null && !roh.startsWith("~") && !roh.startsWith("@")) return Kapitelwerk.lesen(roh)
        var l = emptyList<Kapitel>(); var sicher = true
        if (roh != null && roh.startsWith("@")) try { val c = Netz.oeffnen(roh.substring(1)); try { if (c.responseCode == 200) l = Kapitelwerk.ausJson(String(hoechstens(c.inputStream, 2_000_000), Charsets.UTF_8)) } finally { c.disconnect() } } catch (_: Exception) { sicher = false }
        if (l.isEmpty()) try { l = bib.offlineDatei(t)?.inputStream()?.use { Kapitelwerk.ausId3(kopf(it)) } ?: Netz.oeffnen(strom(t, false).url).let { c -> try { if (c.responseCode < 300) Kapitelwerk.ausId3(kopf(c.inputStream)) else emptyList() } finally { c.disconnect() } } } catch (_: Exception) { sicher = false }
        if (l.isEmpty() && roh != null && roh.startsWith("~")) l = Kapitelwerk.lesen(roh.substring(1))
        if (sicher && (l.isNotEmpty() || roh != null)) db.kapitelSetzen(mapOf(t.id to Kapitelwerk.schreiben(l)), false)
        return l
    }
    /** Nur der ID3-Kopf, höchstens 3 MB (darin steckt oft auch ein großes Bild). */
    private fun kopf(e: java.io.InputStream): ByteArray { val a = hoechstens(e, 10); val n = Kapitelwerk.id3Laenge(a); return if (n <= 10) ByteArray(0) else a + hoechstens(e, minOf(n - 10, 3_000_000)) }
    private fun hoechstens(e: java.io.InputStream, n: Int): ByteArray { val o = java.io.ByteArrayOutputStream(minOf(n, 65536)); val b = ByteArray(minOf(n, 16384)); while (o.size() < n) { val k = e.read(b, 0, minOf(b.size, n - o.size())); if (k < 0) break; o.write(b, 0, k) }; return o.toByteArray() }

    // ---- Hörbücher ----
    private var jeVon: Any? = null; private var je = emptyMap<String, List<Titel>>()
    @Synchronized private fun kapitelJe(): Map<String, List<Titel>> { val t = bib.titel; if (jeVon !== t) { je = t.values.filter { it.istKapitel }.groupBy { it.albumId }; jeVon = t }; return je }
    /** Alles im Regal, das zuletzt Gehörte zuerst: gespeicherte aus dem Archiv und eigene Dateien. */
    fun buecher(): List<Buch> {
        val t = kapitelJe(); val zuletzt = App.einst.buchZuletzt.split('\n').withIndex().associate { (i, x) -> x.substringBefore('\t') to i }
        val l = regal.map { p -> Buch(p.id, p.name, p.autor, p.cover, p.info, (t[p.id] ?: emptyList()).sortedBy { it.nr }, p.adresse) } + t.filterKeys { it.startsWith("buch:") }.map { (id, x) -> val k = x.sortedBy { it.nr }; Buch(id, k[0].album, k[0].kuenstler, k[0].cover, "", k) }
        return l.sortedWith(compareBy({ zuletzt[it.id] ?: Int.MAX_VALUE }, { it.name.lowercase() }))
    }
    fun buch(id: String): Buch? = buecher().firstOrNull { it.id == id }
    fun weiterBei(b: Buch) = Buecher.weiterBei(b.kapitel, gehoert, App.einst.buchZuletzt.split('\n').firstOrNull { it.startsWith(b.id + "\t") }?.substringAfter('\t') ?: "") { bib.stelle(it) }
    /** Vom Spieler: dieses Kapitel läuft jetzt. */
    fun buchLief(t: Titel) { if (t.istKapitel) App.einst.buchZuletzt = Buecher.gelaufen(App.einst.buchZuletzt, t.albumId, t.id) }
    fun rest(b: Buch) = Buecher.restMs(b.kapitel, gehoert) { bib.stelle(it) }
    fun fertig(b: Buch) = b.kapitel.isNotEmpty() && b.kapitel.all { it.id in gehoert }
    fun angefangen(b: Buch) = !fertig(b) && b.kapitel.any { it.id in gehoert || bib.stelle(it.id) > 0 }
    fun anteil(b: Buch) = Buecher.anteil(b.kapitel, gehoert) { bib.stelle(it) }
    /** Im Archiv suchen (Hintergrund): Treffer und ob es weitere Seiten gibt. */
    fun buchSuche(frage: String, sprache: String, neueste: Boolean, seite: Int): Pair<List<BuchFund>, Boolean> { val a = try { Netz.ruf(Buecher.suchAdresse(frage, sprache, neueste, seite)) } catch (_: java.io.IOException) { throw QuellFehler("Das Hörbuch-Archiv ist nicht erreichbar") }; if (a.code != 200) throw QuellFehler("Das Hörbuch-Archiv antwortet gerade nicht (${a.code})"); return Buecher.sucheLesen(a.text, seite) }
    fun buchHolen(kennung: String): Buch { val a = try { Netz.ruf(Buecher.buchAdresse(kennung)) } catch (_: java.io.IOException) { throw QuellFehler("Das Hörbuch-Archiv ist nicht erreichbar") }; if (a.code != 200) throw QuellFehler("Das Hörbuch-Archiv antwortet gerade nicht (${a.code})"); return Buecher.buchLesen(a.text, kennung) }
    /** Ins Regal stellen; danach sind die Kapitel sofort bekannt und abspielbar. */
    fun insRegal(b: Buch) { val p = Podcast(b.id, b.name, b.autor, b.seite, b.cover, b.info, jetzt()); regal = regal.filter { it.id != b.id } + p; bib.folgenMerken(b.kapitel); App.im { db.podcast(p); bib.folgen(b.id, b.kapitel); App.echo("Regal ${b.name} ${b.kapitel.size} Kapitel") }; bib.melden() }
    fun ausRegal(b: Buch) { regal = regal.filter { it.id != b.id }; App.im { db.podcastWeg(b.id); bib.melden() }; bib.melden() }
    /** Ab Kapitel [i] spielen; ein neues Buch kommt dabei von allein ins Regal. */
    fun buchSpielen(b: Buch, i: Int = weiterBei(b)) { if (!b.eigen && regal.none { it.id == b.id }) insRegal(b); App.spieler.spiele(b.kapitel, i) }
    private fun vergessen(b: Buch) { for (t in b.kapitel) { if (t.id in gehoert) gehoertSetzen(t, false); bib.stelleSetzen(t.id, 0) } }
    /** Alles auf Anfang und spielen. Rückgabe: stellt den alten Stand wieder her. */
    fun vonVorn(b: Buch): () -> Unit { val g = b.kapitel.filter { it.id in gehoert }; val s = b.kapitel.associate { it.id to bib.stelle(it.id) }.filterValues { it > 0 }; val z = b.kapitel.getOrNull(weiterBei(b))
        // zweimal: beim Umschalten merkt sich der Spieler noch die Stelle, an der das Buch eben war
        vergessen(b); buchSpielen(b, 0); vergessen(b); bib.melden()
        return { vergessen(b); for (t in g) gehoertSetzen(t, true); for ((i, ms) in s) bib.stelleSetzen(i, ms); z?.let { buchLief(it) }; bib.melden() } }
    /** Eigene Ordner oder Dateien als Hörbuch führen (oder wieder als Musik). */
    fun buchOrt(pfade: Collection<String>, an: Boolean) { val l = buchOrte().filter { it !in pfade }; buchOrteSetzen(if (an) l + pfade else l) }
    fun buchOrte() = App.einst.buchOrte.split('\n').filter { it.isNotEmpty() }
    fun buchOrteSetzen(l: List<String>) { App.einst.buchOrte = l.distinct().joinToString("\n"); App.im { bib.lokalLesen() } }

    // ---- Gehört ----
    fun gehoertFern(id: String, an: Boolean) { gehoert = if (an) gehoert + id else gehoert - id; db.folgeGehoert(id, an) }
    fun gehoertSetzen(t: Titel, an: Boolean) { if (an == (t.id in gehoert)) return; gehoert = if (an) gehoert + t.id else gehoert - t.id; App.im { db.folgeGehoert(t.id, an) }; if (an) bib.stelleSetzen(t.id, 0); bib.melden() }

    // ---- Auf dem Handy ----
    /** Eigener Bereich der App, damit Folgen nicht zwischen der Musik auftauchen. */
    fun ordner() = App.einst.podOrdner.ifEmpty { null }?.let { File(it) }?.takeIf { it.isDirectory || it.mkdirs() } ?: File(App.ctx.getExternalFilesDir(null) ?: App.ctx.filesDir, "Podcasts").apply { mkdirs() }
    fun vomHandy(t: Titel) { App.einst.podNicht = (zeilen(App.einst.podNicht) + t.id).distinct().takeLast(300).joinToString("\n"); App.im { bib.offlineDatei(t)?.delete(); bib.offlineWeg(t.id); bib.melden() } }

    /** Wohin die Adresse einer Folge am Ende führt (viele laufen erst über Zähldienste, auch von http nach https). */
    private val ziele = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()
    fun strom(t: Titel, neu: Boolean): Adresse {
        ziele[t.id]?.takeIf { !neu && it.first > System.currentTimeMillis() }?.let { return Adresse(it.second) }
        val c = Netz.oeffnen(t.ort, mapOf("Range" to "bytes=0-1")); val u = try { val k = c.responseCode; if (k >= 400) throw QuellFehler("Die Folge ist nicht mehr da ($k)"); c.url.toString() } finally { c.disconnect() }
        ziele[t.id] = Pair(System.currentTimeMillis() + 15 * 60_000, u); return Adresse(u)
    }
}
