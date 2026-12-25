package de.gansklebrig.mukke

import android.util.Log
import java.io.File

/** Abonnierte Podcasts. Die Folgen liegen als Titel in der [Bibliothek], bleiben aber aus den Musiklisten heraus. */
class Podcasts {
    @Volatile var abos: List<Podcast> = emptyList(); private set
    @Volatile var gehoert: Set<String> = emptySet(); private set
    @Volatile var laeuft = false; private set
    private val bib get() = App.bib; private val db get() = App.db

    /** Einmal beim Start (Hintergrund): lesen und Folgen wegräumen, die zu nichts mehr gehören. */
    fun laden() { abos = db.podcasts(); gehoert = db.gehoerteFolgen(); db.folgenAufraeumen(App.einst.schlange.split('\n').filter { it.startsWith("pod:") }) }

    fun abonniert(id: String) = abos.any { it.id == id }
    fun folgen(id: String): List<Titel> = bib.titel.values.filter { it.quelle == Quelle.PODCAST && it.albumId == id }.sortedByDescending { it.hinzu }

    private var neuVon: Any? = null; private var neuGehoert: Any? = null; private var neuListe = emptyList<Titel>()
    /** Ungehörte Folgen der letzten 30 Tage aus allen Abos, je Podcast höchstens fünf. Angefangene stehen vorn. */
    @Synchronized fun neue(): List<Titel> {
        if (neuVon !== bib.titel || neuGehoert !== gehoert) { val ab = System.currentTimeMillis() / 1000 - 30 * 86400L; val da = abos.mapTo(HashSet()) { it.id }
            neuListe = bib.titel.values.filter { it.quelle == Quelle.PODCAST && it.albumId in da && it.hinzu > ab && it.id !in gehoert }.groupBy { it.albumId }.values.flatMap { l -> l.sortedByDescending { it.hinzu }.take(5) }.sortedByDescending { it.hinzu }; neuVon = bib.titel; neuGehoert = gehoert }
        return neuListe
    }
    fun angefangen(): List<Titel> = bib.offeneStellen().map { it.first }.filter { it.quelle == Quelle.PODCAST }

    // ---- Netz (Hintergrund) ----
    fun holen(adresse: String): Verzeichnis { val c = Netz.oeffnen(adresse); try { val k = c.responseCode; if (k != 200) throw QuellFehler("Der Podcast antwortet nicht ($k)")
        return Rss.lesen(Gedeckelt(c.inputStream.buffered()), adresse) } finally { c.disconnect() } }
    /** Kein Verzeichnis ist größer als 40 MB; danach ist Schluss, statt den Speicher zu füllen. */
    private class Gedeckelt(e: java.io.InputStream) : java.io.FilterInputStream(e) { private var n = 0L
        override fun read(): Int = if (n > 40_000_000) -1 else super.read().also { if (it >= 0) n++ }
        override fun read(b: ByteArray, o: Int, l: Int): Int = if (n > 40_000_000) -1 else super.read(b, o, l).also { if (it > 0) n += it } }
    fun suchen(s: String): List<Podcast> { val a = Netz.ruf(Rss.suchAdresse(s, java.util.Locale.getDefault().country)); if (a.code == 403 || a.code == 429) throw QuellFehler("Die Suche ist kurz überlastet – in einer Minute nochmal"); if (a.code != 200) throw QuellFehler("Die Suche antwortet nicht (${a.code})"); return Rss.suche(a.text) }

    private fun jetzt() = System.currentTimeMillis() / 1000
    fun abonnieren(v: Verzeichnis) { val p = v.podcast.copy(stand = jetzt()); abos = (abos.filter { it.id != p.id } + p).sortedBy { it.name.lowercase() }; App.im { db.podcast(p); bib.folgen(p.id, v.folgen); db.kapitelSetzen(v.kapitel, true); App.echo("Podcast ${p.name} ${v.folgen.size} Folgen"); bib.melden() }; bib.melden() }
    fun abbestellen(p: Podcast) { abos = abos.filter { it.id != p.id }; neuVon = null; App.im { db.podcastWeg(p.id); bib.melden() }; bib.melden() }

    /** Nach neuen Folgen sehen. Ohne [gleich] nur, was länger als drei Stunden her ist. */
    fun auffrischen(gleich: Boolean = false, fertig: (Int) -> Unit = {}) {
        val alt = jetzt() - if (gleich) 60 else 3 * 3600; val l = abos.filter { it.stand < alt }; if (laeuft || l.isEmpty() || !App.quellen.netzDa()) { App.oben { fertig(0) }; return }
        laeuft = true; bib.melden()
        App.im { var n = 0
            try { for (p in l) try { val v = holen(p.adresse); val vorher = folgen(p.id).mapTo(HashSet()) { it.id }; n += v.folgen.count { it.id !in vorher }; if (!abonniert(p.id)) continue
                db.kapitelSetzen(v.kapitel, true)
                val x = v.podcast.copy(stand = jetzt()); abos = abos.map { if (it.id == x.id) x else it }; db.podcast(x); if (v.folgen.toSet() != folgen(p.id).toSet()) bib.folgen(p.id, v.folgen) } catch (e: Exception) { Log.w("Mukke", "Podcast ${p.name}", e) } }
            finally { laeuft = false; bib.melden(); App.oben { fertig(n) } } }
    }

    // ---- Kapitel ----
    /** Kapitel einer Folge oder eines langen eigenen Titels (Hintergrund): aus dem Verzeichnis, sonst aus der MP3 selbst, sonst aus der Beschreibung. */
    fun kapitel(t: Titel): List<Kapitel> {
        if (t.quelle == Quelle.LOKAL) return if (t.dauerMs < 10 * 60_000) emptyList() else App.ctx.contentResolver.openInputStream(android.net.Uri.parse(t.ort))?.use { Kapitelwerk.ausId3(kopf(it)) } ?: emptyList()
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

    // ---- Gehört ----
    fun gehoertSetzen(t: Titel, an: Boolean) { if (an == (t.id in gehoert)) return; gehoert = if (an) gehoert + t.id else gehoert - t.id; App.im { db.folgeGehoert(t.id, an) }; if (an) bib.stelleSetzen(t.id, 0); bib.melden() }

    // ---- Auf dem Handy ----
    /** Eigener Bereich der App, damit Folgen nicht zwischen der Musik auftauchen. */
    fun ordner() = File(App.ctx.getExternalFilesDir(null) ?: App.ctx.filesDir, "Podcasts").apply { mkdirs() }
    fun vomHandy(t: Titel) { App.im { bib.offlineDatei(t)?.delete(); bib.offlineWeg(t.id); bib.melden() } }

    /** Wohin die Adresse einer Folge am Ende führt (viele laufen erst über Zähldienste, auch von http nach https). */
    private val ziele = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()
    fun strom(t: Titel, neu: Boolean): Adresse {
        ziele[t.id]?.takeIf { !neu && it.first > System.currentTimeMillis() }?.let { return Adresse(it.second) }
        val c = Netz.oeffnen(t.ort, mapOf("Range" to "bytes=0-1")); val u = try { val k = c.responseCode; if (k >= 400) throw QuellFehler("Die Folge ist nicht mehr da ($k)"); c.url.toString() } finally { c.disconnect() }
        ziele[t.id] = Pair(System.currentTimeMillis() + 15 * 60_000, u); return Adresse(u)
    }
}
