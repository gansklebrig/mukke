package de.gansklebrig.mukke

import android.content.Intent
import android.net.Uri
import android.text.InputType
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Hält dieses Handy mit den anderen Geräten gleich (Kern: Abgleich.kt). Läuft nur, solange die App zu sehen ist oder spielt, dazu im Hintergrund-Auftrag. */
object Geraete {
    private val e get() = App.einst; private val bib get() = App.bib
    val an: Boolean get() = e.abArt.isNotEmpty()
    /** Für die Anzeige. */
    @Volatile var fehler = ""; private set
    @Volatile var zuletzt = 0L; private set
    /** Was der laufende Durchgang gerade tut, und wie weit er ist; null = es läuft keiner. Kommt aus dem Hintergrund, darum auf den Haupt-Faden gelegt. */
    @Volatile var stand: Pair<String, Float>? = null; private set
    var standHoerer: ((Pair<String, Float>?) -> Unit)? = null
    private fun zeigeStand(s: String?, x: Float = 0f) { stand = s?.let { Pair(it, x) }; if (s == null) Taetigkeit.weg("abgleich") else Taetigkeit.setze("abgleich", "Abgleich: $s", x); App.oben { standHoerer?.invoke(stand) } }
    val andere: List<String> get() = kern?.andere ?: emptyList()

    private val datei get() = File(App.ctx.filesDir, "abgleich.json"); private val kiste get() = File(App.ctx.filesDir, "abgleich").apply { mkdirs() }
    private var kern: Abgleicher? = null; private var ueber: AbUebersetzer? = null; private var ort: Ablage? = null;
    private val laeuft = AtomicBoolean(false); private val nochmal = AtomicBoolean(false); private var verlaufZeit = 0L

    /** Lesen und Übernehmen immer auf dem Merk-Faden: Dann steht alles, was der Nutzer vorher getippt hat, schon in der Datenbank. */
    private class Geordnet(private val u: AbUebersetzer) : AbLokal {
        private fun <T> warte(f: () -> T): T { val t = java.util.concurrent.FutureTask(f); App.merken { t.run() }; return t.get() }
        override fun stand() = warte { u.stand() }; override fun zeit(schluessel: String) = u.zeit(schluessel)
        override fun vorbereiten(fremd: Map<String, Any?>) = warte { u.vorbereiten(fremd) }; override fun anwenden(neu: Map<String, Any?>) = warte { u.anwenden(neu) } }

    private object Bestand1 : AbBestand {
        private var von: Any? = null; private var nach: Map<String, String> = emptyMap(); private val aboZeit = HashMap<String, Long>()
        override fun titel(id: String) = bib.titel[id]
        override fun finde(r: LiedRef): String? { if (von !== bib.titel) { von = bib.titel; nach = bib.sichtbar(emptySet(), true).associate { Pair(it.schluessel, it.id) } }; return nach[r.schluessel] }
        override fun herzen() = App.db.favoritenZeit(); override fun herz(id: String, an: Boolean, zeit: Long) { App.db.favorit(id, an); herzNeu[id] = an }
        override fun alben() = App.db.herzAlbenZeit(); override fun album(schluessel: String, an: Boolean) { App.db.herzAlbum(schluessel, an); albumNeu[schluessel] = an }
        private var herzNeu = LinkedHashMap<String, Boolean>(); private var albumNeu = LinkedHashMap<String, Boolean>()
        override fun gemeinsam(f: () -> Unit) = App.db.gemeinsam(f)
        override fun listen() = App.db.listen().filter { it.herkunft == "eigen" }
        override fun listeNeu(name: String, titel: List<String>) = App.db.listeNeu(name, "eigen", titel)
        override fun listeSetzen(nr: Long, name: String, titel: List<String>) { App.db.listeName(nr, name); App.db.listeSetzen(nr, titel) }
        override fun listeWeg(nr: Long) = App.db.listeWeg(nr)
        override fun stellen() = App.db.stellen(); override fun stelle(id: String, ms: Long) = bib.stelleFern(id, ms)
        override fun abos() = App.podcasts.abos.associate { Pair(it.adresse, it.name) }
        override fun abo(adresse: String, an: Boolean) { val da = App.podcasts.abos.firstOrNull { it.adresse == adresse }
            if (!an) { da?.let { App.podcasts.abbestellen(it) }; return }; if (da != null) return
            val url = Rss.alsAdresse(adresse) ?: return; val j = System.currentTimeMillis(); if (j - (aboZeit[url] ?: 0) < 3600_000) return; aboZeit[url] = j          // antwortet er nicht, nicht alle paar Sekunden fragen
            App.lang { try { App.podcasts.abonnieren(App.podcasts.holen(url)) } catch (_: Exception) { } } }
        override fun gehoert() = App.podcasts.gehoert; override fun gehoert(id: String, an: Boolean) = App.podcasts.gehoertFern(id, an)
        override fun stile(): Map<String, Boolean> = Stile.vonHand(e.stilVonHand).flatMap { (a, m) -> m.map { Pair(a + "\t" + it.key, it.value) } }.toMap()
        override fun stil(k: String, an: Boolean?) { e.stilVonHand = Stile.vonHandSetzen(e.stilVonHand, k.substringBefore('\t'), k.substringAfter('\t'), an) }
        override fun fertig() { if (herzNeu.isNotEmpty() || albumNeu.isNotEmpty()) bib.herzenFern(herzNeu, albumNeu); herzNeu = LinkedHashMap(); albumNeu = LinkedHashMap(); bib.listenLesen(); bib.wegNeu(); Widgets.zeichnen(App.ctx) }
    }

    @Synchronized private fun bereit(): Boolean {
        if (!an) return false; if (kern != null) return true
        if (App.pruefstand) GitHubAblage.HEIM = "http://10.0.2.2:4546"
        if (e.abGeraet.isEmpty()) e.abGeraet = java.util.UUID.randomUUID().toString().take(8); if (e.abName.isEmpty()) e.abName = android.os.Build.MODEL
        ort = when (e.abArt) { "github" -> GitHubAblage(e.abOrt, e.abSchluessel); else -> return false }
        val u = AbUebersetzer(Bestand1); val k = Abgleicher(e.abGeraet, e.abName, Geordnet(u))
        try { val m = Json.lesen(datei.readText()) as Map<*, *>; u.erinnern(m["u"] as String); k.erinnern(m["k"] as String) } catch (_: Exception) { }
        k.schritt = { s, x -> zeigeStand(s, x) }; u.fortschritt = { zeigeStand("Übernimmt die Listen", 0.4f + 0.4f * it) }
        ueber = u; kern = k; return true }
    private fun sichern(k: String) { val neu = File(datei.path + ".neu"); neu.writeText("{\"u\":" + Json.text(ueber!!.merken()) + ",\"k\":" + Json.text(k) + "}"); neu.renameTo(datei) }

    // ---- Takt ----
    private var sichtbar = false; private val takt = Runnable { jetzt() }; private val gleich = Runnable { jetzt() }
    private val hoerer: () -> Unit = { App.haupt.removeCallbacks(gleich); App.haupt.postDelayed(gleich, 2000) }          // etwas hat sich geändert: gleich abgeben
    fun zeigt(v: Boolean) { if (v == sichtbar) return; sichtbar = v; if (v) bib.hoerer += hoerer else bib.hoerer -= hoerer; if (an) jetzt() }
    private fun weiter() { App.haupt.removeCallbacks(takt); if (an && (sichtbar || App.spieler.spielt)) App.haupt.postDelayed(takt, if (fehler.isEmpty()) 20_000 else 60_000) }

    fun jetzt(fertig: (String?) -> Unit = {}) { if (!an) return; if (!laeuft.compareAndSet(false, true)) { nochmal.set(true); return }
        App.lang { val f = lauf(); laeuft.set(false); zeigeStand(null); App.oben { fertig(f); weiter(); if (nochmal.getAndSet(false)) hoerer() } } }
    /** Ein Durchgang (Hintergrund); null = gut. */
    fun lauf(): String? { try { bib.laden(); if (UmzugHandy.offen) return "Wartet auf den Umzug"; if (!bereit()) return null; val k = kern!!; val o = ort!!
            if (!App.quellen.netzDa()) { if (k.erfassen(Geordnet(ueber!!).stand())) sichern(k.merken()); return "Kein Internet" }
            val anders = k.abgleichen(o) { sichern(it) }; zeigeStand("Hörzeit", 0.93f); verlauf(o); analysen(o); fehler = ""; zuletzt = System.currentTimeMillis(); if (anders) { App.echo("Abgleich übernommen"); bib.melden() } else App.echo("Abgleich fertig"); return null
        } catch (x: Exception) { fehler = x.message ?: "Ging nicht"; App.echo("Abgleich Fehler $fehler"); return fehler } }

    private val fassungen = HashMap<String, String>()
    private fun verlauf(o: Ablage) { val j = System.currentTimeMillis(); if (j - verlaufZeit < 10 * 60_000) return; verlaufZeit = j; val meine = AbVerlauf.datei(e.abGeraet); val ab = e.abVerlaufAb.toLongOrNull() ?: 0; val fremd = ArrayList<Gehoert>()
        for ((d, f) in o.liste()) { if (!d.startsWith("verlauf-") || d == meine || !Regex("[\\w.-]+").matches(d)) continue; val hier = File(kiste, d); if (fassungen[d] != f || !hier.isFile) { hier.writeText(o.lesen(d)); fassungen[d] = f }; fremd += AbVerlauf.lesen(hier.readText()) }
        val s = fremd.mapTo(HashSet()) { AbVerlauf.schluessel(it) }; val nach = HashMap<String, String?>()
        val alt = App.db.verlauf(); val da = alt.mapTo(HashSet()) { AbVerlauf.schluessel(it) }
        val neu = Sicherungsregeln.verlauf(fremd.filter { it.zeit > ab && AbVerlauf.schluessel(it) !in da }, { bib.titel[it]?.name }, { g -> nach.getOrPut(g.kuenstler + "|" + g.name) { Bestand1.finde(LiedRef("", g.kuenstler, g.name, 0)) } }, j / 1000)
        if (neu.isNotEmpty()) App.db.verlaufDazu(neu)
        val t = AbVerlauf.schreiben(alt.filter { AbVerlauf.schluessel(it) !in s }); val h = File(kiste, meine); if (!h.isFile || h.readText() != t) { o.schreiben(meine, t); h.writeText(t) } }

    private var analyseZeit = 0L; private var analyseZahl = -1; private var analyseGab = 0L
    /** Analysen der anderen Geräte übernehmen, eigene abgeben (selten: höchstens alle halbe Stunde nachsehen, alle sechs Stunden schreiben). */
    private fun analysen(o: Ablage) { val j = System.currentTimeMillis(); if (j - analyseZeit < 30 * 60_000) return; analyseZeit = j; val meine = AbAnalyse.datei(e.abGeraet); val fremd = HashMap<String, Angaben>()
        for ((d, f) in o.liste()) { if (!d.startsWith("analyse-") || d == meine || !Regex("[\\w.-]+").matches(d)) continue; val hier = File(kiste, d); if (fassungen[d] != f || !hier.isFile) { hier.writeText(o.lesen(d)); fassungen[d] = f }; for ((k, a) in AbAnalyse.lesen(hier.readText())) if ((fremd[k]?.stand ?: 0) < a.stand) fremd[k] = a }
        val l = bib.sichtbar(emptySet(), true); val neu = AbAnalyse.dazu(fremd, l) { bib.angaben(it) }; if (neu.isNotEmpty()) { bib.angabenFern(neu); App.echo("Analysen von anderen Geräten: ${neu.size}") }
        val eigen = AbAnalyse.eigene(l, fremd) { bib.angaben(it) }; val h = File(kiste, meine); if (eigen.isNotEmpty() && eigen.size != analyseZahl && (j - analyseGab > 6 * 3600_000 || !h.isFile)) { val t = AbAnalyse.schreiben(eigen); if (!h.isFile || h.readText() != t) { o.schreiben(meine, t); h.writeText(t) }; analyseZahl = eigen.size; analyseGab = j } }

    /** Der Verlauf wurde hier gelöscht: Von den anderen soll das Alte nicht wiederkommen. */
    fun verlaufGeloescht() { e.abVerlaufAb = "${System.currentTimeMillis() / 1000}" }
    /** Neuer Name: nur der Kern wird neu gebaut, der Stand bleibt. */
    @Synchronized fun neuerName() { kern = null; jetzt() }
    @Synchronized fun einrichten(art: String) { kern = null; ueber = null; ort = null; fehler = ""; e.abArt = art; datei.delete(); kiste.deleteRecursively(); fassungen.clear(); verlaufZeit = 0 }
}

fun geraeteBlatt(a: MainActivity) { val e = a.e
    if (Geraete.an) { val wer = Geraete.andere; val b = Blatt(a, "Geräte abgleichen", "Über GitHub: ${e.abOrt}" + "\n" + (if (Geraete.fehler.isNotEmpty()) Geraete.fehler else if (wer.isEmpty()) "Noch kein anderes Gerät dabei" else "Gleich mit: ${wer.joinToString(", ")}"))
        if (Geraete.stand != null) b.dazu(AbgleichBalken(a).apply { folgen() })
        b.zeile(R.drawable.i_neu, "Jetzt abgleichen", if (Geraete.zuletzt > 0) "zuletzt " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMANY).format(java.util.Date(Geraete.zuletzt)) else "") { a.sp.hinweis("Gleicht ab …"); Geraete.jetzt { f -> a.sp.hinweis(f ?: "Alles auf dem gleichen Stand") } }
        b.zeile(R.drawable.i_stift, "Name dieses Handys", e.abName) { a.eingabeFeld("Name dieses Handys", e.abName, "z. B. Handy") { e.abName = it; Geraete.neuerName() } }
        b.zeile(R.drawable.i_zu, "Abgleich beenden") { a.frage("Abgleich beenden?", "Deine Listen und Herzen bleiben auf jedem Gerät, sie laufen ab dann nur getrennt weiter.", "Beenden") { Geraete.einrichten(""); e.abSchluessel = ""; } }.zeigen(); return }
    gitHubBlatt(a) }

private fun gitHubBlatt(a: MainActivity) { val e = a.e; val b = Blatt(a, "Geräte abgleichen", "Herzen, Playlists, Genres, Podcasts, „Weiterhören“ und Hörzeit sind dann auf Handy und PC gleich. Musikdateien und Passwörter werden nicht übertragen. Dafür legst du einmal ein privates GitHub-Repository und einen Schlüssel an; die Anleitung führt dich durch."); val o = a.feld(e.abOrt.ifEmpty { "gansklebrig/mukke-abgleich" }, "name/repository"); val s = a.feld("", "Schlüssel (github_pat_…)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); val t = a.text("", 14f, F.WARN)
    b.zeile(R.drawable.i_teilen, "Anleitung öffnen", bleibt = true) { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/gansklebrig/mukke/blob/main/ANLEITUNG.md#abgleich"))) }
    val bal = AbgleichBalken(a).apply { visibility = android.view.View.GONE }; var laeuft = false
    b.dazu(o).dazu(s).dazu(t).dazu(bal).dazu(a.knopf("Verbinden", true) { if (laeuft) return@knopf; laeuft = true; t.setTextColor(F.MATT); t.text = "Prüft den Schlüssel …"; val ort = o.text.toString().trim(); val k = s.text.toString().trim(); fun schief(m: String) { laeuft = false; bal.visibility = android.view.View.GONE; t.setTextColor(F.WARN); t.text = m }
        App.lang { try { if (App.pruefstand) GitHubAblage.HEIM = "http://10.0.2.2:4546"; GitHubAblage(ort, k).pruefen(); App.oben { e.abOrt = ort; e.abSchluessel = k; Geraete.einrichten("github"); t.text = "Der erste Abgleich kann etwas dauern. Du kannst das Blatt schließen und weiter Musik hören."; bal.visibility = android.view.View.VISIBLE; bal.folgen(); a.sp.hinweis("Gleicht zum ersten Mal ab …")
            Geraete.jetzt { f -> if (f == null) { b.zu(); a.sp.hinweis("Alles auf dem gleichen Stand") } else { schief(f); a.sp.hinweis(f) } } } } catch (x: Exception) { App.oben { schief(x.message ?: "Ging nicht") } } } }).zeigen() }

/** Schmaler Balken mit Text darüber; folgt dem laufenden Durchgang, solange er zu sehen ist. */
class AbgleichBalken(a: MainActivity) : android.widget.LinearLayout(a) { private val t = a.text("", 13f, F.TEXT); private val b = android.widget.ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(F.GOLD); progressBackgroundTintList = android.content.res.ColorStateList.valueOf(F.LINIE) }
    private val h: (Pair<String, Float>?) -> Unit = { s -> if (s != null) { val p = (s.second * 100).toInt(); t.text = "${s.first} · $p %"; b.setProgress((s.second * 1000).toInt(), true); contentDescription = "Abgleich $p Prozent" } }
    init { orientation = VERTICAL; val r = (12 * resources.displayMetrics.density).toInt(); setPadding(0, r, 0, r); addView(t); addView(b, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
    fun folgen() { Geraete.standHoerer = h; h(Geraete.stand ?: Pair("Fragt GitHub", 0f)) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); if (Geraete.standHoerer === h) Geraete.standHoerer = null } }
