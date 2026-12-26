package de.gansklebrig.mukke

/** Ein Hörbuch: Kapitel in Lesefolge. [seite] ist leer bei eigenen Dateien. */
data class Buch(val id: String, val name: String, val autor: String, val cover: String, val info: String, val kapitel: List<Titel>, val seite: String = "") {
    val eigen: Boolean get() = seite.isEmpty()
    val dauerMs: Long get() = kapitel.sumOf { it.dauerMs }
}
/** Ein Treffer im Archiv, noch ohne Kapitel. */
data class BuchFund(val kennung: String, val name: String, val autor: String, val dauer: String, val sprache: String) { val cover: String get() = "https://archive.org/services/img/$kennung" }

val Podcast.istBuch: Boolean get() = id.startsWith(Buecher.VORSATZ)
/** Kapitel eines Hörbuchs, eigene Datei oder aus dem Archiv: Hier zählt allein die Lesefolge. */
val Titel.istKapitel: Boolean get() = quelle == Quelle.BUCH || quelle == Quelle.PODCAST && albumId.startsWith(Buecher.VORSATZ)

/** Hörbücher ordnen und das freie Archiv lesen. Kein Android, darum testbar. */
object Buecher {
    const val VORSATZ = "pod:lv-"
    fun kennung(id: String) = VORSATZ + Rss.kurz(id)

    // ---- LibriVox im Internet Archive ----
    private val SPRACHEN = mapOf("de" to "deu OR ger OR German", "en" to "eng OR English")
    private fun u(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
    /** [seite] ab 1. Sprache leer = alle. */
    fun suchAdresse(frage: String, sprache: String, neueste: Boolean, seite: Int): String {
        val w = frage.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() && it.uppercase() !in setOf("AND", "OR", "NOT", "TO") }.take(8)
        val q = listOf("collection:librivoxaudio") + (SPRACHEN[sprache]?.let { listOf("language:($it)") } ?: emptyList()) + w.map { "(title:$it OR creator:$it)" }
        return "https://archive.org/advancedsearch.php?q=" + u(q.joinToString(" AND ")) + listOf("identifier", "title", "creator", "language", "runtime").joinToString("") { "&fl[]=$it" } + "&sort[]=" + u(if (neueste) "publicdate desc" else "downloads desc") + "&rows=50&page=$seite&output=json"
    }
    /** Felder kommen mal als Text, mal als Liste. */
    private fun s(x: Any?): String = when (x) { is String -> x; is List<*> -> x.mapNotNull { s(it).ifEmpty { null } }.joinToString(", "); is Double -> if (x % 1 == 0.0) x.toLong().toString() else x.toString(); else -> "" }
    /** Treffer und ob es noch mehr gibt. */
    fun sucheLesen(json: String, seite: Int): Pair<List<BuchFund>, Boolean> { val r = (Json.lesen(json) as? Map<*, *>)?.get("response") as? Map<*, *> ?: throw QuellFehler("Das Archiv antwortet unverständlich")
        val l = (r["docs"] as? List<*>).orEmpty().mapNotNull { x -> val m = x as? Map<*, *> ?: return@mapNotNull null; val k = s(m["identifier"]); if (k.isEmpty()) null else BuchFund(k, Rss.ohneHtml(s(m["title"])).ifEmpty { k }, autor(s(m["creator"])), s(m["runtime"]), s(m["language"])) }
        return Pair(l, ((r["numFound"] as? Double) ?: 0.0) > seite * 50) }
    private fun autor(s: String) = when (s.lowercase()) { "various" -> "Verschiedene"; "unknown", "anonymous", "" -> "Unbekannt"; else -> s }
    fun buchAdresse(kennung: String) = "https://archive.org/metadata/$kennung"
    /** Ein Buch mit allen Kapiteln aus den Angaben des Archivs. */
    fun buchLesen(json: String, kennung: String): Buch {
        val r = Json.lesen(json) as? Map<*, *>; val m = r?.get("metadata") as? Map<*, *> ?: throw QuellFehler("Dieses Buch gibt es im Archiv nicht mehr"); val dateien = (r["files"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
        val name = Rss.ohneHtml(s(m["title"])).ifEmpty { kennung }; val wer = autor(s(m["creator"])); val id = kennung(kennung)
        val cover = dateien.firstOrNull { s(it["format"]) == "JPEG" && !s(it["name"]).contains("thumb") }?.let { adresse(kennung, s(it["name"])) } ?: "https://archive.org/services/img/$kennung"
        // dieselben Kapitel liegen in mehreren Güten da; genommen wird eine, die vollständig ist
        val arten = dateien.filter { s(it["name"]).endsWith(".mp3", true) }.groupBy { s(it["format"]) }; val voll = arten.values.maxOfOrNull { it.size } ?: 0
        val l = listOf("128Kbps MP3", "VBR MP3", "64Kbps MP3").firstNotNullOfOrNull { a -> arten[a]?.takeIf { it.size == voll } } ?: arten.values.firstOrNull { it.size == voll } ?: throw QuellFehler("Zu diesem Buch gibt es keine MP3")
        // die sauberen Namen stehen oft nur an der abgeleiteten Fassung
        val namen = HashMap<String, String>(); for (x in dateien) { val o = s(x["original"]); val t = s(x["title"]); if (o.isNotEmpty() && t.length > (namen[o] ?: "").length) namen[o] = t }
        val sortiert = l.sortedWith(compareBy({ s(it["track"]).substringBefore('/').trim().toIntOrNull() ?: Int.MAX_VALUE }, { NatuerlicheFolge.schluessel(s(it["name"])) }))
        val k = sortiert.mapIndexed { i, x -> val datei = s(x["name"]); val roh = listOf(s(x["title"]), namen[datei] ?: "").maxByOrNull { it.length } ?: ""; val t = Rss.ohneHtml(roh).replace(Regex("^\\s*\\d+\\s*[-–.:]?\\s*"), "").trim()
            Titel("$id:" + Rss.kurz(datei.replace(Regex("_(64|128)kb"), "")), Quelle.PODCAST, if (t.isEmpty()) "Kapitel ${i + 1}" else if (sortiert.size > 1) "${i + 1}. $t" else t, wer, name, id, i + 1, dauer(s(x["length"])), "Hörbuch", 0, 0, adresse(kennung, datei), cover, "mp3\n") }
        return Buch(id, name, wer, cover, Rss.ohneHtml(s(m["description"])).take(1500), k, "https://archive.org/details/$kennung")
    }
    /** „27:26“ oder „1646.11“ */
    private fun dauer(x: String) = Rss.dauer(x)
    private fun adresse(kennung: String, datei: String) = "https://archive.org/download/$kennung/" + datei.split('/').joinToString("/") { u(it).replace("+", "%20") }

    // ---- Eigene Dateien ----
    private val TEIL = Regex("(?i)^(cd|disc|disk|teil|part|dvd)[ _-]*\\d+.*")
    /**
     * Gehört die Datei zu einem Hörbuch? Dann der Schlüssel des Buchs, sonst null. Der Ordner „Audiobooks“ gilt immer,
     * dazu [eigene] Ordner oder einzelne Dateien. Unterordner wie „CD 1“ gehören zum Buch darüber.
     */
    fun buchVon(pfad: String, eigene: Collection<String>): String? {
        val datei = eigene.any { it == pfad }; if (!datei && !Regex("(?i)/audiobooks/").containsMatchIn(pfad) && eigene.none { pfad.startsWith("$it/") }) return null
        if (datei) return pfad
        val o = ordnerVon(pfad)
        // liegt sie lose im Hauptordner, ist sie ein Buch für sich
        return if (Regex("(?i)audiobooks").matches(o.substringAfterLast('/'))) pfad else o
    }
    /** Der Ordner, der das Ganze zusammenhält: „CD 1“ und Ähnliches zählt zum Ordner darüber. */
    fun ordnerVon(pfad: String): String { var o = pfad.substringBeforeLast('/'); while (TEIL.matches(o.substringAfterLast('/')) && o.count { it == '/' } > 2) o = o.substringBeforeLast('/'); return o }
    fun vonAllein(pfad: String) = Regex("(?i)/audiobooks/").containsMatchIn(pfad)
    // hier landet auch alles Künftige: nie als Ganzes zum Hörbuch machen
    private val SAMMELORDNER = setOf("music", "musik", "download", "downloads", "podcasts", "mukke", "documents", "0")
    /** Was man sich merken muss, damit genau [pfade] als Hörbuch gelten: ganze Ordner, wenn darin sonst nichts liegt, sonst die einzelnen Dateien. */
    fun orteFuer(pfade: Collection<String>, alle: Collection<String>): List<String> { val dabei = pfade.toHashSet()
        return pfade.groupBy { ordnerVon(it) }.flatMap { (o, l) -> if (o.substringAfterLast('/').lowercase() in SAMMELORDNER || alle.any { it.startsWith("$o/") && it !in dabei }) l else listOf(o) } }
    /** Welche der gemerkten [eigene] Orte dafür sorgen, dass [pfade] als Hörbuch gelten. */
    fun orteVon(pfade: Collection<String>, eigene: Collection<String>) = eigene.filter { o -> pfade.any { it == o || it.startsWith("$o/") } }
    /** Eigene Dateien zu Kapiteln machen: ein Buch je Schlüssel, geordnet wie im Dateinamen. */
    fun ausDateien(l: List<Titel>, eigene: Collection<String>): List<Titel> = l.groupBy { buchVon(it.pfad, eigene)!!.let { k -> if (k == it.pfad && it.album.isNotEmpty()) it.pfad.substringBeforeLast('/') + "|" + it.album else k } }.flatMap { (k, x) ->
        val album = x.map { it.album }.distinct().singleOrNull()?.takeIf { it.isNotEmpty() && x.size > 1 }; val name = album ?: if (x.size == 1) x[0].name else k.substringBefore('|').substringAfterLast('/')
        val wer = x.map { it.kuenstler }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: ""; val id = "buch:" + Rss.kurz(k)
        x.sortedBy { NatuerlicheFolge.schluessel(it.pfad) }.mapIndexed { i, t -> t.copy(id = "buch:" + Rss.kurz(t.pfad), quelle = Quelle.BUCH, album = name, albumId = id, kuenstler = t.kuenstler.ifEmpty { wer }, nr = i + 1, genre = "Hörbuch") } }

    // ---- Wo weiter? ----
    /** Wie oben, aber mit dem Kapitel, das zuletzt wirklich lief: Ein Fehltipp weiter hinten zählt dann nicht mehr. */
    fun weiterBei(k: List<Titel>, gehoert: Set<String>, zuletzt: String, stelle: (String) -> Long): Int { val i = k.indexOfFirst { it.id == zuletzt }
        if (i < 0 || k.all { it.id in gehoert && stelle(it.id) <= 0 }) return weiterBei(k, gehoert, stelle)
        if (stelle(k[i].id) > 0 || k[i].id !in gehoert) return i
        return if (i + 1 < k.size) i + 1 else k.indexOfFirst { it.id !in gehoert }.coerceAtLeast(0) }
    /** Was noch zu hören ist; 0, wenn eine Länge fehlt. */
    fun restMs(k: List<Titel>, gehoert: Set<String>, stelle: (String) -> Long): Long = if (k.any { it.dauerMs <= 0 }) 0 else k.sumOf { if (it.id in gehoert) 0 else (it.dauerMs - stelle(it.id)).coerceAtLeast(0) }
    /** „3 Std“, „1 Std 20 Min“, „40 Min“ */
    fun zeitGrob(ms: Long): String { val m = (ms + 30_000) / 60_000; return if (m < 1) "unter 1 Min" else if (m < 60) "$m Min" else if (m >= 180 || m % 60 == 0L) "${(m + 30) / 60} Std" else "${m / 60} Std ${m % 60} Min" }
    /** Das zuletzt Gehörte je Buch, Zeilen „Buch Tab Kapitel“, Neuestes zuerst. */
    fun gelaufen(alt: String, buch: String, kapitel: String): String = (listOf("$buch\t$kapitel") + alt.split('\n').filter { it.isNotEmpty() && !it.startsWith("$buch\t") }).take(200).joinToString("\n")
    /** Kapitel, bei dem es weitergeht: das zuletzt angefangene, sonst das erste ungehörte nach dem letzten gehörten. */
    fun weiterBei(k: List<Titel>, gehoert: Set<String>, stelle: (String) -> Long): Int { val a = k.indexOfLast { stelle(it.id) > 0 }; if (a >= 0) return a
        val g = k.indexOfLast { it.id in gehoert }; return if (g < 0 || g == k.size - 1) k.indexOfFirst { it.id !in gehoert }.coerceAtLeast(0) else g + 1 }
    /** Schon gehörter Teil, 0 bis 1. Ohne bekannte Längen zählen die Kapitel. */
    fun anteil(k: List<Titel>, gehoert: Set<String>, stelle: (String) -> Long): Float { if (k.isEmpty()) return 0f; if (k.any { it.dauerMs <= 0 }) return k.count { it.id in gehoert } / k.size.toFloat()
        return (k.sumOf { if (it.id in gehoert) it.dauerMs else stelle(it.id).coerceAtMost(it.dauerMs) } / k.sumOf { it.dauerMs }.toFloat()).coerceIn(0f, 1f) }
}

/** „Teil 2“ vor „Teil 10“. */
object NatuerlicheFolge { fun schluessel(s: String): String = Regex("\\d+").replace(s.lowercase()) { it.value.trimStart('0').padStart(9, '0') } }

/** Kapitel aus M4B/M4A (Nero-Liste „chpl“). Liest über [holen] nur die nötigen Stücke der Datei. */
object M4bKapitel {
    fun lesen(gross: Long, holen: (Long, Int) -> ByteArray): List<Kapitel> { val b = suche(0, gross, listOf("moov", "udta", "chpl"), holen) ?: return emptyList()
        fun z(i: Int, n: Int): Long { var v = 0L; for (k in 0 until n) v = (v shl 8) or (b[i + k].toLong() and 255); return v }
        try { if (b.size < 9) return emptyList(); val v = b[0].toInt(); var i = if (v == 1) 8 else 4; val n = z(i, 1).toInt(); i += 1; val l = ArrayList<Kapitel>()
            repeat(n) { val t = z(i, 8) / 10_000; val lang = z(i + 8, 1).toInt(); val name = String(b, i + 9, lang, Charsets.UTF_8).trim(); i += 9 + lang; l += Kapitel(t, name.ifEmpty { "Kapitel ${l.size + 1}" }) }
            return Kapitelwerk.lesen(Kapitelwerk.schreiben(l)) } catch (_: IndexOutOfBoundsException) { return emptyList() } }
    private fun suche(ab: Long, bis: Long, weg: List<String>, holen: (Long, Int) -> ByteArray): ByteArray? { var i = ab; var schritte = 0
        while (i + 8 <= bis && schritte++ < 2000) { val k = holen(i, 16); if (k.size < 8) return null; fun u(o: Int) = k[o].toLong() and 255
            var g = (u(0) shl 24) or (u(1) shl 16) or (u(2) shl 8) or u(3); var kopf = 8; val art = String(k, 4, 4, Charsets.ISO_8859_1)
            if (g == 1L && k.size >= 16) { g = 0; for (o in 8..15) g = (g shl 8) or u(o); kopf = 16 } else if (g == 0L) g = bis - i
            if (g < kopf || i + g > bis) return null
            if (art == weg[0]) return if (weg.size == 1) holen(i + kopf, (g - kopf).coerceAtMost(200_000).toInt()) else suche(i + kopf, i + g, weg.drop(1), holen)
            i += g }
        return null }
}
