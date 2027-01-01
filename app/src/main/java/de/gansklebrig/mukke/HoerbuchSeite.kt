package de.gansklebrig.mukke

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

// ------------------------------------------------------------------ Bausteine
/** Dünner goldener Balken: wie weit ein Buch gehört ist. */
private class Fortschritt(a: MainActivity) : View(a) { private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var teil = 0f
    fun setzen(x: Float) { if (x != teil) { teil = x; invalidate() } }
    override fun onDraw(c: Canvas) { val r = height / 2f; p.color = F.LINIE; c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p); if (teil > 0f) { p.color = F.GOLD; c.drawRoundRect(0f, 0f, maxOf(height.toFloat(), width * teil), height.toFloat(), r, r, p) } } }
private fun TextView.neu(s: String) { if (text.toString() != s) text = s }
private fun View.da(x: Boolean) { val v = if (x) View.VISIBLE else View.GONE; if (visibility != v) visibility = v }
private fun LinearLayout.knopfText(s: String) { (getChildAt(childCount - 1) as TextView).neu(s); contentDescription = s }
private fun bildschirmCover(a: MainActivity, r: Int) = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(r) }
private fun kapitelText(n: Int) = if (n == 1) "1 Kapitel" else "$n Kapitel"
/** „noch 3 Std“, ohne bekannte Längen „noch 5 Kapitel“. */
private fun restText(b: Buch): String { val ms = App.podcasts.rest(b); return "noch " + if (ms > 0) Buecher.zeitGrob(ms) else kapitelText(b.kapitel.count { it.id !in App.podcasts.gehoert }) }
private fun laengeText(b: Buch) = if (b.kapitel.isEmpty() || b.kapitel.any { it.dauerMs <= 0 }) "" else Buecher.zeitGrob(b.dauerMs)

/** Buch zu einem Kapitel öffnen, auch wenn es nicht (mehr) im Regal steht. */
fun buchOeffnen(a: MainActivity, t: Titel) { val b = App.podcasts.buch(t.albumId); val k = t.ort.substringAfter("archive.org/download/", "").substringBefore('/')
    if (b == null && k.isEmpty()) a.sp.hinweis("Dieses Hörbuch gibt es nicht mehr") else a.auf(BuchSeite(a, b ?: Buch(t.albumId, t.album, t.kuenstler, t.cover, "", emptyList(), "https://archive.org/details/$k"))) }
/** Weiterhören. Läuft das Buch schon, geht der Spieler auf; ein fertiges beginnt von vorn. */
private fun buchWeiter(a: MainActivity, b: Buch) { val pc = App.podcasts
    if (a.sp.titel?.albumId == b.id && b.kapitel.any { it.id == a.sp.titel?.id }) { if (!a.sp.spielt) a.sp.weiter(); a.spielerAuf() } else if (pc.fertig(b)) pc.vonVorn(b) else pc.buchSpielen(b) }
private fun buchLaden(a: MainActivity, b: Buch) {
    val los = { if (!b.eigen && App.podcasts.regal.none { it.id == b.id }) App.podcasts.insRegal(b); App.lader.titel(b.kapitel); a.sp.hinweis(if (a.e.nurWlan && !App.quellen.wlan()) "Wird geladen, sobald WLAN da ist" else "Wird geladen") }
    val mb = b.kapitel.filter { !a.bib.istOffline(it) }.sumOf { it.dauerMs } / 1000 * 16 / 1000          // 128 kbit/s
    if (mb < 500) los() else a.frage("Ganzes Buch laden?", "Das sind rund ${if (mb >= 1000) "%.1f GB".format(java.util.Locale.GERMAN, mb / 1000f) else "$mb MB"}. Einzelne Kapitel lädst du über ihre drei Punkte.", "Laden") { los() } }
private fun geladene(a: MainActivity, b: Buch) = if (b.eigen) emptyList() else b.kapitel.filter { a.bib.istOffline(it) }
private fun buchMenue(a: MainActivity, b: Buch, vomRegal: Boolean) { val pc = App.podcasts; val da = geladene(a, b); val imRegal = pc.regal.any { it.id == b.id }; val m = Blatt(a, b.name, b.autor)
    if (vomRegal) m.zeile(R.drawable.i_buch, "Hörbuch öffnen", "alle Kapitel") { a.auf(BuchSeite(a, b)) }
    if (b.autor.isNotEmpty()) m.zeile(R.drawable.i_person, "Mehr von ${b.autor}") { a.auf(BuchSuche(a, b.autor)) }
    if (pc.angefangen(b) || pc.fertig(b)) m.zeile(R.drawable.i_zurueck, "Von vorn anfangen") { val r = pc.vonVorn(b); a.sp.hinweis("Beginnt von vorn") { r() } }
    if (!b.eigen && da.size < b.kapitel.size) m.zeile(R.drawable.i_laden, "Offline verfügbar machen", if (da.isEmpty()) "das ganze Buch" else "${da.size} von ${b.kapitel.size} Kapiteln sind schon da") { buchLaden(a, b) }
    if (da.isNotEmpty()) m.zeile(R.drawable.i_eimer, "Vom Handy löschen", "das Buch bleibt im Regal") { val l = da.filter { it.id != a.sp.titel?.id }; l.forEach { pc.vomHandy(it) }; a.sp.hinweis(if (l.size < da.size) "Gelöscht bis auf das laufende Kapitel" else "Vom Handy gelöscht") }
    if (imRegal) m.zeile(R.drawable.i_zu, "Aus dem Regal nehmen", "deine Stelle bleibt gemerkt") {
        val weg = { l: List<Titel> -> l.forEach { pc.vomHandy(it) }; pc.ausRegal(b); a.sp.hinweis("„${b.name}“ steht nicht mehr im Regal") { pc.insRegal(b) } }
        if (da.isEmpty()) weg(emptyList()) else a.frage("Aus dem Regal nehmen?", "Dabei werden auch die geladenen Kapitel vom Handy gelöscht (${da.size}).", "Herausnehmen") { weg(da) } }
    if (b.eigen) { if (b.kapitel.none { Buecher.vonAllein(it.pfad) }) m.zeile(R.drawable.i_note, "Wieder als Musik führen", "die Dateien bleiben, wo sie sind") { val alt = pc.buchOrte(); if (!vomRegal) a.zurueck(); pc.buchOrteSetzen(alt - Buecher.orteVon(b.kapitel.map { it.pfad }, alt).toSet()); a.sp.hinweis("„${b.name}“ steht wieder bei der Musik") { pc.buchOrteSetzen(alt) } } }
    else m.zeile(R.drawable.i_teilen, "Teilen") { teilen(a, b.name, b.seite) }
    m.zeigen() }

// ------------------------------------------------------------------ Regal
@SuppressLint("ViewConstructor")
private class BuchZeile(private val a: MainActivity) : LinearLayout(a) {
    private val cover = bildschirmCover(a, 8); private val name = a.text("", 15.5f, F.TEXT, zeilen = 2).apply { setLineSpacing(0f, 1.1f) }; private val wer = a.text("", 13f, F.MATT, zeilen = 1); private val info = a.text("", 13f, F.MATT, zeilen = 1); private val balken = Fortschritt(a); private var b: Buch? = null
    init { gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(20), a.dp(9), a.dp(4), a.dp(9)); descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        addView(cover, lp(a.dp(64), a.dp(64))); addView(a.senkrecht(name).apply { addView(wer, lp(VOLL, SOVIEL, o = a.dp(4))); addView(info, lp(VOLL, SOVIEL, o = a.dp(4))); addView(balken, lp(VOLL, a.dp(3), o = a.dp(7))) }, lp(0, SOVIEL, 1f, l = a.dp(14), r = a.dp(4)))
        addView(a.bild(R.drawable.i_mehr, "Mehr", F.MATT, 48, 14) { b?.let { buchMenue(a, it, true) } }) }
    fun setzen(x: Buch) { b = x; val pc = App.podcasts; val fertig = pc.fertig(x); val an = pc.angefangen(x); val laeuft = a.sp.titel?.albumId == x.id
        name.neu(x.name); name.setTextColor(if (laeuft) F.GOLD else if (fertig) F.MATT else F.TEXT); wer.neu(x.autor); wer.da(x.autor.isNotEmpty()); cover.alpha = if (fertig) 0.5f else 1f
        val s = if (fertig) "Fertig" else if (an) restText(x) else listOf(if (x.kapitel.size > 1) kapitelText(x.kapitel.size) else "", laengeText(x)).filter { it.isNotEmpty() }.joinToString(" · ")
        info.neu(s); info.setTextColor(if (fertig || an) F.GOLD else F.MATT); balken.da(an); balken.setzen(pc.anteil(x)); App.bilder.zeigen(cover, x.cover, x.name, a.dp(64)); contentDescription = listOf(x.name, x.autor, s).filter { it.isNotEmpty() }.joinToString(", ") }
}

class HoerbuchSeite(a: MainActivity) : Seite(a), TitelSicht {
    private var l = emptyList<Buch>(); private var oben: Buch? = null; private val kopf = a.senkrecht(); private val nichts = a.senkrecht()
    private val ad = object : BaseAdapter() { override fun getCount() = l.size; override fun getItem(i: Int) = l[i]; override fun getItemId(i: Int) = i.toLong(); override fun getView(i: Int, alt: View?, e: ViewGroup): View = (alt as? BuchZeile ?: BuchZeile(a)).apply { setzen(l[i]) } }
    // das Buch, das gerade dran ist, groß: ein Tipp, und es geht weiter
    private val cover = bildschirmCover(a, 12); private val name = a.text("", 18f, F.TEXT, MITTEL, 3); private val stelle = a.text("", 14f, F.GOLD, zeilen = 1); private val rest = a.text("", 13f, F.MATT, zeilen = 1); private val balken = Fortschritt(a); private val play = ImageView(a).apply { farbe(F.GRUND); val p = a.dp(12); setPadding(p, p, p, p); background = flaeche(F.GOLD, a.dp(24).toFloat()) }
    private val karte = a.senkrecht().apply { val r = a.dp(18).toFloat(); background = tippbar(flaeche(F.FLAECHE, r, 0x55C9A961, a.dp(1)), r); setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(14)); isFocusable = true; setOnClickListener { oben?.let { buchWeiter(a, it) } }; setOnLongClickListener { oben?.let { buchMenue(a, it, true) }; true }
        addView(a.waagrecht().apply { addView(cover, lp(a.dp(116), a.dp(116))); addView(a.senkrecht(name).apply { addView(stelle, lp(VOLL, SOVIEL, o = a.dp(8))); addView(a.waagrecht().apply { addView(rest, lp(0, SOVIEL, 1f)); addView(play, lp(a.dp(48), a.dp(48))) }, lp(VOLL, SOVIEL, o = a.dp(2))) }, lp(0, SOVIEL, 1f, l = a.dp(16))) }); addView(balken, lp(VOLL, a.dp(4), o = a.dp(14))) }
    private val titel = a.text("Alle Hörbücher", 17f, F.TEXT, MITTEL).apply { setPadding(a.dp(20), a.dp(22), a.dp(20), a.dp(8)) }
    private val nx = Nextory(a) { nextoryNeu() }; private val nxText = a.text("", 14f, F.TEXT, zeilen = 1); private val nxPlay = a.bild(R.drawable.i_play, "Nextory abspielen", F.GOLD, 44, 11) { nx.umschalten() }
    private val nxKarte = a.waagrecht().apply { val r = a.dp(14).toFloat(); background = tippbar(flaeche(F.FLAECHE, r), r); setPadding(a.dp(14), a.dp(4), a.dp(4), a.dp(4)); minimumHeight = a.dp(52); isFocusable = true; setOnClickListener { nextoryAuf(a) }; addView(nxText, lp(0, SOVIEL, 1f)); addView(nxPlay); visibility = View.GONE }
    private fun nextoryNeu() { nxKarte.da(nx.installiert); val t = nx.titel; nxText.neu(if (t.isEmpty()) "Nextory öffnen" else "Nextory: $t"); nxPlay.da(t.isNotEmpty()); nxPlay.setImageResource(if (nx.laeuft) R.drawable.i_pause else R.drawable.i_play); nxPlay.contentDescription = if (nx.laeuft) "Nextory anhalten" else "Nextory abspielen"; nxKarte.contentDescription = nxText.text }
    private val dazu = a.knopf("Kaufen oder hinzufügen", bild = R.drawable.i_plus) { buchDazu(a) }
    override fun bauen(): View { kopf.addView(karte, lp(VOLL, SOVIEL, l = a.dp(16), o = a.dp(4), r = a.dp(16))); kopf.addView(nxKarte, lp(VOLL, SOVIEL, l = a.dp(16), o = a.dp(10), r = a.dp(16))); kopf.addView(titel); kopf.addView(nichts); kopf.addView(dazu, lp(VOLL, SOVIEL, l = a.dp(20), o = a.dp(6), r = a.dp(20), u = a.dp(10)))
        kopf.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener { override fun onViewAttachedToWindow(v: View) { if (nx.installiert) nx.verbinden(); nextoryNeu() }; override fun onViewDetachedFromWindow(v: View) = nx.trennen() })
        return a.senkrecht(kopfzeile(a, "Hörbücher", true, a.bild(R.drawable.i_uhr, "Tempo") { tempoBlatt(a) }, a.bild(R.drawable.i_kiste, "Eigene Hörbücher") { a.auf(BuchOrdner(a)) }, a.bild(R.drawable.i_plus, "Hörbuch suchen") { a.auf(BuchSuche(a)) })).apply {
            addView(listenSicht(a).apply { addHeaderView(kopf, null, false); adapter = ad; setOnItemClickListener { _, _, i, _ -> l.getOrNull(i - 1)?.let { a.auf(BuchSeite(a, it)) } }; setOnItemLongClickListener { _, _, i, _ -> l.getOrNull(i - 1)?.let { buchMenue(a, it, true) }; true } }, lp(VOLL, 0, 1f)) } }
    override fun spielerNeu() = auffrischen()
    override fun auffrischen() { val pc = App.podcasts; l = pc.buecher().sortedBy { if (pc.fertig(it)) 1 else 0 }; ad.notifyDataSetChanged(); val b = l.firstOrNull { pc.angefangen(it) || it.id == a.sp.titel?.albumId && !pc.fertig(it) }; oben = b
        karte.da(b != null); titel.da(l.isNotEmpty())
        if (b != null) { val i = pc.weiterBei(b); val spielt = a.sp.spielt && a.sp.titel?.albumId == b.id; name.neu(b.name); stelle.neu(if (b.kapitel.size > 1) "Kapitel ${i + 1} von ${b.kapitel.size}" else b.kapitel.getOrNull(i)?.let { k -> a.bib.stelle(k.id).let { if (it > 0) "bei ${zeitText(it)}" else "" } } ?: ""); rest.neu(restText(b)); balken.setzen(pc.anteil(b)); App.bilder.zeigen(cover, b.cover, b.name, 480); play.setImageResource(if (spielt) R.drawable.i_pause else R.drawable.i_play); play.alpha = if (spielt) 0.6f else 1f
            karte.contentDescription = if (spielt) "Läuft: ${b.name}" else "Weiterhören: ${b.name}, ${stelle.text}" }
        if (l.isEmpty()) { if (nichts.childCount == 0) nichts.addView(leer(a, R.drawable.i_buch, "Noch keine Hörbücher", "Tausende freie Hörbücher warten im Archiv von LibriVox. Oder du legst eigene Dateien in den Ordner „Audiobooks“ – dann stehen sie von allein hier.",
            a.senkrecht(a.knopf("Freie Hörbücher suchen", true, R.drawable.i_suche) { a.auf(BuchSuche(a)) }).apply { addView(a.knopf("Eigene Hörbücher", bild = R.drawable.i_kiste) { a.auf(BuchOrdner(a)) }, lp(VOLL, SOVIEL, o = a.dp(10))) })) } else nichts.removeAllViews() }
}

// ------------------------------------------------------------------ Ein Buch
/** [von] kommt aus dem Regal oder, noch ohne Kapitel, aus der Suche: Dann holt die Seite sie erst. */
class BuchSeite(a: MainActivity, private val von: Buch) : Seite(a), TitelSicht {
    private var geholt: Buch? = von.takeIf { it.kapitel.isNotEmpty() }; private var holt = false; private var fehler = ""
    private val liste = FolgenListe(a, false); private val cover = bildschirmCover(a, 14); private val name = a.text(von.name, 20f, F.TEXT, MITTEL, 4); private val autor = a.text(von.autor, 14f, F.GOLD, zeilen = 2); private val laenge = a.text("", 13f, F.MATT, zeilen = 2)
    private val info = a.text("", 13f, F.MATT, zeilen = 4).apply { setLineSpacing(0f, 1.2f); setOnClickListener { maxLines = if (maxLines == 4) 300 else 4 } }; private val zahl = a.text("", 13f, F.MATT).apply { setLineSpacing(0f, 1.2f) }; private val balken = Fortschritt(a)
    private val play = a.knopf("Von Anfang an", true, R.drawable.i_play) { buch()?.let { buchWeiter(a, it) } }; private val lade = a.knopf("Offline laden", bild = R.drawable.i_laden) { ladeKnopf() }; private val nochmal = a.knopf("Nochmal versuchen", bild = R.drawable.i_neu) { holen() }
    // ein Buch in einer einzigen Datei (M4B): seine eingebauten Kapitel stehen unter der Zeile
    private var innen = emptyList<Kapitel>(); private var innenVon = ""; private val fuss = a.senkrecht(); private val innenZeilen = ArrayList<TextView>()
    private fun innenHolen(t: Titel) { if (innenVon == t.id) return; innenVon = t.id; App.im { val k = App.podcasts.kapitel(t); App.oben { if (innenVon != t.id || k.size < 2) return@oben; innen = k; fuss.removeAllViews(); innenZeilen.clear()
        for (x in k) { val n = a.text(x.name, 15f, F.TEXT, zeilen = 2); innenZeilen += n; fuss.addView(a.waagrecht().apply { minimumHeight = a.dp(52); setPadding(a.dp(20), a.dp(6), a.dp(20), a.dp(6)); background = tippbar(null, 0f); isFocusable = true; contentDescription = "${x.name}, ab ${zeitText(x.ms)}"; addView(n, lp(0, SOVIEL, 1f, r = a.dp(12))); addView(a.text(zeitText(x.ms), 13f, F.MATT)); setOnClickListener { hinein(t, x.ms) } }) }
        auffrischen() } } }
    private fun hinein(t: Titel, ms: Long) { if (a.sp.titel?.id != t.id) buch()?.let { App.podcasts.buchSpielen(it, 0) }; if (a.sp.titel?.id == t.id) { a.sp.springeVonHand(ms); if (!a.sp.spielt) a.sp.weiter() } }
    private fun buch(): Buch? = App.podcasts.buch(von.id)?.takeIf { it.kapitel.isNotEmpty() } ?: geholt
    override fun bauen(): View { val kopf = a.senkrecht(a.waagrecht().apply { addView(cover, lp(a.dp(124), a.dp(124))); addView(a.senkrecht(name, autor.apply { setPadding(0, a.dp(6), 0, a.dp(6)) }, laenge), lp(0, SOVIEL, 1f, l = a.dp(16))) }).apply { setPadding(a.dp(20), a.dp(6), a.dp(16), a.dp(6))
            addView(balken, lp(VOLL, a.dp(4), o = a.dp(16))); addView(play, lp(VOLL, a.dp(50), o = a.dp(14))); addView(lade, lp(VOLL, SOVIEL, o = a.dp(8))); addView(info, lp(VOLL, SOVIEL, o = a.dp(14))); addView(zahl, lp(VOLL, SOVIEL, o = a.dp(16), u = a.dp(4))); addView(nochmal, lp(SOVIEL, SOVIEL, o = a.dp(8))) }
        return a.senkrecht(kopfzeile(a, "", true, a.bild(R.drawable.i_uhr, "Tempo") { tempoBlatt(a) }, a.bild(R.drawable.i_mehr, "Mehr") { buch()?.let { buchMenue(a, it, false) } ?: a.sp.hinweis("Einen Moment, die Kapitel kommen noch") })).apply {
            addView(listenSicht(a).apply { addHeaderView(kopf, null, false); addFooterView(fuss, null, false); adapter = liste; setOnItemClickListener { _, _, i, _ -> kapitel(i - 1) }; setOnItemLongClickListener { _, _, i, _ -> liste.l.getOrNull(i - 1)?.let { folgenMenue(a, it, false) }; true } }, lp(VOLL, 0, 1f)) } }
    private fun kapitel(i: Int) { val b = buch() ?: return; val t = b.kapitel.getOrNull(i) ?: return; if (a.sp.titel?.id == t.id) { if (!a.sp.spielt) a.sp.weiter(); a.spielerAuf() } else App.podcasts.buchSpielen(b, i) }
    override fun gezeigt() { if (buch() == null) holen() }
    private fun holen() { if (holt || von.eigen) return; holt = true; fehler = ""; auffrischen(); App.im { val r = try { App.podcasts.buchHolen(von.seite.substringAfterLast('/')) } catch (e: Exception) { fehler = if (e is QuellFehler) e.message!! else "Das Hörbuch-Archiv antwortet nicht"; null }
        App.oben { holt = false; if (r != null) { geholt = r; App.echo("Buch ${r.name}: ${r.kapitel.size} Kapitel") }; auffrischen() } } }
    private fun ladeKnopf() { val b = buch() ?: return; if (b.kapitel.all { a.bib.istOffline(it) }) a.sp.hinweis("Liegt schon ganz auf dem Handy") else if (App.lader.auftraege.any { it.album == b.id && it.fehler.isEmpty() }) a.auf(LadeSeite(a)) else buchLaden(a, b) }
    override fun spielerNeu() = auffrischen()
    override fun auffrischen() { val pc = App.podcasts; val b = buch(); val x = b ?: von; name.neu(x.name); autor.neu(x.autor); autor.da(x.autor.isNotEmpty()); App.bilder.zeigen(cover, x.cover.ifEmpty { von.cover }, x.name, 480); info.neu(x.info); info.da(x.info.isNotEmpty())
        play.da(b != null); lade.da(b != null && !b.eigen); nochmal.da(fehler.isNotEmpty()); liste.setzen(b?.kapitel ?: emptyList())
        if (b == null) { balken.da(false); laenge.neu(""); zahl.neu(if (holt) "Kapitel werden geholt …" else fehler); return }
        val an = pc.angefangen(b); val fertig = pc.fertig(b); val i = pc.weiterBei(b); balken.da(an); balken.setzen(pc.anteil(b)); val dran = a.sp.titel?.albumId == b.id && a.sp.spielt
        play.knopfText(if (dran) "Läuft gerade" else if (fertig) "Nochmal von vorn" else if (!an) "Von Anfang an" else if (b.kapitel.size > 1) "Weiterhören · Kapitel ${i + 1}" else "Weiterhören ab ${zeitText(a.bib.stelle(b.kapitel[i].id))}")
        laenge.neu(if (fertig) "Fertig" else if (an) restText(b) else laengeText(b)); val g = b.kapitel.count { it.id in pc.gehoert }; if (b.kapitel.size == 1) innenHolen(b.kapitel[0])
        if (innen.isNotEmpty()) { val hier = if (a.sp.titel?.id == innenVon) a.sp.positionMs else a.bib.stelle(innenVon); val j = if (hier > 0 || a.sp.titel?.id == innenVon) Kapitelwerk.bei(innen, hier) else -1; innenZeilen.forEachIndexed { n, z -> z.setTextColor(if (n == j) F.GOLD else F.TEXT) } }
        zahl.neu(if (innen.isNotEmpty()) "1 Datei · ${kapitelText(innen.size)}" else kapitelText(b.kapitel.size) + if (g > 0) " · $g gehört" else "")
        val auftrag = App.lader.auftraege.firstOrNull { it.album == b.id }; val da = b.kapitel.count { a.bib.istOffline(it) }
        lade.knopfText(if (da == b.kapitel.size) "Offline da" else if (auftrag == null) (if (da == 0) "Offline laden" else "Rest offline laden") else if (auftrag.fehler.isNotEmpty()) "Nochmal laden" else App.lader.stand?.takeIf { it.name == auftrag.name }?.let { "Lädt … ${it.prozent} %" } ?: "Wartet") }
}

// ------------------------------------------------------------------ Suche im freien Archiv
class BuchSuche(a: MainActivity, private val anfang: String = "") : Seite(a) {
    private val f = a.feld("", "Titel oder Autor", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); private var l = listOf<BuchFund>(); private val da = HashSet<String>()
    private var nr = 0; private var frage = ""; private var neueste = false; private var seite = 0; private var mehr = true; private var holt = false; private var pech = false
    private val sprachen = listOf("de" to "Deutsch", "en" to "Englisch", "" to "Alle").map { (k, n) -> k to a.chip(n, false) { if (a.e.buchSprache != k) { a.e.buchSprache = k; neu() } } }
    private val folgen = listOf(false to "Beliebt", true to "Neu").map { (k, n) -> k to a.chip(n, false) { if (neueste != k) { neueste = k; neu() } } }
    private val stand = a.text("", 14f, F.MATT).apply { gravity = Gravity.CENTER; minHeight = a.dp(72); setPadding(a.dp(28), a.dp(16), a.dp(28), a.dp(16)); setLineSpacing(0f, 1.25f); setOnClickListener { if (pech) laden() } }; private lateinit var sicht: Liste
    private val ad = object : BaseAdapter() { override fun getCount() = l.size; override fun getItem(i: Int) = l[i]; override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, alt: View?, e: ViewGroup): View { val z = alt as? LinearLayout ?: a.waagrecht().apply { setPadding(a.dp(20), a.dp(8), a.dp(16), a.dp(8)); addView(bildschirmCover(a, 8), lp(a.dp(60), a.dp(60))); addView(a.senkrecht(a.text("", 15.5f, F.TEXT, zeilen = 2), a.text("", 13f, F.MATT, zeilen = 1).apply { setPadding(0, a.dp(4), 0, 0) }), lp(0, SOVIEL, 1f, l = a.dp(14), r = a.dp(8))); addView(ImageView(a).apply { setImageResource(R.drawable.i_haken); farbe(F.GOLD) }, lp(a.dp(20), a.dp(20))) }
            val b = l[i]; val ms = Rss.dauer(b.dauer); val im = App.podcasts.regal.any { it.id == Buecher.kennung(b.kennung) }; App.bilder.zeigen(z.getChildAt(0) as ImageView, b.cover, b.name, a.dp(60)); (z.getChildAt(1) as LinearLayout).let { (it.getChildAt(0) as TextView).text = b.name; (it.getChildAt(1) as TextView).text = listOf(if (ms > 0) Buecher.zeitGrob(ms) else "", b.autor).filter { it.isNotEmpty() }.joinToString(" · ") }
            z.getChildAt(2).visibility = if (im) View.VISIBLE else View.GONE; z.contentDescription = "${b.name} von ${b.autor}" + if (im) ", im Regal" else ""; return z } }
    private val ruhe = Runnable { if (f.text.toString().trim() != frage) neu() }
    override fun bauen(): View { if (anfang.isNotEmpty()) f.setText(anfang); f.imeOptions = EditorInfo.IME_ACTION_SEARCH or OHNE_VOLLBILD; f.setOnEditorActionListener { _, _, _ -> App.haupt.removeCallbacks(ruhe); a.tastaturWeg(); ruhe.run(); true }
        f.addTextChangedListener(object : android.text.TextWatcher { override fun afterTextChanged(s: android.text.Editable?) { App.haupt.removeCallbacks(ruhe); App.haupt.postDelayed(ruhe, 800) }; override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}; override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {} })
        val kopf = a.senkrecht(a.menueZeile(R.drawable.i_teilen, "vorleser.net: rund 700 deutsche Hörbücher", "im Browser laden, danach hier als eigenes Hörbuch führen") { try { a.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.vorleser.net"))) } catch (_: Exception) { a.sp.hinweis("Kein Browser gefunden") } },
            a.text("Von Freiwilligen eingelesen, gemeinfrei in den USA; in Deutschland kann bei einzelnen Büchern noch Schutz bestehen.", 12f, F.MATT).apply { setPadding(a.dp(20), a.dp(4), a.dp(20), a.dp(10)); setLineSpacing(0f, 1.2f) })
        sicht = listenSicht(a).apply { addHeaderView(kopf, null, false); addFooterView(stand, null, false); adapter = ad; setOnItemClickListener { _, _, i, _ -> l.getOrNull(i - 1)?.let { b -> val id = Buecher.kennung(b.kennung); a.auf(BuchSeite(a, App.podcasts.buch(id) ?: Buch(id, b.name, b.autor, b.cover, "", emptyList(), "https://archive.org/details/${b.kennung}"))) } }; setOnItemLongClickListener { _, _, i, _ -> l.getOrNull(i - 1)?.let { b -> mehrVonAutor(a, b.name, b.autor, true) }; true }
            setOnScrollListener(object : AbsListView.OnScrollListener { override fun onScrollStateChanged(v: AbsListView, s: Int) { if (s == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) a.tastaturWeg() }; override fun onScroll(v: AbsListView, erste: Int, sichtbar: Int, alle: Int) { if (l.isNotEmpty() && mehr && !pech && erste + sichtbar > alle - 14) laden() } }) }
        return a.senkrecht(a.waagrecht().apply { setPadding(a.dp(4), a.dp(8), a.dp(16), a.dp(8)); addView(a.bild(R.drawable.i_links, "Zurück") { a.zurueck() }); addView(f, lp(0, SOVIEL, 1f)) },
            a.reihe(sprachen.map { it.second } + a.text("", 14f).apply { minWidth = a.dp(10) } + folgen.map { it.second }, 20).apply { setPadding(paddingLeft, a.dp(4), paddingRight, a.dp(8)) }).apply { addView(sicht, lp(VOLL, 0, 1f)) } }
    override fun gezeigt() { if (seite == 0 && !holt) neu() }
    override fun auffrischen() = ad.notifyDataSetChanged()
    /** Andere Frage: von vorn. Antworten auf die alte Frage zählen ab jetzt nicht mehr. */
    private fun neu() { nr++; frage = f.text.toString().trim(); l = emptyList(); da.clear(); seite = 0; mehr = true; holt = false; for ((k, c) in sprachen) c.chipAn(k == a.e.buchSprache); for ((k, c) in folgen) c.chipAn(k == neueste); ad.notifyDataSetChanged(); sicht.setSelection(0); laden() }
    private fun laden() { if (holt || !mehr) return; holt = true; pech = false; val n = nr; val s = seite + 1; val q = frage; val sprache = a.e.buchSprache; val ne = neueste; stand.text = if (s == 1) "Sucht …" else "Lädt weitere …"
        App.im { var fehler = ""; val r = try { App.podcasts.buchSuche(q, sprache, ne, s) } catch (e: Exception) { fehler = if (e is QuellFehler) e.message!! else "Das Hörbuch-Archiv antwortet nicht"; null }
            App.oben { if (n != nr) return@oben; holt = false
                if (r == null) { pech = true; stand.text = "$fehler. Zum Wiederholen tippen."; App.echo("Buchsuche Fehler $fehler"); return@oben }
                seite = s; mehr = r.second; l = l + r.first.filter { da.add(it.kennung) }; ad.notifyDataSetChanged(); App.echo("Buchsuche „$q“ Seite $s: ${l.size} Treffer")
                stand.text = if (l.isEmpty()) "Nichts gefunden." + (if (sprache.isEmpty()) " Vielleicht anders geschrieben?" else " Vielleicht anders geschrieben, oder es gibt das Buch nur in einer anderen Sprache („Alle“).") else if (mehr) "" else "Das waren alle." } } }
}

// ------------------------------------------------------------------ Eigene Hörbücher
/** Alle Ordner mit Ton auf dem Handy zum An- und Abwählen. */
class BuchOrdner(a: MainActivity) : Seite(a) {
    private class O(val ort: String, val pfade: List<String>, val dauer: Long, val an: Int, val fest: Boolean) { val name get() = ort.substringAfterLast('/') }
    private var l = listOf<O>(); private var von: Any? = null; private var nr = 0; private val gleich = HashMap<String, Boolean>(); private val nichts = a.senkrecht()
    private val ad = object : BaseAdapter() { override fun getCount() = l.size; override fun getItem(i: Int) = l[i]; override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, alt: View?, e: ViewGroup): View { val z = alt as? LinearLayout ?: a.waagrecht().apply { minimumHeight = a.dp(66); setPadding(a.dp(20), a.dp(9), a.dp(20), a.dp(9)); addView(ImageView(a), lp(a.dp(22), a.dp(22), r = a.dp(18))); addView(a.senkrecht(a.text("", 16f, zeilen = 1), a.text("", 13f, F.MATT, zeilen = 2).apply { setPadding(0, a.dp(4), 0, 0); setLineSpacing(0f, 1.1f) }), lp(0, SOVIEL, 1f, r = a.dp(12))); addView(ImageView(a).apply { setImageResource(R.drawable.i_haken); farbe(F.GOLD) }, lp(a.dp(22), a.dp(22))) }
            val o = l[i]; val an = an(o); (z.getChildAt(0) as ImageView).let { it.setImageResource(if (an) R.drawable.i_buch else R.drawable.i_note); it.farbe(if (an) F.GOLD else F.MATT) }
            val teil = o.an in 1 until o.pfade.size && o.ort !in gleich; val wo = o.ort.substringBeforeLast('/').replace("/storage/emulated/0", "").trim('/').replace("/", " › ")
            (z.getChildAt(1) as LinearLayout).let { (it.getChildAt(0) as TextView).apply { text = o.name; setTextColor(if (an) F.GOLD else F.TEXT) }; (it.getChildAt(1) as TextView).text = listOf(if (o.pfade.size == 1) "1 Datei" else "${o.pfade.size} Dateien", Buecher.zeitGrob(o.dauer), if (o.fest) "zählt von allein" else if (teil) "${o.an} davon als Hörbuch" else "", wo).filter { it.isNotEmpty() }.joinToString(" · ") }
            z.getChildAt(2).apply { visibility = if (an) View.VISIBLE else View.INVISIBLE; alpha = if (o.fest) 0.5f else 1f }; z.contentDescription = "${o.name}, ${if (an) "Hörbuch" else "Musik"}"; return z } }
    private fun an(o: O) = gleich[o.ort] ?: (o.an == o.pfade.size)
    override fun bauen(): View { val kopf = a.senkrecht(a.text("Was im Ordner „Audiobooks“ liegt, zählt von allein als Hörbuch. Liegt es woanders, tippe hier den Ordner an: Er steht dann im Regal statt bei der Musik, und Mukke merkt sich deine Stelle. Einzelne Alben und Titel gehen auch über ihr Menü, „Als Hörbuch führen“.", 14f, F.MATT).apply { setPadding(a.dp(20), a.dp(2), a.dp(20), a.dp(14)); setLineSpacing(0f, 1.25f) }, nichts)
        return a.senkrecht(kopfzeile(a, "Eigene Hörbücher", true)).apply { addView(listenSicht(a).apply { addHeaderView(kopf, null, false); adapter = ad; setOnItemClickListener { _, _, i, _ -> l.getOrNull(i - 1)?.let { tipp(it) } } }, lp(VOLL, 0, 1f)) } }
    private fun tipp(o: O) { if (o.fest) { a.sp.hinweis("„Audiobooks“ zählt immer als Hörbuch"); return }; val pc = App.podcasts; val alt = pc.buchOrte(); val rest = alt - Buecher.orteVon(o.pfade, alt).toSet(); val an = !an(o); gleich[o.ort] = an; ad.notifyDataSetChanged()
        pc.buchOrteSetzen(if (an) rest + Buecher.orteFuer(o.pfade, l.flatMap { it.pfade }) else rest); App.echo("Ordner ${o.name} ${if (an) "Hörbuch" else "Musik"}")
        a.sp.hinweis(if (an) "„${o.name}“ steht jetzt bei den Hörbüchern" else "„${o.name}“ steht wieder bei der Musik") { gleich[o.ort] = !an; ad.notifyDataSetChanged(); pc.buchOrteSetzen(alt) } }
    override fun auffrischen() { val t = a.bib.titel; if (t === von) return; von = t; val n = ++nr
        App.im { val x = t.values.filter { (it.quelle == Quelle.LOKAL || it.quelle == Quelle.BUCH) && it.pfad.isNotEmpty() }.groupBy { Buecher.ordnerVon(it.pfad) }.map { (o, k) -> O(o, k.map { it.pfad }, k.sumOf { it.dauerMs }, k.count { it.quelle == Quelle.BUCH }, k.all { Buecher.vonAllein(it.pfad) }) }.sortedWith(compareBy({ it.name.lowercase() }, { it.ort }))
            App.oben { if (n != nr) return@oben; l = x; for (o in x) if (gleich[o.ort] == (o.an == o.pfade.size)) gleich -= o.ort; ad.notifyDataSetChanged()
                nichts.removeAllViews(); if (x.isEmpty()) nichts.addView(leer(a, R.drawable.i_kiste, "Keine Dateien gefunden", if (a.bib.darf()) "Kopier deine Hörbücher in den Ordner „Audiobooks“ auf dem Handy." else "Mukke darf noch nicht auf die Musik auf dem Handy zugreifen.", if (a.bib.darf()) null else a.knopf("Zugriff erlauben", true) { a.darfFragen() })) } } }
}
