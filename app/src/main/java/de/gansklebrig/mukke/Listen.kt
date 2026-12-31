package de.gansklebrig.mukke

import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

// ------------------------------------------------------------------ Menüs
fun titelMenue(a: MainActivity, t: Titel, entfernen: (() -> Unit)? = null) {
    if (t.wort && entfernen == null) { folgenMenue(a, t); return }
    val b = Blatt(a, t.name, listOf(t.kuenstler, t.album).filter { it.isNotEmpty() }.joinToString(" · ")); val fav = a.bib.istFavorit(t)
    if (!t.wort) b.zeile(R.drawable.i_wuerfel, "30 ähnliche Lieder spielen", "spontane Liste mit diesem Lied als Anfang") { aehnlicheSpielen(a, t) }
    if (!t.wort) a.bib.angaben(t.id)?.takeIf { it.bpm > 0 }?.let { x -> b.zeile(R.drawable.i_uhr, "Tempo stimmt nicht", "erkannt: ${Math.round(x.bpm)} BPM") { tempoBlatt(a, t) } }
    b.zeile(R.drawable.i_play, "Als Nächstes spielen") { a.sp.alsNaechstes(listOf(t)) }.zeile(R.drawable.i_schlange, "Ans Ende der Warteschlange") { a.sp.ansEnde(listOf(t)) }.zeile(if (fav) R.drawable.i_herz_voll else R.drawable.i_herz, if (fav) "Aus Favoriten entfernen" else "Zu Favoriten", an = fav) { a.bib.favorit(t); a.sp.hinweis(if (fav) "Kein Favorit mehr" else "Ist jetzt ein Favorit") { a.bib.favorit(t, fav) } }.zeile(R.drawable.i_plus, "Zu Playlist hinzufügen") { inListe(a, listOf(t)) }
    if (!a.bib.istOffline(t)) b.zeile(R.drawable.i_laden, "Offline verfügbar machen", if (t.quelle == Quelle.BANDCAMP) "lädt das Album in guter Qualität und behält diesen Titel" else "") { App.lader.titel(listOf(t)); a.sp.hinweis("Wird geladen") }
    b.zeile(R.drawable.i_platte, "Album öffnen") { a.bib.platteVon(t)?.let { a.auf(AlbumSeite(a, it)) } ?: a.sp.hinweis("Zu diesem Titel gibt es kein Album") }.zeile(R.drawable.i_person, "Künstler öffnen") { a.auf(KuenstlerSeite(a, t.kuenstler)) }
    if (t.quelle == Quelle.LOKAL) b.zeile(R.drawable.i_buch, "Als Hörbuch führen", "steht dann nicht mehr bei der Musik") { alsBuch(a, listOf(t), t.album.ifEmpty { t.name }) }
    if (!t.wort) b.zeile(R.drawable.i_blende, "Eine Stunde dazu", "passende Titel aus deiner Sammlung") { stundeBlatt(a, t.name, listOf(t)) }
    teilZeilen(a, b, t)
    if (entfernen != null) b.zeile(R.drawable.i_eimer, "Hier entfernen") { entfernen() }
    b.zeigen()
}
/** Musik vom Handy als Hörbuch führen; mit Rückgängig. */
fun alsBuch(a: MainActivity, l: List<Titel>, name: String) { val o = Buecher.orteFuer(l.map { it.pfad }.filter { it.isNotEmpty() }, a.bib.titel.values.filter { it.quelle == Quelle.LOKAL }.map { it.pfad }); if (o.isEmpty()) return
    App.podcasts.buchOrt(o, true); App.echo("Als Hörbuch ${o.joinToString()}"); a.sp.hinweis("„$name“ steht jetzt bei den Hörbüchern") { App.podcasts.buchOrt(o, false) } }
fun plattenMenue(a: MainActivity, p: Platte) { val b = Blatt(a, p.haupt.name, p.haupt.kuenstler); b.zeile(R.drawable.i_play, "Abspielen") { spielePlatte(a, p) }.zeile(R.drawable.i_schlange, "Als Nächstes spielen") { spielePlatte(a, p) { a.sp.alsNaechstes(it) } }.zeile(R.drawable.i_schlange, "Ans Ende der Warteschlange") { spielePlatte(a, p) { a.sp.ansEnde(it) } }.zeile(if (a.bib.istHerz(p)) R.drawable.i_herz_voll else R.drawable.i_herz, if (a.bib.istHerz(p)) "Kein Lieblingsalbum mehr" else "Lieblingsalbum") { val war = a.bib.istHerz(p); a.bib.herz(p); a.sp.hinweis(if (war) "Kein Lieblingsalbum mehr" else "Ist jetzt ein Lieblingsalbum") { a.bib.herz(p, war) } }.zeile(R.drawable.i_plus, "Zu Playlist hinzufügen") { spielePlatte(a, p) { inListe(a, it) } }
    if (p.alle.any { it.quelle != Quelle.LOKAL }) b.zeile(R.drawable.i_laden, "Offline verfügbar machen") { App.lader.album(p); a.sp.hinweis("Wird geladen") }
    b.zeile(R.drawable.i_blende, "Analysieren", "Tempo, Tonart und kluge Übergänge für dieses Album") { spielePlatte(a, p) { anhoeren(a, it) } }
    b.zeile(R.drawable.i_wuerfel, "Genre festlegen", "für „Nach Genre mischen“") { stilBlatt(a, p) }
    b.zeile(R.drawable.i_blende, "Eine Stunde dazu", "passende Titel aus deiner Sammlung") { spielePlatte(a, p) { stundeBlatt(a, p.haupt.name, it) } }
    p.alle.firstOrNull { it.quelle == Quelle.LOKAL }?.let { x -> b.zeile(R.drawable.i_buch, "Als Hörbuch führen", "steht dann nicht mehr bei der Musik") { if (a.oben().let { it is AlbumSeite && it.zeigt(p) }) a.zurueck(); alsBuch(a, a.bib.titelVon(x), p.haupt.name) } }
    val aus = a.bib.istWeg(p); b.zeile(if (aus) R.drawable.i_plus else R.drawable.i_zu, if (aus) "Wieder einblenden" else "Album ausblenden", if (aus) "" else "kommt nirgends mehr von allein, auch nicht beim Mischen") { albumAusblenden(a, p, !aus) }
    p.alle.firstOrNull { it.seite.startsWith("http") }?.let { x -> b.zeile(R.drawable.i_teilen, "Bandcamp-Link teilen") { teilen(a, x.name, x.seite) } }; b.zeigen() }
/** Mit Rückgängig. Was davon noch in der Warteschlange steht, geht mit hinaus. */
fun albumAusblenden(a: MainActivity, p: Platte, an: Boolean) { a.bib.ausblenden(p, an); if (an) { a.sp.ohneAlbum(p.alle.mapTo(HashSet()) { it.id }); if (a.oben().let { it is AlbumSeite && it.zeigt(p) }) a.zurueck() }
    a.sp.hinweis(if (an) "„${p.haupt.name}“ ist ausgeblendet" else "„${p.haupt.name}“ ist wieder da") { a.bib.ausblenden(p, !an) } }
/** Titel ausdrücklich analysieren lassen. Was nicht auf dem Handy liegt, holt Mukke dafür im WLAN, mit dem Schalter auch mobil. */
fun anhoeren(a: MainActivity, l: List<Titel>) { val n = App.analyse.wuenschen(l)
    a.sp.hinweis(if (n == 0) "Die kennt Mukke schon alle" else "$n Titel werden analysiert" + if (l.any { !a.bib.istOffline(it) } && !App.analyse.darfHolen()) (if (App.einst.analyseMobil) ", sobald wieder Netz da ist" else ", sobald WLAN da ist") else "") }
fun inListe(a: MainActivity, l: List<Titel>) { val b = Blatt(a, "Zu Playlist hinzufügen", if (l.size == 1) l[0].name else "${l.size} Titel"); b.zeile(R.drawable.i_plus, "Neue Playlist") { a.eingabeFeld("Neue Playlist", "", "Name") { n -> a.bib.listeNeu(n, l.map { it.id }); a.sp.hinweis("„$n“ angelegt") } }
    for (p in a.bib.listen.filter { it.herkunft == "eigen" }) b.zeile(R.drawable.i_listen, p.name, "${p.titel.size} Titel") { val neu = nochNichtDrin(a.bib.finden(p.titel), l); val schon = l.size - neu.size
        fun dazu(x: List<Titel>, text: String) { a.bib.listeSetzen(p, p.titel + x.map { it.id }); a.sp.hinweis(text) }
        when {
            schon == 0 -> dazu(l, "In „${p.name}“")
            // ein einzelnes Lied, das schon drin ist: nachfragen
            l.size == 1 -> Blatt(a, "Schon in „${p.name}“", "„${l[0].name}“ ist dort bereits drin.").zeile(R.drawable.i_zu, "Nicht nochmal hinzufügen") { }.zeile(R.drawable.i_plus, "Trotzdem ein zweites Mal hinzufügen") { dazu(l, "Nochmal in „${p.name}“") }.zeigen()
            neu.isEmpty() -> a.sp.hinweis("Alle ${l.size} Titel sind schon in „${p.name}“")
            else -> dazu(neu, "${neu.size} Titel in „${p.name}“ · $schon waren schon drin und wurden übersprungen")
        } }; b.zeigen() }
fun listenMenue(a: MainActivity, p: Playliste) { val l = a.bib.finden(p.titel); val b = Blatt(a, p.name, "${p.titel.size} Titel")
    b.zeile(R.drawable.i_schlange, "Ans Ende der Warteschlange") { a.sp.ansEnde(l) }.zeile(R.drawable.i_laden, "Offline verfügbar machen", "nur die Titel dieser Playlist") { val n = App.lader.titel(l); a.sp.hinweis(if (n == 0) "Alles schon auf dem Handy" else "$n Titel werden geladen") }
    b.zeile(R.drawable.i_blende, "Analysieren", "Tempo, Tonart und kluge Übergänge für diese Titel") { anhoeren(a, l) }
    if (l.any { !it.wort }) b.zeile(R.drawable.i_plus, "Um passende Titel erweitern", if (p.herkunft == "eigen") "30 Minuten bis 2 Stunden aus deiner Sammlung" else "legt dafür eine eigene Kopie an") { erweiternBlatt(a, p) }
    val fest = a.e.widgetListen.split(',').filter { it.isNotEmpty() }; val an = p.id.toString() in fest; b.zeile(R.drawable.i_start, if (an) "Vom großen Widget nehmen" else "Aufs große Widget legen", "bis zu drei Playlists", an) { a.e.widgetListen = (if (an) fest - p.id.toString() else (listOf(p.id.toString()) + fest).take(3)).joinToString(","); Widgets.zeichnen(a, true); a.sp.hinweis(if (an) "Vom großen Widget genommen" else "Liegt auf dem großen Widget") }
    if (p.herkunft != "eigen") b.zeile(R.drawable.i_stift, "Als eigene Playlist kopieren", "übernommene Playlists gleicht Mukke beim nächsten Abgleich wieder an") { a.bib.listeNeu(p.name + " (meine)", p.titel); a.sp.hinweis("„${p.name} (meine)“ angelegt") }
    else b.zeile(R.drawable.i_stift, "Umbenennen") { a.eingabeFeld("Umbenennen", p.name, "Name") { a.bib.listeName(p, it) } }
    b.zeile(R.drawable.i_blende, "Nach Tempo und Tonart ordnen", "als neue Playlist") { App.im { val o = Mischung.flussOrdnen(l, { a.bib.angaben(it) }); a.bib.listeNeu(p.name + " (im Fluss)", o.map { it.id }); App.oben { a.sp.hinweis("„${p.name} (im Fluss)“ angelegt") } } }
    b.zeile(R.drawable.i_wolke, "Zum Zynthian schicken", "von dort holt sie auch der Taschen-DJ") { a.sp.hinweis("Sucht den Zynthian …"); App.im { val s = try { val z = App.quellen.zynthianFinden() ?: throw QuellFehler("Zynthian nicht gefunden – ist er im selben WLAN?"); val n = z.senden(p.name, l); if (n == l.size) "„${p.name}“ ist auf dem Zynthian" else "$n von ${l.size} Titeln angelegt – der Rest fehlt dort" } catch (e: Exception) { e.message ?: "Ging nicht" }; App.oben { a.sp.hinweis(s) } } }
        .zeile(R.drawable.i_teilen, "Als Datei sichern (M3U)", "für Mixxx, VLC und andere") { a.dateiAnlegen(sauberName(p.name) + ".m3u8", "audio/x-mpegurl") { u -> App.im { val ok = schreiben(a, u) { m3u(a, p.name, l) }; App.oben { a.sp.hinweis(if (ok) "Gesichert" else NICHT_GESICHERT) } } } }
    if (p.herkunft == "eigen") b.zeile(R.drawable.i_eimer, "Playlist löschen", "die Titel bleiben") { a.bib.listeWeg(p); if (a.oben() is TitelSeite) a.zurueck(); a.sp.hinweis("„${p.name}“ gelöscht") { a.bib.listeNeu(p.name, p.titel) } }; b.zeigen() }
private fun m3u(a: MainActivity, n: String, l: List<Titel>) = M3u.schreiben(n, l.map { t -> M3u.Eintrag(a.bib.offlineDatei(t)?.path ?: a.bib.zwilling(t)?.pfad ?: "${sauberName(t.kuenstler)} - ${sauberName(t.name)}.mp3", t.kuenstler, t.name, (t.dauerMs / 1000).toInt()) })

private fun zuordnen(a: MainActivity, e: List<M3u.Eintrag>): List<String> { val l = a.bib.sichtbar(emptySet(), true); val s = l.associateBy { it.schluessel }; val n = l.groupBy { normTitel(it.name) }; return e.mapNotNull { M3u.finden(it, s, n)?.id } }

// ------------------------------------------------------------------ Listen
class ListenSeite(a: MainActivity) : Seite(a) {
    private val s = a.senkrecht().apply { setPadding(0, 0, 0, a.dp(24)) }; private var stand = ""
    override fun bauen(): View = a.senkrecht(kopfzeile(a, "Listen", false, a.bild(R.drawable.i_plus, "Neue Playlist") { neu() })).apply { addView(ScrollView(a).apply { addView(s); isVerticalScrollBarEnabled = false }, lp(VOLL, 0, 1f)) }
    private fun neu() { Blatt(a, "Playlist").zeile(R.drawable.i_plus, "Neue leere Playlist") { a.eingabeFeld("Neue Playlist", "", "Name") { a.bib.listeNeu(it, emptyList()) } }.zeile(R.drawable.i_wolke, "Vom Zynthian holen", "Playlists samt fehlender Titel") { vomZynthian(a) }
        .zeile(R.drawable.i_teilen, "Aus Datei (M3U)", "z. B. aus Mixxx oder VLC") { a.dateiWaehlen { u -> App.im { val (n, e) = try { M3u.lesen(textDatei(a, u)) } catch (x: Exception) { App.oben { a.sp.hinweis(x.message ?: "Die Datei lässt sich nicht lesen") }; return@im }; val ids = zuordnen(a, e); val name = n.ifEmpty { u.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Import" }; if (ids.isNotEmpty()) a.bib.listeNeu(name, ids); App.oben { a.sp.hinweis(if (ids.isEmpty()) "Keinen dieser Titel gibt es in deiner Musik" else "„$name“: ${ids.size} von ${e.size} Titeln gefunden") } } } }.zeigen() }
    private fun kachel(b: Int, name: String, info: String, gold: Boolean = false, spielen: (() -> Unit)? = null, lang: (() -> Unit)? = null, tipp: () -> Unit): View { val r = a.dp(14).toFloat()
        return LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = a.dp(62); setPadding(a.dp(12), a.dp(8), a.dp(if (spielen != null) 2 else 10), a.dp(8)); background = tippbar(flaeche(F.FLAECHE, r, if (gold) 0x99C9A961.toInt() else F.LINIE, a.dp(1)), r); contentDescription = name; isFocusable = true
            addView(android.widget.ImageView(a).apply { setImageResource(b); farbe(if (gold) F.GOLD else F.MATT) }, lp(a.dp(20), a.dp(20), r = a.dp(10)))
            addView(a.senkrecht(a.text(name, 14.5f, F.TEXT, MITTEL, 2)).apply { if (info.isNotEmpty()) addView(a.text(info, 12f, F.MATT, zeilen = 1), lp(VOLL, SOVIEL, o = a.dp(3))) }, lp(0, SOVIEL, 1f))
            if (spielen != null) addView(a.bild(R.drawable.i_play, "$name abspielen", F.GOLD, 44, 13) { spielen() })
            setOnClickListener { tipp() }; if (lang != null) setOnLongClickListener { lang(); true } } }
    /** Zwei Kacheln je Zeile: halb so viel Blättern. */
    private fun paare(l: List<View>) { val m = a.dp(4); for (p in l.chunked(2)) s.addView(LinearLayout(a).apply { setPadding(a.dp(12), 0, a.dp(12), 0); for (v in p) addView(v, lp(0, VOLL, 1f, m, m, m, m)); if (p.size == 1) addView(View(a), lp(0, VOLL, 1f, m, m, m, m)) }) }

    override fun auffrischen() { val n = "${a.bib.listen.map { "${it.id}${it.name}${it.titel.size}" }}|${a.bib.oftListen}|${a.bib.favoriten.size}|${a.bib.herzAlben.size}|${App.lader.auftraege.size}|${App.lader.stand?.name}"; if (n == stand) return; stand = n; s.removeAllViews()
        paare(listOf(
            kachel(R.drawable.i_herz_voll, "Favoriten", "${a.bib.favoriten.size} Titel", spielen = if (a.bib.favoriten.isEmpty()) null else ({ starte(a, "fav") })) { a.auf(TitelSeite(a, "Favoriten", passtDazu = true) { a.bib.finden(a.bib.favoriten) }) },
            kachel(R.drawable.i_platte, "Lieblingsalben", albenText(a.bib.herzAlben.size), spielen = if (a.bib.herzAlben.isEmpty()) null else ({ starte(a, "herzalben") })) { a.auf(PlattenSeite(a, "Lieblingsalben", "Tippe bei einem Album auf das Herz, dann steht es hier.", "herzalben") { a.bib.herzPlatten() }) },
            kachel(R.drawable.i_uhr, "Zuletzt gehört", "") { a.auf(TitelSeite(a, "Zuletzt gehört") { a.bib.finden(App.db.zuletzt(200)) }) },
            kachel(R.drawable.i_balken, "Oft gehört", "") { a.auf(TitelSeite(a, "Oft gehört") { a.bib.finden(App.db.oft(100, 0).map { it.first }) }) },
            kachel(R.drawable.i_handy, "Auf dem Handy", "spielt ohne Netz") { a.auf(TitelSeite(a, "Auf dem Handy") { a.bib.sichtbar(emptySet()).filter { a.bib.istOffline(it) }.sortedBy { it.name.lowercase() } }) },
            kachel(R.drawable.i_laden, "Downloads", App.lader.stand?.let { "lädt gerade" } ?: if (App.lader.auftraege.isEmpty()) "" else "${App.lader.auftraege.size} offen") { a.auf(LadeSeite(a)) },
            kachel(R.drawable.i_balken, "Meine Hörzeit", "") { a.auf(ZeitSeite(a)) },
            kachel(R.drawable.i_uhr, "Rückblick", "deine Musik in Bildern", true) { rueckblickAuf(a) }))
        s.addView(ueberschrift(a, "Playlists", "Neu") { neu() })
        if (a.bib.listen.isEmpty()) s.addView(a.menueZeile(R.drawable.i_plus, "Erste Playlist anlegen", "Bandcamp-Playlists kommen von allein dazu") { neu() })
        paare(a.bib.listen.map { p -> val oft = p.id in a.bib.oftListen
            kachel(if (p.herkunft == "eigen") R.drawable.i_listen else if (p.herkunft.startsWith("bandcamp:")) R.drawable.i_platte else R.drawable.i_server, p.name, "${p.titel.size} Titel" + (if (oft) " · oft gehört" else ""), oft, if (p.titel.isEmpty()) null else ({ starte(a, "liste:${p.id}") }), { listenMenue(a, p) }) { a.auf(playlistSeite(a, p)) } })
        if (a.bib.listen.size > 3) s.addView(a.text("Oft gespielte Playlists stehen oben, danach die neuesten.", 12.5f, F.MATT).apply { setPadding(a.dp(20), a.dp(14), a.dp(20), 0) }) }
}
fun vomZynthian(a: MainActivity) { a.sp.hinweis("Sucht den Zynthian …"); App.im { try { val z = App.quellen.zynthianFinden() ?: throw QuellFehler("Zynthian nicht gefunden – ist er im selben WLAN?"); val l = z.listen().first; App.oben { val b = Blatt(a, "Vom Zynthian holen", "Titel, die du schon hast, werden nicht nochmal geladen."); if (l.isEmpty()) b.dazu(a.text("Dort gibt es noch keine Playlists.", 15f, F.MATT)); for (p in l) b.zeile(R.drawable.i_listen, p.name, "${p.ids.size} Titel") { holeVomZynthian(a, z, p) }; b.zeigen() } } catch (e: Exception) { App.oben { a.sp.hinweis(e.message ?: "Ging nicht") } } } }
private fun holeVomZynthian(a: MainActivity, z: Zynthian, p: Zynthian.Liste) { a.sp.hinweis("„${p.name}“ wird geholt"); App.lang { try {
    val t = z.titel(p.ids); val o = java.io.File(java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC), "Mukke/Zynthian"), sauberName(p.name)); val neu = ArrayList<String>()
    fun ids() = zuordnen(a, t.map { M3u.Eintrag(it.datei, it.kuenstler, it.name, it.dauerS) })
    val l = a.bib.sichtbar(emptySet(), true); val s = l.associateBy { it.schluessel }; val n = l.groupBy { normTitel(it.name) }
    for (x in t) if (M3u.finden(M3u.Eintrag("", x.kuenstler, x.name, x.dauerS), s, n) == null && x.datei.isNotEmpty()) { o.mkdirs(); val f = java.io.File(o, sauberName(x.datei.substringBeforeLast('.'), 140) + "." + sichereEndung(x.datei.substringAfterLast('.'))); if (!f.isFile || f.length() != x.groesse) { f.delete(); Netz.laden(z.datei(x.id), f) }; neu += f.path }
    if (neu.isNotEmpty()) { val w = java.util.concurrent.CountDownLatch(neu.size); android.media.MediaScannerConnection.scanFile(a, neu.toTypedArray(), null) { _, _ -> w.countDown() }; w.await(60, java.util.concurrent.TimeUnit.SECONDS); a.bib.lokalLesen() }
    val x = ids(); a.bib.listeNeu(p.name, x); App.oben { a.sp.hinweis("„${p.name}“: ${x.size} von ${t.size} Titeln, ${neu.size} neu geladen") } } catch (e: Exception) { App.oben { a.sp.hinweis(e.message ?: "Ging nicht") } } } }

// ------------------------------------------------------------------ Downloads
class LadeSeite(a: MainActivity) : Seite(a) {
    private val s = a.senkrecht(); private var stand = ""; private var prozent: TextView? = null
    override fun bauen(): View = a.senkrecht(kopfzeile(a, "Downloads", true, a.bild(R.drawable.i_neu, "Nochmal versuchen") { App.lader.nochmal(); a.sp.hinweis(if (App.lader.auftraege.isEmpty()) "Es wartet nichts" else "Versucht es nochmal") })).apply { addView(ScrollView(a).apply { addView(s) }, lp(VOLL, 0, 1f)) }
    override fun auffrischen() { val l = App.lader.auftraege; val n = l.toString() + App.lader.grund + App.lader.stand?.name; prozent?.let { it.text = App.lader.stand?.let { x -> "${x.prozent} %" } ?: "" }; if (n == stand) return; stand = n; s.removeAllViews(); prozent = null
        if (App.lader.grund.isNotEmpty()) s.addView(a.text(App.lader.grund.replaceFirstChar { it.uppercase() }, 14f, F.GOLD).apply { setPadding(a.dp(20), a.dp(6), a.dp(20), a.dp(10)) })
        if (l.isEmpty()) s.addView(leer(a, R.drawable.i_laden, "Nichts zu laden", "Alben, Titel und Playlists machst du über „Offline“ verfügbar. Sie landen im Ordner Musik/Mukke und bleiben auch ohne die App erhalten."))
        for (x in l) { val jetzt = App.lader.stand?.name == x.name; s.addView(a.waagrecht().apply { setPadding(a.dp(20), a.dp(10), a.dp(8), a.dp(10)); addView(a.senkrecht(a.text(x.name, 15.5f, if (jetzt) F.GOLD else F.TEXT, zeilen = 2), a.text(x.fehler.ifEmpty { if (jetzt) "${App.lader.stand?.prozent} %" else "wartet" }, 13f, if (x.fehler.isEmpty()) F.MATT else F.WARN).apply { setPadding(0, a.dp(4), 0, 0); if (jetzt) prozent = this }), lp(0, SOVIEL, 1f)); addView(a.bild(R.drawable.i_zu, "Abbrechen", F.MATT) { App.lader.weg(x) }) }) } }
}

// ------------------------------------------------------------------ Hörzeit
class ZeitSeite(a: MainActivity) : Seite(a) {
    private val s = a.senkrecht().apply { setPadding(0, 0, 0, a.dp(24)) }; private var tage = 30
    override fun bauen(): View = a.senkrecht(kopfzeile(a, "Meine Hörzeit", true)).apply { addView(ScrollView(a).apply { addView(s); isVerticalScrollBarEnabled = false }, lp(VOLL, 0, 1f)) }
    override fun gezeigt() { laden() }
    private fun laden() { App.im { val seit = if (tage == 0) 0 else System.currentTimeMillis() / 1000 - tage * 86400L; val (n, sek) = App.db.summe(seit); val tag = App.db.jeTag(30); val k = App.db.rang("kuenstler", seit, 8); val al = App.db.rang("album", seit, 8); App.oben { zeigen(n, sek, tag, k, al) } } }
    private fun zeigen(n: Int, sek: Int, tag: IntArray, k: List<Pair<String, Int>>, al: List<Pair<String, Int>>) { s.removeAllViews(); s.addView(a.reihe(listOf(7 to "7 Tage", 30 to "30 Tage", 365 to "Jahr", 0 to "Alles").map { (t, x) -> a.chip(x, tage == t) { tage = t; laden() } }, 20))
        s.addView(a.text(dauerText(sek * 1000L), 38f, F.HELL, LICHT).apply { setPadding(a.dp(20), a.dp(22), a.dp(20), a.dp(4)) }); s.addView(a.text("$n Titel gehört", 14f, F.MATT).apply { setPadding(a.dp(20), 0, a.dp(20), 0) }); if (n > 0) s.addView(a.knopf("Als Rückblick ansehen", true, R.drawable.i_play) { rueckblickAuf(a) }, lp(SOVIEL, SOVIEL, l = a.dp(20), o = a.dp(16)))
        s.addView(ueberschrift(a, "Letzte 30 Tage")); val hoch = (tag.maxOrNull() ?: 0).coerceAtLeast(1); s.addView(object : View(a) { val p = Paint(Paint.ANTI_ALIAS_FLAG); override fun onDraw(c: Canvas) { val b = width / 30f; for (i in tag.indices) { val h = tag[i] / hoch.toFloat() * (height - a.dp(4)); p.color = if (tag[i] == 0) F.LINIE else F.GOLD; c.drawRoundRect(i * b + b * 0.18f, height - maxOf(h, a.dp(2).toFloat()), (i + 1) * b - b * 0.18f, height.toFloat(), b * 0.2f, b * 0.2f, p) } } }.apply { contentDescription = "Hörzeit je Tag, höchstens ${hoch / 60} Minuten" }, lp(VOLL, a.dp(110), l = a.dp(20), r = a.dp(20)))
        for ((t, l) in listOf("Künstler" to k, "Alben" to al)) if (l.isNotEmpty()) { s.addView(ueberschrift(a, t)); l.forEachIndexed { i, (x, z) -> s.addView(a.waagrecht().apply { setPadding(a.dp(20), a.dp(9), a.dp(20), a.dp(9)); addView(a.text("${i + 1}", 15f, F.GOLD), lp(a.dp(28), SOVIEL)); addView(a.text(x, 15.5f, zeilen = 1), lp(0, SOVIEL, 1f)); addView(a.text(dauerText(z * 1000L), 13f, F.MATT)) }) } }
        s.addView(a.text("Bleibt nur auf diesem Handy.", 13f, F.MATT).apply { setPadding(a.dp(20), a.dp(24), a.dp(20), 0) }) }
}

// ------------------------------------------------------------------ Einstellungen
class EinstellungenSeite(a: MainActivity) : Seite(a) {
    private val s = a.senkrecht().apply { setPadding(0, 0, 0, a.dp(32)) }; private val offen = HashSet<String>(); private val e get() = a.e; private var stand = ""
    override fun bauen(): View = a.senkrecht(kopfzeile(a, "Einstellungen", true)).apply { addView(ScrollView(a).apply { addView(s); isVerticalScrollBarEnabled = false }, lp(VOLL, 0, 1f)) }
    override fun gezeigt() { stand = ""; auffrischen() }
    override fun auffrischen() { val n = a.bib.laeuft.toString() + MUSIKQUELLEN.map { App.quellen.eingerichtet(it) } + a.updateDa?.versionName; if (n != stand) { stand = n; neu() } }
    private fun zeile(b: Int, t: String, i: String = "", an: Boolean = false, f: () -> Unit) = a.menueZeile(b, t, i, an, f)
    private fun teil(b: Int, t: String, i: String, inhalt: (LinearLayout) -> Unit) { val auf = t in offen; val innen = a.senkrecht().apply { setBackgroundColor(F.FLAECHE); if (auf) inhalt(this) else visibility = View.GONE }; var voll = auf
        s.addView(zeile(b, t, i, false) { if (innen.visibility == View.VISIBLE) { innen.visibility = View.GONE; offen -= t } else { if (!voll) { inhalt(innen); voll = true }; innen.visibility = View.VISIBLE; innen.alpha = 0f; innen.animate().alpha(1f).setDuration(150).start(); offen += t } }); s.addView(innen) }
    private fun wahl(t: String, info: String, werte: List<Pair<String, String>>, jetzt: String, f: (String) -> Unit) { val b = Blatt(a, t, info); for ((k, n) in werte) b.zeile(0, n, an = k == jetzt) { f(k); neu() }; b.zeigen() }
    private fun name(l: List<Pair<String, String>>, k: String) = l.firstOrNull { it.first == k }?.second ?: k

    private fun neu() { s.removeAllViews()
        teil(R.drawable.i_platte, "Musikquellen", "Bandcamp, Online-Drive, Heimserver") { x -> for (q in MUSIKQUELLEN) x.addView(zeile(quellenBild(q), q.text, a.bib.laeuft[q] ?: if (!App.quellen.eingerichtet(q)) "noch nicht eingerichtet" else if (q == Quelle.BANDCAMP) "angemeldet als ${e.bcName}" else "${albenText(a.bib.alben.values.count { it.quelle == q })}") { if (q == Quelle.LOKAL) { if (!a.bib.darf()) a.darfFragen() else App.quellen.abgleichen(q) { f -> a.sp.hinweis(f ?: "Handy durchsucht") } } else einrichten(a, q) }) }
        teil(R.drawable.i_blende, "Übergänge und Ton", "Überblenden, Lautstärke, Equalizer") { x -> x.addView(zeile(0, "Überblenden", "${e.blende.art.text}, ${e.blendSekunden} Sekunden") { uebergangBlatt(a) }); x.addView(zeile(0, "Equalizer", "Bass, Mitten, Höhen") { klangBlatt(a) })
            x.addView(schalter(a, "Lautstärke und Klang je Gerät merken", "Jeder Kopfhörer, jede Box und jede Anlage bekommt beim Verbinden wieder ihre letzte Einstellung", e.ausgangMerken) { e.ausgangMerken = it; a.sp.klangLaden() })
            x.addView(werbungSchalter(a))
            val laut = listOf("-18" to "Leise, viel Dynamik (−18)", "-14" to "Normal (−14)", "-11" to "Laut (−11)"); x.addView(zeile(0, "Ziel-Lautstärke", name(laut, "${e.zielLaut}")) { wahl("Ziel-Lautstärke", "Darauf gleicht Mukke alle Titel an.", laut, "${e.zielLaut}") { e.zielLaut = it.toInt(); a.sp.lautstaerkeNeu() } })
            x.addView(schalter(a, "Stelle in langen Sets merken", "Titel ab ${e.merkenAbMin} Minuten gehen beim nächsten Mal dort weiter. Nach 30 Tagen oder wenn du durch bist, vergisst Mukke die Stelle", e.stelleMerken) { e.stelleMerken = it })
            x.addView(schalter(a, "Songs nebenbei analysieren", "für Tempo, Tonart und kluge Übergänge; nur bei genug Akku" + App.analyse.offen().let { if (it > 0) ". Noch $it Titel" else ". Alles erledigt" }, e.allesAnalysieren) { e.allesAnalysieren = it; App.analyse.anstossen() })
            x.addView(zeile(0, "Was gerade läuft", Taetigkeit.oben?.zeile ?: "nichts") { laeuftGerade(a) })
            x.addView(zeile(0, "Jetzt analysieren …", App.analyse.gewuenscht.let { g -> if (g > 0) "$g Titel warten" + App.analyse.jetzt.let { j -> if (j.isEmpty()) "" else " · gerade: $j" } else "Favoriten, Playlists oder alles auf dem Handy" }) {
                val b = Blatt(a, "Analysieren", "Mukke bestimmt Tempo, Tonart, Lautstärke und wie ein Titel anfängt und endet. Was nicht auf dem Handy liegt, wird dafür ${if (e.analyseMobil) "im WLAN oder über mobile Daten" else "im WLAN"} geholt. Einzelne Alben und Playlists gehen auch über ihr Menü (gedrückt halten).")
                b.zeile(R.drawable.i_handy, "Alles, was auf dem Handy liegt", "sofort, auch bei wenig Akku") { App.im { val l = a.bib.sichtbar(emptySet()).filter { a.bib.istOffline(it) }; App.oben { anhoeren(a, l); neu() } } }
                b.zeile(R.drawable.i_herz_voll, "Favoriten und alle Playlists") { App.im { val l = a.bib.finden(a.bib.favoriten + a.bib.listen.flatMap { it.titel }).distinctBy { it.id }; App.oben { anhoeren(a, l); neu() } } }
                if (App.analyse.gewuenscht > 0) b.zeile(R.drawable.i_zu, "Warteliste leeren", "${App.analyse.gewuenscht} Titel") { App.analyse.wuenscheLeeren(); neu() }
                b.dazu(a.text("Die ganze Bandcamp-Sammlung auf einmal bietet Mukke nicht an: Dafür müsste jedes Album komplett heruntergeladen werden. Was du spielst, lernt Mukke ohnehin von allein kennen.", 13f, F.MATT).apply { setLineSpacing(0f, 1.2f) }).zeigen() })
            x.addView(schalter(a, "Auch über mobile Daten analysieren", "Was du analysieren lässt und nicht auf dem Handy liegt, wird auch ohne WLAN geholt. Kostet Datenvolumen: jeder Titel wird einmal ganz geladen", e.analyseMobil) { e.analyseMobil = it; if (it) App.analyse.anstossen() })
            val ton = listOf("" to "keine") + (0..11).flatMap { i -> val n = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")[i]; listOf("${n}m" to tonartText("${n}m"), n to tonartText(n)) }; x.addView(zeile(0, "Tonart meiner Handpan", if (e.handpan.isEmpty()) "Mukke findet dann Titel zum Mitspielen" else tonartText(e.handpan)) { wahl("Tonart meiner Handpan", "", ton, e.handpan) { e.handpan = it } }) }
        teil(R.drawable.i_laden, "Offline und Daten", "Download-Qualität, WLAN, Speicher") { x -> x.addView(zeile(0, "Download-Qualität", name(Bandcamp.FORMATE, e.bcFormat)) { wahl("Download-Qualität", "In dieser Qualität lädt Mukke deine Bandcamp-Käufe. MP3 320 klingt sehr gut und spart Platz. FLAC ist verlustfrei, braucht aber etwa dreimal so viel.", Bandcamp.FORMATE.filter { it.first != "aiff-lossless" }, e.bcFormat) { e.bcFormat = it } })
            x.addView(schalter(a, "Nur im WLAN herunterladen", "", e.nurWlan) { e.nurWlan = it; if (!it) App.lader.starten() }); x.addView(schalter(a, "Auch Streamen nur im WLAN", "", e.streamWlan) { e.streamWlan = it })
            if (UmzugHandy.offen) x.addView(zeile(0, "Umzug anhalten", "Was schon umgezogen ist, bleibt am neuen Ort") { UmzugHandy.anhalten() })
            for (f in Fach.entries) x.addView(zeile(0, "Ordner für ${f.titel}", Orte.lesbar(Orte.ort(f))) { ortBlatt(a, f) { neu() } })
            val g = listOf("0" to "ohne Grenze", "5" to "5 GB", "10" to "10 GB", "25" to "25 GB", "50" to "50 GB", "100" to "100 GB"); x.addView(zeile(0, "Speichergrenze für Downloads", name(g, "${e.limitGb}")) { wahl("Speichergrenze", "Ist sie erreicht, lädt Mukke nichts Neues. Gelöscht wird nie von allein.", g, "${e.limitGb}") { e.limitGb = it.toInt(); App.lader.starten() } })
            val p = listOf("500" to "500 MB", "1500" to "1,5 GB", "4000" to "4 GB", "10000" to "10 GB"); x.addView(zeile(0, "Zwischenspeicher fürs Streamen", name(p, "${e.pufferMb}") + ", belegt ${Puffer.groesse() / 1_000_000} MB") { val b = Blatt(a, "Zwischenspeicher", "Gestreamte Titel bleiben hier liegen, bis Platz gebraucht wird."); for ((k, n) in p) b.zeile(0, n, an = k == "${e.pufferMb}") { e.pufferMb = k.toInt(); App.im { Puffer.aufraeumen() }; neu() }; b.zeile(R.drawable.i_eimer, "Jetzt leeren") { Puffer.leeren(); neu() }; b.zeigen() })
            val k = listOf("0" to "Original", "320" to "MP3 320", "192" to "MP3 192", "128" to "MP3 128"); x.addView(zeile(0, "Heimserver unterwegs", name(k, "${e.serverKbit}")) { wahl("Heimserver unterwegs", "Qualität über mobile Daten; im WLAN immer das Original.", k, "${e.serverKbit}") { e.serverKbit = it.toInt() } })
            x.addView(schalter(a, "Alle Bandcamp-Titel nach und nach einlesen", "damit die Suche auch einzelne Titel findet; nur im WLAN" + a.bib.alben.values.count { it.quelle == Quelle.BANDCAMP && !it.titelDa }.let { if (it > 0) ". Noch $it Alben" else "" }, e.bcIndex) { e.bcIndex = it; if (it) App.quellen.indexAnstossen() })
            x.addView(schalter(a, "Neue Podcast-Folgen von allein laden", "nur im WLAN; Gehörtes verschwindet wieder vom Handy. Was du selbst lädst, bleibt", e.podLaden) { e.podLaden = it; HolAuftrag.planen(a); if (it) App.podcasts.auffrischen() })
            val pz = listOf("1" to "die neueste", "2" to "die 2 neuesten", "3" to "die 3 neuesten", "5" to "die 5 neuesten"); x.addView(zeile(0, "Wie viele Folgen je Podcast", name(pz, "${e.podLadenZahl}")) { wahl("Folgen je Podcast", "So viele ungehörte Folgen hält Mukke auf dem Handy bereit.", pz, "${e.podLadenZahl}") { e.podLadenZahl = it.toInt(); App.podcasts.auffrischen() } })
            x.addView(schalter(a, "Neues auf Bandcamp zeigen", "sieht bei den Künstlern deiner Sammlung nach neuen Veröffentlichungen; nur im WLAN", e.bcNeues) { e.bcNeues = it; if (it) App.quellen.neuesSuchen() })
            x.addView(schalter(a, "Songtexte im Netz suchen", "bei lrclib.net; dorthin gehen nur Künstler, Titel und Länge", e.textNetz) { e.textNetz = it }) }
        teil(R.drawable.i_handy, "Sperrbildschirm", "Große Tasten und Gesten") { x ->
            x.addView(schalter(a, "Große Tasten auf dem Sperrbildschirm", "Play, Titel vor und zurück und Favorit, solange Musik läuft. Das Handy bleibt gesperrt", e.sperrbild) { an -> e.sperrbild = an; if (an) sperrErlauben(a) })
            if (!Sperre.darf(a)) x.addView(zeile(0, "Erlaubnis fehlt noch", "ohne sie erscheinen die Tasten nicht – hier tippen") { sperrErlauben(a) })
            x.addView(zeile(0, "Ansehen", "zeigt die Tasten, ohne das Handy zu sperren") { if (a.sp.titel == null) a.sp.hinweis("Spiel zuerst etwas ab") else a.startActivity(android.content.Intent(a, SperrActivity::class.java).putExtra("probe", true)) })
            x.addView(schalter(a, "Cover als Hintergrund", "statt deines Hintergrundbilds. Titel ohne Cover zeigen es weiterhin", e.sperrCover) { e.sperrCover = it })
            x.addView(schalter(a, "Einmal tippen genügt", "Beim Sperren bleibt der Bildschirm schwarz an, ein Tipp zeigt die Tasten. Braucht etwas mehr Akku. Nochmal die Einschalttaste drücken schaltet ihn ganz aus", e.sperrSchwarz) { an -> e.sperrSchwarz = an; if (an) { if (!e.sperrbild) { e.sperrbild = true; neu() }; sperrErlauben(a) } })
            x.addView(a.text("Gesten auf der Fläche: zwei Finger nach unten = Play / Pause, > zeichnen = nächster Titel, < zeichnen = voriger Titel, ein Finger nach oben = entsperren, am rechten Rand auf und ab = Lautstärke. In der Hosentasche nimmt Mukke keine Berührung an.", 13f, F.MATT).apply { setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(16)); setLineSpacing(0f, 1.2f) }) }
        teil(R.drawable.i_stift, "Bedienung", "Gesten und Widget-Taste belegen") { x -> val g = listOf("favorit" to "Favorit", "pause" to "Play / Pause", "text" to "Songtext", "album" to "Album öffnen", "liste" to "Zu Playlist hinzufügen", "schlange" to "Warteschlange", "menue" to "Menü", "nichts" to "nichts")
            x.addView(zeile(0, "Cover doppelt tippen", name(g, e.tippDoppelt)) { wahl("Cover doppelt tippen", "", g, e.tippDoppelt) { e.tippDoppelt = it } }); x.addView(zeile(0, "Cover gedrückt halten", name(g, e.tippLang)) { wahl("Cover gedrückt halten", "", g, e.tippLang) { e.tippLang = it } }); x.addView(zeile(0, "Eigene Taste im Widget", name(Widgets.TASTEN, e.widgetTaste)) { wahl("Eigene Taste im Widget", "Die Taste links neben „Zurück“.", Widgets.TASTEN, e.widgetTaste) { e.widgetTaste = it; Widgets.zeichnen(a, true) } })
            x.addView(schalter(a, "Eigener Player in der Handy-Leiste", "größere Tasten in Schwarz-Gold. Aus: der Player von Android, dort lässt sich der Balken ziehen", e.leisteEigen) { e.leisteEigen = it; a.sp.melden() })
            x.addView(zeile(0, "Startseite ordnen", "Reihen verschieben oder ausblenden") { a.auf(StartOrdnenSeite(a)) })
            x.addView(zeile(0, "Ausgeblendete Alben", if (a.bib.weg.isEmpty()) "im Menü eines Albums: „Album ausblenden“" else albenText(a.bib.ausgeblendet().size)) { a.auf(PlattenSeite(a, "Ausgeblendete Alben", "Im Menü eines Albums steht „Album ausblenden“. Zurück holst du es hier: gedrückt halten.", "") { a.bib.ausgeblendet() }) })
            x.addView(zeile(0, "Durchsichtigkeit der Widgets", "Fläche und Rahmen einzeln") { widgetBlatt(a) })
            x.addView(zeile(0, "Widget auf den Startbildschirm legen") { widgetLegen(a) })
            x.addView(a.text("Wischen auf dem Cover oder der unteren Leiste wechselt den Titel. Regler: doppelt tippen = Grundwert. Quellen auf „Start“ gedrückt halten = neu abgleichen. In „Musik“ eine Quelle gedrückt halten = nur diese.", 13f, F.MATT).apply { setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(16)); setLineSpacing(0f, 1.2f) }) }
        teil(R.drawable.i_teilen, "Sichern und Teilen", "Playlists, Favoriten, Hörzeit") { x -> x.addView(zeile(0, "Geräte abgleichen", if (Geraete.an) "läuft" + (Geraete.andere.let { if (it.isEmpty()) "" else ", gleich mit " + it.joinToString(", ") }) else "Herzen und Playlists auf Handy und PC gleich halten") { geraeteBlatt(a) }); x.addView(zeile(0, "Sicherung speichern", "Playlists, Favoriten, Podcasts und Einstellungen als Datei, ohne Passwörter") { a.dateiAnlegen("Mukke-Sicherung.json", "application/json") { u -> App.im { val ok = schreiben(a, u) { Sicherung.schreiben() }; App.oben { a.sp.hinweis(if (ok) "Gesichert" else NICHT_GESICHERT) } } } }); x.addView(zeile(0, "Sicherung einspielen") { a.dateiWaehlen { u -> App.im { val r = try { Sicherung.lesen(textDatei(a, u, 64_000_000)) } catch (x: QuellFehler) { x.message ?: "" } catch (_: Exception) { "Das ist keine Mukke-Sicherung" }; App.oben { a.sp.hinweis(r); neu() } } } })
            x.addView(zeile(0, "Hörzeit löschen") { a.frage("Hörzeit löschen?", "Zuletzt gehört, Oft gehört und die Statistik fangen von vorn an.", "Löschen") { App.im { Geraete.verlaufGeloescht(); App.db.gehoertLoeschen(); a.bib.melden() } } }) }
        teil(R.drawable.i_neu, "Update", "Version ${Updater.name(a)}" + (a.updateDa?.let { " · ${it.versionName} ist da" } ?: "")) { x -> x.addView(zeile(0, "Nach Update suchen") { a.sp.hinweis("Sucht …"); App.im { val r = try { Updater.check(a) } catch (z: Exception) { App.oben { a.sp.hinweis(z.message ?: "GitHub nicht erreichbar") }; return@im }; App.oben { a.updateDa = r; if (r == null) a.sp.hinweis("Du hast die neueste Fassung") else updateBlatt(a, r) } } }); x.addView(schalter(a, "Selbst nach Updates sehen", "beim Öffnen der App", e.updateAuto) { e.updateAuto = it }) }
    }
}
/** Die Anzeige läuft über eine Benachrichtigung. Hat Android das abgeschaltet, gleich zur richtigen Stelle führen. */
fun sperrErlauben(a: MainActivity) { if (Sperre.darf(a)) return
    a.frage("Noch eine Erlaubnis", "Damit die Tasten auf dem Sperrbildschirm erscheinen, muss Mukke Benachrichtigungen im Vollbild zeigen dürfen.", "Öffnen") { try {
        val m = a.getSystemService(android.app.NotificationManager::class.java)
        a.startActivity(if (!m.areNotificationsEnabled()) android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, a.packageName) else android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${a.packageName}"))) } catch (_: Exception) { a.sp.hinweis("Bitte in den Android-Einstellungen bei Mukke Benachrichtigungen erlauben") } } }
/** Fläche und Rahmen der Widgets einzeln durchsichtig machen; wirkt sofort auf dem Startbildschirm. */
fun widgetBlatt(a: MainActivity) { val e = a.e; val b = Blatt(a, "Durchsichtigkeit der Widgets", "Gilt für alle drei Größen und ist sofort auf dem Startbildschirm zu sehen.")
    for ((n, wert, grund) in listOf(Triple("Fläche", e.widgetGrund, 95), Triple("Rahmen", e.widgetRand, 25))) { val t = a.text("", 14f, F.GOLD); b.dazu(a.waagrecht().apply { addView(a.text(n, 15f), lp(0, SOVIEL, 1f)); addView(t) })
        b.dazu(Regler(a, 0, 100, 100 - wert, 100 - grund, { t.text = if (it == 0) "deckend" else if (it == 100) "unsichtbar" else "$it % durchsichtig" }) { if (n == "Rahmen") e.widgetRand = 100 - it else e.widgetGrund = 100 - it; Widgets.zeichnen(a) }.apply { was = n }) }
    b.zeigen() }
fun widgetLegen(a: MainActivity) { val m = android.appwidget.AppWidgetManager.getInstance(a); val b = Blatt(a, "Widget wählen", if (m.isRequestPinAppWidgetSupported) "" else "Auf dem Startbildschirm lange drücken, dann „Widgets“ und „Mukke“."); if (m.isRequestPinAppWidgetSupported) for ((k, n, i) in listOf(Triple(WidgetLeiste::class.java, "Leiste", "Cover, Favorit, Zurück, Play, Weiter"), Triple(WidgetGross::class.java, "Groß", "dazu vier Schnellstart-Knöpfe"), Triple(WidgetMini::class.java, "Mini", "nur Play und Weiter"))) b.zeile(R.drawable.i_start, n, i) { m.requestPinAppWidget(android.content.ComponentName(a, k), null, null) }; b.zeigen() }

fun updateBlatt(a: MainActivity, u: UpdateInfo) { val b = Blatt(a, "Version ${u.versionName}", u.notes); val t = a.text("", 14f, F.MATT); val feld = a.senkrecht(); lateinit var k: View
    k = a.knopf("Laden", true, R.drawable.i_laden) { k.isEnabled = false; k.alpha = 0.4f; t.text = "Lädt …"; App.im { try { val f = Updater.download(a, u) { p -> App.oben { t.text = "Lädt … $p %" } }; Updater.prepare(a, f); App.oben { k.visibility = View.GONE; t.text = "Die neue Fassung liegt in „Downloads“. Tippe dort auf „Mukke.apk“ – Android installiert sie, alles bleibt erhalten."; feld.addView(a.knopf("Downloads öffnen", true) { b.zu(); Updater.openDownloads(a) }, lp(VOLL, SOVIEL, o = a.dp(12))) } } catch (e: Exception) { App.oben { k.isEnabled = true; k.alpha = 1f; t.text = e.message ?: "Ging nicht" } } } }
    b.dazu(k).dazu(t).dazu(feld).zeigen() }

/** Eine Quelle einrichten oder verwalten. */
fun einrichten(a: MainActivity, q: Quelle) { val e = a.e
    fun abgleich() { a.sp.hinweis("${q.text} wird abgeglichen"); App.quellen.abgleichen(q) { f -> a.sp.hinweis(f ?: "${q.text}: ${albenText(a.bib.alben.values.count { it.quelle == q })}") } }
    fun los(b: Blatt, t: TextView, pruefen: () -> Unit) { if (t.text == "Prüft …") return; t.setTextColor(F.MATT); t.text = "Prüft …"; App.im { val f = try { pruefen(); null } catch (x: Exception) { x.message ?: "Ging nicht" }; App.oben { if (f == null) { b.zu(); abgleich() } else { t.setTextColor(F.WARN); t.text = f } } } }
    when (q) {
        Quelle.LOKAL -> a.darfFragen()
        Quelle.PODCAST -> a.auf(PodcastsSeite(a))
        Quelle.BUCH -> a.auf(HoerbuchSeite(a))
        Quelle.BANDCAMP -> if (e.bcFan.isEmpty()) { val b = Blatt(a, "Bandcamp", "Du meldest dich auf der echten Bandcamp-Seite an, Mukke sieht dein Passwort nicht. Danach sind deine Käufe und Playlists da."); b.dazu(a.knopf("Bei Bandcamp anmelden", true) { b.zu(); a.anmelden() }).zeigen() }
            else Blatt(a, "Bandcamp", "Angemeldet als ${e.bcName}").zeile(R.drawable.i_neu, "Jetzt abgleichen", "neue Käufe und Playlists holen") { abgleich() }.zeile(R.drawable.i_person, "Neu anmelden", "falls Bandcamp dich abgemeldet hat") { a.anmelden() }.zeile(R.drawable.i_zu, "Abmelden", "Downloads bleiben auf dem Handy") { a.frage("Bei Bandcamp abmelden?", "Sammlung und Playlists von Bandcamp verschwinden aus der App. Heruntergeladenes bleibt.", "Abmelden") { App.bcWeb.abmelden(); e.bcFan = ""; e.bcName = ""; App.im { a.bib.leeren(q, "bandcamp:") } } }.zeigen()
        Quelle.SERVER -> { val b = Blatt(a, "Heimserver", "Für Navidrome und andere Server mit Subsonic-Schnittstelle. Zu Hause reicht die Adresse im Heimnetz, unterwegs geht es z. B. über Tailscale."); val ad = a.feld(e.serverAdresse, "Adresse, z. B. 192.168.0.42:4533", InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_CLASS_TEXT); val n = a.feld(e.serverName, "Benutzername"); val w = a.feld(e.serverWort, "Passwort", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); val t = a.text("", 14f)
            b.dazu(ad).dazu(n).dazu(w).dazu(t).dazu(a.knopf("Verbinden", true) { val x = Subsonic(ad.text.toString(), n.text.toString().trim(), w.text.toString()); los(b, t) { x.pruefen(); e.serverAdresse = x.basis; e.serverName = n.text.toString().trim(); e.serverWort = w.text.toString() } }); if (App.quellen.eingerichtet(q)) b.zeile(R.drawable.i_zu, "Verbindung entfernen") { trennenFragen(a, "Heimserver") { e.serverAdresse = ""; e.serverWort = ""; App.im { a.bib.leeren(q, "srv:") } } }; b.zeigen() }
        Quelle.DRIVE -> { val b = Blatt(a, "Online-Drive"); b.zeile(R.drawable.i_wolke, "OneDrive", if (App.quellen.odAktiv) "verbunden, Ordner „${e.odOrdner}“" else "Microsoft-Konto", App.quellen.odAktiv) { oneDriveBlatt(a) }.zeile(R.drawable.i_wolke, "Anderes Laufwerk (WebDAV)", if (e.davAdresse.isNotEmpty()) e.davAdresse else "Nextcloud, Koofr, HiDrive, MagentaCLOUD, NAS …", e.davAdresse.isNotEmpty()) { davBlatt(a) }; if (App.quellen.eingerichtet(q)) b.zeile(R.drawable.i_neu, "Jetzt abgleichen") { abgleich() }; b.zeigen() }
    } }
private fun trennenFragen(a: MainActivity, was: String, dann: () -> Unit) = a.frage("$was trennen?", "Die Musik von dort verschwindet aus der App, und du müsstest dich neu anmelden. Heruntergeladenes bleibt.", "Trennen", dann)
private const val NICHT_GESICHERT = "Sichern ging nicht. Ist der Speicher voll?"
private fun schreiben(a: MainActivity, u: Uri, text: () -> String): Boolean = try { val b = text().toByteArray(); a.contentResolver.openOutputStream(u, "wt")!!.use { it.write(b) }; true } catch (e: Throwable) { android.util.Log.w("Mukke", "Sichern", e); false }
/** Eine vom Nutzer gewählte Textdatei. Wer versehentlich ein Video antippt, bekommt eine Meldung statt eines Absturzes. */
private fun textDatei(a: MainActivity, u: Uri, hoechstens: Int = 8_000_000): String { val s = a.contentResolver.openInputStream(u) ?: throw QuellFehler("Die Datei lässt sich nicht öffnen"); return s.use { x -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(65536); while (true) { val n = x.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > hoechstens) throw QuellFehler("Diese Datei ist zu groß dafür – das ist wohl die falsche") }; o.toString("UTF-8") } }
private fun davBlatt(a: MainActivity) { val e = a.e; val b = Blatt(a, "WebDAV-Laufwerk", "Die Adresse steht in den Einstellungen deines Anbieters. Häng gleich den Musik-Ordner an, z. B. …/dav/Musik."); val ad = a.feld(e.davAdresse, "https://…", InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_CLASS_TEXT); val n = a.feld(e.davName, "Benutzername"); val w = a.feld(e.davWort, "Passwort oder App-Passwort", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); val t = a.text("", 14f)
    b.dazu(ad).dazu(n).dazu(w).dazu(t).dazu(a.knopf("Verbinden", true) { if (t.text == "Prüft …") return@knopf; t.setTextColor(F.MATT); t.text = "Prüft …"; val x = ad.text.toString().trim(); App.im { val f = try { WebDav(x, n.text.toString().trim(), w.text.toString()).pruefen(); null } catch (z: Exception) { z.message ?: "Ging nicht" }; App.oben { if (f != null) { t.setTextColor(F.WARN); t.text = f } else { e.davAdresse = x; e.davName = n.text.toString().trim(); e.davWort = w.text.toString(); b.zu(); App.quellen.abgleichen(Quelle.DRIVE) { g -> a.sp.hinweis(g ?: "Laufwerk ist da") } } } } })
    if (e.davAdresse.isNotEmpty()) b.zeile(R.drawable.i_zu, "Verbindung entfernen") { trennenFragen(a, "WebDAV-Laufwerk") { e.davAdresse = ""; e.davWort = ""; if (App.quellen.odAktiv) App.quellen.abgleichen(Quelle.DRIVE) else App.im { a.bib.leeren(Quelle.DRIVE, "drive:") } } }; b.zeigen() }
private fun oneDriveBlatt(a: MainActivity) { val e = a.e; val b = Blatt(a, "OneDrive", "Microsoft verlangt für eigene Apps einmalig eine kostenlose App-Kennung. Wie du sie bekommst, steht in der Anleitung auf GitHub. Danach meldest du dich mit einem Code bei Microsoft an."); val k = a.feld(e.odKennung, "App-Kennung (Client-ID)"); val o = a.feld(e.odOrdner, "Musik-Ordner, z. B. Musik"); val t = a.text("", 15f, F.HELL).apply { setLineSpacing(0f, 1.25f); setTextIsSelectable(true) }
    b.zeile(R.drawable.i_teilen, "Anleitung öffnen", bleibt = true) { a.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://github.com/gansklebrig/mukke/blob/main/ANLEITUNG.md#onedrive"))) }
    b.dazu(k).dazu(o).dazu(t).dazu(a.knopf(if (App.quellen.odAktiv) "Neu verbinden" else "Verbinden", true) { t.text = "Fragt Microsoft …"; val kn = k.text.toString().trim(); e.odOrdner = o.text.toString().trim()
        App.lang { try { val x = OneDrive(kn); val c = x.anmeldenBeginnen(); App.oben { t.text = "Dein Code: ${c.nutzerCode}\nGib ihn auf der Microsoft-Seite ein, die sich gleich öffnet. Der Code ist kopiert."; a.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Code", c.nutzerCode)); App.haupt.postDelayed({ try { a.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(c.seite))) } catch (_: Exception) { } }, 1800) }
            val bis = System.currentTimeMillis() + 14 * 60_000; while (System.currentTimeMillis() < bis) { Thread.sleep(c.pauseS * 1000L); val s = try { x.anmeldenFragen(c) } catch (n: QuellFehler) { if (n.message == "Kein Internet") null else throw n }; if (s != null) { e.odKennung = kn; App.quellen.odAngemeldet(s); App.oben { b.zu(); a.sp.hinweis("OneDrive ist verbunden") }; App.quellen.abgleichen(Quelle.DRIVE) { g -> a.sp.hinweis(g ?: "OneDrive: ${albenText(a.bib.alben.values.count { it.quelle == Quelle.DRIVE })}") }; return@lang } } } catch (x: Exception) { App.oben { t.text = x.message ?: "Ging nicht" } } } })
    if (App.quellen.odAktiv) b.zeile(R.drawable.i_zu, "Verbindung entfernen") { trennenFragen(a, "OneDrive") { e.odErneuern = ""; if (e.davAdresse.isNotEmpty()) App.quellen.abgleichen(Quelle.DRIVE) else App.im { a.bib.leeren(Quelle.DRIVE, "drive:") } } }; b.zeigen() }

/** Playlists, Favoriten, Podcasts und Einstellungen als Datei. Titel stehen mit Künstler und Name drin, damit sie auch auf einem neuen Handy gefunden werden. */
object Sicherung {
    private fun t(l: List<Titel>) = JSONArray().apply { l.forEach { put(JSONObject().put("id", it.id).put("k", it.kuenstler).put("n", it.name).put("s", it.dauerMs / 1000)) } }
    // ohne Einrückung: ein Hörverlauf von mehreren Jahren wird sonst riesig
    fun schreiben(): String { val b = App.bib; val j = JSONObject().put("mukke", 1).put("favoriten", t(b.finden(b.favoriten))); val l = JSONArray(); for (p in b.listen.filter { it.herkunft == "eigen" }) l.put(JSONObject().put("name", p.name).put("titel", t(b.finden(p.titel)))); j.put("listen", l); j.put("alben", JSONArray(b.herzAlben)); j.put("podcasts", JSONArray(App.podcasts.abos.map { it.adresse })); j.put("buecher", JSONArray(App.podcasts.regal.map { it.adresse.substringAfterLast('/') })); j.put("verlauf", JSONArray(App.db.verlauf().map { g -> JSONArray(listOf(g.zeit, g.sek, g.id, g.name, g.kuenstler, g.album)) })); val e = JSONObject(); for ((k, v) in App.einst.p.all) if (Sicherungsregeln.darf(k)) e.put(k, v); return j.put("einstellungen", e).toString() }
    private fun objekte(x: JSONArray?) = (0 until (x?.length() ?: 0)).mapNotNull { x!!.optJSONObject(it) }
    private fun texte(x: JSONArray?) = (0 until (x?.length() ?: 0)).map { x!!.optString(it) }.filter { it.isNotEmpty() }
    /** Fehlt etwas oder ist ein Eintrag kaputt, kommt der Rest trotzdem zurück. */
    fun lesen(s: String): String { val j = JSONObject(s); require(j.has("mukke")); val b = App.bib; b.laden(); val l = b.sichtbar(emptySet(), true); val nach = l.associateBy { it.schluessel }; val name = l.groupBy { normTitel(it.name) }
        fun finde(k: String, n: String, sek: Int) = M3u.finden(M3u.Eintrag("", k, n, sek), nach, name)?.id
        // Bandcamp, Server und Podcasts dürfen noch fehlen: Auf einem neuen Handy kommen sie erst mit dem Abgleich dazu
        fun ids(x: JSONArray?) = objekte(x).mapNotNull { o -> val id = o.optString("id"); val fest = Sicherungsregeln.bleibtGleich(id); val da = b.titel[id]; if (da != null && (fest || da.name == o.optString("n"))) id else finde(o.optString("k"), o.optString("n"), o.optInt("s")) ?: id.takeIf { fest } }
        var n = 0; val schon = b.listen.filter { it.herkunft == "eigen" }.mapTo(HashSet()) { it.name }; for (o in objekte(j.optJSONArray("listen"))) if (schon.add(o.optString("name"))) { App.db.listeNeu(o.optString("name"), "eigen", ids(o.optJSONArray("titel"))); n++ }
        ids(j.optJSONArray("favoriten")).reversed().forEach { App.db.favorit(it, true) }; texte(j.optJSONArray("alben")).reversed().forEach { App.db.herzAlbum(it, true) }; b.favoritenNeu(); b.listenNeuLesen()
        val pods = texte(j.optJSONArray("podcasts")).mapNotNull { Rss.alsAdresse(it) }; val buecher = texte(j.optJSONArray("buecher")); if (pods.isNotEmpty() || buecher.isNotEmpty()) App.lang { var weg = 0
            for (u in pods) if (!App.podcasts.abonniert(Rss.kennung(u))) try { App.podcasts.abonnieren(App.podcasts.holen(u)) } catch (_: Exception) { weg++ }
            for (k in buecher) try { if (App.podcasts.regal.none { it.id == Buecher.kennung(k) }) App.podcasts.insRegal(App.podcasts.buchHolen(k)) } catch (_: Exception) { weg++ }
            if (weg > 0) App.oben { App.spieler.hinweis(if (weg == 1) "Ein Podcast oder Hörbuch ließ sich nicht holen" else "$weg Podcasts oder Hörbücher ließen sich nicht holen") } }
        val v = j.optJSONArray("verlauf"); App.db.verlaufDazu(Sicherungsregeln.verlauf((0 until (v?.length() ?: 0)).mapNotNull { i -> v!!.optJSONArray(i)?.takeIf { it.length() == 6 }?.let { Gehoert(it.optLong(0), it.optString(2), it.optInt(1), it.optString(3), it.optString(4), it.optString(5)) } }, { b.titel[it]?.name }, { finde(it.kuenstler, it.name, 0) }, System.currentTimeMillis() / 1000)); b.melden()
        val e = j.optJSONObject("einstellungen"); var passwort = false; if (e != null) { val arten = Einstellungen::class.java.methods.associate { it.name to it.returnType }; val gut = LinkedHashMap<String, Any>()
            for (k in e.keys()) if (k != "ansicht") Sicherungsregeln.annehmen(k, e.opt(k), arten["get" + k.replaceFirstChar { it.uppercase() }])?.let { gut[k] = it }
            val p = App.einst.p.edit(); for (k in Sicherungsregeln.vergessen(gut) { App.einst.p.all[it] as? String ?: "" }) { if (App.einst.p.contains(k)) passwort = true; p.remove(k) }
            for ((k, x) in gut) when (x) { is Boolean -> p.putBoolean(k, x); is Int -> p.putInt(k, x); is String -> p.putString(k, x) }; p.apply() }
        App.echo("Sicherung eingespielt $n"); return "Eingespielt: $n Playlists und die Favoriten" + if (passwort) ". Dein Server ist ein anderer – bitte das Passwort neu eingeben" else "" }
}

/** Erkanntes Tempo berichtigen: Meist liegt es genau um die Hälfte, das Doppelte oder ein Drittel daneben. */
/** Im Takt tippen: nach vier Schlägen steht das Tempo da, nach zwei Sekunden Pause beginnt es neu. */
@android.annotation.SuppressLint("ClickableViewAccessibility") fun klopfBlatt(a: MainActivity) { val k = Klopfer(); val b = Blatt(a, "BPM tippen", "Im Takt auf die Fläche tippen. Nach 2 Sekunden Pause beginnt es neu.")
    val f = a.text("Tippen", 44f, F.HELL).apply { gravity = android.view.Gravity.CENTER; background = flaeche(F.FLAECHE2, a.dp(18).toFloat()); contentDescription = "Tempo tippen"; isClickable = true
        setOnTouchListener { _, e -> if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) { k.schlag(e.eventTime); text = if (k.bpm > 0) "${Math.round(k.bpm)}" else "●".repeat(k.schlaege.coerceIn(1, 4)); performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }; true } }
    b.inhalt.addView(f, lp(VOLL, a.dp(180)).apply { setMargins(a.dp(20), a.dp(8), a.dp(20), a.dp(20)) }); b.zeigen() }
fun tempoBlatt(a: MainActivity, t: Titel) { val x = a.bib.angaben(t.id) ?: return; if (x.bpm <= 0) return; val b = Blatt(a, "Tempo", "${t.name}: erkannt sind ${Math.round(x.bpm)} BPM. Was stimmt?")
    for ((n, f) in tempoAuswahl(x)) b.zeile(R.drawable.i_uhr, "${Math.round(x.bpm * f)} BPM", n) { a.bib.angabenSetzen(t.id, tempoMal(x, f)); a.sp.angabenDa(t); a.sp.melden(); a.sp.hinweis("„${t.name}“: ${Math.round(x.bpm * f)} BPM") { a.bib.angabenSetzen(t.id, x); a.sp.angabenDa(t); a.sp.melden() } }
    b.zeigen() }
