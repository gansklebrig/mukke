package de.gansklebrig.mukke

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Alles, was sich die App über Musik merkt. */
class Datenbank(ctx: Context) : SQLiteOpenHelper(ctx, "mukke.db", null, 6) {
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL("CREATE TABLE titel(id TEXT PRIMARY KEY, quelle TEXT, name TEXT, kuenstler TEXT, album TEXT, albumId TEXT, nr INTEGER, dauer INTEGER, genre TEXT, jahr INTEGER, hinzu INTEGER, ort TEXT, cover TEXT, pfad TEXT)")
        d.execSQL("CREATE INDEX titel_album ON titel(albumId)")
        d.execSQL("CREATE TABLE album(id TEXT PRIMARY KEY, quelle TEXT, name TEXT, kuenstler TEXT, cover TEXT, jahr INTEGER, hinzu INTEGER, genre TEXT, seite TEXT, laden TEXT, da INTEGER)")
        d.execSQL("CREATE TABLE angaben(id TEXT PRIMARY KEY, bpm REAL, tonart TEXT, lufs REAL, anfang INTEGER, ende INTEGER, einklang INTEGER, ausklang INTEGER, bpmV REAL, beatV INTEGER, bpmH REAL, beatH INTEGER, dauer INTEGER, welle BLOB, stand INTEGER, klang BLOB)")
        d.execSQL("CREATE TABLE gehoert(zeit INTEGER, id TEXT, sekunden INTEGER, name TEXT, kuenstler TEXT, album TEXT)")
        d.execSQL("CREATE INDEX gehoert_zeit ON gehoert(zeit)")
        d.execSQL("CREATE TABLE favorit(id TEXT PRIMARY KEY, zeit INTEGER)")
        d.execSQL("CREATE TABLE liste(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, herkunft TEXT)")
        d.execSQL("CREATE TABLE listentitel(liste INTEGER, platz INTEGER, id TEXT)")
        d.execSQL("CREATE INDEX listentitel_l ON listentitel(liste, platz)")
        d.execSQL("CREATE TABLE stelle(id TEXT PRIMARY KEY, ms INTEGER, zeit INTEGER DEFAULT 0)")
        d.execSQL("CREATE TABLE offline(id TEXT PRIMARY KEY, pfad TEXT)")
        d.execSQL("CREATE TABLE auftrag(nr INTEGER PRIMARY KEY AUTOINCREMENT, album TEXT, titel TEXT, name TEXT, fehler TEXT)")
        d.execSQL("CREATE TABLE songtext(id TEXT PRIMARY KEY, text TEXT, woher TEXT)")
        d.execSQL("CREATE TABLE listenlauf(liste INTEGER, zeit INTEGER)")
        d.execSQL("CREATE TABLE albumherz(id TEXT PRIMARY KEY, zeit INTEGER)")
        podcastTabellen(d)
    }
    private fun podcastTabellen(d: SQLiteDatabase) { d.execSQL("CREATE TABLE IF NOT EXISTS podcast(id TEXT PRIMARY KEY, name TEXT, autor TEXT, adresse TEXT, cover TEXT, info TEXT, stand INTEGER)"); d.execSQL("CREATE TABLE IF NOT EXISTS podgehoert(id TEXT PRIMARY KEY, zeit INTEGER)"); ab4(d) }
    private fun ab4(d: SQLiteDatabase) { d.execSQL("CREATE TABLE IF NOT EXISTS kapitel(id TEXT PRIMARY KEY, daten TEXT)"); d.execSQL("CREATE TABLE IF NOT EXISTS bchaus(haus TEXT PRIMARY KEY, zeit INTEGER, ids TEXT)"); d.execSQL("CREATE TABLE IF NOT EXISTS bcneu(id TEXT PRIMARY KEY, titel TEXT, kuenstler TEXT, cover TEXT, seite TEXT, datum INTEGER, weg INTEGER DEFAULT 0)"); ab5(d) }
    private fun ab5(d: SQLiteDatabase) { d.execSQL("CREATE TABLE IF NOT EXISTS marken(album TEXT PRIMARY KEY, worte TEXT)") }
    override fun onUpgrade(d: SQLiteDatabase, alt: Int, neu: Int) { if (alt < 2) { d.execSQL("CREATE TABLE IF NOT EXISTS listenlauf(liste INTEGER, zeit INTEGER)"); d.execSQL("CREATE TABLE IF NOT EXISTS albumherz(id TEXT PRIMARY KEY, zeit INTEGER)"); d.execSQL("ALTER TABLE stelle ADD COLUMN zeit INTEGER DEFAULT 0"); d.execSQL("UPDATE stelle SET zeit=${System.currentTimeMillis() / 1000}") }; if (alt < 3) podcastTabellen(d); if (alt < 4) ab4(d); if (alt < 5) ab5(d); if (alt < 6) d.execSQL("ALTER TABLE angaben ADD COLUMN klang BLOB") }

    private fun <T> alle(sql: String, vararg a: String, f: (Cursor) -> T): List<T> = readableDatabase.rawQuery(sql, a).use { c -> val l = ArrayList<T>(c.count); while (c.moveToNext()) l += f(c); l }
    /** Viele Änderungen als ein Vorgang; sonst wartet jede einzeln auf den Speicher. */
    fun gemeinsam(f: () -> Unit) = inEinem { f() }
    private fun inEinem(f: (SQLiteDatabase) -> Unit) { val d = writableDatabase; d.beginTransaction(); try { f(d); d.setTransactionSuccessful() } finally { d.endTransaction() } }
    private fun q(s: String) = try { Quelle.valueOf(s) } catch (_: Exception) { Quelle.LOKAL }

    fun titel() = alle("SELECT * FROM titel") { Titel(it.getString(0), q(it.getString(1)), it.getString(2), it.getString(3), it.getString(4), it.getString(5), it.getInt(6), it.getLong(7), it.getString(8), it.getInt(9), it.getLong(10), it.getString(11), it.getString(12), it.getString(13)) }
    fun alben() = alle("SELECT * FROM album") { Album(it.getString(0), q(it.getString(1)), it.getString(2), it.getString(3), it.getString(4), it.getInt(5), it.getLong(6), it.getString(7), it.getString(8), it.getString(9), it.getInt(10) != 0) }

    private fun werte(t: Titel) = ContentValues().apply { put("id", t.id); put("quelle", t.quelle.name); put("name", t.name); put("kuenstler", t.kuenstler); put("album", t.album); put("albumId", t.albumId); put("nr", t.nr); put("dauer", t.dauerMs); put("genre", t.genre); put("jahr", t.jahr); put("hinzu", t.hinzu); put("ort", t.ort); put("cover", t.cover); put("pfad", t.pfad) }
    private fun werte(a: Album) = ContentValues().apply { put("id", a.id); put("quelle", a.quelle.name); put("name", a.name); put("kuenstler", a.kuenstler); put("cover", a.cover); put("jahr", a.jahr); put("hinzu", a.hinzu); put("genre", a.genre); put("seite", a.seite); put("laden", a.laden); put("da", if (a.titelDa) 1 else 0) }

    /** Ersetzt den Bestand einer Quelle in einem Rutsch (ganz oder gar nicht). */
    fun ersetzen(quelle: Quelle, alben: List<Album>, titel: List<Titel>?) = inEinem { d ->
        d.delete("album", "quelle=?", arrayOf(quelle.name)); if (titel != null) d.delete("titel", "quelle=?", arrayOf(quelle.name))
        for (a in alben) d.insertWithOnConflict("album", null, werte(a), SQLiteDatabase.CONFLICT_REPLACE)
        titel?.forEach { d.insertWithOnConflict("titel", null, werte(it), SQLiteDatabase.CONFLICT_REPLACE) }
    }
    /** Einzelne Titel ergänzen, ohne schon bekannte zu überschreiben. */
    fun titelDazu(titel: List<Titel>) = inEinem { d -> for (t in titel) d.insertWithOnConflict("titel", null, werte(t), SQLiteDatabase.CONFLICT_IGNORE) }
    fun albumTitel(a: Album, titel: List<Titel>) = inEinem { d ->
        d.insertWithOnConflict("album", null, werte(a), SQLiteDatabase.CONFLICT_REPLACE); d.delete("titel", "albumId=?", arrayOf(a.id))
        for (t in titel) d.insertWithOnConflict("titel", null, werte(t), SQLiteDatabase.CONFLICT_REPLACE)
    }

    // Podcasts
    fun podcasts() = alle("SELECT id, name, autor, adresse, cover, info, stand FROM podcast ORDER BY name COLLATE NOCASE") { Podcast(it.getString(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4), it.getString(5), it.getLong(6)) }
    fun podcast(p: Podcast) { writableDatabase.insertWithOnConflict("podcast", null, ContentValues().apply { put("id", p.id); put("name", p.name); put("autor", p.autor); put("adresse", p.adresse); put("cover", p.cover); put("info", p.info); put("stand", p.stand) }, SQLiteDatabase.CONFLICT_REPLACE) }
    fun podcastWeg(id: String) { writableDatabase.delete("podcast", "id=?", arrayOf(id)) }
    fun folgen(neu: List<Titel>, weg: List<String>) = inEinem { d -> for (i in weg) d.delete("titel", "id=?", arrayOf(i)); for (t in neu) d.insertWithOnConflict("titel", null, werte(t), SQLiteDatabase.CONFLICT_REPLACE) }
    fun kapitel(id: String): String? = alle("SELECT daten FROM kapitel WHERE id='${id.replace("'", "''")}'") { it.getString(0) }.firstOrNull()
    /** [nurNeu]: schon bekannte (genauere) Kapitel nicht überschreiben. */
    fun kapitelSetzen(m: Map<String, String>, nurNeu: Boolean) = inEinem { d -> for ((i, x) in m) d.insertWithOnConflict("kapitel", null, ContentValues().apply { put("id", i); put("daten", x) }, if (nurNeu) SQLiteDatabase.CONFLICT_IGNORE else SQLiteDatabase.CONFLICT_REPLACE) }
    // Neues auf Bandcamp
    fun bcHaeuser(): Map<String, Pair<Long, Set<String>>> = alle("SELECT haus, zeit, ids FROM bchaus") { Pair(it.getString(0), Pair(it.getLong(1), it.getString(2).split(',').filter { x -> x.isNotEmpty() }.toSet())) }.toMap()
    fun bcHaus(haus: String, ids: Set<String>) { writableDatabase.insertWithOnConflict("bchaus", null, ContentValues().apply { put("haus", haus); put("zeit", System.currentTimeMillis() / 1000); put("ids", ids.joinToString(",")) }, SQLiteDatabase.CONFLICT_REPLACE) }
    fun bcNeu(n: BcNeu) { writableDatabase.insertWithOnConflict("bcneu", null, ContentValues().apply { put("id", n.id); put("titel", n.titel); put("kuenstler", n.kuenstler); put("cover", n.cover); put("seite", n.seite); put("datum", n.datum) }, SQLiteDatabase.CONFLICT_IGNORE) }
    fun bcNeues(ab: Long) = alle("SELECT id, titel, kuenstler, cover, seite, datum FROM bcneu WHERE weg=0 AND datum>$ab ORDER BY datum DESC") { BcNeu(it.getString(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4), it.getLong(5)) }
    fun bcNeuWeg(id: String, weg: Boolean) { writableDatabase.update("bcneu", ContentValues().apply { put("weg", if (weg) 1 else 0) }, "id=?", arrayOf(id)) }
    fun gehoerteFolgen(): Set<String> = alle("SELECT id FROM podgehoert") { it.getString(0) }.toHashSet()
    fun folgeGehoert(id: String, an: Boolean) { if (an) writableDatabase.insertWithOnConflict("podgehoert", null, ContentValues().apply { put("id", id); put("zeit", System.currentTimeMillis() / 1000) }, SQLiteDatabase.CONFLICT_REPLACE) else writableDatabase.delete("podgehoert", "id=?", arrayOf(id)) }
    /** Folgen ohne Abo, die nirgends mehr gebraucht werden (Schlange, Favorit, Playlist, angefangen, offline). */
    fun folgenAufraeumen(behalten: List<String>) { val b = behalten.toHashSet(); val l = alle("SELECT id FROM titel WHERE quelle='PODCAST' AND albumId NOT IN (SELECT id FROM podcast) AND id NOT IN (SELECT id FROM favorit) AND id NOT IN (SELECT id FROM listentitel) AND id NOT IN (SELECT id FROM stelle) AND id NOT IN (SELECT id FROM offline)") { it.getString(0) }.filter { it !in b }; if (l.isNotEmpty()) folgen(emptyList(), l) }

    fun angaben(): Map<String, Angaben> = alle("SELECT * FROM angaben WHERE stand BETWEEN 1 AND $ANALYSE_STAND") { Pair(it.getString(0), Angaben(it.getFloat(1), it.getString(2), it.getFloat(3), it.getInt(4), it.getInt(5), it.getInt(6), it.getInt(7), it.getFloat(8), it.getInt(9), it.getFloat(10), it.getInt(11), it.getInt(12), it.getBlob(13) ?: ByteArray(0), it.getInt(14), it.getBlob(15) ?: ByteArray(0))) }.toMap()
    fun angabenSetzen(id: String, a: Angaben) { writableDatabase.insertWithOnConflict("angaben", null, ContentValues().apply { put("id", id); put("bpm", a.bpm); put("tonart", a.tonart); put("lufs", a.lufs); put("anfang", a.anfang); put("ende", a.ende); put("einklang", a.einklang); put("ausklang", a.ausklang); put("bpmV", a.bpmVorn); put("beatV", a.beatVorn); put("bpmH", a.bpmHinten); put("beatH", a.beatHinten); put("dauer", a.dauer); put("welle", a.welle); put("stand", a.stand); put("klang", a.klang) }, SQLiteDatabase.CONFLICT_REPLACE) }

    /** [zeit] = wann der Titel zuletzt lief (Sekunden seit 1970). */
    fun gehoert(t: Titel, sekunden: Int, zeit: Long = System.currentTimeMillis() / 1000) { writableDatabase.insert("gehoert", null, ContentValues().apply { put("zeit", zeit); put("id", t.id); put("sekunden", sekunden); put("name", t.name); put("kuenstler", t.kuenstler); put("album", t.album) }) }
    fun marken(): Map<String, List<String>> = alle("SELECT album, worte FROM marken") { Pair(it.getString(0), it.getString(1).split('\n').filter { x -> x.isNotEmpty() }) }.toMap()
    fun marken(album: String, l: List<String>) { writableDatabase.insertWithOnConflict("marken", null, ContentValues().apply { put("album", album); put("worte", l.joinToString("\n") { it.replace('\n', ' ') }) }, SQLiteDatabase.CONFLICT_REPLACE) }
    /** Der ganze Hörverlauf, Ältestes zuerst. */
    fun verlauf(): List<Gehoert> = alle("SELECT zeit, id, sekunden, name, kuenstler, album FROM gehoert ORDER BY zeit") { Gehoert(it.getLong(0), it.getString(1) ?: "", it.getInt(2), it.getString(3) ?: "", it.getString(4) ?: "", it.getString(5) ?: "") }
    /** Aus einer Sicherung; was schon da ist, kommt nicht doppelt. */
    fun verlaufDazu(l: List<Gehoert>) { val da = verlauf().mapTo(HashSet()) { "${it.zeit}|${it.name}" }; inEinem { d -> for (g in l) if (g.zeit > 0 && g.sek > 0 && da.add("${g.zeit}|${g.name}")) d.insert("gehoert", null, ContentValues().apply { put("zeit", g.zeit); put("id", g.id); put("sekunden", g.sek); put("name", g.name); put("kuenstler", g.kuenstler); put("album", g.album) }) } }
    // Gesprochenes zählt zur Hörzeit, steht aber nie zwischen der Musik
    private val MUSIK = "id NOT LIKE 'pod:%' AND id NOT LIKE 'buch:%'"
    fun zuletzt(n: Int, auchWort: Boolean = false) = alle("SELECT id, MAX(zeit) z FROM gehoert ${if (auchWort) "" else "WHERE $MUSIK"} GROUP BY id ORDER BY z DESC LIMIT $n") { it.getString(0) }
    fun oft(n: Int, seit: Long) = alle("SELECT id, COUNT(*) c FROM gehoert WHERE zeit>$seit AND $MUSIK GROUP BY id ORDER BY c DESC, MAX(zeit) DESC LIMIT $n") { Pair(it.getString(0), it.getInt(1)) }
    fun albenZeit(): Map<String, Long> = alle("SELECT kuenstler, album, MAX(zeit) FROM gehoert GROUP BY kuenstler, album") { Pair(normTitel(it.getString(1)), it.getLong(2)) }.toMap()
    fun rang(feld: String, seit: Long, n: Int): List<Pair<String, Int>> { require(feld in setOf("kuenstler", "album", "name")); return alle("SELECT $feld, SUM(sekunden) s FROM gehoert WHERE zeit>$seit AND $feld!='' GROUP BY $feld ORDER BY s DESC LIMIT $n") { Pair(it.getString(0), it.getInt(1)) } }
    fun summe(seit: Long): Pair<Int, Int> = alle("SELECT COUNT(*), IFNULL(SUM(sekunden),0) FROM gehoert WHERE zeit>$seit") { Pair(it.getInt(0), it.getInt(1)) }.first()
    /** Sekunden je Tag für die letzten [tage] Tage (ältester zuerst). */
    fun jeTag(tage: Int): IntArray { val aus = IntArray(tage); val v = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000; val heute = (System.currentTimeMillis() / 1000 + v) / 86400
        alle("SELECT (zeit+$v)/86400, SUM(sekunden) FROM gehoert GROUP BY 1") { Pair(it.getLong(0), it.getInt(1)) }.forEach { (t, s) -> val i = tage - 1 - (heute - t).toInt(); if (i in aus.indices) aus[i] = s }; return aus }
    fun gehoertLoeschen() { writableDatabase.delete("gehoert", null, null) }

    fun favoritenZeit() = alle("SELECT id, zeit FROM favorit ORDER BY zeit DESC") { Pair(it.getString(0), it.getLong(1)) }
    fun herzAlbenZeit() = alle("SELECT id, zeit FROM albumherz ORDER BY zeit DESC") { Pair(it.getString(0), it.getLong(1)) }
    fun favoriten() = alle("SELECT id FROM favorit ORDER BY zeit DESC") { it.getString(0) }
    fun favorit(id: String, an: Boolean) { if (an) writableDatabase.insertWithOnConflict("favorit", null, ContentValues().apply { put("id", id); put("zeit", System.currentTimeMillis()) }, SQLiteDatabase.CONFLICT_REPLACE) else writableDatabase.delete("favorit", "id=?", arrayOf(id)) }

    fun listeGespielt(nr: Long) { writableDatabase.insert("listenlauf", null, ContentValues().apply { put("liste", nr); put("zeit", System.currentTimeMillis() / 1000) }) }
    /** Wie oft jede Playlist in den letzten 90 Tagen gestartet wurde. */
    fun listenLaeufe(): Map<Long, Int> = alle("SELECT liste, COUNT(*) FROM listenlauf WHERE zeit>${System.currentTimeMillis() / 1000 - 90 * 86400L} GROUP BY liste") { Pair(it.getLong(0), it.getInt(1)) }.toMap()
    fun listen(): List<Playliste> {
        val t = alle("SELECT liste, id FROM listentitel ORDER BY liste, platz") { Pair(it.getLong(0), it.getString(1)) }.groupBy({ it.first }, { it.second })
        return alle("SELECT id, name, herkunft FROM liste ORDER BY name COLLATE NOCASE") { Playliste(it.getLong(0), it.getString(1), it.getString(2), t[it.getLong(0)] ?: emptyList()) }
    }
    fun listeNeu(name: String, herkunft: String, ids: List<String>): Long { var nr = 0L
        inEinem { d -> nr = d.insert("liste", null, ContentValues().apply { put("name", name); put("herkunft", herkunft) }); fuellen(d, nr, ids) }; return nr }
    fun listeSetzen(nr: Long, ids: List<String>) = inEinem { d -> d.delete("listentitel", "liste=$nr", null); fuellen(d, nr, ids) }
    private fun fuellen(d: SQLiteDatabase, nr: Long, ids: List<String>) = ids.forEachIndexed { i, id -> d.insert("listentitel", null, ContentValues().apply { put("liste", nr); put("platz", i); put("id", id) }) }
    fun listeName(nr: Long, name: String) { writableDatabase.update("liste", ContentValues().apply { put("name", name) }, "id=$nr", null) }
    fun listeWeg(nr: Long) = inEinem { d -> d.delete("listentitel", "liste=$nr", null); d.delete("liste", "id=$nr", null); d.delete("listenlauf", "liste=$nr", null) }
    /** Übernommene Playlists einer Quelle angleichen: gleiche Herkunft wird ersetzt, eigene bleiben unberührt. */
    fun listenAbgleich(vorsatz: String, neu: List<Playliste>) = inEinem { d ->
        val da = HashMap<String, Long>(); d.rawQuery("SELECT herkunft, id FROM liste WHERE herkunft LIKE ?", arrayOf("$vorsatz%")).use { while (it.moveToNext()) da[it.getString(0)] = it.getLong(1) }
        for (l in neu) { val nr = da.remove(l.herkunft)?.also { d.update("liste", ContentValues().apply { put("name", l.name) }, "id=$it", null); d.delete("listentitel", "liste=$it", null) } ?: d.insert("liste", null, ContentValues().apply { put("name", l.name); put("herkunft", l.herkunft) }); fuellen(d, nr, l.titel) }
        for (nr in da.values) { d.delete("listentitel", "liste=$nr", null); d.delete("liste", "id=$nr", null) }
    }

    fun herzAlben() = alle("SELECT id FROM albumherz ORDER BY zeit DESC") { it.getString(0) }
    fun herzAlbum(id: String, an: Boolean) { if (an) writableDatabase.insertWithOnConflict("albumherz", null, ContentValues().apply { put("id", id); put("zeit", System.currentTimeMillis()) }, SQLiteDatabase.CONFLICT_REPLACE) else writableDatabase.delete("albumherz", "id=?", arrayOf(id)) }
    /** Gemerkte Stellen in langen Sets; nach 30 Tagen verfallen sie, damit sich nichts ansammelt. */
    fun stellen(): Map<String, Long> = alle("SELECT id, ms FROM stelle WHERE zeit>${System.currentTimeMillis() / 1000 - 30 * 86400L} OR id LIKE 'pod:%' OR id LIKE 'buch:%' ORDER BY zeit") { Pair(it.getString(0), it.getLong(1)) }.toMap()
    fun stelle(id: String, ms: Long) { if (ms <= 0) writableDatabase.delete("stelle", "id=?", arrayOf(id)) else writableDatabase.insertWithOnConflict("stelle", null, ContentValues().apply { put("id", id); put("ms", ms); put("zeit", System.currentTimeMillis() / 1000) }, SQLiteDatabase.CONFLICT_REPLACE) }
    /** Alte Kennung → neue, überall in einem Vorgang. */
    fun umziehen(m: Map<String, String>) = inEinem { d -> for (t in listOf("favorit", "stelle", "angaben", "songtext", "kapitel", "podgehoert", "listentitel", "gehoert")) d.compileStatement("UPDATE OR REPLACE $t SET id=? WHERE id=?").use { s -> for ((a, b) in m) { s.bindString(1, b); s.bindString(2, a); s.executeUpdateDelete() } } }
    fun offline(): Map<String, String> = alle("SELECT id, pfad FROM offline") { Pair(it.getString(0), it.getString(1)) }.toMap()
    fun offline(id: String, pfad: String?) { if (pfad == null) writableDatabase.delete("offline", "id=?", arrayOf(id)) else writableDatabase.insertWithOnConflict("offline", null, ContentValues().apply { put("id", id); put("pfad", pfad) }, SQLiteDatabase.CONFLICT_REPLACE) }

    data class Auftrag(val nr: Long, val album: String, val titel: Set<String>, val name: String, val fehler: String)
    fun auftraege() = alle("SELECT nr, album, titel, name, fehler FROM auftrag ORDER BY nr") { Auftrag(it.getLong(0), it.getString(1), it.getString(2).split('\n').filter { s -> s.isNotEmpty() }.toSet(), it.getString(3), it.getString(4)) }
    fun auftragNeu(album: String, titel: Set<String>, name: String) { writableDatabase.insert("auftrag", null, ContentValues().apply { put("album", album); put("titel", titel.joinToString("\n")); put("name", name); put("fehler", "") }) }
    fun auftragFehler(nr: Long, f: String) { writableDatabase.update("auftrag", ContentValues().apply { put("fehler", f) }, "nr=$nr", null) }
    fun auftragWeg(nr: Long) { writableDatabase.delete("auftrag", "nr=$nr", null) }

    fun songtext(id: String): Songtext? = alle("SELECT text, woher FROM songtext WHERE id=?", id) { lrcLesen(it.getString(0), it.getString(1)) }.firstOrNull()
    fun songtextSetzen(id: String, text: String, woher: String) { writableDatabase.insertWithOnConflict("songtext", null, ContentValues().apply { put("id", id); put("text", text); put("woher", woher) }, SQLiteDatabase.CONFLICT_REPLACE) }
}
