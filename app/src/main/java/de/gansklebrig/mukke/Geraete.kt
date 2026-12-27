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
        override fun finde(r: LiedRef): String? { if (von !== bib.titel) { von = bib.titel; nach = bib.sichtbar(emptySet()).associate { Pair(it.schluessel, it.id) } }; return nach[r.schluessel] }
        override fun herzen() = App.db.favoritenZeit(); override fun herz(id: String, an: Boolean, zeit: Long) = bib.herzFern(id, an)
        override fun alben() = App.db.herzAlbenZeit(); override fun album(schluessel: String, an: Boolean) = bib.albumFern(schluessel, an)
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
        override fun fertig() { bib.listenLesen(); Widgets.zeichnen(App.ctx) }
    }

    @Synchronized private fun bereit(): Boolean {
        if (!an) return false; if (kern != null) return true
        if (App.pruefstand) GitHubAblage.HEIM = "http://10.0.2.2:4546"
        if (e.abGeraet.isEmpty()) e.abGeraet = java.util.UUID.randomUUID().toString().take(8); if (e.abName.isEmpty()) e.abName = android.os.Build.MODEL
        ort = when (e.abArt) { "github" -> GitHubAblage(e.abOrt, e.abSchluessel); else -> return false }
        val u = AbUebersetzer(Bestand1); val k = Abgleicher(e.abGeraet, e.abName, Geordnet(u))
        try { val m = Json.lesen(datei.readText()) as Map<*, *>; u.erinnern(m["u"] as String); k.erinnern(m["k"] as String) } catch (_: Exception) { }
        ueber = u; kern = k; return true }
    private fun sichern(k: String) { val neu = File(datei.path + ".neu"); neu.writeText("{\"u\":" + Json.text(ueber!!.merken()) + ",\"k\":" + Json.text(k) + "}"); neu.renameTo(datei) }

    // ---- Takt ----
    private var sichtbar = false; private val takt = Runnable { jetzt() }; private val gleich = Runnable { jetzt() }
    private val hoerer: () -> Unit = { App.haupt.removeCallbacks(gleich); App.haupt.postDelayed(gleich, 2000) }          // etwas hat sich geändert: gleich abgeben
    fun zeigt(v: Boolean) { if (v == sichtbar) return; sichtbar = v; if (v) bib.hoerer += hoerer else bib.hoerer -= hoerer; if (an) jetzt() }
    private fun weiter() { App.haupt.removeCallbacks(takt); if (an && (sichtbar || App.spieler.spielt)) App.haupt.postDelayed(takt, if (fehler.isEmpty()) 20_000 else 60_000) }

    fun jetzt(fertig: (String?) -> Unit = {}) { if (!an) return; if (!laeuft.compareAndSet(false, true)) { nochmal.set(true); return }
        App.lang { val f = lauf(); laeuft.set(false); App.oben { fertig(f); weiter(); if (nochmal.getAndSet(false)) hoerer() } } }
    /** Ein Durchgang (Hintergrund); null = gut. */
    fun lauf(): String? { try { bib.laden(); if (!bereit()) return null; val k = kern!!; val o = ort!!
            if (!App.quellen.netzDa()) { if (k.erfassen(Geordnet(ueber!!).stand())) sichern(k.merken()); return "Kein Internet" }
            val anders = k.abgleichen(o) { sichern(it) }; verlauf(o); fehler = ""; zuletzt = System.currentTimeMillis(); if (anders) { App.echo("Abgleich übernommen"); bib.melden() } else App.echo("Abgleich fertig"); return null
        } catch (x: Exception) { fehler = x.message ?: "Ging nicht"; App.echo("Abgleich Fehler $fehler"); return fehler } }

    private val fassungen = HashMap<String, String>()
    private fun verlauf(o: Ablage) { val j = System.currentTimeMillis(); if (j - verlaufZeit < 10 * 60_000) return; verlaufZeit = j; val meine = AbVerlauf.datei(e.abGeraet); val ab = e.abVerlaufAb.toLongOrNull() ?: 0; val fremd = ArrayList<Gehoert>()
        for ((d, f) in o.liste()) { if (!d.startsWith("verlauf-") || d == meine || !Regex("[\\w.-]+").matches(d)) continue; val hier = File(kiste, d); if (fassungen[d] != f || !hier.isFile) { hier.writeText(o.lesen(d)); fassungen[d] = f }; fremd += AbVerlauf.lesen(hier.readText()) }
        val s = fremd.mapTo(HashSet()) { AbVerlauf.schluessel(it) }; val nach = HashMap<String, String?>()
        val alt = App.db.verlauf(); val da = alt.mapTo(HashSet()) { AbVerlauf.schluessel(it) }
        val neu = Sicherungsregeln.verlauf(fremd.filter { it.zeit > ab && AbVerlauf.schluessel(it) !in da }, { bib.titel[it]?.name }, { g -> nach.getOrPut(g.kuenstler + "|" + g.name) { Bestand1.finde(LiedRef("", g.kuenstler, g.name, 0)) } }, j / 1000)
        if (neu.isNotEmpty()) App.db.verlaufDazu(neu)
        val t = AbVerlauf.schreiben(alt.filter { AbVerlauf.schluessel(it) !in s }); val h = File(kiste, meine); if (!h.isFile || h.readText() != t) { o.schreiben(meine, t); h.writeText(t) } }

    /** Der Verlauf wurde hier gelöscht: Von den anderen soll das Alte nicht wiederkommen. */
    fun verlaufGeloescht() { e.abVerlaufAb = "${System.currentTimeMillis() / 1000}" }
    /** Neuer Name: nur der Kern wird neu gebaut, der Stand bleibt. */
    @Synchronized fun neuerName() { kern = null; jetzt() }
    @Synchronized fun einrichten(art: String) { kern = null; ueber = null; ort = null; fehler = ""; e.abArt = art; datei.delete(); kiste.deleteRecursively(); fassungen.clear(); verlaufZeit = 0 }
}

fun geraeteBlatt(a: MainActivity) { val e = a.e
    if (Geraete.an) { val wer = Geraete.andere; val b = Blatt(a, "Geräte abgleichen", "Über GitHub: ${e.abOrt}" + "\n" + (if (Geraete.fehler.isNotEmpty()) Geraete.fehler else if (wer.isEmpty()) "Noch kein anderes Gerät dabei" else "Gleich mit: ${wer.joinToString(", ")}"))
        b.zeile(R.drawable.i_neu, "Jetzt abgleichen", if (Geraete.zuletzt > 0) "zuletzt " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMANY).format(java.util.Date(Geraete.zuletzt)) else "") { a.sp.hinweis("Gleicht ab …"); Geraete.jetzt { f -> a.sp.hinweis(f ?: "Alles auf dem gleichen Stand") } }
        b.zeile(R.drawable.i_stift, "Name dieses Handys", e.abName) { a.eingabeFeld("Name dieses Handys", e.abName, "z. B. Handy") { e.abName = it; Geraete.neuerName() } }
        b.zeile(R.drawable.i_zu, "Abgleich beenden") { a.frage("Abgleich beenden?", "Deine Listen und Herzen bleiben auf jedem Gerät, sie laufen ab dann nur getrennt weiter.", "Beenden") { Geraete.einrichten(""); e.abSchluessel = ""; } }.zeigen(); return }
    gitHubBlatt(a) }

private fun gitHubBlatt(a: MainActivity) { val e = a.e; val b = Blatt(a, "Geräte abgleichen", "Herzen, Playlists, Genres, Podcasts, „Weiterhören“ und Hörzeit sind dann auf Handy und PC gleich. Musikdateien und Passwörter werden nicht übertragen. Dafür legst du einmal ein privates GitHub-Repository und einen Schlüssel an; die Anleitung führt dich durch."); val o = a.feld(e.abOrt.ifEmpty { "gansklebrig/mukke-abgleich" }, "name/repository"); val s = a.feld("", "Schlüssel (github_pat_…)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); val t = a.text("", 14f, F.WARN)
    b.zeile(R.drawable.i_teilen, "Anleitung öffnen", bleibt = true) { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/gansklebrig/mukke/blob/main/ANLEITUNG.md#abgleich"))) }
    b.dazu(o).dazu(s).dazu(t).dazu(a.knopf("Verbinden", true) { t.text = "Prüft …"; val ort = o.text.toString().trim(); val k = s.text.toString().trim()
        App.lang { try { if (App.pruefstand) GitHubAblage.HEIM = "http://10.0.2.2:4546"; GitHubAblage(ort, k).pruefen(); App.oben { e.abOrt = ort; e.abSchluessel = k; Geraete.einrichten("github"); b.zu(); a.sp.hinweis("Gleicht zum ersten Mal ab …"); Geraete.jetzt { f -> a.sp.hinweis(f ?: "Abgleich läuft") } } } catch (x: Exception) { App.oben { t.text = x.message ?: "Ging nicht" } } } }).zeigen() }
