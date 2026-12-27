package de.gansklebrig.mukke

import android.content.Intent
import android.net.Uri
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** Anmeldung und Listen – die Listen nur, solange die App läuft. */
object ScSitzung {
    private var zugang: ScZugang? = null
    val listen = java.util.concurrent.ConcurrentHashMap<String, List<ScEintrag>>()
    private val e get() = App.einst
    val verbunden: Boolean get() = e.scErneuern.isNotEmpty()
    init { if (App.pruefstand) { SoundCloud.API = "http://10.0.2.2:4545"; SoundCloud.AMT = SoundCloud.API } }
    private fun sc() = SoundCloud(e.scKennung, e.scGeheim)

    @Synchronized private fun schluessel(): String {
        zugang?.let { if (it.bis > System.currentTimeMillis()) return it.zugang }
        return try { sc().erneuern(e.scErneuern).also { merken(it) }.zugang } catch (x: ScAbgemeldet) { vergessen(); throw x }
    }
    private fun merken(z: ScZugang) { zugang = z; if (z.erneuern.isNotEmpty()) e.scErneuern = z.erneuern }
    private fun vergessen() { zugang = null; e.scErneuern = ""; listen.clear() }

    fun beginnen(a: MainActivity, kennung: String, geheim: String) {
        e.scKennung = kennung; e.scGeheim = geheim; e.scStand = SoundCloud.zufall(); e.scPruef = SoundCloud.zufall(); if (App.pruefstand) App.echo("SoundCloud Stand ${e.scStand}")
        a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sc().anmeldeAdresse(e.scStand, e.scPruef))))
    }
    /** Rückkehr aus dem Browser (mukke://soundcloud?code=…&state=…). */
    fun zurueck(a: MainActivity, u: Uri) {
        val stand = e.scStand; val pruef = e.scPruef; e.scStand = ""; e.scPruef = ""
        val code = u.getQueryParameter("code")
        if (stand.isEmpty() || u.getQueryParameter("state") != stand) { a.sp.hinweis("Diese SoundCloud-Anmeldung kam nicht von Mukke"); return }
        if (code.isNullOrEmpty()) { a.sp.hinweis("SoundCloud-Anmeldung abgebrochen"); return }
        a.sp.hinweis("Verbindet mit SoundCloud …")
        App.im { val f = try { val z = sc().tauschen(code, pruef); synchronized(this) { merken(z) }; e.scName = sc().name(z.zugang); null } catch (x: Exception) { x.message ?: "Ging nicht" }
            App.oben { if (f != null) a.sp.hinweis(f) else { a.sp.hinweis("Verbunden als ${e.scName}"); if (a.oben() !is SoundCloudSeite) a.auf(SoundCloudSeite(a)) else a.oben()?.gezeigt(); a.oben()?.auffrischen() } } }
    }
    fun trennen() { val z = zugang; vergessen(); e.scName = ""; if (z != null) App.im { sc().trennen(z.zugang) } }

    /** Lädt seitenweise; [stand] bekommt nach jeder Seite alles bisher Geladene. Hintergrund-Faden. */
    fun laden(was: String, stand: (List<ScEintrag>) -> Unit) {
        val alle = ArrayList<ScEintrag>()
        for (start in when (was) { "likes" -> listOf(SoundCloud.LIKES); "meine" -> listOf(SoundCloud.MEINE); "leute" -> listOf(SoundCloud.LEUTE); else -> listOf(SoundCloud.LISTEN, SoundCloud.LIKE_LISTEN) }) {
            var u: String? = start; var n = 0
            while (u != null && n++ < 25) { val s = sc().seite(u, schluessel()); alle += s.eintraege; u = s.weiter; stand(alle.distinctBy { it.seite }) }
        }
        listen[was] = alle.distinctBy { it.seite }
    }
    /** Eine einzelne Seite (Suche, Titel einer Person). */
    fun seite(url: String) = sc().seite(url, schluessel())
    /** Füllt die private Spielfolge im eigenen SoundCloud-Konto; beim ersten Mal wird sie angelegt. */
    @Synchronized fun schlange(titel: List<String>): ScEintrag { val k = schluessel()
        val x = e.scSchlange.takeIf { it.isNotEmpty() }?.let { sc().listeSetzen(it, titel, k) } ?: sc().listeAnlegen(titel, k); e.scSchlange = x.urn; listen.remove("listen"); return x }
}

fun scOeffnen(a: MainActivity, adresse: String) {
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(adresse))
    try { a.startActivity(Intent(i).setPackage("com.soundcloud.android")) } catch (_: Exception) { try { a.startActivity(i) } catch (_: Exception) { a.sp.hinweis("SoundCloud ließ sich nicht öffnen") } }
}

class SoundCloudSeite(a: MainActivity) : Seite(a), TitelSicht {
    private val player = ScPlayer(a) { }
    /** Mukke spielt los: SoundCloud macht Pause, beides zusammen gibt es nicht. */
    override fun spielerNeu() { if (a.sp.spielt && player.spielt) player.pause() }
    private fun linkSpielen() { a.eingabeFeld("SoundCloud-Link abspielen", "", "https://soundcloud.com/…") { s -> if (SoundCloud.echteSeite(s)) { a.tastaturWeg(); player.spiele(s, "SoundCloud", s.contains("/sets/")) } else a.sp.hinweis("Das ist kein SoundCloud-Link") } }
    private var was = letzter; private var art = "tracks"; private var frage = ""; private var person: ScEintrag? = null
    private var alle = listOf<ScEintrag>(); private var l = listOf<ScEintrag>(); private var weiter: String? = null; private var nr = 0; private var laedt = false; private var stelltEin = false
    /** Blätterstelle je Ansicht: Wer eine Person öffnet und zurückgeht, steht wieder, wo er war. */
    private val stellen = HashMap<String, IntArray>(); private val seiten = HashMap<String, ScSeite>()
    private fun ansicht() = person?.let { "p:${it.urn}" } ?: if (was == "suche") "s:$art:$frage" else was
    private val f = a.feld("", ""); private val info = a.text("", 13f, F.MATT); private val feld = FrameLayout(a); private val reiter = HashMap<String, TextView>(); private var war: Boolean? = null
    private val arten = HashMap<String, TextView>()
    private val nacheinander = a.text("Alle nacheinander", 14f, F.GOLD).apply { gravity = Gravity.CENTER; minHeight = a.dp(44); setPadding(a.dp(14), 0, a.dp(14), 0); background = tippbar(null, a.dp(20).toFloat()); isFocusable = true; setOnClickListener { val p = person; if (p != null) spielen(p.seite, "Titel von ${p.name}", true) else folge(l) } }
    private val ad = object : BaseAdapter() {
        override fun getCount() = l.size; override fun getItem(i: Int) = l[i]; override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup): View {
            val z = v as? LinearLayout ?: a.waagrecht().apply { setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8)); minimumHeight = a.dp(64); addView(ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(6) }, lp(a.dp(48), a.dp(48))); addView(a.senkrecht(a.text("", 15.5f, zeilen = 1), a.text("", 13f, F.MATT, zeilen = 1).apply { setPadding(0, a.dp(4), 0, 0) }), lp(0, SOVIEL, 1f, l = a.dp(13), r = a.dp(8))); addView(a.text("", 12f, F.MATT)) }
            val x = l[i]; App.bilder.zeigen(z.getChildAt(0) as ImageView, x.cover, x.name, a.dp(48)); val unter = if (x.person) x.von.ifEmpty { "SoundCloud-Profil" } else "von ${x.von}" + (if (x.privat) " · privat" else "") + (if (x.ausschnitt) " · nur Ausschnitt" else "")
            (z.getChildAt(1) as LinearLayout).let { (it.getChildAt(0) as TextView).text = x.name; (it.getChildAt(1) as TextView).text = unter }; (z.getChildAt(2) as TextView).text = if (x.liste || x.person) "${x.anzahl} Titel" else zeitText(x.dauerMs); z.contentDescription = if (x.person) x.name else "${x.name} von ${x.von}"
            if (i > l.size - 10) z.post { mehr() }; return z }
    }
    private val liste: ListView by lazy { listenSicht(a).apply { adapter = ad; setOnItemClickListener { _, _, i, _ -> l.getOrNull(i)?.let { a.tastaturWeg(); if (it.person) zurPerson(it) else spielen(it.spiel, "${it.name} von ${it.von}", it.liste, it.seite) } }
        setOnItemLongClickListener { _, _, i, _ -> l.getOrNull(i)?.let { menue(it, i) }; true } } }

    private fun spielen(adresse: String, name: String, liste: Boolean, seite: String = adresse) { if (adresse.isEmpty()) { a.sp.hinweis("Das ist privat und spielt nur in SoundCloud selbst"); scOeffnen(a, seite) } else player.spiele(adresse, name, liste) }
    private fun menue(x: ScEintrag, i: Int) { val b = Blatt(a, x.name, if (x.person) x.von else "von ${x.von}"); val titel = !x.liste && !x.person
        if (titel && x.urn.isNotEmpty()) b.zeile(R.drawable.i_schlange, "Ab hier nacheinander hören") { folge(l.drop(i)) }
        if (!x.person && x.vonUrn.isNotEmpty() && person?.urn != x.vonUrn) b.zeile(R.drawable.i_person, "Mehr von diesem Profil") { zurPerson(ScEintrag(x.von, "", "", x.vonSeite, 0, 0, false, x.vonUrn, person = true)) }
        if (titel && person == null && was == "meine") b.zeile(R.drawable.i_laden, "Originaldatei zurückholen", "wenn du sie selbst nicht mehr hast") { originalBlatt(a, x) }
        b.zeile(R.drawable.i_play, "In der SoundCloud-App öffnen") { player.pause(); scOeffnen(a, x.seite) }
        if (!x.privat) b.zeile(R.drawable.i_teilen, "Link teilen") { teilen(a, x.name, x.seite) }; b.zeigen() }

    /** Der Reihe nach: über eine private Playlist im eigenen Konto. Gefragt wird nur beim ersten Mal. */
    private fun folge(x: List<ScEintrag>) { val t = x.filter { !it.liste && !it.person && it.urn.isNotEmpty() }.take(200); if (t.isEmpty()) return; a.tastaturWeg()
        fun los() { a.sp.hinweis("Stellt ${t.size} Titel zusammen …"); val n = ++folgeNr
            App.im { val r = try { ScSitzung.schlange(t.map { it.urn }) } catch (z: Exception) { App.oben { a.sp.hinweis(z.message ?: "Ging nicht"); if (!ScSitzung.verbunden) auffrischen() }; return@im }
                App.echo("SoundCloud Folge ${t.size}"); App.oben { if (n == folgeNr && a.oben() === this) spielen(r.spiel, "${t.size} Titel, ab ${t[0].name}", true, r.seite) } } }
        if (a.e.scSchlange.isNotEmpty()) los() else a.frage("Nacheinander hören", "Mukke legt dafür in deinem SoundCloud-Konto eine private Playlist „${SoundCloud.SCHLANGE}“ an. Nur du siehst sie, und sie wird jedes Mal neu gefüllt. Der SoundCloud-Player spielt sie dann von selbst durch.", "Anlegen") { los() } }
    private var folgeNr = 0

    override fun bauen(): View {
        f.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or OHNE_VOLLBILD
        f.addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable?) { if (!stelltEin) getippt() }; override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}; override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {} })
        f.setOnEditorActionListener { _, _, _ -> a.tastaturWeg(); if (sucht()) { App.haupt.removeCallbacks(ruhe); ruhe.run() }; true }
        return a.senkrecht(kopfzeile(a, "SoundCloud", true, a.bild(R.drawable.i_neu, "Neu laden") { if (ScSitzung.verbunden) { ScSitzung.listen.clear(); seiten.clear(); holen() } else a.sp.hinweis("Verbinde zuerst SoundCloud") }, a.bild(R.drawable.i_mehr, "Mehr") { soundCloudBlatt(a) { linkSpielen() } })).apply { addView(feld, lp(VOLL, 0, 1f)); addView(player.v)
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener { override fun onViewAttachedToWindow(x: View) {}; override fun onViewDetachedFromWindow(x: View) { App.haupt.removeCallbacks(ruhe); if (a.liegtNoch(this@SoundCloudSeite)) player.pause() else player.ende() } }) }
    }
    private val inhalt by lazy { val bar = a.waagrecht().apply { setPadding(a.dp(8), 0, a.dp(8), 0); for ((k, n) in listOf("suche" to "Suche", "meine" to "Meine Uploads", "likes" to "Likes", "listen" to "Playlists", "leute" to "Leute")) addView(a.text(n, 16f, F.MATT, MITTEL, 1).apply { setPadding(a.dp(9), a.dp(12), a.dp(9), a.dp(12)); background = tippbar(null, a.dp(20).toFloat()); reiter[k] = this; setOnClickListener { wechseln { person = null; was = k; letzter = k } } }) }
        a.senkrecht(android.widget.HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(bar) },
            f.apply { layoutParams = lp(VOLL, SOVIEL, l = a.dp(16), o = a.dp(4), r = a.dp(16)) }, artReihe,
            a.waagrecht().apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = a.dp(48); setPadding(a.dp(20), 0, a.dp(6), 0); addView(info, lp(0, SOVIEL, 1f)); addView(nacheinander) }).apply { addView(liste, lp(VOLL, 0, 1f)) } }
    private val artReihe by lazy { a.waagrecht().apply { setPadding(a.dp(16), a.dp(4), a.dp(16), 0); for ((k, n) in listOf("tracks" to "Titel", "playlists" to "Playlists", "users" to "Leute")) addView(a.chip(n, false) { wechseln { art = k } }.also { arten[k] = it }, lp(SOVIEL, SOVIEL, r = a.dp(8))) } }

    override fun auffrischen() {
        val v = ScSitzung.verbunden; if (v == war) return; war = v; feld.removeAllViews()
        if (v) { feld.addView(inhalt); wechseln { } }
        else feld.addView(leer(a, R.drawable.i_wolke, "SoundCloud verbinden", "Ganz SoundCloud durchsuchen, deine Uploads, Likes und Playlists hören. Es spielt der Player von SoundCloud, getrennt von deiner anderen Musik.", a.senkrecht(a.knopf("Verbinden", true) { soundCloudBlatt(a) { linkSpielen() } }, a.knopf("Nur auf SoundCloud suchen", bild = R.drawable.i_suche) { a.eingabeFeld("Auf SoundCloud suchen", "", "Titel oder Künstler") { scOeffnen(a, SoundCloud.suche(it)) } }.apply { layoutParams = lp(VOLL, SOVIEL, o = a.dp(10)) }, a.knopf("Link abspielen", bild = R.drawable.i_play) { linkSpielen() }.apply { layoutParams = lp(VOLL, SOVIEL, o = a.dp(10)) })))
    }
    override fun zurueck(): Boolean { if (person == null) return false; wechseln { person = null }; return true }
    private fun zurPerson(p: ScEintrag) { a.tastaturWeg(); wechseln { person = p } }
    private fun sucht() = was == "suche" && person == null
    private val ruhe = Runnable { val s = f.text.toString().trim(); if (sucht() && s != frage) { frage = s; holen() } }
    private fun getippt() { if (sucht()) { App.haupt.removeCallbacks(ruhe); App.haupt.postDelayed(ruhe, 650) } else filtern() }

    /** Andere Ansicht: Stelle merken, umschalten, Kopf anpassen, an der alten Stelle weitermachen. */
    private fun wechseln(tat: () -> Unit) {
        if (liste.childCount > 0) stellen[ansicht()] = intArrayOf(liste.firstVisiblePosition, liste.getChildAt(0).top - liste.paddingTop); App.haupt.removeCallbacks(ruhe); tat()
        for ((k, t) in reiter) { val an = k == was; t.setTextColor(if (an) F.GOLD else F.MATT); t.isSelected = an }; for ((k, t) in arten) t.chipAn(k == art); artReihe.visibility = if (sucht()) View.VISIBLE else View.GONE
        stelltEin = true; f.setText(if (sucht()) frage else ""); f.setSelection(f.text.length); stelltEin = false
        f.hint = person?.let { "In den Titeln von ${it.name}" } ?: when (was) { "suche" -> "Ganz SoundCloud durchsuchen"; "meine" -> "In deinen Uploads suchen"; "leute" -> "In deinen Leuten suchen"; else -> "In Likes und Playlists suchen" }
        holen(true)
    }
    private fun holen(stelle: Boolean = false) {
        val n = ++nr; val k = ansicht(); val p = person
        if (p == null && was != "suche") { val w = was; weiter = null; alle = ScSitzung.listen[w] ?: emptyList(); laedt = !ScSitzung.listen.containsKey(w); filtern(); springen(stelle, k); if (!laedt) return
            App.im { val x = try { ScSitzung.laden(w) { s -> App.oben { if (n == nr) { alle = s; filtern() } } }; null } catch (z: Exception) { z.message ?: "Ging nicht" }; fertig(n, x) }; return }
        val da = seiten[k]; alle = da?.eintraege ?: emptyList(); weiter = da?.weiter; laedt = false
        if (da != null || p == null && frage.length < 2) { filtern(); springen(stelle, k); return }
        weiter = p?.let { try { SoundCloud.titelVon(it.urn) } catch (_: Exception) { null } } ?: if (p == null) SoundCloud.finden(art, frage) else null; filtern(); springen(false, k); mehr()
    }
    /** Der Adapter wird neu gesetzt: Kurz nach einer Änderung des Inhalts überhört die Liste sonst die Stelle und beginnt oben. */
    private fun springen(alt: Boolean, k: String) { liste.adapter = ad; val s = stellen[k]; if (alt && s != null && s[0] < l.size) liste.setSelectionFromTop(s[0], s[1]) else liste.setSelectionFromTop(0, 0) }
    /** Nächste Seite, sobald das Ende in Sicht kommt; hängt nur hinten an. */
    private fun mehr() { val u = weiter ?: return; if (laedt) return; laedt = true; val n = nr; val k = ansicht(); filtern(false)
        App.im { val s = try { ScSitzung.seite(u) } catch (z: Exception) { App.oben { if (n == nr) weiter = null }; fertig(n, z.message ?: "Ging nicht"); return@im }
            App.oben { if (n != nr) return@oben; alle = (alle + s.eintraege).distinctBy { it.seite }; weiter = s.weiter?.takeIf { s.eintraege.isNotEmpty() }; seiten[k] = ScSeite(alle, weiter); App.echo("SoundCloud Seite ${alle.size}") }; fertig(n, null) } }
    private fun fertig(n: Int, fehler: String?) = App.oben { if (n != nr) return@oben; laedt = false; filtern(); if (fehler != null) { info.text = fehler; if (!ScSitzung.verbunden) auffrischen() } }
    private fun filtern(liste: Boolean = true) {
        if (liste) { val s = Suche(f.text.toString()); l = if (s.leer || sucht()) alle else alle.filter { s.passt(it.name, it.von) }; ad.notifyDataSetChanged() }
        val wort = when { person != null -> "Titel von ${person!!.name}"; was == "listen" || sucht() && art == "playlists" -> "Playlists"; was == "leute" || sucht() && art == "users" -> if (l.size == 1) "Profil" else "Profile"; else -> "Titel" }
        info.text = if (sucht() && frage.length < 2) "Titel, Playlists und Leute auf SoundCloud" else if (laedt && l.isEmpty()) "Lädt …" else if (l.isEmpty()) "Nichts gefunden" else "${l.size}${if (weiter != null || laedt) "+" else ""} $wort"
        nacheinander.visibility = if (person != null && l.isNotEmpty() || l.size > 1 && l.any { !it.liste && !it.person && it.urn.isNotEmpty() }) View.VISIBLE else View.GONE
    }
    private companion object { var letzter = "suche" }
}

/** Eigene Uploads, deren Datei verloren ging: Den Weg zurück gibt es nur auf SoundClouds eigener Seite, nicht über die Schnittstelle. */
fun originalBlatt(a: MainActivity, x: ScEintrag) { val b = Blatt(a, "Originaldatei zurückholen", x.name)
    b.dazu(a.text("SoundCloud gibt die hochgeladene Datei nur auf seiner Internetseite heraus, am besten am Computer:\n\n1. Bei soundcloud.com anmelden und den Titel öffnen.\n2. Über den Stift (Bearbeiten) zu „Permissions“ gehen und Downloads einschalten.\n3. Auf der Titelseite unter „More“ auf „Download file“ tippen.\n4. Downloads danach wieder ausschalten, sonst kann sie jeder laden.\n5. Die Datei auf dem Handy in den Ordner „Music“ legen. Dann ist sie ein ganz normales Lied in Mukke, mit Überblenden und Playlists.", 15f, F.TEXT).apply { setLineSpacing(0f, 1.2f) })
    b.zeile(R.drawable.i_stift, "Link kopieren", "zum Öffnen am Computer") { a.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("SoundCloud", x.seite)); a.sp.hinweis("Kopiert") }
    b.zeile(R.drawable.i_teilen, "Link schicken", "an dich selbst, z. B. per E-Mail") { teilen(a, x.name, x.seite) }.zeigen() }

fun soundCloudBlatt(a: MainActivity, link: () -> Unit) { val e = a.e
    val b = Blatt(a, "SoundCloud", if (ScSitzung.verbunden) "Verbunden als ${e.scName}" else "Mit Artist Pro legst du auf SoundCloud eine App an und trägst dort als Redirect URI „${SoundCloud.RUECK}“ ein. Client ID und Secret bleiben verschlüsselt auf diesem Handy.")
    if (ScSitzung.verbunden) { b.zeile(R.drawable.i_play, "SoundCloud-Link abspielen") { link() }.zeile(R.drawable.i_zu, "Verbindung trennen") { a.frage("SoundCloud trennen?", "Suche, Likes und Playlists von dort verschwinden aus der App. Client ID und Secret bleiben gespeichert.", "Trennen") { ScSitzung.trennen(); a.oben()?.auffrischen() } }.zeigen(); return }
    val k = a.feld(e.scKennung, "Client ID"); val g = a.feld(e.scGeheim, "Client Secret", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); val t = a.text("", 14f, F.WARN).apply { gravity = Gravity.START }
    b.zeile(R.drawable.i_teilen, "App auf SoundCloud anlegen", "öffnet soundcloud.com/you/apps", bleibt = true) { try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://soundcloud.com/you/apps"))) } catch (_: Exception) { } }
    b.zeile(R.drawable.i_stift, "Redirect URI kopieren", SoundCloud.RUECK, bleibt = true) { a.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Redirect URI", SoundCloud.RUECK)); a.sp.hinweis("Kopiert") }
    b.dazu(k).dazu(g).dazu(t).dazu(a.knopf("Verbinden", true) { val x = k.text.toString().trim(); val y = g.text.toString().trim(); if (x.isEmpty() || y.isEmpty()) t.text = "Bitte beides eintragen" else try { ScSitzung.beginnen(a, x, y); b.zu() } catch (_: Exception) { t.text = "Kein Browser gefunden" } }).zeigen() }
