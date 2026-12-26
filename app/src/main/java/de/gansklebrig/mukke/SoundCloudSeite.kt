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
    private fun sc() = SoundCloud(e.scKennung, e.scGeheim)

    @Synchronized private fun schluessel(): String {
        zugang?.let { if (it.bis > System.currentTimeMillis()) return it.zugang }
        return try { sc().erneuern(e.scErneuern).also { merken(it) }.zugang } catch (x: ScAbgemeldet) { vergessen(); throw x }
    }
    private fun merken(z: ScZugang) { zugang = z; if (z.erneuern.isNotEmpty()) e.scErneuern = z.erneuern }
    private fun vergessen() { zugang = null; e.scErneuern = ""; listen.clear() }

    fun beginnen(a: MainActivity, kennung: String, geheim: String) {
        e.scKennung = kennung; e.scGeheim = geheim; e.scStand = SoundCloud.zufall(); e.scPruef = SoundCloud.zufall()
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
        for (start in if (was == "likes") listOf(SoundCloud.LIKES) else listOf(SoundCloud.LISTEN, SoundCloud.LIKE_LISTEN)) {
            var u: String? = start; var n = 0
            while (u != null && n++ < 25) { val s = sc().seite(u, schluessel()); alle += s.eintraege; u = s.weiter; stand(alle.distinctBy { it.seite }) }
        }
        listen[was] = alle.distinctBy { it.seite }
    }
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
    private var was = "likes"; private var alle = listOf<ScEintrag>(); private var l = listOf<ScEintrag>(); private var nr = 0; private var laedt = false
    private val f = a.feld("", "In Likes und Playlists suchen"); private val info = a.text("", 13f, F.MATT); private val feld = FrameLayout(a); private val reiter = HashMap<String, TextView>(); private var war: Boolean? = null
    private val ad = object : BaseAdapter() {
        override fun getCount() = l.size; override fun getItem(i: Int) = l[i]; override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup): View {
            val z = v as? LinearLayout ?: a.waagrecht().apply { setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8)); minimumHeight = a.dp(64); addView(ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; rund(6) }, lp(a.dp(48), a.dp(48))); addView(a.senkrecht(a.text("", 15.5f, zeilen = 1), a.text("", 13f, F.MATT, zeilen = 1).apply { setPadding(0, a.dp(4), 0, 0) }), lp(0, SOVIEL, 1f, l = a.dp(13), r = a.dp(8))); addView(a.text("", 12f, F.MATT)) }
            val x = l[i]; App.bilder.zeigen(z.getChildAt(0) as ImageView, x.cover, x.name, a.dp(48)); (z.getChildAt(1) as LinearLayout).let { (it.getChildAt(0) as TextView).text = x.name; (it.getChildAt(1) as TextView).text = "von ${x.von}" }; (z.getChildAt(2) as TextView).text = if (x.liste) "${x.anzahl} Titel" else zeitText(x.dauerMs); z.contentDescription = "${x.name} von ${x.von}"; return z }
    }
    private val liste: ListView by lazy { listenSicht(a).apply { adapter = ad; setOnItemClickListener { _, _, i, _ -> l.getOrNull(i)?.let { a.tastaturWeg(); player.spiele(it.seite, "${it.name} von ${it.von}", it.liste) } }
        setOnItemLongClickListener { _, _, i, _ -> l.getOrNull(i)?.let { x -> Blatt(a, x.name, "von ${x.von}").zeile(R.drawable.i_play, "In der SoundCloud-App öffnen") { player.pause(); scOeffnen(a, x.seite) }.zeile(R.drawable.i_teilen, "Link teilen") { teilen(a, x.name, x.seite) }.zeigen() }; true } } }

    override fun bauen(): View {
        f.addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable?) = filtern(); override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}; override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {} })
        f.setOnEditorActionListener { _, _, _ -> a.tastaturWeg(); true }
        return a.senkrecht(kopfzeile(a, "SoundCloud", true, a.bild(R.drawable.i_neu, "Neu laden") { if (ScSitzung.verbunden) { ScSitzung.listen.clear(); holen() } else a.sp.hinweis("Verbinde zuerst SoundCloud") }, a.bild(R.drawable.i_mehr, "Mehr") { soundCloudBlatt(a) { linkSpielen() } })).apply { addView(feld, lp(VOLL, 0, 1f)); addView(player.v)
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener { override fun onViewAttachedToWindow(x: View) {}; override fun onViewDetachedFromWindow(x: View) { if (a.liegtNoch(this@SoundCloudSeite)) player.pause() else player.ende() } }) }
    }
    private val inhalt by lazy { a.senkrecht(a.waagrecht().apply { setPadding(a.dp(8), 0, a.dp(8), 0); for ((k, n) in listOf("likes" to "Likes", "listen" to "Playlists")) addView(a.text(n, 16f, F.MATT, MITTEL).apply { setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12)); background = tippbar(null, a.dp(20).toFloat()); reiter[k] = this; setOnClickListener { was = k; holen() } }) },
        a.waagrecht().apply { setPadding(a.dp(16), a.dp(4), a.dp(10), 0); addView(f, lp(0, SOVIEL, 1f)); addView(a.bild(R.drawable.i_suche, "Auf SoundCloud suchen", F.GOLD) { a.tastaturWeg(); scOeffnen(a, if (f.text.isBlank()) "https://soundcloud.com/search" else SoundCloud.suche(f.text.toString())) }) }, info.apply { setPadding(a.dp(20), a.dp(10), a.dp(20), a.dp(8)) }).apply { addView(liste, lp(VOLL, 0, 1f)) } }

    override fun auffrischen() {
        val v = ScSitzung.verbunden; if (v == war) return; war = v; feld.removeAllViews()
        if (v) { feld.addView(inhalt); holen() }
        else feld.addView(leer(a, R.drawable.i_wolke, "SoundCloud verbinden", "Deine Likes und Playlists zum Stöbern und Hören. Es spielt der Player von SoundCloud, getrennt von deiner anderen Musik.", a.senkrecht(a.knopf("Verbinden", true) { soundCloudBlatt(a) { linkSpielen() } }, a.knopf("Nur auf SoundCloud suchen", bild = R.drawable.i_suche) { a.eingabeFeld("Auf SoundCloud suchen", "", "Titel oder Künstler") { scOeffnen(a, SoundCloud.suche(it)) } }.apply { layoutParams = lp(VOLL, SOVIEL, o = a.dp(10)) }, a.knopf("Link abspielen", bild = R.drawable.i_play) { linkSpielen() }.apply { layoutParams = lp(VOLL, SOVIEL, o = a.dp(10)) })))
    }
    private fun holen() {
        for ((k, t) in reiter) { t.setTextColor(if (k == was) F.GOLD else F.MATT); t.isSelected = k == was }
        val n = ++nr; val w = was; alle = ScSitzung.listen[w] ?: emptyList(); laedt = !ScSitzung.listen.containsKey(w); filtern(); if (!laedt) return
        App.im { val x = try { ScSitzung.laden(w) { s -> App.oben { if (n == nr) { alle = s; filtern() } } }; null } catch (z: Exception) { z.message ?: "Ging nicht" }
            App.oben { if (n != nr) return@oben; laedt = false; filtern(); if (x != null) { info.text = x; if (!ScSitzung.verbunden) auffrischen() } } }
    }
    private fun filtern() { val s = Suche(f.text.toString()); l = if (s.leer) alle else alle.filter { s.passt(it.name, it.von) }; ad.notifyDataSetChanged(); info.text = if (laedt) "Lädt … ${l.size}" else "${l.size} ${if (was == "likes") "Titel" else "Playlists"}" }
}

fun soundCloudBlatt(a: MainActivity, link: () -> Unit) { val e = a.e
    val b = Blatt(a, "SoundCloud", if (ScSitzung.verbunden) "Verbunden als ${e.scName}" else "Mit Artist Pro legst du auf SoundCloud eine App an und trägst dort als Redirect URI „${SoundCloud.RUECK}“ ein. Client ID und Secret bleiben verschlüsselt auf diesem Handy.")
    if (ScSitzung.verbunden) { b.zeile(R.drawable.i_play, "SoundCloud-Link abspielen") { link() }.zeile(R.drawable.i_zu, "Verbindung trennen") { a.frage("SoundCloud trennen?", "Likes und Playlists von dort verschwinden aus der App. Client ID und Secret bleiben gespeichert.", "Trennen") { ScSitzung.trennen(); a.oben()?.auffrischen() } }.zeigen(); return }
    val k = a.feld(e.scKennung, "Client ID"); val g = a.feld(e.scGeheim, "Client Secret", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); val t = a.text("", 14f, F.WARN).apply { gravity = Gravity.START }
    b.zeile(R.drawable.i_teilen, "App auf SoundCloud anlegen", "öffnet soundcloud.com/you/apps", bleibt = true) { try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://soundcloud.com/you/apps"))) } catch (_: Exception) { } }
    b.zeile(R.drawable.i_stift, "Redirect URI kopieren", SoundCloud.RUECK, bleibt = true) { a.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Redirect URI", SoundCloud.RUECK)); a.sp.hinweis("Kopiert") }
    b.dazu(k).dazu(g).dazu(t).dazu(a.knopf("Verbinden", true) { val x = k.text.toString().trim(); val y = g.text.toString().trim(); if (x.isEmpty() || y.isEmpty()) t.text = "Bitte beides eintragen" else try { ScSitzung.beginnen(a, x, y); b.zu() } catch (_: Exception) { t.text = "Kein Browser gefunden" } }).zeigen() }
