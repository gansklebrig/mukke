package de.gansklebrig.mukke

import android.content.ClipData
import android.content.Intent
import android.net.Uri

/** Lieder weitergeben: Link zur Bandcamp-Seite oder die Datei selbst, über Androids Teilen. */
private fun datei(a: MainActivity, t: Titel): Uri? = a.bib.zwilling(t)?.ort?.takeIf { it.startsWith("content://media/") }?.let { Uri.parse(it) }
private fun link(a: MainActivity, t: Titel) = bandcampLink(t, a.bib.platteVon(t))

/** Zeilen fürs Menü eines Lieds; es steht nur da, was wirklich geht. */
fun teilZeilen(a: MainActivity, b: Blatt, t: Titel) { if (t.wort) return
    link(a, t)?.let { u -> b.zeile(R.drawable.i_teilen, "Bandcamp-Link teilen") { linkTeilen(a, listOf(Pair(t, u))) } }
    datei(a, t)?.let { u -> b.zeile(R.drawable.i_teilen, "Datei teilen", "über WhatsApp und andere Messenger") { dateiTeilen(a, listOf(Pair(t, u))) } } }
/** Mehrere auf einmal. */
fun teilBlatt(a: MainActivity, l: List<Titel>) { val li = l.mapNotNull { t -> link(a, t)?.let { Pair(t, it) } }; val da = l.mapNotNull { t -> datei(a, t)?.let { Pair(t, it) } }; if (li.isEmpty() && da.isEmpty()) { a.sp.hinweis("Dazu gibt es weder Link noch Datei"); return }
    fun wie(n: Int) = if (n == l.size) "" else "für $n von ${l.size} Titeln"
    val b = Blatt(a, "Teilen", "${l.size} Titel")
    if (li.isNotEmpty()) b.zeile(R.drawable.i_teilen, "Bandcamp-Links teilen", wie(li.size)) { linkTeilen(a, li) }
    if (da.isNotEmpty()) b.zeile(R.drawable.i_teilen, "Dateien teilen", wie(da.size)) { dateiTeilen(a, da) }; b.zeigen() }
private fun linkTeilen(a: MainActivity, l: List<Pair<Titel, String>>) { App.echo("Teilt Link ${l.map { it.second }.distinct().joinToString()}"); teilen(a, l[0].first.name, linkText(l)) }
private fun dateiTeilen(a: MainActivity, l: List<Pair<Titel, Uri>>) { val u = ArrayList(l.map { it.second }); App.echo("Teilt ${u.size} Datei ${u[0]}")
    val i = if (u.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u)
    // die Leseerlaubnis hängt an ClipData; ohne sie bekäme der Messenger eine leere Datei
    i.setType(if (u.size == 1) a.contentResolver.getType(u[0]) ?: "audio/*" else "audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.clipData = ClipData.newRawUri("", u[0]).apply { for (x in u.drop(1)) addItem(ClipData.Item(x)) }
    try { a.startActivity(Intent.createChooser(i, l[0].first.name)) } catch (e: Exception) { android.util.Log.w("Mukke", "Teilen", e); a.sp.hinweis(if (u.size > 100) "Das sind zu viele auf einmal" else "Das Teilen ging nicht") } }
