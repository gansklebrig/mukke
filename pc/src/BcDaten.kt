package de.gansklebrig.mukke.pc

import de.gansklebrig.mukke.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Bandcamp am PC: die eigene Sammlung, Bandcamp-Playlists, Neues, Merkliste. Der Stand hier ist unveränderlich und wird als Ganzes getauscht,
 * darum darf ihn jeder Faden lesen. Zwischen die Musik kommt er über [Bib.bandcampNeu]. Gestreamt und geladen wird nur, was gekauft ist.
 */
object Bc {
    /** Andere Adresse nur im Selbsttest; im Störtest gibt es kein Bandcamp, damit niemand dort wild herumklickt. */
    val BASIS: String = System.getProperty("mukke.bandcamp") ?: if (System.getProperty("mukke.stoer") != null) "http://127.0.0.1:9" else "https://bandcamp.com"
    val offen = Bandcamp(BcDirekt, BASIS); private val konto = Bandcamp(BcKontoNetz, BASIS); private val TAKT = System.getProperty("mukke.bctakt")?.toLong() ?: 4000L
    private val datei = File(Ort.daten, "bandcamp.json"); private val merkDatei = File(Ort.daten, "merkliste.json"); private fun jetzt() = System.currentTimeMillis() / 1000

    @Volatile var fan = ""; private set
    @Volatile var name = ""; private set
    @Volatile var stand = 0L; private set
    /** Was zuletzt nicht ging, in einem Satz; leer = alles gut. */
    @Volatile var fehler = ""; private set
    /** Bandcamp hat die Anmeldung vergessen; die Sammlung bleibt trotzdem stehen. */
    @Volatile var abgemeldet = false; private set
    /** Seite, auf der Bandcamp prüfen will, ob ein Mensch da ist. */
    @Volatile var pruefung = ""; private set
    @Volatile var laeuft = false; private set
    val an get() = fan.isNotEmpty()
    @Volatile var alben: Map<String, Album> = emptyMap(); private set
    @Volatile private var je: Map<String, List<Titel>> = emptyMap()
    @Volatile private var marken: Map<String, List<String>> = emptyMap()
    @Volatile var listen: List<Playliste> = emptyList(); private set
    @Volatile var merkliste: List<BcNeu> = emptyList(); private set
    @Volatile private var haeuser: Map<String, Pair<Long, Set<String>>> = emptyMap(); @Volatile private var neu: List<BcNeu> = emptyList(); @Volatile private var neuWeg: Set<String> = emptySet(); @Volatile private var neuStand = 0L

    fun alleMarken() = marken
    fun marken(album: String) = marken[album] ?: emptyList()
    /** Alle Titel; ein Album, dessen Titel noch fehlen, ist mit einem Platzhalter vertreten, damit es Cover und Namen schon zeigt. */
    fun titel(): List<Titel> = alben.values.flatMap { a -> je[a.id]?.takeIf { it.isNotEmpty() } ?: listOf(platz(a)) }
    private const val WARTET = "bct:warte-"
    private fun platz(a: Album) = Titel(WARTET + a.id.substring(3), Quelle.BANDCAMP, "Titel werden geholt …", a.kuenstler, a.name, a.id, 0, 0, a.genre, a.jahr, a.hinzu, a.seite, a.cover)
    fun istPlatz(t: Titel) = t.id.startsWith(WARTET)

    // ---- Laden und Speichern ----
    private fun s(x: Any?) = x as? String ?: ""; private fun z(x: Any?) = (x as? Double ?: 0.0).toLong(); private fun l(x: Any?) = x as? List<*> ?: emptyList<Any>()
    private fun nl(n: BcNeu) = listOf(n.id, n.titel, n.kuenstler, n.cover, n.seite, n.datum.toDouble()); private fun nv(x: Any?): BcNeu? = l(x).let { if (it.size < 6) null else BcNeu(s(it[0]), s(it[1]), s(it[2]), s(it[3]), s(it[4]), z(it[5])) }
    fun laden() { try { if (datei.isFile) { val m = Json.lesen(datei.readText()) as Map<*, *>; val a = l(m["alben"]).map { x -> val q = l(x); Album(s(q[0]), Quelle.BANDCAMP, s(q[1]), s(q[2]), s(q[3]), z(q[4]).toInt(), z(q[5]), s(q[6]), s(q[7]), s(q[8]), q[9] == true) }.associateBy { it.id }
            val t = (m["titel"] as Map<*, *>).entries.associate { (k, v) -> val alb = a[s(k)]; s(k) to l(v).map { x -> val q = l(x); Titel(s(q[0]), Quelle.BANDCAMP, s(q[1]), s(q[2]), alb?.name ?: "", s(k), z(q[3]).toInt(), z(q[4]), alb?.genre ?: "", alb?.jahr ?: 0, alb?.hinzu ?: 0, alb?.seite ?: "", alb?.cover ?: "") } }
            val w = (m["marken"] as Map<*, *>).entries.associate { (k, v) -> s(k) to l(v).map { s(it) } }; val p = l(m["listen"]).map { x -> val q = l(x); Playliste(z(q[0]), s(q[1]), s(q[2]), l(q[3]).map { s(it) }) }
            alben = a; je = t; marken = w; listen = p; fan = s(m["fan"]); name = s(m["name"]); stand = z(m["stand"]); abgemeldet = m["abgemeldet"] == true; haeuser = (m["haeuser"] as Map<*, *>).entries.associate { (k, v) -> s(k) to Pair(z(l(v)[0]), l(l(v)[1]).map { s(it) }.toSet()) }; neu = l(m["neu"]).mapNotNull { nv(it) }; neuWeg = l(m["neuWeg"]).map { s(it) }.toSet(); neuStand = z(m["neuStand"]) } } catch (e: Exception) { println("Bandcamp-Stand nicht lesbar"); e.printStackTrace(); datei.copyTo(File(Ort.daten, "bandcamp-kaputt.json"), true) }
        for (f in listOf(merkDatei, File(merkDatei.path + ".alt"))) try { if (!f.isFile) continue; merkliste = l(Json.lesen(f.readText())).mapNotNull { nv(it) }; if (f === merkDatei) f.copyTo(File(f.path + ".alt"), true); break } catch (_: Exception) { } }
    @Synchronized private fun sichern() { Ort.schreiben(datei, AbText.wert(mapOf("fan" to fan, "name" to name, "stand" to stand.toDouble(), "abgemeldet" to abgemeldet, "alben" to alben.values.map { listOf(it.id, it.name, it.kuenstler, it.cover, it.jahr.toDouble(), it.hinzu.toDouble(), it.genre, it.seite, it.laden, it.titelDa) },
        "titel" to je.mapValues { e -> e.value.map { listOf(it.id, it.name, it.kuenstler, it.nr.toDouble(), it.dauerMs.toDouble()) } }, "marken" to marken, "listen" to listen.map { listOf(it.id.toDouble(), it.name, it.herkunft, it.titel) }, "haeuser" to haeuser.mapValues { listOf(it.value.first.toDouble(), it.value.second.toList()) }, "neu" to neu.map { nl(it) }, "neuWeg" to neuWeg.toList(), "neuStand" to neuStand.toDouble()))) }

    /** Nach dem Start, wenn Fenster und Musik stehen. */
    fun beginnen() { if (System.getProperty("mukke.pruefung") == null) Ort.spaeter.scheduleWithFixedDelay({ auffrischen() }, 12, 3 * 3600, java.util.concurrent.TimeUnit.SECONDS); BcLader.weiter() }
    /** Höchstens alle zwölf Stunden von allein. */
    private fun auffrischen() { if (!an) return; if (jetzt() - stand > 12 * 3600 && !abgemeldet && pruefung.isEmpty()) abgleichen() else { indexAnstossen(); neuesSuchen() } }

    // ---- Anmelden und Sammlung ----
    @Volatile private var abbruch = false; @Volatile private var mailLink: String? = null
    fun anmeldenAbbrechen() { abbruch = true }
    /** Link aus der Bandcamp-Mail im Anmeldefenster öffnen, nicht im gewöhnlichen Browser. */
    fun linkOeffnen(u: String): Boolean { if (!linkGut(u)) return false; mailLink = u.trim(); return true }
    fun linkGut(u: String) = bandcampLink(u) || BASIS.startsWith("http://127") && u.trim().startsWith("$BASIS/")
    /** [fertig] bekommt null oder den Grund (Oberflächen-Faden). */
    fun anmelden(link: String? = null, fertig: (String?) -> Unit) { abbruch = false; mailLink = null; val seite = link ?: pruefung; Thread({ val f = try { val k = BcKontoNetz.anmelden(seite.ifEmpty { "$BASIS/login" }, link == null && seite.isNotEmpty(), { abbruch }) { mailLink.also { mailLink = null } }; if (k == null) "Nicht angemeldet" else { uebernehmen(k); null } } catch (e: Exception) { e.message ?: "Ging nicht" }; Ort.oben { fertig(f) }; if (f == null) abgleichen() }, "mukke-anmelden").apply { isDaemon = true; start() } }
    private fun uebernehmen(k: BcKonto) { synchronized(this) { if (fan.isNotEmpty() && fan != "${k.fanId}") { alben = emptyMap(); je = emptyMap(); marken = emptyMap(); listen = emptyList(); haeuser = emptyMap(); neu = emptyList() }; fan = "${k.fanId}"; name = k.name; abgemeldet = false; pruefung = ""; fehler = "" }; sichern(); Bib.melden() }
    /** Sammlung und Anmeldung verschwinden; Merkliste und Heruntergeladenes bleiben. */
    fun abmelden() { synchronized(this) { fan = ""; name = ""; stand = 0; abgemeldet = false; pruefung = ""; fehler = ""; alben = emptyMap(); je = emptyMap(); marken = emptyMap(); listen = emptyList(); haeuser = emptyMap(); neu = emptyList(); neuStand = 0 }; Bib.bandcampNeu(); Ort.im { BcLader.leeren(); stroeme.clear(); BcPuffer.leeren(); datei.delete(); sichern(); BcKontoNetz.abmelden(); Ort.echo("Bandcamp abgemeldet") } }

    fun abgleichen(fertig: (String?) -> Unit = {}) { synchronized(this) { if (laeuft || !an) return; laeuft = true }; Bib.melden(); Taetigkeit.setze("quelle:BANDCAMP", "Bandcamp: holt deine Sammlung")
        Ort.im { var f: String? = null; try { val k = konto.konto(); if (k == null) { abgemeldet = true; throw BcFehler("Bandcamp hat dich abgemeldet. Bitte neu anmelden") }; if ("${k.fanId}" != fan) uebernehmen(k)
                val l = konto.sammlung(k.fanId); if (!an) return@im; if (l.isEmpty() && alben.isNotEmpty()) throw BcFehler("Bandcamp schickt gerade eine leere Sammlung. Deine Alben bleiben, wie sie sind"); kaeufe(l); Bib.bandcampNeu(); Taetigkeit.setze("quelle:BANDCAMP", "Bandcamp: holt deine Playlists")
                try { playlists(konto.playlists(k.fanId)) } catch (e: BcFehler) { Ort.echo("Bandcamp-Playlists: ${e.message}") }
                synchronized(this) { stand = jetzt(); abgemeldet = false; pruefung = "" }; sichern(); Bib.bandcampNeu(); Ort.echo("Bandcamp ${alben.size} Käufe, ${listen.size} Playlists") }
            catch (e: BcPruefung) { pruefung = e.seite; f = e.message } catch (e: Exception) { f = if (e is BcFehler) e.message else "Bandcamp antwortet unerwartet"; Ort.echo("Bandcamp: ${e.message}") }
            finally { fehler = f ?: ""; laeuft = false; Taetigkeit.weg("quelle:BANDCAMP"); Bib.melden(); Ort.oben { fertig(f) } }
            if (f == null) { indexAnstossen(); neuesSuchen() } } }
    @Synchronized private fun kaeufe(l: List<BcKauf>) { alben = l.map { k -> val id = "bc:${k.id}"; val alt = alben[id]; Album(id, Quelle.BANDCAMP, k.titel, k.kuenstler, k.cover, alt?.jahr ?: 0, k.gekauft, alt?.genre ?: "", k.seite, k.laden, alt?.titelDa ?: false) }.associateBy { it.id }; je = je.filterKeys { it in alben } }
    /** Titel einer Playlist, die zu keinem Kauf gehören, bleiben als Nummer stehen: gezeigt und gespielt werden nur eigene. */
    @Synchronized private fun playlists(l: List<BcPlaylist>) { val dazu = HashMap<String, ArrayList<Titel>>(); val da = je.values.flatten().mapTo(HashSet()) { it.id }
        for (t in l.flatMap { it.titel }.distinctBy { it.id }) { val id = "bct:${t.id}"; if (id in da) continue; val a = alben["bc:${t.albumId}"] ?: alben["bc:${t.id}"] ?: continue; if (a.titelDa) continue; dazu.getOrPut(a.id) { ArrayList() } += Titel(id, Quelle.BANDCAMP, t.titel, t.kuenstler.ifEmpty { a.kuenstler }, a.name, a.id, 0, 0, a.genre, a.jahr, a.hinzu, a.seite, a.cover) }
        je = je + dazu.mapValues { (k, v) -> (je[k] ?: emptyList()) + v }; listen = l.map { p -> Playliste(-p.id, p.name, "bandcamp:${p.id}", p.titel.map { "bct:${it.id}" }) } }

    // ---- Titel und Stream-Adressen ----
    private val stroeme = ConcurrentHashMap<String, Pair<Long, String>>(); private val sperren = ConcurrentHashMap<String, Any>()
    /** Titel eines gekauften Albums von seiner Seite (Hintergrund). [zumHoeren] = mit Anmeldung, dann gibt es die bessere Qualität und auch nicht öffentliche Titel. */
    private fun albumLaden(id: String, zumHoeren: Boolean): List<Titel> = synchronized(sperren.getOrPut(id) { Any() }) { val a = alben[id] ?: throw QuellFehler("Das gehört nicht zu deinen Käufen")
        je[id]?.takeIf { a.titelDa && (!zumHoeren || it.any { t -> strom(t.id) != null }) }?.let { return it }
        val s = if (zumHoeren) try { konto.albumSeite(a.seite) } catch (e: BcPruefung) { pruefung = e.seite; offen.albumSeite(a.seite) } catch (e: BcFehler) { Ort.echo("Ohne Anmeldung gestreamt: ${e.message}"); offen.albumSeite(a.seite) } else offen.albumSeite(a.seite); if (s.titel.isEmpty()) throw BcFehler("Bandcamp nennt zu „${a.name}“ keine Titel")
        val bis = System.currentTimeMillis() + 3 * 3600_000; val g = s.schlagworte.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: ""; val neuA = a.copy(titelDa = true, genre = g, jahr = s.jahr)
        val l = s.titel.mapIndexed { i, t -> val k = "bct:" + (if (t.id > 0) t.id else "$id-$i"); if (t.strom.isNotEmpty() && zumHoeren) stroeme[k] = Pair(bis, t.strom); Titel(k, Quelle.BANDCAMP, t.titel, t.kuenstler.ifEmpty { a.kuenstler }, a.name, id, t.nr, (t.dauerS * 1000).toLong(), g, s.jahr, a.hinzu, a.seite, a.cover) }
        synchronized(this) { if (id in alben) { alben = alben + (id to neuA); je = je + (id to l); marken = marken + (id to s.schlagworte.take(20)) } }; l }
    private fun strom(id: String) = stroeme[id]?.takeIf { it.first > System.currentTimeMillis() }?.second
    /** Wo der Ton liegt (Hintergrund): eigene Datei, Zwischenspeicher, sonst Bandcamp. Nur für Gekauftes. */
    fun adresse(t: Titel): Adresse { Bib.zwilling(t)?.let { if (File(it.ort).isFile) return Adresse(it.ort) }; if (t.albumId !in alben) throw QuellFehler("gehört nicht zu deinen Bandcamp-Käufen"); BcPuffer.datei(t.id).let { if (it.isFile) { it.setLastModified(System.currentTimeMillis()); return Adresse(it.path) } }
        try { val u = strom(t.id) ?: run { val l = albumLaden(t.albumId, true); val u = strom(t.id) ?: l.firstOrNull { it.schluessel == t.schluessel }?.let { strom(it.id) }; Ort.im { sichern() }; u } ?: throw QuellFehler("Bandcamp streamt diesen Titel nicht. Herunterladen geht"); if (!bcErlaubt(u)) throw QuellFehler("Bandcamp antwortet unerwartet"); return Adresse(u) } catch (e: BcFehler) { throw QuellFehler(e.message ?: "Bandcamp antwortet nicht") } }
    /** Die Adresse galt nicht mehr: beim nächsten Fragen frisch holen. */
    fun verwerfen(t: Titel): Boolean = t.quelle == Quelle.BANDCAMP && je[t.albumId]?.let { l -> l.count { stroeme.remove(it.id) != null } > 0 } == true
    private val holtGerade = ConcurrentHashMap.newKeySet<String>()
    /** Fehlen einer Platte noch die Titel, werden sie jetzt geholt. */
    fun vorholen(p: Platte) { for (a in p.alle) if (a.quelle == Quelle.BANDCAMP && alben[a.id]?.titelDa == false && holtGerade.add(a.id)) Ort.eilig.execute { try { albumLaden(a.id, false); sichern(); Bib.bandcampNeu() } catch (e: Exception) { Ort.oben { Spieler.hinweis("„${a.name}“: ${e.message}", null) } } finally { holtGerade -= a.id } } }
    /** Ersetzt Platzhalter durch die echten Titel und macht dann weiter (Oberflächen-Faden). false = nichts zu ersetzen. */
    fun aufloesen(l: List<Titel>, dann: (List<Titel>) -> Unit): Boolean { if (l.none { istPlatz(it) }) return false; val offen = l.filter { istPlatz(it) }; if (offen.size > 3) { val r = l.filter { !istPlatz(it) }; if (r.isNotEmpty()) { dann(r); indexAnstossen(); return true } }
        Spieler.hinweis(if (offen.size == 1) "Holt „${offen[0].album}“ …" else "Holt die Titel …", null); Ort.eilig.execute { val neu = HashMap<String, List<Titel>>(); var f = ""; for (t in offen.take(3)) try { neu[t.id] = albumLaden(t.albumId, false) } catch (e: Exception) { f = e.message ?: "Ging nicht" }; if (neu.isNotEmpty()) { sichern(); Bib.bandcampNeu() }; val r = l.flatMap { if (istPlatz(it)) neu[it.id] ?: emptyList() else listOf(it) }; Ort.oben { if (r.isEmpty()) Spieler.hinweis(f, null) else dann(r) } }; return true }

    @Volatile private var indexLaeuft = false
    /** Holt nach und nach die Titel aller Käufe, damit Suche und Mischungen alles kennen: ein Album alle paar Sekunden, ohne Browser. */
    fun indexAnstossen() { synchronized(this) { if (indexLaeuft || !an || alben.values.none { !it.titelDa && it.seite.isNotEmpty() }) return; indexLaeuft = true }
        Thread({ var pech = 0; var frisch = 0; var gezeigt = System.nanoTime(); try { val l = alben.values.filter { !it.titelDa && it.seite.isNotEmpty() }.sortedByDescending { it.hinzu }
            for ((i, a) in l.withIndex()) { if (!an || pech >= 4) break; if (alben[a.id]?.titelDa != false) continue; Taetigkeit.setze("quelle:BCTITEL", "Bandcamp-Alben: ${i + 1} von ${l.size}", i / l.size.toFloat())
                try { albumLaden(a.id, false); pech = 0; frisch++ } catch (_: Exception) { pech++ }
                // Die Bibliothek neu zu ordnen kostet bei großen Sammlungen etwas, darum gebündelt
                if (frisch > 0 && (frisch >= 25 || System.nanoTime() - gezeigt > 30_000_000_000)) { frisch = 0; gezeigt = System.nanoTime(); sichern(); Bib.bandcampNeu() }; Thread.sleep(TAKT + pech * TAKT * 5) } } catch (_: InterruptedException) { } finally { Taetigkeit.weg("quelle:BCTITEL"); if (frisch > 0) { sichern(); Bib.bandcampNeu() }; indexLaeuft = false; Ort.echo("Bandcamp-Titel da: ${alben.values.count { it.titelDa }} von ${alben.size}") } }, "mukke-index").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() } }

    // ---- Neues von Künstlern aus der Sammlung ----
    @Volatile private var neuLaeuft = false; private const val NEU_TAGE = 60
    fun gekauft(n: BcNeu): Boolean { if ("bc:${n.id.substringAfter('-')}" in alben) return true; val s = normName(n.kuenstler) + "|" + normTitel(n.titel); return Bib.hatAlbum(s) }
    /** Höchstens zweimal am Tag, je Lauf nur ein Teil der Künstler, die am längsten nicht angesehenen zuerst. */
    fun neuesSuchen(gleich: Boolean = false) { synchronized(this) { if (neuLaeuft || !an || !gleich && jetzt() - neuStand < 12 * 3600) return; neuLaeuft = true }
        Thread({ try { val tag = jetzt() - 20 * 3600; var pech = 0; var zahl = 0; val l = alben.values.mapNotNull { haus(it.seite) }.distinct().filter { gleich || (haeuser[it]?.first ?: 0) < tag }.sortedBy { haeuser[it]?.first ?: 0 }.take(60)
            for ((i, h) in l.withIndex()) { if (!an || pech >= 3) break; Taetigkeit.setze("quelle:BCNEU", "Sieht nach Neuem deiner Künstler", i / l.size.toFloat())
                try { val a = offen.angebot(h); if (a.isEmpty()) throw BcFehler("leer"); val war = haeuser[h]?.second
                    // beim ersten Mal ist alles „neu“: dann zählt nur das oberste, und nur wenn es wirklich frisch ist
                    for (n in if (war == null) a.take(1) else a.filter { it.id !in war }.take(3)) { if (gekauft(n)) continue; Thread.sleep(TAKT * 6 / 10); val d = offen.erschienen(n.seite).let { if (it == 0L && war != null) jetzt() else it }; if (d > jetzt() - NEU_TAGE * 86400L) { synchronized(this) { neu = (listOf(n.copy(datum = d)) + neu.filter { it.id != n.id }).filter { it.datum > jetzt() - NEU_TAGE * 86400L } }; Bib.melden() } }
                    synchronized(this) { haeuser = haeuser + (h to Pair(jetzt(), a.mapTo(LinkedHashSet()) { it.id } + (war ?: emptySet()))) }; pech = 0; zahl++; if (zahl % 10 == 0) sichern() } catch (e: Exception) { if (e is InterruptedException) throw e; pech++ }; Thread.sleep(TAKT * 5 / 4 + pech * TAKT * 4) }
            if (pech < 3) neuStand = jetzt(); if (an) sichern(); Ort.echo("Neues auf Bandcamp: $zahl Künstler angesehen") } catch (_: InterruptedException) { } finally { neuLaeuft = false; Taetigkeit.weg("quelle:BCNEU"); Bib.melden() } }, "mukke-neues").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() } }
    private fun haus(seite: String) = bcHaus(seite) ?: if (BASIS.startsWith("http://127")) Regex("^http://localhost:\\d+/[^/]+").find(seite)?.value else null
    val sucht get() = neuLaeuft
    fun neues(): List<BcNeu> = neu.filter { it.id !in neuWeg && it.datum > jetzt() - NEU_TAGE * 86400L && !gekauft(it) }.sortedByDescending { it.datum }
    fun neuesWeg(n: BcNeu) { synchronized(this) { neuWeg = neuWeg + n.id }; Ort.im { sichern() }; Bib.melden() }

    // ---- Merkliste (nur auf diesem PC) ----
    fun gemerkt(n: BcNeu) = merkliste.any { it.id == n.id }
    fun merken(n: BcNeu, an: Boolean = !gemerkt(n)) { synchronized(merkDatei) { merkliste = if (an) listOf(n) + merkliste.filter { it.id != n.id } else merkliste.filter { it.id != n.id } }; Ort.im { synchronized(merkDatei) { Ort.schreiben(merkDatei, AbText.wert(merkliste.map { nl(it) })) } }; Bib.melden() }

    // ---- Vorschläge ----
    /** Schlagworte der Sammlung, wichtigste zuerst; Alben, die oft laufen, zählen mehr. Ohne Käufe zählen die Genres der eigenen Dateien. */
    fun geschmack(): List<String> { val lief = HashMap<String, Int>(); for (g in Bib.verlauf.takeLast(3000)) Bib.titel[g.id]?.let { lief.merge(it.albumId, 1, Int::plus) }
        val a = alben.values.filter { it.id !in Bib.weg && marken(it.id).isNotEmpty() }.map { Pair(marken(it.id), 1 + minOf(20, lief[it.id] ?: 0) * 0.15) }; val d = Bib.alben.filter { it.haupt.quelle == Quelle.LOKAL && it.genre.isNotEmpty() && it.alle.none { x -> x.quelle == Quelle.BANDCAMP } }.map { Pair(listOf(it.genre), 0.7 + minOf(20, lief[it.haupt.id] ?: 0) * 0.1) }; return bcGeschmack(a + d) }
    /** Ein eigenes Album, zu dem ein Fund mit diesem Schlagwort passt; [n] wechselt durch. */
    fun beispiel(wort: String, n: Int): Album? { val k = bcMarke(wort); val l = alben.values.filter { a -> marken(a.id).any { bcMarke(it) == k } }.sortedByDescending { it.hinzu }; return if (l.isEmpty()) null else l[Math.floorMod(n, l.size)] }

    /** Zu einem Kauf die Adresse der Datei zum Herunterladen (Hintergrund, mit Anmeldung). */
    fun dateiAdresse(id: String, format: String): String { val a = alben[id] ?: throw QuellFehler("Das gehört nicht zu deinen Käufen"); try { return konto.dateiAdresse(a.laden, id.substring(3).toLong(), format) } catch (e: BcPruefung) { pruefung = e.seite; throw e } }
    fun ende() { Thread { Browser.alleZu() }.apply { isDaemon = true; start() } }
}

/** Zuletzt gespielte Bandcamp-Titel bleiben kurz auf der Platte: einmal geholt für Analyse, Springen und Wiederhören. */
object BcPuffer { private val ordner = File(Ort.daten, "strom").apply { mkdirs() }; private const val GRENZE = 600_000_000L
    fun datei(id: String) = File(ordner, Rss.kurz(id))
    /** Holt den Titel ganz (Hintergrund). */
    @Synchronized fun holen(t: Titel): Adresse { val a = Bc.adresse(t); if (!a.url.startsWith("http")) return a; val z = datei(t.id); val teil = File(z.path + ".teil"); if (ordner.usableSpace < 2_000_000_000) return a
        if (!Netz.laden(a, teil)) throw java.io.IOException("abgebrochen"); if (!teil.renameTo(z)) return a; var n = 0L; for (f in ordner.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()) { n += f.length(); if (n > GRENZE && f != z) f.delete() }; return Adresse(z.path) }
    @Synchronized fun leeren() { ordner.listFiles()?.forEach { it.delete() } }
}

/** Lädt Käufe nach „Musik/Mukke“. Aufträge überleben einen Neustart, angefangene Dateien werden fortgesetzt. */
object BcLader { data class Auftrag(val album: String, val name: String, val fehler: String = "")
    private val datei = File(Ort.daten, "laden.json"); private val zwischen = File(Ort.daten, "laden").apply { mkdirs() }; @Volatile private var laeuft = false; @Volatile private var abbruch = ""; @Volatile private var rest0 = ""
    @Volatile var auftraege: List<Auftrag> = try { (Json.lesen(datei.readText()) as List<*>).map { val l = it as List<*>; Auftrag(l[0] as String, l[1] as String, l[2] as String) } } catch (_: Exception) { emptyList() }; private set
    @Synchronized private fun setzen(l: List<Auftrag>) { auftraege = l; Ort.schreiben(datei, AbText.wert(l.map { listOf(it.album, it.name, it.fehler) })); Bib.melden() }
    /** Vorgabe: „Musik/Mukke“; steht der Musikordner woanders, dann im ersten eingelesenen Ordner. */
    val ziel: File get() = Einst.text("bcOrdner").ifEmpty { null }?.let { File(it) } ?: File(File(System.getProperty("user.home"), "Music").takeIf { it.isDirectory } ?: Einst.ordner.map { File(it) }.firstOrNull { it.isDirectory } ?: File(System.getProperty("user.home"), "Music"), "Mukke")
    fun dran(album: String) = auftraege.firstOrNull { it.album == album }
    fun laden(p: Platte) { val a = p.alle.firstOrNull { it.quelle == Quelle.BANDCAMP } ?: return; Ort.im { setzen(auftraege.filter { it.album != a.id } + Auftrag(a.id, "${a.kuenstler} – ${a.name}")); weiter() } }
    /** Viele auf einmal; was schon als Datei da ist oder ansteht, bleibt draußen. Gibt zurück, wie viele es sind. */
    fun fehlende(ids: Collection<String> = Bc.alben.keys): List<Album> = ids.mapNotNull { Bc.alben[it] }.filter { a -> a.laden.isNotEmpty() && !Bib.kaufDa(a.id) && dran(a.id)?.fehler?.isEmpty() != true }
    fun alle(l: List<Album>) { val n = l.map { it.id }.toSet(); Ort.im { setzen(auftraege.filter { it.album !in n } + l.map { Auftrag(it.id, "${it.kuenstler} – ${it.name}") }); weiter() } }
    fun weg(album: String) { abbruch = album; Ort.im { setzen(auftraege.filter { it.album != album }); zwischen.listFiles()?.filter { it.name.startsWith("bc-${album.substring(3)}-") }?.forEach { it.delete() } } }
    fun leeren() { auftraege.firstOrNull()?.let { abbruch = it.album }; setzen(emptyList()); zwischen.listFiles()?.forEach { it.delete() } }
    fun weiter() { synchronized(this) { if (laeuft || auftraege.none { it.fehler.isEmpty() }) return; laeuft = true }
        Thread({ var geladen = 0; try { while (true) { val a = auftraege.firstOrNull { it.fehler.isEmpty() } ?: break; abbruch = ""; val rest = auftraege.count { it.fehler.isEmpty() }; rest0 = if (rest > 1) " (noch $rest)" else ""; Taetigkeit.setze("laden:BANDCAMP", "Lädt ${a.name}$rest0")
                try { eins(a); synchronized(this) { setzen(auftraege.filter { it.album != a.album }) }; geladen++; Ort.echo("Geladen ${a.name}"); Ort.oben { Spieler.hinweis("„${a.name}“ liegt jetzt auf der Platte", null) } }
                catch (e: Exception) { if (abbruch == a.album) continue; val f = if (e is QuellFehler || e is BcFehler || e is BcPruefung) e.message!! else "Download brach ab"; Ort.echo("Laden ${a.name}: $f"); synchronized(this) { setzen(auftraege.map { if (it.album == a.album) it.copy(fehler = f) else it }) }; Ort.oben { Spieler.hinweis("${a.name}: $f", null) } } } } finally { Taetigkeit.weg("laden:BANDCAMP"); laeuft = false; if (geladen > 0) { val z = ziel.path; Ort.oben { if (Einst.ordner.none { z == it || z.startsWith(it.trimEnd(File.separatorChar) + File.separator) }) Einst.ordner = Einst.ordner + z; Bib.einlesen() } }; Bib.melden() } }, "mukke-laden").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1; start() } }
    private fun eins(a: Auftrag) { val alb = Bc.alben[a.album] ?: throw QuellFehler("Das Album ist nicht mehr in deiner Sammlung"); val format = Einst.text("bcFormat", "mp3-320"); val ordner = File(File(ziel, sauberName(alb.kuenstler)), sauberName(alb.name)); ordner.mkdirs(); if (!ordner.isDirectory) throw QuellFehler("In „${ziel.path}“ lässt sich nichts ablegen"); val teil = File(zwischen, "bc-${a.album.substring(3)}-$format")
        for (o in listOf(zwischen, ordner)) if (o.usableSpace < 1_000_000_000) throw QuellFehler("Zu wenig Platz auf der Platte")
        for (versuch in 0..1) { val u = Bc.dateiAdresse(a.album, format); if (!bcErlaubt(u)) throw QuellFehler("Bandcamp antwortet unerwartet"); var pz = -1
            try { if (!Netz.laden(Adresse(u), teil, { abbruch != a.album }) { n, von -> val p = if (von > 0) (n * 100 / von).toInt() else -1; if (p != pz) { pz = p; Taetigkeit.setze("laden:BANDCAMP", "Lädt ${a.name}$rest0", if (p < 0) -1f else p / 100f) } }) throw QuellFehler("Download unterbrochen. „Nochmal“ macht dort weiter") } catch (e: java.io.IOException) { Ort.echo("Laden: $e"); if (e.message?.contains("Webseite") == true) { teil.delete(); throw QuellFehler("Bandcamp will eine Bestätigung. Diesen Kauf einmal im Browser laden") }; throw QuellFehler("Download unterbrochen. „Nochmal“ macht dort weiter") }
            if (!teil.isFile || teil.length() < 100) { teil.delete(); throw QuellFehler("Bandcamp hat nichts geschickt") }
            try { ablegen(teil, ordner, alb, u, format); teil.delete(); return } catch (e: java.util.zip.ZipException) { teil.delete(); if (versuch == 1) throw QuellFehler("Die geladene Datei war beschädigt") } } }
    private fun ablegen(teil: File, ordner: File, alb: Album, u: String, format: String) { val kopf = teil.inputStream().use { it.readNBytes(2) }
        fun hin(name: String, ein: java.io.InputStream) { val z = File(ordner, name); val t = File(z.path + ".teil"); try { t.outputStream().use { ein.copyTo(it) }; if (z.isFile && z.length() == t.length()) t.delete() else java.nio.file.Files.move(t.toPath(), z.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) } catch (e: java.io.IOException) { t.delete(); throw if (ordner.usableSpace < 20_000_000) QuellFehler("Die Platte ist voll") else e } }
        if (kopf.size == 2 && kopf[0] == 'P'.code.toByte() && kopf[1] == 'K'.code.toByte()) java.util.zip.ZipFile(teil).use { z -> var n = 0; for (e in z.entries()) { val name = sauberName(e.name.replace('\\', '/').substringAfterLast('/'), 150); val art = name.substringAfterLast('.', "").lowercase(); if (e.isDirectory || art !in AUDIO_ENDUNGEN + setOf("aiff", "aif", "jpg", "jpeg", "png", "pdf")) continue; z.getInputStream(e).use { hin(name, it) }; if (art in AUDIO_ENDUNGEN || art.startsWith("aif")) n++ }; if (n == 0) throw QuellFehler("Im Download war keine Musik") }
        else { val m = String(kopf, Charsets.ISO_8859_1); val endung = when (format) { "flac" -> "flac"; "aac-hi" -> "m4a"; "vorbis" -> "ogg"; "wav" -> "wav"; "aiff-lossless" -> "aiff"; else -> "mp3" }.let { if (m == "fL") "flac" else if (m == "ID") "mp3" else it }; teil.inputStream().use { hin(sauberName("${alb.kuenstler} - ${alb.name}") + "." + endung, it) } } }
}
