package de.gansklebrig.mukke

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Der ganze Musikbestand im Speicher; Änderungen gehen in die Datenbank und melden sich bei der Oberfläche. */
class Bibliothek(private val ctx: Context, private val db: Datenbank) {
    @Volatile var titel: Map<String, Titel> = emptyMap(); private set
    @Volatile var alben: Map<String, Album> = emptyMap(); private set
    @Volatile var platten: List<Platte> = emptyList(); private set
    @Volatile private var jeAlbum: Map<String, List<Titel>> = emptyMap()
    @Volatile private var lokalNach: Map<String, List<Titel>> = emptyMap()
    @Volatile var listen: List<Playliste> = emptyList(); private set
    @Volatile var favoriten: List<String> = emptyList(); private set
    private val angabenMap = ConcurrentHashMap<String, Angaben>()
    /** Alle Schlagworte je Album (Bandcamp nennt meist mehrere), für die Genre-Knöpfe. */
    @Volatile var marken: Map<String, List<String>> = emptyMap(); private set
    @Synchronized fun markenNeu(album: String, l: List<String>) { marken = marken + (album to l) }
    /** Schützt nur den kurzen Tausch von [titel]; der Haupt-Faden darf nie auf einen ganzen Abgleich warten. */
    private val tausch = Any()
    /** Gemerkte Folgen, die noch nicht in der Datenbank stehen. */
    private val unterwegs = HashMap<String, Titel>()
    private val offline = ConcurrentHashMap<String, String>()
    private val stellen = ConcurrentHashMap<String, Long>(); private val stellenFolge = ConcurrentHashMap<String, Long>(); private val stellenZahl = java.util.concurrent.atomic.AtomicLong()      // die Folge merkt sich, was zuletzt dran war
    @Volatile var geladen = false; private set
    /** Läuft gerade ein Abgleich? Text für die Anzeige, leer = nein. */
    val laeuft = ConcurrentHashMap<Quelle, String>()
    val hoerer = CopyOnWriteArrayList<() -> Unit>()
    private var gemeldet = false

    fun melden() { App.oben { if (!gemeldet) { gemeldet = true; App.haupt.postDelayed({ gemeldet = false; hoerer.forEach { it() } }, 60) } } }

    /** Einmal beim Start (Hintergrund). */
    @Synchronized fun laden() {
        if (geladen) return; Taetigkeit.setze("einlesen", "Öffnet deine Sammlung")
        try {
        angabenMap.putAll(db.angaben()); offline.putAll(db.offline()); for ((i, ms) in db.stellen()) { stellen[i] = ms; stellenFolge[i] = stellenZahl.incrementAndGet() }
        marken = db.marken(); favoriten = db.favoriten(); herzAlben = db.herzAlben(); listenSetzen(db.listen())
        App.podcasts.laden(); neuAufbauen(); offenesNachtragen()
        geladen = true; melden()
        } finally { Taetigkeit.weg("einlesen") }
        App.oben { beobachten() }
    }

    /** Was lief, als Android die App beendet hat, gehört auch zur Hörzeit. */
    private fun offenesNachtragen() { val z = App.einst.offenGehoert.split('\t'); if (z.size != 3) return; App.einst.offenGehoert = ""
        val s = z[1].toIntOrNull() ?: return; val zeit = z[2].toLongOrNull() ?: return; titel[z[0]]?.let { db.gehoert(it, s, zeit) } }

    @Synchronized private fun neuAufbauen() {
        val t = db.titel(); val a = db.alben()
        synchronized(tausch) { titel = unterwegs + t.associateBy { it.id } }; alben = a.associateBy { it.id }
        jeAlbum = t.groupBy { it.albumId }.mapValues { e -> e.value.sortedWith(compareBy({ it.nr }, { it.name })) }
        lokalNach = t.filter { it.quelle == Quelle.LOKAL }.groupBy { it.schluessel }
        allePlatten = zusammenlegen(a); wegRechnen()
    }
    /** Auch ausgeblendete Alben. */
    @Volatile var allePlatten: List<Platte> = emptyList(); private set
    /** Kennungen der ausgeblendeten Alben, aus allen Quellen. */
    @Volatile var weg: Set<String> = emptySet(); private set
    private var wegVon: Set<String> = emptySet()
    private fun wegRechnen() { val k = Stile.weg(Stile.vonHand(App.einst.stilVonHand)); wegVon = k; val x = if (k.isEmpty()) emptyList() else allePlatten.filter { p -> p.alle.any { it.schluessel in k } }; weg = x.flatMap { p -> p.alle.map { it.id } }.toHashSet(); platten = if (x.isEmpty()) allePlatten else allePlatten.filter { it.haupt.id !in weg } }
    /** Nach einem Abgleich: Hat ein anderes Gerät etwas aus- oder eingeblendet? */
    @Synchronized fun wegNeu() { if (Stile.weg(Stile.vonHand(App.einst.stilVonHand)) != wegVon) { wegRechnen(); melden() } }
    fun istWeg(p: Platte) = p.haupt.id in weg
    fun ausgeblendet(): List<Platte> = allePlatten.filter { istWeg(it) }
    /** Album aus- oder wieder einblenden: Es fehlt dann in Listen, Vorschlägen, Mixen und beim Mischen; Dateien, Käufe und Playlists bleiben, wie sie sind. */
    fun ausblenden(p: Platte, an: Boolean) { val e = App.einst; for (k in p.alle.map { it.schluessel }.distinct()) e.stilVonHand = Stile.vonHandSetzen(e.stilVonHand, k, Stile.WEG, if (an && k == p.haupt.schluessel) true else null); App.im { wegNeu() } }

    fun angaben(id: String): Angaben? = angabenMap[id] ?: titel[id]?.let { t -> if (t.quelle == Quelle.LOKAL) null else zwilling(t)?.let { angabenMap[it.id] } }
    fun angabenWeg(id: String) { angabenMap.remove(id); titel[id]?.let { zwilling(it) }?.let { angabenMap.remove(it.id) } }
    fun favoritenNeu() { favoriten = db.favoriten(); herzAlben = db.herzAlben() }
    /** Alben mit Herz (Schlüssel aus Künstler und Name, gilt für alle Quellen zugleich), neuestes zuerst. */
    @Volatile var herzAlben: List<String> = emptyList(); private set
    fun istHerz(p: Platte) = herzAlben.contains(p.haupt.schluessel)
    fun herz(p: Platte, an: Boolean = !istHerz(p)) { val s = p.haupt.schluessel; herzAlben = if (an) listOf(s) + herzAlben.filter { it != s } else herzAlben.filter { it != s }; App.merken { db.herzAlbum(s, an) }; melden() }
    fun herzPlatten(): List<Platte> { val n = platten.associateBy { it.haupt.schluessel }; return herzAlben.mapNotNull { n[it] } }
    /** Lange Sets, die mittendrin verlassen wurden – das Neueste zuerst. */
    fun offeneStellen(): List<Pair<Titel, Long>> = stellen.entries.map { Pair(it.key, it.value) }.sortedByDescending { stellenFolge[it.first] ?: 0 }.mapNotNull { (i, ms) -> titel[i]?.let { Pair(it, ms) } }
    /** Viele auf einmal, von einem anderen Gerät (Hintergrund). */
    fun angabenFern(m: Map<Titel, Angaben>) { db.gemeinsam { for ((t, a) in m) { angabenMap[t.id] = a; db.angabenSetzen(t.id, a) } }; stileFrisch(); melden() }
    fun angabenSetzen(id: String, a: Angaben) { angabenMap[id] = a; db.angabenSetzen(id, a); melden() }

    /** Dieselbe Aufnahme als Datei auf dem Handy? */
    fun zwilling(t: Titel): Titel? = if (t.quelle == Quelle.LOKAL || t.quelle == Quelle.BUCH) t else if (t.quelle == Quelle.PODCAST) null else lokalNach[t.schluessel]?.firstOrNull { t.dauerMs == 0L || it.dauerMs == 0L || kotlin.math.abs(it.dauerMs - t.dauerMs) < 4000 }
    fun offlineDatei(t: Titel): File? = offline[t.id]?.let { p -> File(p).takeIf { it.isFile } ?: run { if (karteDa(p)) { offline.remove(t.id); App.merken { db.offline(t.id, null) } }; null } }
    /** Ist nur die SD-Karte gerade draußen, sind die Downloads nicht weg. */
    private fun karteDa(p: String) = !p.startsWith("/storage/") || p.startsWith("/storage/emulated/") || Environment.getExternalStorageState(File(p)) == Environment.MEDIA_MOUNTED
    fun istOffline(t: Titel) = t.quelle == Quelle.LOKAL || t.quelle == Quelle.BUCH || offline.containsKey(t.id) || zwilling(t) != null
    fun offlineWeg(id: String) { offline.remove(id); db.offline(id, null) }
    fun offlineUmziehen(neu: (String) -> String) { for ((i, p) in HashMap(offline)) { val n = neu(p); if (n != p) offlineSetzen(i, n) } }
    /** Dieselben Lieder mit neuer Kennung: Was an ihnen hängt, zieht mit. Reiht sich hinter alles ein, was noch gemerkt wird, und wartet darauf. */
    fun umziehen(m: Map<String, String>) { if (m.isEmpty()) return; val da = java.util.concurrent.CountDownLatch(1); var x: Throwable? = null
        App.merken { try { db.umziehen(m); for ((a, b) in m) { angabenMap.remove(a)?.let { angabenMap[b] = it }; stellen.remove(a)?.let { stellen[b] = it }; stellenFolge.remove(a)?.let { stellenFolge[b] = it } }; favoriten = db.favoriten(); listenLesen(); App.podcasts.gehoertNeu() } catch (e: Throwable) { x = e } finally { da.countDown() } }; da.await(); x?.let { throw it }; stileFrisch(); melden() }
    fun offlineSetzen(id: String, pfad: String) { offline[id] = pfad; db.offline(id, pfad) }

    fun titelVon(a: Album): List<Titel> = jeAlbum[a.id] ?: emptyList()
    /** Titel einer Platte: beste Quelle, die schon Titel hat; vollständigere Fassung gewinnt. */
    fun titelVon(p: Platte): List<Titel> = p.alle.map { titelVon(it) }.filter { it.isNotEmpty() }.let { l -> val max = l.maxOfOrNull { it.size } ?: 0; l.firstOrNull { it.size >= max * 0.9 } ?: emptyList() }
    // ---- Genre-Knöpfe ----
    private var stilVon: List<Any> = emptyList(); private var stilZeit = 0L; private var stilMap: Map<String, List<Titel>> = emptyMap(); private var stilMarken: Map<String, List<String>> = emptyMap()
    /** Titel je Genre-Knopf (Hintergrund). Neu gerechnet wird nur, wenn sich der Bestand oder die Zuordnung geändert hat, sonst alle zehn Minuten (neue Analysen). */
    @Synchronized fun stile(): Map<String, List<Titel>> {
        val von = listOf(titel, marken, platten, App.einst.stilVonHand); val j = android.os.SystemClock.elapsedRealtime()
        if (stilVon.size == von.size && von.indices.all { von[it] === stilVon[it] || it == 3 && von[it] == stilVon[it] } && j - stilZeit < 600_000) return stilMap
        // dieselbe Platte aus mehreren Quellen teilt sich die Schlagworte: So weiß auch die Datei auf dem Handy, was Bandcamp weiß
        val m = HashMap<String, List<String>>(); val hand = Stile.vonHand(App.einst.stilVonHand); val handJe = HashMap<String, Map<String, Boolean>>()
        for (p in platten) { val w = p.alle.flatMap { (marken[it.id] ?: emptyList()) + it.genre }.filter { it.isNotEmpty() }.distinct(); val h = hand[p.haupt.schluessel]; for (a in p.alle) { m[a.id] = w; if (h != null) handJe[a.id] = h } }
        stilMarken = m; val b = Genres.rechnen(sichtbar(emptySet()), { (m[it.albumId] ?: emptyList()) + it.genre }, { angaben(it) }, { handJe[it.albumId] ?: emptyMap() })
        App.echo("Genres: ${b.je.size - b.offen} von ${b.je.size} zugeordnet, ${b.geahnt.size} nach Klang oder Künstler, ${android.os.SystemClock.elapsedRealtime() - j} ms")
        genres = b; stilMap = b.titel; stilVon = von; stilZeit = j; return stilMap
    }
    /** Das letzte Ergebnis von [stile]: auch häufige Schlagworte als Genre, und was nach Klang zugeordnet ist. */
    @Volatile var genres: GenreBild? = null; private set
    private fun stilFrage(t: Titel) = StilFrage((stilMarken[t.albumId] ?: emptyList()) + t.genre, t.name, angaben(t.id))
    /** Alles, was über die Musikrichtung eines Titels bekannt ist (Hintergrund). */
    fun schlagworte(t: Titel): List<String> { stile(); return ((stilMarken[t.albumId] ?: emptyList()) + t.genre).filter { it.isNotEmpty() } }
    /** Beim nächsten Fragen neu zuordnen: Inzwischen kann mehr angehört sein. */
    @Synchronized fun stileFrisch() { stilZeit = -600_000L }
    /** Zum Einschlafen kommt nur Angehörtes. Gibt es davon wenig, hört Mukke zuerst an, was nach den Schlagworten passen könnte. */
    fun schlafSuchen(da: Int) { if (da >= 60) return; stile(); val l = sichtbar(emptySet()).filter { angaben(it.id) == null && Stile.schlafKandidat((stilMarken[it.albumId] ?: emptyList()) + it.genre) }.shuffled().take(80); if (l.isNotEmpty()) { val n = App.analyse.wuenschen(l); if (n > 0) App.echo("Schlaf: hört $n Lieder an") } }
    /** Ein frischer Mix zu einem Genre-Knopf (Hintergrund). */
    fun stilMix(name: String): List<Titel> { val s = Stile.von(name) ?: return emptyList(); val l = stile()[name] ?: return emptyList(); if (name != "Sleep") return wuerfeln(name, l, s)
        schlafSuchen(l.size); return Nacht.merken(Stile.schlafOrdnen(Becher.merken(name, Passend.werk().wuerfeln(l, 60, kuerzlich = Becher.kuerzlich(name), ordnen = false, langes = true))) { angaben(it) }) }
    /** Ein Mix aus [l], der in sich stimmt; [name] merkt sich, was zuletzt kam. Was dazu noch nicht angehört ist, kommt beim Anhören zuerst dran. */
    fun wuerfeln(name: String, l: List<Titel>, s: Stil? = null): List<Titel> { App.analyse.zuerst(l); val j = android.os.SystemClock.elapsedRealtime()
        val m = Passend.werk().wuerfeln(l, Wuerfel.LANG, favoriten.toHashSet(), Becher.kuerzlich(name), if (s?.teile.isNullOrEmpty()) null else { t -> Stile.richtungen(s!!, stilFrage(t)) }, s?.teile?.size ?: 0)
        App.echo("Gewürfelt $name: ${m.titel.size} von ${l.size}, ${m.thema}, Güte ${(m.guete * 100).toInt()}, ${android.os.SystemClock.elapsedRealtime() - j} ms"); return Becher.merken(name, m) }
    fun platteVon(t: Titel): Platte? = allePlatten.firstOrNull { p -> p.alle.any { it.id == t.albumId } }
    fun finden(ids: List<String>) = ids.mapNotNull { titel[it] }

    /** Titel für die gemeinsame Liste; [aus] = ausgeblendete Quellen. */
    fun sichtbar(aus: Set<Quelle>, auchWeg: Boolean = false): List<Titel> { val w = if (auchWeg) emptySet() else weg; return ohneDoppelte(titel.values.filter { it.quelle !in aus && !it.wort && it.albumId !in w }) }

    // ---- Favoriten, Playlists, gemerkte Stellen ----
    fun istFavorit(t: Titel) = favoriten.contains(t.id)
    fun favorit(t: Titel, an: Boolean = !istFavorit(t)) { favoriten = if (an) listOf(t.id) + favoriten.filter { it != t.id } else favoriten.filter { it != t.id }; App.merken { db.favorit(t.id, an) }; melden(); Widgets.zeichnen(ctx) }
    // Vom Abgleich mit einem anderen Gerät: Datenbank gleich (läuft auf dem Merk-Faden), der Speicher auf dem Haupt-Faden, damit ein eben getipptes Herz nicht verloren geht
    /** Von einem anderen Gerät: alles auf einmal in die Anzeige, gespeichert ist es dann schon. */
    fun herzenFern(h: Map<String, Boolean>, al: Map<String, Boolean>) = App.oben { val neu = { l: List<String>, m: Map<String, Boolean> -> if (m.isEmpty()) l else m.filterValues { it }.keys.reversed() + l.filter { it !in m } }; favoriten = neu(favoriten, h); herzAlben = neu(herzAlben, al); melden() }
    fun stelleFern(id: String, ms: Long) { db.stelle(id, ms); if (ms <= 0) stellen.remove(id) else { stellen[id] = ms; stellenFolge[id] = stellenZahl.incrementAndGet() } }
    /** Playlists, die oft gespielt werden und darum oben stehen. */
    @Volatile var oftListen: Set<Long> = emptySet(); private set
    private fun listenSetzen(l: List<Playliste>) { val (o, f) = listenOrdnen(l, db.listenLaeufe()); listen = o; oftListen = f }
    /** Sofort lesen; nur aus [App.merken] heraus, sonst fehlt, was noch zu speichern ist. */
    fun listenLesen() { listenSetzen(db.listen()); melden() }
    /** Immer hinter dem, was noch zu speichern ist: sonst käme der alte Stand zurück. */
    fun listenNeuLesen() = App.merken { listenLesen() }
    fun listeGespielt(id: Long) { App.merken { db.listeGespielt(id); listenLesen(); Widgets.zeichnen(ctx) } }
    fun listeNeu(name: String, ids: List<String>, herkunft: String = "eigen") { App.merken { db.listeNeu(name, herkunft, ids); listenLesen() } }
    fun listeSetzen(l: Playliste, ids: List<String>) { listen = listen.map { if (it.id == l.id) it.copy(titel = ids) else it }; melden(); App.merken { db.listeSetzen(l.id, ids); listenLesen() } }
    fun listeName(l: Playliste, n: String) { App.merken { db.listeName(l.id, n); listenLesen() } }
    fun listeWeg(l: Playliste) { App.merken { db.listeWeg(l.id); listenLesen() } }
    fun stelle(id: String): Long = stellen[id] ?: 0
    fun stelleSetzen(id: String, ms: Long) { if (ms <= 0) { if (stellen.remove(id) == null) return } else { stellen[id] = ms; stellenFolge[id] = stellenZahl.incrementAndGet() }; App.merken { db.stelle(id, ms) } }

    // ---- Musik auf dem Handy ----
    fun darf(): Boolean = ctx.checkSelfPermission(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private var beobachtet = false
    private val spaeter = Runnable { App.im { lokalLesen() } }
    private fun beobachten() {
        if (beobachtet) return; beobachtet = true
        ctx.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, object : ContentObserver(App.haupt) {
            override fun onChange(selbst: Boolean) { App.haupt.removeCallbacks(spaeter); App.haupt.postDelayed(spaeter, 3000) }
        })
    }

    /** [zwang]: der Umzug selbst liest, bevor er zu Ende ist. */
    @Synchronized fun lokalLesen(zwang: Boolean = false) { if (UmzugHandy.offen && !zwang) return; try { lokalLesenJetzt() } finally { Taetigkeit.weg("einlesen") } }
    private fun lokalLesenJetzt() {
        if (!darf()) return
        val neu30 = Build.VERSION.SDK_INT >= 30
        val spalten = arrayListOf("_id", "title", "artist", "album", "album_id", "track", "duration", "year", "date_added", "_data", "is_music").apply { if (neu30) { add("album_artist"); add("genre") } }
        val eigene = App.einst.buchOrte.split('\n').filter { it.isNotEmpty() }; val b = ArrayList<Titel>()
        val t = ArrayList<Titel>(); val alb = HashMap<String, ArrayList<Pair<Titel, String>>>()
        ctx.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, spalten.toTypedArray(), "duration>=20000 AND is_ringtone=0 AND is_notification=0 AND is_alarm=0", null, null)?.use { c ->
            fun s(i: Int) = (c.getString(i) ?: "").let { if (it == "<unknown>") "" else it }
            while (c.moveToNext()) { if (c.position % 100 == 0) Taetigkeit.setze("einlesen", "Liest die Musik auf dem Handy", c.position / c.count.toFloat())
                val pfad = s(9)
                val buch = Buecher.buchVon(pfad, eigene) != null
                if (c.getInt(10) == 0 && !buch && !pfad.contains("/Music", true) && !pfad.contains("/Download", true)) continue      // Sprachnachrichten, Anruf-Mitschnitte
                if (pfad.contains("/WhatsApp", true) || pfad.contains("/Recordings/", true)) continue
                val id = "lokal:" + c.getLong(0); val albumId = "lokal:" + c.getLong(4)
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0)).toString()
                val nr = c.getInt(5)
                var name = s(1); var kuenstler = s(2)
                if (kuenstler.isEmpty() && name.contains(" - ")) { kuenstler = name.substringBefore(" - ").trim(); name = name.substringAfter(" - ").trim() }
                val x = Titel(id, Quelle.LOKAL, name, kuenstler, s(3), albumId, if (nr >= 2000) nr - 1000 else nr % 1000, c.getLong(6), if (neu30) s(12) else "", c.getInt(7), c.getLong(8), uri, "bild:" + c.getLong(4), pfad)
                if (buch) { b += x; continue }
                t += x; alb.getOrPut(albumId) { ArrayList() } += Pair(x, if (neu30) s(11) else "")
            }
        } ?: return
        val a = alb.map { (id, l) -> val e = l[0].first
            val k = l.firstOrNull { it.second.isNotEmpty() }?.second ?: l.groupingBy { it.first.kuenstler }.eachCount().maxByOrNull { it.value }!!.let { if (it.value * 2 > l.size) it.key else "Verschiedene" }
            Album(id, Quelle.LOKAL, e.album.ifEmpty { "Einzelne Titel" }, k, e.cover, l.maxOf { it.first.jahr }, l.maxOf { it.first.hinzu }, l.firstOrNull { it.first.genre.isNotEmpty() }?.first?.genre ?: "") }
        val buecher = Buecher.ausDateien(b, eigene + b.map { it.pfad }.filter { App.einst.buchOrdner.isNotEmpty() && it.substringBeforeLast('/') == App.einst.buchOrdner }); val altBuch = titel.values.filter { it.quelle == Quelle.BUCH }; val alt = titel.values.filter { it.quelle == Quelle.LOKAL }
        val buchNeu = altBuch.toSet() != buecher.toSet(); val musikNeu = alt.size != t.size || alt.toSet() != t.toSet(); if (!buchNeu && !musikNeu) return
        Taetigkeit.setze("einlesen", "Ordnet Alben und Titel"); if (buchNeu) db.ersetzen(Quelle.BUCH, emptyList(), buecher)
        if (musikNeu) db.ersetzen(Quelle.LOKAL, a, t); neuAufbauen(); melden()
        App.echo("Bibliothek ${t.size} Titel, ${a.size} Alben auf dem Handy" + if (buecher.isEmpty()) "" else ", ${buecher.map { it.albumId }.distinct().size} Hörbücher")
        App.analyse.anstossen()
    }

    // ---- Podcasts ----
    /** Neuer Stand eines Podcasts. Was aus seinem Verzeichnis gefallen ist, bleibt nur, wenn es noch gebraucht wird (angefangen, offline, Favorit, Playlist, Warteschlange). */
    @Synchronized fun folgen(podcast: String, neu: List<Titel>) {
        val da = neu.mapTo(HashSet()) { it.id }; val halten = listen.flatMapTo(HashSet()) { it.titel } + App.einst.schlange.split('\n'); val weg = titel.values.filter { it.albumId == podcast && it.id !in da && stelle(it.id) <= 0 && !offline.containsKey(it.id) && !favoriten.contains(it.id) && it.id !in halten && it.id != App.spieler.titel?.id }.map { it.id }
        db.folgen(neu, weg); synchronized(tausch) { titel = titel - weg.toSet() + neu.associateBy { it.id } }; melden()
    }
    /** Folgen ohne Abo müssen bekannt sein, sobald sie spielen oder geladen werden: sonst findet sie nach einem Neustart niemand. */
    fun folgenMerken(l: List<Titel>) { val neu = l.filter { it.quelle == Quelle.PODCAST && it.id !in titel }; if (neu.isEmpty()) return; val m = neu.associateBy { it.id }; synchronized(tausch) { titel = titel + m; unterwegs += m }; App.im { gemerkteSpeichern(neu) } }
    @Synchronized private fun gemerkteSpeichern(l: List<Titel>) { db.titelDazu(l); synchronized(tausch) { for (t in l) unterwegs -= t.id } }

    // ---- Online-Quellen ----
    fun ersetzen(q: Quelle, b: Bestand, vorsatz: String) {
        db.ersetzen(q, b.alben, b.titel); db.listenAbgleich(vorsatz, b.listen); neuAufbauen(); listenNeuLesen()
        App.echo("Bestand ${q.name} ${b.titel.size} Titel, ${b.alben.size} Alben, ${b.listen.size} Listen")
    }
    fun leeren(q: Quelle, vorsatz: String) { db.ersetzen(q, emptyList(), emptyList()); db.listenAbgleich(vorsatz, emptyList()); neuAufbauen(); listenNeuLesen() }

    /** Bandcamp-Sammlung übernehmen; schon bekannte Titel je Album bleiben erhalten. */
    @Synchronized fun bandcamp(kaeufe: List<BcKauf>) {
        val a = kaeufe.map { k -> val id = "bc:${k.id}"; val alt = alben[id]
            Album(id, Quelle.BANDCAMP, k.titel, k.kuenstler, k.cover, alt?.jahr ?: 0, k.gekauft, alt?.genre ?: "", k.seite, k.laden, alt?.titelDa ?: false) }
        db.ersetzen(Quelle.BANDCAMP, a, null); neuAufbauen(); melden()
    }
    @Synchronized fun albumTitel(a: Album, neu: List<Titel>) {
        db.albumTitel(a, neu)
        synchronized(tausch) { titel = titel.filterValues { it.albumId != a.id } + neu.associateBy { it.id } }
        alben = alben + (a.id to a); jeAlbum = jeAlbum + (a.id to neu)
        platten = platten.map { p -> if (p.alle.any { it.id == a.id }) { val l = p.alle.map { if (it.id == a.id) a else it }; Platte(l[0], l) } else p }
        melden()
    }
    /** Playlists von Bandcamp: fehlende Titel als Platzhalter anlegen (die Album-Seite ergänzt später den Rest). */
    @Synchronized fun bandcampListen(l: List<BcPlaylist>) {
        val nachId = alben
        val platz = l.flatMap { it.titel }.distinctBy { it.id }.filter { "bct:${it.id}" !in titel }.map { t ->
            val a = nachId["bc:${t.albumId}"] ?: nachId["bc:${t.id}"]
            Titel("bct:${t.id}", Quelle.BANDCAMP, t.titel, t.kuenstler.ifEmpty { a?.kuenstler ?: "" }, t.album.ifEmpty { a?.name ?: "" }, a?.id ?: "bc:${t.albumId ?: t.id}", 0, 0, a?.genre ?: "", 0, a?.hinzu ?: 0, a?.seite ?: "", a?.cover ?: "") }
        db.titelDazu(platz)
        db.listenAbgleich("bandcamp:", l.map { p -> Playliste(0, p.name, "bandcamp:${p.id}", p.titel.map { "bct:${it.id}" }) })
        neuAufbauen(); listenNeuLesen()
    }
}
