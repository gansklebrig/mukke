package de.gansklebrig.mukke

import android.annotation.SuppressLint
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ------------------------------------------------------------------ Spielen und Menü
/** Spielt eine Folge und danach die später erschienenen desselben Podcasts. Läuft sie schon, geht der Spieler auf. */
fun folgeSpielen(a: MainActivity, t: Titel, alle: List<Titel>) {
    if (a.sp.titel?.id == t.id) { if (!a.sp.spielt) a.sp.umschalten(); a.spielerAuf(); return }
    val l = folgenAb(t, alle, App.podcasts.gehoert); a.bib.folgenMerken(l); a.sp.spiele(l)
}
fun folgenMenue(a: MainActivity, t: Titel, mitPodcast: Boolean = true) {
    val pc = App.podcasts; a.bib.folgenMerken(listOf(t)); val war = t.id in pc.gehoert; val buch = t.istKapitel; val b = Blatt(a, t.name, listOf(t.kuenstler, if (buch) t.album else datum(t)).filter { it.isNotEmpty() }.joinToString(" · "))
    b.zeile(R.drawable.i_play, "Als Nächstes spielen") { a.sp.alsNaechstes(listOf(t)) }.zeile(R.drawable.i_schlange, "Ans Ende der Warteschlange") { a.sp.ansEnde(listOf(t)) }
    b.zeile(R.drawable.i_haken, if (war) "Als ungehört markieren" else "Als gehört markieren") { val ms = a.bib.stelle(t.id); pc.gehoertSetzen(t, !war); a.sp.hinweis(if (war) "Gilt wieder als ungehört" else "Als gehört markiert") { pc.gehoertSetzen(t, war); if (!war && ms > 0) { a.bib.stelleSetzen(t.id, ms); a.bib.melden() } } }
    if (t.quelle == Quelle.BUCH) { } else if (a.bib.istOffline(t)) b.zeile(R.drawable.i_eimer, "Vom Handy löschen", if (buch) "das Kapitel bleibt in der Liste" else "die Folge bleibt in der Liste") { if (a.sp.titel?.id == t.id) a.sp.hinweis(if (buch) "Das Kapitel läuft gerade" else "Die Folge läuft gerade") else { pc.vomHandy(t); a.sp.hinweis("Vom Handy gelöscht") } } else b.zeile(R.drawable.i_laden, "Offline verfügbar machen") { folgeLaden(a, t) }
    if (buch) { if (mitPodcast) b.zeile(R.drawable.i_buch, "Hörbuch öffnen") { buchOeffnen(a, t) } } else if (mitPodcast) b.zeile(R.drawable.i_podcast, "Podcast öffnen") { pc.abos.firstOrNull { it.id == t.albumId }?.let { a.auf(PodcastSeite(a, it)) } ?: a.sp.hinweis("Diesen Podcast hast du nicht abonniert") }
    val autor = if (buch) t.kuenstler else pc.abos.firstOrNull { it.id == t.albumId }?.autor ?: ""; if (autor.isNotEmpty()) b.zeile(R.drawable.i_person, "Mehr von $autor") { a.auf(if (buch) BuchSuche(a, autor) else PodcastSuche(a, autor)) }
    b.zeile(R.drawable.i_uhr, "Tempo", "${App.einst.podTempo} %, gilt für Podcasts und Hörbücher") { tempoBlatt(a) }
    if (a.sp.titel?.id == t.id && a.sp.kapitel.isNotEmpty()) b.zeile(R.drawable.i_listen, "Kapitel", "${a.sp.kapitel.size}, tippen zum Springen") { kapitelBlatt(a) }
    if (!buch) b.inhalt.addView(werbungSchalter(a))
    if (t.beschreibung.isNotEmpty()) b.dazu(a.text(t.beschreibung, 14f, F.MATT).apply { setLineSpacing(0f, 1.25f); setPadding(0, a.dp(10), 0, a.dp(10)) })
    b.zeigen()
}
private fun folgeLaden(a: MainActivity, t: Titel) { a.bib.folgenMerken(listOf(t)); App.lader.titel(listOf(t)); a.sp.hinweis("Wird geladen") }
fun tempoBlatt(a: MainActivity) { val t = a.text("", 15f, F.GOLD); Blatt(a, "Vorlese-Tempo", "Gilt für Podcasts und Hörbücher. Die Stimme behält ihre Höhe. Musik bleibt unverändert. Auf WLAN-Anlagen wirkt das Tempo nicht.")
    .dazu(a.waagrecht().apply { addView(a.text("Tempo", 15f), lp(0, SOVIEL, 1f)); addView(t) }).dazu(Regler(a, 50, 200, App.einst.podTempo, 100, { t.text = "$it %" }) { App.einst.podTempo = it; a.sp.tempoPassend(); a.bib.melden() }).zeigen() }

private val TAG_JAHR get() = SimpleDateFormat("d. MMM yyyy", Locale.getDefault()); private val TAG get() = SimpleDateFormat("d. MMM", Locale.getDefault())
fun datum(t: Titel): String { if (t.hinzu <= 0) return ""; val tage = tagNr(System.currentTimeMillis()) - tagNr(t.hinzu * 1000); return when { tage == 0L -> "heute"; tage == 1L -> "gestern"; tage in 2..300 -> TAG.format(Date(t.hinzu * 1000)); else -> TAG_JAHR.format(Date(t.hinzu * 1000)) } }
private fun tagNr(ms: Long) = (ms + java.util.TimeZone.getDefault().getOffset(ms)) / 86_400_000L

// ------------------------------------------------------------------ Liste von Folgen
@SuppressLint("ViewConstructor")
class FolgenZeile(private val a: MainActivity, private val mitName: Boolean) : LinearLayout(a) {
    private val cover = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(8) }; private val name = a.text("", 15.5f, F.TEXT, zeilen = 2).apply { setLineSpacing(0f, 1.1f) }; private val info = a.text("", 13f, F.MATT, zeilen = 1)
    private val da = ImageView(a).apply { setImageResource(R.drawable.i_handy); farbe(F.GOLD) }; private val laeuft = View(a); private var t: Titel? = null; private var anteil = 0f
    /** Klares Zeichen für Gehörtes: goldener Haken mit Wort. */
    private val gehoert = a.waagrecht().apply { gravity = Gravity.CENTER_VERTICAL; background = flaeche(0x22C9A961, a.dp(12).toFloat(), 0x66C9A961, a.dp(1)); setPadding(a.dp(8), a.dp(4), a.dp(10), a.dp(4)); addView(ImageView(a).apply { setImageResource(R.drawable.i_haken); farbe(F.GOLD) }, lp(a.dp(14), a.dp(14), r = a.dp(5))); addView(a.text("Gehört", 12f, F.GOLD, MITTEL)); visibility = View.GONE }
    /** Wie weit eine angefangene Folge schon gehört ist. */
    private val balken = object : View(a) { private val p = android.graphics.Paint(); override fun onDraw(c: android.graphics.Canvas) { p.color = F.LINIE; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p); p.color = F.GOLD; c.drawRect(0f, 0f, width * anteil, height.toFloat(), p) } }.apply { visibility = View.GONE }
    init { gravity = Gravity.CENTER_VERTICAL; minimumHeight = a.dp(70); descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        addView(laeuft, lp(a.dp(3), a.dp(40))); if (mitName) addView(cover, lp(a.dp(50), a.dp(50), l = a.dp(13)))
        addView(a.senkrecht(name, a.waagrecht().apply { addView(da, lp(a.dp(13), a.dp(13), r = a.dp(5))); addView(info, lp(0, SOVIEL, 1f)) }.apply { setPadding(0, a.dp(5), 0, 0) }).apply { setPadding(0, a.dp(8), 0, a.dp(8)); addView(balken, lp(VOLL, a.dp(3), o = a.dp(7))) }, lp(0, SOVIEL, 1f, l = a.dp(if (mitName) 13 else 17), r = a.dp(4)))
        addView(gehoert)
        addView(a.bild(R.drawable.i_mehr, "Mehr", F.MATT, 48, 14) { t?.let { x -> folgenMenue(a, x, mitName) } }.apply { scaleType = ImageView.ScaleType.CENTER_INSIDE }, lp(a.dp(48), VOLL)) }
    fun setzen(x: Titel) { t = x; val jetzt = a.sp.titel?.id == x.id; val fertig = x.id in App.podcasts.gehoert; val ms = a.bib.stelle(x.id)
        name.text = x.name; name.setTextColor(if (jetzt) F.GOLD else if (fertig) F.MATT else F.TEXT); laeuft.setBackgroundColor(if (jetzt) F.GOLD else 0); da.visibility = if (x.quelle != Quelle.BUCH && a.bib.istOffline(x)) View.VISIBLE else View.GONE
        gehoert.visibility = if (fertig) View.VISIBLE else View.GONE; cover.alpha = if (fertig) 0.45f else 1f
        anteil = if (x.dauerMs > 0) (ms / x.dauerMs.toFloat()).coerceIn(0f, 1f) else 0f; balken.visibility = if (ms > 0 && x.dauerMs > 0) View.VISIBLE else View.GONE; balken.invalidate()
        val rest = if (ms > 0 && x.dauerMs > ms) "noch ${dauerText(x.dauerMs - ms)}" else if (x.dauerMs > 0) dauerText(x.dauerMs) else ""
        info.text = listOf(if (x.istKapitel) "" else datum(x), rest, if (mitName) x.kuenstler else "").filter { it.isNotEmpty() }.joinToString(" · ")
        if (mitName) App.bilder.zeigen(cover, x.cover, x.kuenstler, a.dp(50)); contentDescription = x.name + if (fertig) ", gehört" else "" }
}
class FolgenListe(private val a: MainActivity, private val mitName: Boolean) : BaseAdapter() {
    var l: List<Titel> = emptyList(); private set
    fun setzen(neu: List<Titel>) { l = neu; notifyDataSetChanged() }
    override fun getCount() = l.size; override fun getItem(i: Int) = l[i]; override fun getItemId(i: Int) = i.toLong()
    override fun getView(i: Int, alt: View?, eltern: ViewGroup): View = (alt as? FolgenZeile ?: FolgenZeile(a, mitName)).apply { setzen(l[i]) }
}

// ------------------------------------------------------------------ Übersicht: Abos, Angefangenes, neue Folgen
class PodcastsSeite(a: MainActivity) : Seite(a), TitelSicht {
    private val liste = FolgenListe(a, true); private val kopf = a.senkrecht(); private val reihe = a.senkrecht(); private val titel = a.text("", 17f, F.TEXT, MITTEL); private val nichts = a.senkrecht(); private var stand: Any? = null
    override fun bauen(): View { kopf.addView(reihe); kopf.addView(titel.apply { setPadding(a.dp(20), a.dp(22), a.dp(20), a.dp(8)) }); kopf.addView(nichts)
        return a.senkrecht(kopfzeile(a, "Podcasts", true, a.bild(R.drawable.i_uhr, "Tempo") { tempoBlatt(a) }, a.bild(R.drawable.i_neu, "Nach neuen Folgen sehen") { App.podcasts.auffrischen(true) { n -> a.sp.hinweis(if (n == 0) "Keine neuen Folgen" else if (n == 1) "Eine neue Folge" else "$n neue Folgen") } }, a.bild(R.drawable.i_plus, "Podcast suchen") { a.auf(PodcastSuche(a)) })).apply {
            addView(listenSicht(a).apply { addHeaderView(kopf, null, false); adapter = liste; setOnItemClickListener { _, _, i, _ -> if (i > 0) liste.l.getOrNull(i - 1)?.let { folgeSpielen(a, it, App.podcasts.folgen(it.albumId)) } }; setOnItemLongClickListener { _, _, i, _ -> if (i > 0) liste.l.getOrNull(i - 1)?.let { folgenMenue(a, it) }; true } }, lp(VOLL, 0, 1f)) } }
    override fun gezeigt() { App.podcasts.auffrischen() }
    override fun spielerNeu() = liste.notifyDataSetChanged()
    override fun auffrischen() { val pc = App.podcasts
        // die Reihe der Abos nur anfassen, wenn sich dort etwas geändert hat: sonst verlöre sie ihre Stelle
        if (stand != pc.abos.map { it.id + it.cover + it.name }) { stand = pc.abos.map { it.id + it.cover + it.name }; val war = (reihe.getChildAt(0) as? View)?.scrollX ?: 0; reihe.removeAllViews()
            if (pc.abos.isNotEmpty()) reihe.addView(a.reihe(pc.abos.map { p -> a.senkrecht(Quadrat(a).apply { rund(12); App.bilder.zeigen(this, p.cover, p.name, 480); layoutParams = lp(a.dp(112), SOVIEL) }, a.text(p.name, 13f, F.TEXT, zeilen = 2).apply { layoutParams = lp(a.dp(112), SOVIEL, o = a.dp(7)) }).apply { val r = a.dp(5); setPadding(r, r, r, r); background = tippbar(null, a.dp(14).toFloat()); contentDescription = p.name; isFocusable = true; setOnClickListener { a.auf(PodcastSeite(a, pc.abos.firstOrNull { it.id == p.id } ?: p)) } } }, 15).apply { post { scrollTo(war, 0) } }) }
        val an = pc.angefangen(); val ids = an.mapTo(HashSet()) { it.id }; val neu = an + pc.neue().filter { it.id !in ids }; liste.setzen(neu)
        titel.visibility = if (pc.abos.isEmpty() && neu.isEmpty()) View.GONE else View.VISIBLE; titel.text = if (pc.laeuft) "Sieht nach neuen Folgen …" else if (neu.isEmpty()) "Alles gehört" else if (an.isEmpty()) "Neue Folgen" else "Weiterhören und neue Folgen"
        if (pc.abos.isEmpty() && neu.isEmpty()) { if (nichts.childCount == 0) nichts.addView(leer(a, R.drawable.i_podcast, "Noch keine Podcasts", "Such nach einem Namen und abonniere, was dir gefällt. Neue Folgen stehen dann hier.", a.knopf("Podcast suchen", true, R.drawable.i_suche) { a.auf(PodcastSuche(a)) })) } else nichts.removeAllViews() }
}

// ------------------------------------------------------------------ Ein Podcast
/** [vz] = frisch gelesen (noch nicht abonniert); sonst kommen die Folgen aus dem Bestand. */
class PodcastSeite(a: MainActivity, private var p: Podcast, private var vz: Verzeichnis? = null) : Seite(a), TitelSicht {
    private val liste = FolgenListe(a, false); private val info = a.text("", 13f, F.MATT, zeilen = 4).apply { setLineSpacing(0f, 1.2f) }; private val abo = a.knopf("Abonnieren", true) { umschalten() }; private val sicht = listenSicht(a); private var alteste = false; private val zahl = a.text("", 13f, F.MATT); private var holt = false; private var fehler = ""
    private val cover = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(14) }; private val name = a.text(p.name, 20f, F.TEXT, MITTEL, 3); private val autor = a.text(p.autor, 14f, F.GOLD, zeilen = 1)
    override fun bauen(): View {
        autor.setOnClickListener { if (p.autor.isNotEmpty()) a.auf(PodcastSuche(a, p.autor)) }
        info.setOnClickListener { info.maxLines = if (info.maxLines == 4) 200 else 4 }
        val kopf = a.senkrecht(a.waagrecht().apply { addView(cover, lp(a.dp(112), a.dp(112))); addView(a.senkrecht(name, autor.apply { setPadding(0, a.dp(6), 0, a.dp(10)) }, abo), lp(0, SOVIEL, 1f, l = a.dp(16))) }, info.apply { setPadding(0, a.dp(14), 0, 0) }, a.waagrecht().apply { setPadding(0, a.dp(10), 0, 0); addView(zahl, lp(0, SOVIEL, 1f)); addView(a.text("Neueste zuerst", 14f, F.GOLD).apply { gravity = Gravity.CENTER; minHeight = a.dp(44); setPadding(a.dp(12), 0, a.dp(12), 0); hinter(tippbar(null, a.dp(16).toFloat()), 5); setOnClickListener { alteste = !alteste; text = if (alteste) "Älteste zuerst" else "Neueste zuerst"; auffrischen(); sicht.setSelection(0) } }) }).apply { setPadding(a.dp(20), a.dp(6), a.dp(12), a.dp(6)) }
        return a.senkrecht(kopfzeile(a, "", true, a.bild(R.drawable.i_uhr, "Tempo") { tempoBlatt(a) }, a.bild(R.drawable.i_teilen, "Teilen") { teilen(a, p.name, p.adresse) }, laden)).apply { addView(sicht.apply { addHeaderView(kopf, null, false); adapter = liste; setOnItemClickListener { _, _, i, _ -> if (i > 0) liste.l.getOrNull(i - 1)?.let { folgeSpielen(a, it, liste.l) } }; setOnItemLongClickListener { _, _, i, _ -> if (i > 0) liste.l.getOrNull(i - 1)?.let { folgenMenue(a, it, false) }; true } }, lp(VOLL, 0, 1f)) }
    }
    private val laden: ImageView = a.bild(R.drawable.i_laden, "Neue Folgen von allein laden") { val an = !App.podcasts.laedtVonAllein(p.id); App.podcasts.vonAlleinSetzen(p.id, an); auffrischen(); a.sp.hinweis(if (an) "Neue Folgen kommen im WLAN von allein aufs Handy" else "Neue Folgen werden hier nicht mehr von allein geladen") }
    private fun umschalten() { val pc = App.podcasts
        if (pc.abonniert(p.id)) { val alt = Verzeichnis(p, pc.folgen(p.id)); if (vz == null) vz = alt; pc.abbestellen(p); a.sp.hinweis("„${p.name}“ abbestellt") { pc.abonnieren(alt) } }
        else vz?.let { pc.abonnieren(it); a.sp.hinweis("„${p.name}“ abonniert") } ?: a.sp.hinweis("Einen Moment, die Folgen kommen noch") }
    /** Aus der Suche: die Folgen erst holen. */
    override fun gezeigt() { if (vz == null && !holt && !App.podcasts.abonniert(p.id)) { holt = true; App.im { val r = try { App.podcasts.holen(p.adresse) } catch (e: Exception) { fehler = if (e is QuellFehler) e.message!! else "Der Podcast antwortet nicht"; null }; App.oben { holt = false; if (r != null) { App.im { App.db.kapitelSetzen(r.kapitel, true) }; vz = Verzeichnis(r.podcast.copy(cover = r.podcast.cover.ifEmpty { p.cover }), r.folgen.map { if (it.cover.isEmpty()) it.copy(cover = p.cover) else it }, r.kapitel); p = vz!!.podcast; App.echo("Verzeichnis ${p.name} ${r.folgen.size}") }; auffrischen() } } } }
    override fun spielerNeu() = liste.notifyDataSetChanged()
    override fun auffrischen() { val pc = App.podcasts; val an = pc.abonniert(p.id); if (an) pc.abos.firstOrNull { it.id == p.id }?.let { p = it }
        if (name.text.toString() != p.name) name.text = p.name; autor.text = p.autor; autor.visibility = if (p.autor.isEmpty()) View.GONE else View.VISIBLE; App.bilder.zeigen(cover, p.cover, p.name, 480); info.text = p.info; info.visibility = if (p.info.isEmpty()) View.GONE else View.VISIBLE
        val lad = an && pc.laedtVonAllein(p.id); laden.visibility = if (an) View.VISIBLE else View.GONE; laden.farbe(if (lad) F.GOLD else F.MATT); laden.contentDescription = if (lad) "Neue Folgen kommen von allein, ausschalten" else "Neue Folgen von allein laden"
        val s = if (an) "Abonniert" else "Abonnieren"; if (abo.contentDescription != s) { abo.contentDescription = s; (abo.getChildAt(0) as TextView).apply { text = s; setTextColor(if (an) F.HELL else F.GRUND) }; val r = a.dp(23).toFloat(); abo.background = tippbar(if (an) flaeche(F.FLAECHE2, r, 0x55C9A961) else flaeche(F.GOLD, r), r) }
        val l = pc.folgen(p.id).takeIf { an && it.isNotEmpty() } ?: vz?.folgen ?: emptyList(); val x = if (alteste) l.reversed() else l; liste.setzen(x)
        zahl.text = if (l.isEmpty()) (if (holt) "Folgen werden geholt …" else fehler) else "${l.size} Folgen" + l.count { it.id !in pc.gehoert }.let { if (it < l.size) " · $it ungehört" else "" } }
}

/** Gedrückt halten in einer Suche: mehr von derselben Person. */
fun mehrVonAutor(a: MainActivity, name: String, autor: String, buch: Boolean) { if (autor.isNotEmpty()) Blatt(a, name, autor).zeile(R.drawable.i_person, "Mehr von $autor") { a.auf(if (buch) BuchSuche(a, autor) else PodcastSuche(a, autor)) }.zeigen() }
// ------------------------------------------------------------------ Suche
class PodcastSuche(a: MainActivity, private val anfang: String = "") : Seite(a) {
    private val f = a.feld("", "Name oder Adresse eines Podcasts", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); private var l = listOf<Podcast>(); private val stand = a.text("", 14f, F.MATT).apply { setPadding(a.dp(20), a.dp(12), a.dp(20), a.dp(12)); setLineSpacing(0f, 1.25f) }; private var nr = 0; private var war = ""
    private val ad = object : BaseAdapter() { override fun getCount() = l.size; override fun getItem(i: Int) = l[i]; override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, alt: View?, e: ViewGroup): View { val z = alt as? LinearLayout ?: a.waagrecht().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(20), a.dp(8), a.dp(16), a.dp(8)); addView(ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(8) }, lp(a.dp(56), a.dp(56))); addView(a.senkrecht(a.text("", 15.5f, F.TEXT, zeilen = 2), a.text("", 13f, F.MATT, zeilen = 1).apply { setPadding(0, a.dp(4), 0, 0) }), lp(0, SOVIEL, 1f, l = a.dp(14))); addView(ImageView(a).apply { setImageResource(R.drawable.i_haken); farbe(F.GOLD) }, lp(a.dp(20), a.dp(20))) }
            val p = l[i]; App.bilder.zeigen(z.getChildAt(0) as ImageView, p.cover, p.name, a.dp(56)); (z.getChildAt(1) as LinearLayout).let { (it.getChildAt(0) as TextView).text = p.name; (it.getChildAt(1) as TextView).text = p.autor }; z.getChildAt(2).visibility = if (App.podcasts.abonniert(p.id)) View.VISIBLE else View.GONE; z.contentDescription = p.name; return z } }
    // eine Adresse beim Tippen nur anbieten, nicht mitten im Wort öffnen
    private val gleich = Runnable { val s = f.text.toString().trim(); val u = Rss.alsAdresse(s); if (u != null) { nr++; l = listOf(Podcast(Rss.kennung(u), u, "Unter dieser Adresse öffnen", u)); ad.notifyDataSetChanged(); stand.visibility = View.GONE } else if (s.length >= 3) suchen() }
    override fun bauen(): View { f.imeOptions = EditorInfo.IME_ACTION_SEARCH or OHNE_VOLLBILD; f.setOnEditorActionListener { _, _, _ -> App.haupt.removeCallbacks(gleich); a.tastaturWeg(); suchen(); true }
        // Apple erlaubt rund 20 Anfragen je Minute: erst fragen, wenn beim Tippen Ruhe ist
        f.addTextChangedListener(object : android.text.TextWatcher { override fun afterTextChanged(s: android.text.Editable?) { App.haupt.removeCallbacks(gleich); App.haupt.postDelayed(gleich, 900) }; override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}; override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {} })
        stand.text = "Gesucht wird im Podcast-Verzeichnis von Apple. Was es nur bei Spotify oder anderen Diensten gibt, ist dort nicht zu finden."
        return a.senkrecht(a.waagrecht().apply { setPadding(a.dp(4), a.dp(8), a.dp(16), a.dp(8)); addView(a.bild(R.drawable.i_links, "Zurück") { a.zurueck() }); addView(f, lp(0, SOVIEL, 1f)) }, stand).apply { addView(listenSicht(a).apply { adapter = ad; setOnItemClickListener { _, _, i, _ -> l.getOrNull(i)?.let { p -> a.auf(PodcastSeite(a, App.podcasts.abos.firstOrNull { it.id == p.id } ?: ohneAdresse(p))) } }; setOnItemLongClickListener { _, _, i, _ -> l.getOrNull(i)?.let { p -> mehrVonAutor(a, p.name, p.autor, false) }; true } }, lp(VOLL, 0, 1f)); if (anfang.isNotEmpty()) { f.setText(anfang); App.haupt.removeCallbacks(gleich); suchen() } } }
    private fun ohneAdresse(p: Podcast) = if (p.name == p.adresse) p.copy(name = "Podcast", autor = "") else p
    override fun gezeigt() { if (Rss.alsAdresse(war) != null) war = ""; if (l.isNotEmpty() || f.text.isNotEmpty()) return; f.requestFocus(); f.postDelayed({ a.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0) }, 180) }
    override fun auffrischen() = ad.notifyDataSetChanged()
    private fun suchen() { val s = f.text.toString().trim(); if (s.isEmpty() || s == war) return; war = s; val n = ++nr
        Rss.alsAdresse(s)?.let { u -> l = emptyList(); ad.notifyDataSetChanged(); if (u.length > 12) { a.tastaturWeg(); a.auf(PodcastSeite(a, Podcast(Rss.kennung(u), "Podcast", "", u))) }; return }
        stand.visibility = View.VISIBLE; stand.text = "Sucht …"
        App.im { var x = emptyList<Podcast>(); val t = try { x = App.podcasts.suchen(s); if (x.isEmpty()) "Nichts gefunden. Vielleicht anders geschrieben, oder es gibt ihn nur bei Spotify und ähnlichen Diensten." else "" } catch (e: Exception) { if (e is QuellFehler) e.message!! else "Die Suche antwortet nicht. Ist das Internet da?" }
            App.oben { if (n != nr) return@oben; if (t.isNotEmpty()) war = ""; l = x; ad.notifyDataSetChanged(); stand.text = t; stand.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE } } }
}
