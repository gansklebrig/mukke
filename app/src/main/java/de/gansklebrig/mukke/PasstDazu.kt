package de.gansklebrig.mukke

import android.annotation.SuppressLint
import android.database.DataSetObserver
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** Hält [Aehnlich] für die ganze App bereit. Alles hier läuft im Hintergrund. */
object Passend {
    private var da: Aehnlich? = null; private var titel: Any? = null; private var marken: Any? = null; private var zeit = 0L
    @Synchronized fun werk(): Aehnlich { val b = App.bib; val j = android.os.SystemClock.elapsedRealtime(); b.laden()
        // neu, sobald sich die Sammlung ändert, sonst alle zehn Minuten: inzwischen ist mehr gehört und angehört
        da?.let { if (titel === b.titel && marken === b.marken && j - zeit < 600_000) return it }
        titel = b.titel; marken = b.marken; zeit = j; val m = b.marken; val alben = b.alben
        // dieselbe Platte aus mehreren Quellen teilt sich ihre Schlagworte
        val je = HashMap<String, List<String>>(); for (p in b.platten) { val w = p.alle.flatMap { m[it.id] ?: emptyList() } + p.alle.map { it.genre }.filter { it.isNotEmpty() }; if (w.isNotEmpty()) for (x in p.alle) je[x.id] = w }
        fun haus(t: Titel) = alben[t.albumId]?.seite?.takeIf { it.startsWith("https://") }?.substring(8)?.substringBefore('/')?.takeIf { it.endsWith(".bandcamp.com") } ?: ""
        val l = b.sichtbar(emptySet()); val w = Aehnlich(l, { je[it.albumId] ?: m[it.albumId] ?: emptyList() }, { b.angaben(it) }, ::haus, App.db.verlauf(), b.stile().let { b.genres?.je }.let { g -> { id: String -> g?.get(id) ?: emptySet() } })
        App.echo("Passend ${l.size} Titel eingelesen in ${android.os.SystemClock.elapsedRealtime() - j} ms"); da = w; return w }
    fun zu(vorlage: List<Titel>, n: Int, ohne: Set<String>, liste: Long?) = werk().passend(vorlage, n, ohne, listen(liste), App.bib.favoriten.toHashSet())
    /** Spontane Liste rund um ein Lied: es selbst vorn, dahinter bis zu [n] ähnliche in guter Reihenfolge. Läuft gerade ein Schlaf-Mix, kommt nur Ruhiges. */
    fun rundUm(t: Titel, n: Int = 30): List<Titel> { val taugt = { x: Titel -> x.dauerMs !in 1..39_999 && (!App.einst.nacht || App.bib.angaben(x.id)?.let { Stile.ruhig(it) } == true) }; return werk().rundUm(t, n, listen(null), App.bib.favoriten.toHashSet(), taugt) }
    /** Was Mukke selbst zusammengestellt hat, ist kein Hinweis auf den Geschmack – sonst bestätigt es sich nur selbst. */
    private fun listen(ohne: Long?) = App.bib.listen.filter { it.id != ohne && !it.name.startsWith(RUND) }
    fun strecke(vorlage: List<Titel>, start: List<Titel>, minuten: Int, nach: Titel? = null, liste: Long? = null): Pair<List<Titel>, Long> { val w = werk(); val l = w.strecke(vorlage, start, minuten * 60_000L, nach, listen(liste), App.bib.favoriten.toHashSet(), java.util.Random()); return Pair(l, l.sumOf { w.dauer(it) }) }
}

/** „30 ähnliche Lieder“: sucht und spielt sofort. Läuft das Lied schon, geht es ohne Unterbrechung weiter. */
fun aehnlicheSpielen(a: MainActivity, t: Titel) { a.sp.hinweis("Sucht Ähnliches zu „${t.name}“ …"); App.im { val l = try { Passend.rundUm(t) } catch (e: Exception) { android.util.Log.w("Mukke", "Passend", e); listOf(t) }; App.oben {
    App.echo("Ähnlich zu ${t.name}: ${l.size - 1} Titel: ${l.drop(1).joinToString(" | ") { it.name }}")
    if (l.size < 2) a.sp.hinweis("Dazu findet Mukke noch nichts Passendes. Je mehr Titel analysiert sind, desto besser klappt es") else if (a.sp.titel?.id == t.id) a.sp.danach(l.drop(1)) else { a.sp.spiele(l); a.sp.hinweis("${l.size - 1} ähnliche Lieder zu „${t.name}“") } } } }

private const val RUND = "Rund um "
private val LAENGEN = listOf(30 to "30 Min", 60 to "1 Std", 120 to "2 Std")
private fun titelText(n: Int, ms: Long) = "$n Titel · ${dauerText(ms)}"

/** Rund um einen Titel oder ein Album: spielt sofort oder wird eine Playlist. [vorlage] = der Titel oder alle Titel des Albums. */
fun stundeBlatt(a: MainActivity, name: String, vorlage: List<Titel>) {
    val start = vorlage.filter { !it.wort }.take(2); if (start.isEmpty()) return
    val b = Blatt(a, "Rund um „$name“", if (vorlage.size == 1) "Beginnt mit diesem Lied, danach kommt Passendes aus deiner Sammlung." else "Beginnt mit zwei Titeln des Albums, danach kommt Passendes aus deiner Sammlung.")
    var minuten = 60; var fertig: List<Titel>? = null; var dann: ((List<Titel>) -> Unit)? = null; val info = a.text("Sucht …", 14f, F.MATT).apply { minLines = 2; setLineSpacing(0f, 1.2f) }
    fun rechnen() { fertig = null; val m = minuten; App.im { val (l, ms) = try { Passend.strecke(vorlage, start, m) } catch (e: Exception) { android.util.Log.w("Mukke", "Passend", e); Pair(start, 0L) }; App.oben { if (m != minuten || !b.d.isShowing) return@oben; fertig = l
        App.echo("Rund um $name $m min: ${l.size} Titel, ${ms / 1000} s: ${l.joinToString(" | ") { it.name }}")
        info.text = if (l.size <= start.size) "Dazu findet Mukke noch nichts Passendes. Je mehr Titel analysiert sind, desto besser klappt es." else titelText(l.size, ms) + (if (ms < m * 50_000L) ". Mehr Passendes gibt deine Sammlung noch nicht her." else "")
        dann?.let { f -> dann = null; f(l) } } } }
    val chips = ArrayList<TextView>()
    b.dazu(a.waagrecht().apply { for ((m, s) in LAENGEN) addView(a.chip(s, m == minuten) { if (m != minuten) { minuten = m; chips.forEachIndexed { i, c -> c.chipAn(LAENGEN[i].first == m) }; dann = null; rechnen() } }.also { chips += it }, lp(0, SOVIEL, 1f, r = a.dp(8))) }).dazu(info)
    // wer schneller tippt, als gerechnet wird, muss nicht nochmal tippen
    fun mit(f: (List<Titel>) -> Unit) { val los = { l: List<Titel> -> if (l.size <= start.size) a.sp.hinweis("Dazu findet Mukke noch nichts Passendes") else { b.zu(); f(l) } }; fertig?.let(los) ?: run { info.text = "Einen Moment …"; dann = los } }
    b.dazu(a.waagrecht().apply {
        addView(a.knopf("Jetzt spielen", true, R.drawable.i_play) { mit { l -> if (a.sp.titel?.id == l[0].id) a.sp.danach(l.drop(1)) else a.sp.spiele(l) } }, lp(0, SOVIEL, 1f, r = a.dp(8)))
        addView(a.knopf("Als Playlist", bild = R.drawable.i_listen) { mit { l -> anlegen(a, "$RUND$name".take(120), l.map { it.id }, "${l.size} Titel") } }, lp(0, SOVIEL, 1f)) })
    b.zeigen(); if (b.d.isShowing) rechnen()
}

/** Neue eigene Playlist anlegen, melden und auf Wunsch gleich wieder wegwerfen. [dann] bekommt sie, sobald es sie gibt. */
private fun anlegen(a: MainActivity, name: String, ids: List<String>, was: String, dann: (Playliste) -> Unit = {}) { App.merken {
    val da = a.bib.listen.mapTo(HashSet()) { it.name }; var n = name; var i = 2; while (n in da) n = "$name ${i++}"
    val nr = App.db.listeNeu(n, "eigen", ids); a.bib.listenLesen(); val p = a.bib.listen.firstOrNull { it.id == nr } ?: return@merken
    App.oben { a.sp.hinweis("„$n“ angelegt · $was") { a.bib.listeWeg(p) }; dann(p) } } }

private fun kopieName(p: Playliste) = p.name + " (meine)"

/** Hängt Passendes an eine Playlist an. Übernommene Playlists gleicht Mukke wieder an, darum bekommt man dort eine Kopie. */
fun erweiternBlatt(a: MainActivity, p: Playliste) { val eigen = p.herkunft == "eigen"
    val b = Blatt(a, "Um passende Titel erweitern", if (eigen) "Mukke hängt Titel aus deiner Sammlung an, die den Geschmack von „${p.name}“ treffen." else "„${p.name}“ ist übernommen und wird beim Abgleich wieder angeglichen. Mukke legt darum „${kopieName(p)}“ an.")
    for ((m, s) in listOf(30 to "30 Minuten", 60 to "1 Stunde", 120 to "2 Stunden")) b.zeile(R.drawable.i_plus, s) { a.sp.hinweis("Sucht Passendes …"); App.im {
        val jetzt = a.bib.listen.firstOrNull { it.id == p.id } ?: return@im; val da = a.bib.finden(jetzt.titel); val (l, ms) = Passend.strecke(da, emptyList(), m, da.lastOrNull { !it.wort }, p.id); val neu = l.map { it.id }
        App.echo("Erweitert ${p.name} $m min: ${l.size} Titel, ${ms / 1000} s: ${l.joinToString(" | ") { it.name }}")
        App.oben { when {
            l.isEmpty() -> a.sp.hinweis("Mukke findet gerade nichts Passendes")
            !eigen -> anlegen(a, kopieName(p), jetzt.titel + neu, titelText(l.size, ms) + " dazu") { a.auf(playlistSeite(a, it)) }
            else -> { val liste = { a.bib.listen.firstOrNull { it.id == p.id } }; liste()?.let { x -> a.bib.listeSetzen(x, x.titel + neu); a.sp.hinweis(titelText(l.size, ms) + " dazu") { liste()?.let { y -> a.bib.listeSetzen(y, ohneLetzte(y.titel, neu)) } } } } } } } }
    b.zeigen() }
/** Nimmt [weg] je einmal heraus, von hinten: dort wurde angehängt. */
private fun ohneLetzte(l: List<String>, weg: List<String>): List<String> { val o = l.toMutableList(); for (i in weg) o.lastIndexOf(i).let { if (it >= 0) o.removeAt(it) }; return o }

/**
 * „Passt dazu“ unter einer Playlist oder den Favoriten: zehn Vorschläge am Fuß der Liste. Sie haben zehn feste Plätze; wird einer
 * genommen, rückt an genau dieser Stelle der nächste nach, und die Liste wird so gehalten, dass sich unter dem Finger nichts bewegt.
 * [nr] = Playlist, null = Favoriten.
 */
@SuppressLint("ViewConstructor")
class PasstDazu(private val a: MainActivity, private val sicht: ListView, private val liste: TitelListe, private val nr: Long?) {
    private val zeilen = List(10) { VorschlagZeile(a, this) }
    private val stand = a.text("", 14f, F.MATT).apply { setPadding(a.dp(20), a.dp(2), a.dp(20), a.dp(12)); setLineSpacing(0f, 1.25f) }
    private val kopf = ueberschrift(a, "Passt dazu", "Andere Vorschläge") { andere() }
    private val v: LinearLayout = a.senkrecht(kopf, stand).apply { zeilen.forEach { addView(it, lp(VOLL, SOVIEL)) }; setPadding(0, 0, 0, a.dp(24)); isClickable = true }
    /** Schon gesehen und weitergeblättert; kommt erst wieder, wenn nichts Neues mehr da ist. */
    private val gesehen = HashSet<String>(); private var reserve = listOf<Vorschlag>()
    private var da = false; private var lauf = 0; private var halten = false
    private val gezeigt get() = zeilen.mapNotNull { it.x }

    init { sicht.addFooterView(v, null, false); liste.registerDataSetObserver(object : DataSetObserver() { override fun onChanged() { val w = liste.gewaehlt.isNotEmpty(); if ((v.alpha < 1f) != w) v.alpha = if (w) 0.35f else 1f; zeilen.forEach { it.malen() } } }) }
    /** Während der Mehrfachauswahl ruhen die Vorschläge. */
    val ruht get() = liste.gewaehlt.isNotEmpty()
    private fun jetzt() = nr?.let { n -> a.bib.listen.firstOrNull { it.id == n } }

    /** Neuer Inhalt der Playlist. */
    fun setzen(l: List<Titel>) {
        val alt = liste.l; val oben = if (halten && v.isAttachedToWindow && l.size != alt.size) v.top else null
        liste.setzen(l)
        // ein Titel mehr oder weniger über den Vorschlägen: den Fuß dort lassen, wo er gerade zu sehen ist
        if (oben != null) sicht.setSelectionFromTop(l.size, oben - sicht.paddingTop); if (l.size != alt.size) halten = false
        if (da && alt.size == l.size && alt.mapTo(HashSet()) { it.id } == l.mapTo(HashSet()) { it.id }) return          // nur umsortiert
        if (l.none { !it.wort }) { da = true; lauf++; zeilen.forEach { it.setzen(null) }; reserve = emptyList(); kopf.getChildAt(1).visibility = View.GONE; sagen(if (l.isEmpty()) "Hier ist noch nichts drin. Sobald ein paar Titel da sind, schlägt Mukke darunter Passendes vor." else "Zu Podcasts und Hörbüchern schlägt Mukke nichts vor."); return }
        val drin = l.mapTo(HashSet()) { it.schluessel }; for (z in zeilen) z.x?.let { if (it.t.schluessel in drin) nachruecken(z) }
        if (!da) { da = true; sagen("Sucht Passendes …") }
        auffuellen()
    }
    private fun sagen(s: String) { stand.text = s; stand.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE }

    /** Leere Plätze füllen und ein paar in Reserve holen, damit nach dem „+“ sofort der nächste da ist. */
    private fun auffuellen() { val nummer = ++lauf; val l = liste.l; val sehen = gezeigt.mapTo(HashSet()) { it.t.id }; val vorher = HashSet(gesehen)
        App.im { var erst = if (sehen.isEmpty()) Passend.zu(l, 10, vorher, nr) else emptyList(); if (sehen.isEmpty() && erst.isEmpty() && vorher.isNotEmpty()) { vorher.clear(); erst = Passend.zu(l, 10, vorher, nr) }
            val r = Passend.zu(l, 12, vorher + sehen + erst.map { it.t.id }, nr)
            App.oben { if (nummer != lauf) return@oben; reserve = r; gesehen.retainAll(vorher); if (sehen.isEmpty()) zeigen(erst) else for (z in zeilen) if (z.x == null) nachruecken(z)
                kopf.getChildAt(1).visibility = if (gezeigt.isEmpty() || reserve.isEmpty() && gesehen.isEmpty()) View.GONE else View.VISIBLE
                sagen(if (gezeigt.isEmpty()) "Noch nichts Passendes gefunden. Mukke lernt dazu, je mehr Titel und Alben es kennt." else "") } } }
    private fun zeigen(l: List<Vorschlag>) { zeilen.forEachIndexed { i, z -> z.setzen(l.getOrNull(i)) }; App.echo("Passt dazu (${jetzt()?.name ?: "Favoriten"}): " + l.joinToString(" | ") { "${it.t.name} [${it.grund}]" }) }
    /** Der nächste aus der Reserve, möglichst keiner, der einen Künstler zum dritten Mal bringt. */
    private fun nachruecken(z: VorschlagZeile) { val sonst = zeilen.filter { it !== z }.mapNotNull { it.x }; val frei = reserve.filter { r -> sonst.none { it.t.schluessel == r.t.schluessel } }
        val n = frei.firstOrNull { r -> sonst.count { normName(it.t.kuenstler) == normName(r.t.kuenstler) } < 2 }; reserve = frei.filter { it !== n }; z.setzen(n) }

    private fun andere() { if (ruht) return; val alt = gezeigt.map { it.t.id }; gesehen += alt; val nummer = ++lauf; val l = liste.l; val weg = HashSet(gesehen)
        App.im { var n = Passend.zu(l, 10, weg, nr); val rum = n.isEmpty(); if (rum) n = Passend.zu(l, 10, emptySet(), nr); val r = Passend.zu(l, 12, (if (rum) emptySet() else weg) + n.map { it.t.id }, nr)
            App.oben { if (nummer != lauf) return@oben; if (rum) gesehen.clear(); reserve = r; if (n.map { it.t.id }.toSet() == alt.toSet()) a.sp.hinweis("Mehr Passendes gibt es gerade nicht") else zeigen(n) } } }

    fun spielen(z: VorschlagZeile) { val l = gezeigt.map { it.t }; val i = l.indexOfFirst { it.id == z.x?.t?.id }; if (i >= 0) a.sp.spiele(l, i) }
    fun nehmen(z: VorschlagZeile) { val x = z.x ?: return; val t = x.t
        if (nr == null) { halten = true; nachruecken(z); a.bib.favorit(t, true); a.sp.hinweis("„${t.name}“ ist jetzt ein Favorit") { halten = true; zurueck(z, x); a.bib.favorit(t, false) }; return }
        val p = jetzt() ?: return
        if (p.herkunft != "eigen") { kopieren(p, t); return }
        halten = true; nachruecken(z); a.bib.listeSetzen(p, p.titel + t.id)
        a.sp.hinweis("„${t.name}“ in „${p.name}“") { jetzt()?.let { y -> halten = true; zurueck(z, x); a.bib.listeSetzen(y, ohneLetzte(y.titel, listOf(t.id))) } } }
    /** Rückgängig: der Vorschlag bekommt seinen Platz wieder, der Nachrücker geht zurück in die Reserve. */
    private fun zurueck(z: VorschlagZeile, x: Vorschlag) { if (zeilen.any { it.x?.t?.id == x.t.id }) return; z.x?.let { reserve = listOf(it) + reserve }; z.setzen(x) }
    private fun kopieren(p: Playliste, t: Titel) { val b = Blatt(a, "„${p.name}“ ist übernommen", "Beim nächsten Abgleich setzt Mukke sie wieder auf den Stand der Quelle. In einer eigenen Kopie bleibt „${t.name}“ drin.")
        a.bib.listen.firstOrNull { it.herkunft == "eigen" && it.name == kopieName(p) }?.let { k -> b.zeile(R.drawable.i_listen, "In „${k.name}“ aufnehmen", "deine Kopie, ${k.titel.size} Titel") { inListeDirekt(a, k, t) } }
        b.zeile(R.drawable.i_stift, "Als eigene Playlist kopieren", "samt „${t.name}“") { anlegen(a, kopieName(p), p.titel + t.id, "mit „${t.name}“") { a.auf(playlistSeite(a, it)) } }.zeile(R.drawable.i_zu, "Doch nicht") { }.zeigen() }
}
private fun inListeDirekt(a: MainActivity, p: Playliste, t: Titel) { if (nochNichtDrin(a.bib.finden(p.titel), listOf(t)).isEmpty()) { a.sp.hinweis("„${t.name}“ ist schon in „${p.name}“"); return }
    a.bib.listeSetzen(p, p.titel + t.id); a.sp.hinweis("„${t.name}“ in „${p.name}“") { a.bib.listen.firstOrNull { it.id == p.id }?.let { a.bib.listeSetzen(it, ohneLetzte(it.titel, listOf(t.id))) } } }

/** Ein Vorschlag: tippen spielt ihn, „+“ nimmt ihn auf, gedrückt halten öffnet das Menü. */
@SuppressLint("ViewConstructor")
class VorschlagZeile(private val a: MainActivity, private val wo: PasstDazu) : LinearLayout(a) {
    var x: Vorschlag? = null; private set
    private val cover = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(6) }; private val name = a.text("", 15.5f, F.TEXT, zeilen = 1); private val wer = a.text("", 13f, F.MATT, zeilen = 1); private val grund = a.text("", 12f, 0xFFA8925E.toInt(), zeilen = 1)
    private var neuSeit = 0L
    private val plus = a.bild(R.drawable.i_plus, "Hinzufügen", F.GOLD, 48, 12) { if (!wo.ruht && android.os.SystemClock.elapsedRealtime() - neuSeit > 600) wo.nehmen(this) }          // ein Doppeltipp soll nicht gleich den Nachrücker mitnehmen
    init { gravity = Gravity.CENTER_VERTICAL; minimumHeight = a.dp(68); setPadding(a.dp(16), a.dp(6), a.dp(8), a.dp(6)); background = tippbar(null, 0f); isFocusable = true; visibility = View.GONE
        addView(cover, lp(a.dp(46), a.dp(46))); addView(a.senkrecht(name, wer.apply { setPadding(0, a.dp(4), 0, 0) }, grund.apply { setPadding(0, a.dp(4), 0, 0) }), lp(0, SOVIEL, 1f, l = a.dp(13), r = a.dp(8))); addView(plus)
        setOnClickListener { if (!wo.ruht) wo.spielen(this) }; setOnLongClickListener { if (!wo.ruht) x?.let { titelMenue(a, it.t) }; true } }
    fun setzen(n: Vorschlag?) { if (n?.t?.id == x?.t?.id) { x = n; malen(); return }; val war = x != null; x = n; visibility = if (n == null) View.GONE else View.VISIBLE; if (n == null) return
        if (war) neuSeit = android.os.SystemClock.elapsedRealtime(); val t = n.t
        name.text = t.name; wer.text = t.kuenstler; grund.text = n.grund; grund.visibility = if (n.grund.isEmpty()) View.GONE else View.VISIBLE; App.bilder.zeigen(cover, t.cover, t.album, a.dp(46))
        contentDescription = "Vorschlag ${t.name} von ${t.kuenstler}, ${n.grund}"; plus.contentDescription = "${t.name} hinzufügen"; malen(); animate().cancel(); alpha = 0f; animate().alpha(1f).setDuration(180).start() }
    fun malen() { name.setTextColor(if (x != null && a.sp.titel?.id == x?.t?.id) F.GOLD else F.TEXT) }
}
