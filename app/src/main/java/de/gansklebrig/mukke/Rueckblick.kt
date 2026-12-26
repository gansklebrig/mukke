package de.gansklebrig.mukke

import java.util.Calendar
import java.util.TimeZone

/** Einmal gehört. [zeit] = Ende in Sekunden seit 1970, [sek] = wie lange wirklich. */
class Gehoert(val zeit: Long, val id: String, val sek: Int, val name: String, val kuenstler: String, val album: String)
class Rang(val name: String, val wer: String, val sek: Int, val mal: Int, val id: String)
class Kauf(val zeit: Long, val name: String, val kuenstler: String, val cover: String, val schluessel: String)

/** Alles, was der Rückblick zeigt. */
class Rueckblick(
    val titel: String, val von: Long, val bis: Long, val sek: Int, val mal: Int, val lieder: Int, val kuenstlerZahl: Int, val albenZahl: Int,
    val stunden: IntArray, val wochentage: IntArray, val tage: Map<Long, Int>, val monate: IntArray,
    val topKuenstler: List<Rang>, val topLieder: List<Rang>, val topAlben: List<Rang>, val genres: List<Pair<String, Int>>,
    val bpm: Float, val tempi: IntArray, val tonarten: Map<String, Int>, val tonart: String, val schnell: Pair<Rang, Float>?, val langsam: Pair<Rang, Float>?, val schlaege: Long, val handpan: Int,
    val sitzung: Pair<Long, Int>, val schleife: Pair<Rang, Long>?, val serie: Int, val staerkster: Pair<Long, Int>, val staerksterAlbum: String,
    val neueKuenstler: Int, val davorSek: Int, val gesprochenSek: Int, val gesprochen: List<Rang>, val streams: Int,
    val kaeufe: List<Kauf>, val kaeufeJeJahr: List<Pair<Int, Int>>, val kaeufeGesamt: Int, val nieGehoert: Int,
) {
    val minuten: Int get() = sek / 60
    val stundenZahl: Float get() = sek / 3600f
    /** Stunde (0–23), in der am meisten lief. */
    val spitzeStunde: Int get() = stunden.indices.maxByOrNull { stunden[it] } ?: 0
    val spitzeTag: Int get() = wochentage.indices.maxByOrNull { wochentage[it] } ?: 0
    fun anteilStunden(von: Int, bis: Int): Float { val s = stunden.sum(); if (s == 0) return 0f; var x = 0; var i = von; while (i != bis) { x += stunden[i]; i = (i + 1) % 24 }; return x / s.toFloat() }

    /** Ein Spitzname aus dem, was wirklich war: wann, wie treu, wie lange. */
    val typ: Pair<String, String> get() {
        val nacht = anteilStunden(22, 5); val frueh = anteilStunden(5, 10); val abend = anteilStunden(17, 22)
        val wann = if (nacht >= 0.33f) "Mitternachts" else if (frueh >= 0.33f) "Morgen" else if (abend >= 0.4f) "Abend" else "Tages"
        val treu = if (sek > 0) (topKuenstler.firstOrNull()?.sek ?: 0) / sek.toFloat() else 0f; val vielfalt = if (sek > 0) kuenstlerZahl / (sek / 3600f).coerceAtLeast(1f) else 0f
        val (was, warum) = if (sitzung.second >= 4 * 3600) "Marathoni" to "Wenn du loslegst, dann richtig: ${dauer(sitzung.second)} am Stück."
            else if (treu >= 0.3f) "Treue" to "${(treu * 100).toInt()} % deiner Zeit gehörten einem einzigen Künstler."
            else if (vielfalt >= 1.6f) "Entdecker" to "$kuenstlerZahl Künstler in ${dauer(sek)} – du bleibst neugierig."
            else if (bpm in 1f..98f) "Schweber" to "Im Schnitt ${Math.round(bpm)} BPM. Du hast es nicht eilig."
            else if (bpm >= 128f) "Tänzer" to "Im Schnitt ${Math.round(bpm)} BPM. Stillsitzen geht anders."
            else "Genießer" to "Von allem etwas, und nichts zu viel."
        return Pair("$wann-$was", warum)
    }

    companion object {
        /** Grobe Schätzung: 0,3 bis 0,5 US-Cent je Stream, gerechnet mit der Mitte. Stand 2026. */
        const val STREAM_CENT = 0.4
        /** So viel kommt laut Bandcamp im Schnitt bei Künstler oder Label an. */
        const val BANDCAMP_ANTEIL = 0.82
        fun streamGeld(n: Int) = n * STREAM_CENT / 100
        fun kaufGeld(n: Int, preis: Int) = n * preis * BANDCAMP_ANTEIL
        /** So oft müsste gestreamt werden, bis so viel ankommt wie bei einem Kauf zu [preis] Euro. */
        fun streamsJeKauf(preis: Int) = Math.round(preis * BANDCAMP_ANTEIL * 100 / STREAM_CENT).toInt()

        fun dauer(s: Int): String { val m = s / 60; return if (m >= 60) "${m / 60} Std" + (if (m % 60 > 0 && m < 1200) " ${m % 60} Min" else "") else "$m Min" }
        fun zahl(n: Long): String = n.toString().reversed().chunked(3).joinToString(".").reversed()
        /** „16.12 Uhr“ klingt nach Fahrplan: Vergleiche, die man sich vorstellen kann. Nur, was mindestens einmal hineinpasst. */
        fun vergleiche(minuten: Int): List<String> { val o = ArrayList<String>(); fun x(je: Double) = minuten / je
            fun mal(d: Double) = if (d >= 10) zahl(Math.round(d)) else "%.1f".format(java.util.Locale.GERMAN, d).removeSuffix(",0")
            if (x(682.0) >= 1) o += "${mal(x(682.0))} × „Der Herr der Ringe“, alle drei Teile in der langen Fassung"
            if (x(92.5) >= 1) o += "In der Zeit ist die Raumstation ISS ${mal(x(92.5))}-mal um die Erde geflogen"
            if (x(2400.0) >= 1) o += "${mal(x(2400.0))} Arbeitswochen, nur schöner"
            if (minuten >= 10) o += "Dein Herz hat dabei etwa ${zahl(minuten * 70L / 1000 * 1000)}-mal geschlagen"
            return o }

        private fun tag(zeit: Long, z: TimeZone) = Math.floorDiv(zeit * 1000 + z.getOffset(zeit * 1000), 86_400_000L)

        /**
         * [alles] = kompletter Verlauf, [von]/[bis] der Zeitraum. [angaben], [genre] schlagen Titel nach. [alben] = Schlüssel aller Alben der Sammlung.
         */
        fun rechnen(titel: String, alles: List<Gehoert>, von: Long, bis: Long, z: TimeZone, angaben: (String) -> Angaben?, genre: (String) -> String, handpan: String, kaeufe: List<Kauf>, alben: Collection<String>): Rueckblick {
            fun wort(g: Gehoert) = g.id.startsWith("pod:") || g.id.startsWith("buch:")
            val drin = alles.filter { it.zeit in von until bis && it.sek > 0 }.sortedBy { it.zeit }; val l = drin.filter { !wort(it) }; val sum = l.sumOf { it.sek }
            val stunden = IntArray(24); val woche = IntArray(7); val monate = IntArray(12); val tage = java.util.TreeMap<Long, Int>(); val k = Calendar.getInstance(z)
            for (g in l) { var t = g.zeit - g.sek; var rest = g.sek          // lange Sets auf die Stunden verteilen, in denen sie wirklich liefen
                while (rest > 0) { k.timeInMillis = t * 1000; val st = minOf(rest, 3600 - k.get(Calendar.MINUTE) * 60 - k.get(Calendar.SECOND)); stunden[k.get(Calendar.HOUR_OF_DAY)] += st; woche[(k.get(Calendar.DAY_OF_WEEK) + 5) % 7] += st; monate[k.get(Calendar.MONTH)] += st; tage.merge(tag(t, z), st, Int::plus); t += st; rest -= st } }
            fun rang(s: List<Gehoert>, f: (Gehoert) -> String, name: (Gehoert) -> String, wer: (Gehoert) -> String) = s.filter { f(it).isNotEmpty() }.groupBy(f).values.map { x -> val a = x.maxByOrNull { it.zeit }!!; Rang(name(a), wer(a), x.sumOf { it.sek }, x.count { it.sek >= 30 }, a.id) }.sortedWith(compareByDescending<Rang> { it.sek }.thenBy { it.name })
            val lied = { g: Gehoert -> normName(g.kuenstler) + "|" + normTitel(g.name) }
            val kuenstler = rang(l, { normName(it.kuenstler) }, { it.kuenstler }, { "" }); val lieder = rang(l, lied, { it.name }, { it.kuenstler }).sortedWith(compareByDescending<Rang> { it.mal }.thenByDescending { it.sek })
            val alb = rang(l.filter { it.album.isNotEmpty() }, { normName(it.kuenstler) + "|" + normTitel(it.album) }, { it.album }, { it.kuenstler })
            // Klang, gewichtet nach Hörzeit
            var bs = 0.0; var bz = 0; val tempi = IntArray(16); val ton = HashMap<String, Int>(); var schlaege = 0.0; var hand = 0; var tonSek = 0
            for (g in l) { val a = angaben(g.id) ?: continue; if (a.bpm > 0) { bs += a.bpm.toDouble() * g.sek; bz += g.sek; schlaege += a.bpm / 60.0 * g.sek; tempi[((a.bpm - 60) / 8).toInt().coerceIn(0, 15)] += g.sek }
                if (a.tonart.isNotEmpty()) { ton.merge(a.tonart, g.sek, Int::plus); tonSek += g.sek; if (handpan.isNotEmpty() && tonAbstand(handpan, a.tonart) <= 1) hand += g.sek } }
            val mitTempo = lieder.filter { it.mal >= 1 }.mapNotNull { r -> angaben(r.id)?.bpm?.takeIf { it > 0 }?.let { Pair(r, it) } }
            // längste Sitzung: Pausen bis 15 Minuten gehören dazu
            var best = Pair(0L, 0); var start = 0L; var ende = 0L; var sek = 0
            for (g in l) { if (g.zeit - g.sek - ende > 900) { start = g.zeit - g.sek; sek = 0 }; sek += g.sek; ende = g.zeit; if (sek > best.second) best = Pair(start, sek) }
            val schleife = l.filter { it.sek >= 30 }.groupBy { lied(it) + "@" + tag(it.zeit, z) }.values.maxByOrNull { it.size }?.takeIf { it.size >= 3 }?.let { x -> Pair(Rang(x[0].name, x[0].kuenstler, x.sumOf { it.sek }, x.size, x[0].id), tag(x[0].zeit, z)) }
            var serie = 0; var lauf = 0; var vor = Long.MIN_VALUE; for ((t, s) in tage) { if (s < 60) continue; lauf = if (t == vor + 1) lauf + 1 else 1; vor = t; serie = maxOf(serie, lauf) }
            val stark = tage.entries.maxByOrNull { it.value }?.let { Pair(it.key, it.value) } ?: Pair(0L, 0)
            val starkAlbum = l.filter { tag(it.zeit - it.sek, z) == stark.first && it.album.isNotEmpty() }.groupBy { it.album }.maxByOrNull { e -> e.value.sumOf { it.sek } }?.key ?: ""
            val davor = alles.filter { it.zeit < von && !wort(it) }; val alt = davor.mapTo(HashSet()) { normName(it.kuenstler) }; val lang = bis - von
            val worte = drin.filter { wort(it) }; val gehoertAlben = alles.mapTo(HashSet()) { normName(it.kuenstler) + "|" + normTitel(it.album) }
            fun jahr(t: Long): Int { k.timeInMillis = t * 1000; return k.get(Calendar.YEAR) }
            return Rueckblick(titel, von, bis, sum, l.count { it.sek >= 30 }, lieder.size, kuenstler.size, alb.size, stunden, woche, tage, monate, kuenstler.take(10), lieder.take(50), alb.take(10),
                l.groupBy { genre(it.id) }.filterKeys { it.isNotEmpty() }.map { (g, x) -> Pair(g, x.sumOf { it.sek }) }.sortedByDescending { it.second }.take(8),
                if (bz > 0) (bs / bz).toFloat() else 0f, tempi, ton, ton.maxByOrNull { it.value }?.key ?: "", mitTempo.maxByOrNull { it.second }, mitTempo.minByOrNull { it.second }, schlaege.toLong(), if (tonSek > 0) hand * 100 / tonSek else 0,
                best, schleife, serie, stark, starkAlbum, if (davor.isEmpty()) 0 else kuenstler.count { normName(it.name) !in alt }, davor.filter { it.zeit >= von - lang }.sumOf { it.sek },
                worte.sumOf { it.sek }, rang(worte, { it.album }, { it.album }, { it.kuenstler }).take(3), l.count { it.sek >= 30 },
                kaeufe.filter { it.zeit in von until bis }.sortedByDescending { it.zeit }, kaeufe.filter { it.zeit > 0 }.groupingBy { jahr(it.zeit) }.eachCount().toList().sortedBy { it.first }, kaeufe.size, alben.count { it !in gehoertAlben })
        }
        /** Zeiträume, zu denen es etwas zu erzählen gibt: Name, von, bis. Neuestes zuerst. */
        fun zeitraeume(alles: List<Gehoert>, jetzt: Long, z: TimeZone): List<Triple<String, Long, Long>> { val m = alles.filter { !it.id.startsWith("pod:") && !it.id.startsWith("buch:") }; if (m.isEmpty()) return emptyList(); val k = Calendar.getInstance(z)
            fun jahr(t: Long): Int { k.timeInMillis = t * 1000; return k.get(Calendar.YEAR) }
            fun ab(j: Int): Long { k.clear(); k.set(j, 0, 1, 0, 0, 0); return k.timeInMillis / 1000 }
            val jahre = m.map { jahr(it.zeit) }.distinct().sortedDescending(); val o = jahre.map { Triple("$it", ab(it), ab(it + 1)) }.toMutableList()
            if (m.any { it.zeit > jetzt - 30 * 86400L }) o += Triple("Letzte 30 Tage", jetzt - 30 * 86400L, jetzt + 1)
            if (jahre.size > 1) o += Triple("Alles bisher", 0L, jetzt + 1); return o }
    }
}
