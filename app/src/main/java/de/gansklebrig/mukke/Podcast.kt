package de.gansklebrig.mukke

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/** Ein Podcast. [adresse] = sein RSS-Verzeichnis, [stand] = zuletzt nachgesehen (Sekunden seit 1970). */
data class Podcast(val id: String, val name: String, val autor: String, val adresse: String, val cover: String = "", val info: String = "", val stand: Long = 0)
/** Ein gelesenes Verzeichnis: der Podcast und seine Folgen als Titel, neueste zuerst. */
class Verzeichnis(val podcast: Podcast, val folgen: List<Titel>,
    /** Folge → Kapitel als Zeilen; „@Adresse“ = liegen dort; „~“ davor = nur aus der Beschreibung erraten. */
    val kapitel: Map<String, String> = emptyMap())

/** Gesprochenes (Podcast, Hörbuch): Hier zählt vor- und zurückspulen mehr als der Titelwechsel. */
fun gesprochen(t: Titel): Boolean = t.wort || t.genre.lowercase().let { g -> listOf("podcast", "hörbuch", "hoerbuch", "audiobook", "hörspiel", "speech", "spoken").any { it in g } }

/** Liest Podcast-Verzeichnisse (RSS). Kein Android, darum testbar. */
object Rss {
    const val HOECHSTENS = 300
    private class Genug : org.xml.sax.SAXException()
    fun kennung(adresse: String) = "pod:" + kurz(adresse.trim().substringAfter("://").trimEnd('/'))
    fun kurz(s: String) = java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(12)

    /** Ist die Datei mittendrin kaputt, zählt, was bis dahin zu lesen war. */
    fun lesen(ein: InputStream, adresse: String): Verzeichnis {
        val pid = kennung(adresse); var name = ""; var autor = ""; var bild = ""; var info = ""
        val folgen = ArrayList<Titel>(); val kapitel = HashMap<String, String>(); var fehler: Exception? = null
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(InputSource(ein), object : DefaultHandler() {
                val pfad = ArrayList<String>(); val text = StringBuilder(); var f: HashMap<String, String>? = null
                override fun resolveEntity(p: String?, s: String?) = InputSource(java.io.StringReader(""))          // nie etwas nachladen, was die Datei gern hätte
                override fun startElement(u: String?, l: String?, q: String?, a: Attributes) {
                    val n = (q?.ifEmpty { null } ?: l ?: "").lowercase(); pfad += n; text.setLength(0)
                    if (n == "item") f = HashMap()
                    val x = f
                    if (n == "itunes:image") (a.getValue("href") ?: "").let { if (x != null) x["bild"] = it else if (it.isNotEmpty()) bild = it }
                    if (n == "psc:chapter" && x != null) x["psc"] = (x["psc"] ?: "") + "${Kapitelwerk.zeit(a.getValue("start") ?: "")}\t${(a.getValue("title") ?: "").replace('\n', ' ').replace('\t', ' ')}\n"
                    if (n == "podcast:chapters" && x != null) (a.getValue("url") ?: "").trim().let { if (it.startsWith("http://") || it.startsWith("https://")) x["kapiteldatei"] = it }
                    if (n == "enclosure" && x != null && "url" !in x) { val art = (a.getValue("type") ?: "").lowercase(); if (!art.startsWith("video") && !art.startsWith("image")) { x["url"] = (a.getValue("url") ?: "").trim(); x["art"] = art } }
                }
                override fun characters(c: CharArray, ab: Int, n: Int) { if (text.length < 60_000) text.append(c, ab, n) }
                override fun endElement(u: String?, l: String?, q: String?) {
                    val n = pfad.removeAt(pfad.size - 1); val s = text.toString().trim(); text.setLength(0); val x = f
                    if (n == "item") { x?.let { folge(it)?.let { t -> folgen += t } }; f = null; if (folgen.size >= HOECHSTENS) throw Genug(); return }
                    if (x != null) { if (pfad.lastOrNull() == "item" && s.isNotEmpty() && n !in x) x[n] = s; return }
                    when (n) { "title" -> if (pfad.lastOrNull() == "channel") name = s; "itunes:author" -> autor = s; "url" -> if (pfad.lastOrNull() == "image" && bild.isEmpty()) bild = s; "description", "itunes:summary" -> if (pfad.lastOrNull() == "channel" && info.isEmpty()) info = ohneHtml(s) }
                }
                fun folge(x: Map<String, String>): Titel? {
                    val url = x["url"] ?: return null; if (!url.startsWith("http://") && !url.startsWith("https://")) return null
                    val endung = url.substringBefore('?').substringAfterLast('.').lowercase().takeIf { it in AUDIO_ENDUNGEN } ?: if ("mp4" in (x["art"] ?: "") || "m4a" in (x["art"] ?: "")) "m4a" else "mp3"
                    val text = ohneHtml(x["description"] ?: x["itunes:summary"] ?: x["content:encoded"] ?: "").take(700)
                    val id = "$pid:" + kurz(x["guid"] ?: url); val lang = listOf("content:encoded", "description", "itunes:summary").mapNotNull { x[it] }.maxByOrNull { it.length } ?: ""
                    (x["psc"] ?: x["kapiteldatei"]?.let { "@$it" } ?: Kapitelwerk.ausText(ohneHtml(lang), dauer(x["itunes:duration"] ?: "")).takeIf { it.isNotEmpty() }?.let { "~" + Kapitelwerk.schreiben(it) })?.let { kapitel[id] = it }
                    return Titel(id, Quelle.PODCAST, ohneHtml(x["title"] ?: "").ifEmpty { "Ohne Namen" }, name, name, pid, 0, dauer(x["itunes:duration"] ?: ""), "", 0, zeit(x["pubdate"] ?: ""), url, x["bild"] ?: "", endung + "\n" + text)
                }
            })
        } catch (_: Genug) { } catch (e: java.io.IOException) { throw e } catch (e: Exception) { fehler = e }
        if (name.isEmpty() || folgen.isEmpty() && fehler != null) throw QuellFehler("Unter dieser Adresse liegt kein Podcast")
        // Name und Bild des Podcasts stehen manchmal erst hinter den Folgen
        return Verzeichnis(Podcast(pid, ohneHtml(name), autor, adresse.trim(), bild, info.take(1500)), folgen.distinctBy { it.id }.map { it.copy(kuenstler = ohneHtml(name), album = ohneHtml(name), cover = it.cover.ifEmpty { bild }) }.sortedByDescending { it.hinzu }, kapitel)
    }

    /** „1:02:03“, „62:03“ oder Sekunden → Millisekunden. */
    fun dauer(s: String): Long { val t = s.trim().split(':').map { it.trim().toDoubleOrNull() ?: return 0 }; return if (t.size > 3) 0 else (t.fold(0.0) { a, b -> a * 60 + b } * 1000).toLong().coerceIn(0, 360_000_000) }
    fun zeit(s: String): Long {
        for (m in arrayOf("EEE, d MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm Z", "d MMM yyyy HH:mm:ss Z", "d MMM yyyy HH:mm:ss zzz", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd"))
            try { return SimpleDateFormat(m, Locale.US).parse(s.trim())!!.time / 1000 } catch (_: Exception) { }
        return 0
    }
    private val ZEICHEN = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß", "ndash" to "–", "mdash" to "—", "hellip" to "…", "bdquo" to "„", "ldquo" to "“", "rdquo" to "”")
    fun ohneHtml(s: String): String = s.replace(Regex("(?i)<br\\s*/?>|</p>|</li>|</div>"), "\n").replace(Regex("<[^>]*>"), "")
        .replace(Regex("&(#x?[0-9a-fA-F]+|\\w+);")) { m -> val k = m.groupValues[1]; if (k[0] == '#') try { String(Character.toChars(if (k[1] == 'x' || k[1] == 'X') k.substring(2).toInt(16) else k.substring(1).toInt())) } catch (_: Exception) { "" } else ZEICHEN[k] ?: m.value }
        .replace(Regex("[ \\t\\u00a0]+"), " ").replace(Regex(" ?\\n\\s*"), "\n").trim()

    /** Antwort der Podcast-Suche von Apple; Einträge ohne öffentliche Adresse fallen weg. */
    fun suche(json: String): List<Podcast> = ((Json.lesen(json) as? Map<*, *>)?.get("results") as? List<*> ?: emptyList<Any>()).mapNotNull { x ->
        val m = x as? Map<*, *> ?: return@mapNotNull null; val u = m["feedUrl"] as? String ?: return@mapNotNull null
        if (!u.startsWith("http")) null else Podcast(kennung(u), m["collectionName"] as? String ?: "", m["artistName"] as? String ?: "", u, m["artworkUrl600"] as? String ?: m["artworkUrl100"] as? String ?: "") }.filter { it.name.isNotEmpty() }.distinctBy { it.id }
    fun suchAdresse(s: String, land: String) = "https://itunes.apple.com/search?media=podcast&limit=40&country=${land.filter { it.isLetter() }.take(2).ifEmpty { "DE" }}&term=${kodiert(s)}"
    /** Tippt jemand eine Adresse statt eines Namens? */
    fun alsAdresse(s: String): String? { val x = s.trim().replace(Regex("^(feed|podcast|pcast|itpc)://"), "https://"); return x.takeIf { Regex("https?://[^\\s/]+\\S*").matches(it) } }
}
/** Wie weit eine Folge laufen muss, um als gehört zu gelten: der Abspann muss nicht sein. */
fun folgeFertigAb(dauerMs: Long): Long = if (dauerMs <= 0) Long.MAX_VALUE else dauerMs - minOf(dauerMs / 20, 90_000)
/** Ab [t] in der Reihenfolge des Erscheinens weiter; schon Gehörtes wird übersprungen. */
fun folgenAb(t: Titel, alle: List<Titel>, gehoert: Set<String>): List<Titel> = listOf(t) + alle.filter { it.albumId == t.albumId && it.id != t.id && it.hinzu > t.hinzu && it.id !in gehoert }.sortedBy { it.hinzu }
val Titel.beschreibung: String get() = if (quelle == Quelle.PODCAST) pfad.substringAfter('\n', "") else ""

/**
 * Was soll von allein aufs Handy, was darf wieder weg? Je Podcast die [zahl] neuesten ungehörten Folgen der letzten 30 Tage.
 * Gelöscht wird nur, was Mukke selbst geladen hat ([auto]): Gehörtes und, was von neueren Folgen abgelöst wurde – nie etwas aus [halten].
 */
fun autoPlan(folgen: Map<String, List<Titel>>, gehoert: Set<String>, daheim: Set<String>, auto: Set<String>, nicht: Set<String>, halten: Set<String>, zahl: Int, jetztS: Long): Pair<List<Titel>, List<String>> {
    val soll = folgen.values.flatMap { l -> l.filter { it.id !in gehoert && it.hinzu > jetztS - 30 * 86400L }.sortedByDescending { it.hinzu }.take(zahl) }
    val ids = soll.mapTo(HashSet()) { it.id }
    return Pair(soll.filter { it.id !in daheim && it.id !in nicht }, auto.filter { it in daheim && it !in halten && (it in gehoert || it !in ids) })
}
