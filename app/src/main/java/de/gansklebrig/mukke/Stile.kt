package de.gansklebrig.mukke

/** Was über einen Titel bekannt ist, um ihn einem Stil zuzuordnen. [marken] = Schlagworte des Albums und Genre. */
class StilFrage(val marken: List<String>, val name: String, val angaben: Angaben?)

/**
 * Ein Knopf unter „Nach Genre mischen“. [worte] müssen als ganze Wörter in einem Schlagwort stehen, [nicht] schließt aus.
 * [klang] prüft zusätzlich, wie der Titel wirklich klingt (Tempo, Lautheit).
 */
class Stil(val name: String, val worte: List<String>, val nicht: List<String> = emptyList(), val teile: List<Stil> = emptyList(), val klang: (StilFrage) -> Boolean = { true })

/** Eigene Genre-Knöpfe. Kein Android, darum testbar. Reihenfolge der Zuordnung: von Hand, dann Schlagworte, dann der Klang. */
object Stile {
    /** Eine Schreibweise für alle: „DnB“, „Drum'n'Bass“ und „Drum & Bass“ sind dasselbe. Der Reihe nach, spätere bauen auf früheren auf. */
    private val GLEICH = listOf("hiphop" to "hip hop", "drum n bass" to "drum and bass", "drum bass" to "drum and bass", "drumnbass" to "drum and bass", "drumandbass" to "drum and bass", "dnb" to "drum and bass", "d n b" to "drum and bass", "d and b" to "drum and bass",
        "psychadelic" to "psychedelic", "psychodelic" to "psychedelic", "psy trance" to "psytrance", "psychedelic trance" to "psytrance", "darkpsytrance" to "darkpsy", "dark psytrance" to "darkpsy", "dark psychedelic" to "darkpsy", "dark psy" to "darkpsy", "psy core" to "psycore", "hi tech" to "hitech", "high tech" to "hitech", "hightech" to "hitech", "hi tek" to "hitech", "hitek" to "hitech",
        "lo fi" to "lofi", "low fi" to "lofi", "hard tek" to "hardtek", "hard tekk" to "hardtek", "hardtekk" to "hardtek", "hardtechno" to "hard techno", "ragga tek" to "raggatek", "triphop" to "trip hop", "down tempo" to "downtempo", "chill out" to "chillout", "break beat" to "breakbeat", "break beats" to "breakbeat", "breakbeats" to "breakbeat", "techhouse" to "tech house",
        "synth wave" to "synthwave", "neo classical" to "neoclassical", "psy chill" to "psychill", "psy dub" to "psydub", "goatrance" to "goa trance", "rnb" to "r and b", "r n b" to "r and b", "rhythm and blues" to "r and b", "dub step" to "dubstep", "dubtechno" to "dub techno", "darkambient" to "dark ambient").map { (a, b) -> " $a " to " $b " }
    private val gemerkt = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun marke(s: String): String { gemerkt[s]?.let { return it }; val b = StringBuilder(s.length + 8).append(' '); for (c in s.lowercase()) if (c.isLetterOrDigit()) b.append(c) else { if (c == '&') { if (b.last() != ' ') b.append(' '); b.append("and ") } else if (b.last() != ' ') b.append(' ') }
        if (b.last() != ' ' || b.length == 1) b.append(' '); var x = b.toString(); for ((a, n) in GLEICH) if (a in x) x = x.replace(a, n); if (s.length <= 48 && gemerkt.size < 20_000) gemerkt[s] = x; return x }
    private fun hat(marken: List<String>, worte: List<String>) = marken.any { m -> worte.any { w -> " $w " in m } }
    private fun w(s: String) = s.split(',').map { marke(it).trim() }

    /** Psy-Stücke erkennt die Analyse oft im halben Tempo. */
    private fun psyTempo(a: Angaben?): Float { val b = a?.bpm ?: 0f; return if (b in 60f..112f) b * 2 else b }
    private val PSY = w("psytrance,psy trance,psychedelic trance,psy,forest,dark psy,darkpsy,goa,goa trance,night psy")
    private val PSYCORE = w("psycore,psy core,horrordelic,speedcore psy,core psy")
    private val HITECH = w("hi tech,hitech,hi tek,hitek,hi tech psytrance,hightech psy")
    private val DARKPSY = w("darkpsy,dark psy,dark psytrance,dark psychedelic,forest psy,forest psytrance,dark forest,forest,twilight psy,night psy,dark trance")
    private val LOFI = w("lofi,lo fi,chillhop,jazzhop,lofi hip hop,beat tape")
    private val HIPHOP = w("hip hop,hiphop,rap,deutschrap,boom bap,trap,grime,conscious hip hop,turntablism,instrumental hip hop,trip hop")

    private val RUHIG = w("sleep,sleeping,sleep music,schlaf,schlafmusik,einschlafen,lullaby,lullabies,schlaflied,drone,meditation,meditative,deep listening,healing,sound bath,relaxation,entspannung,yoga,singing bowls,klangschalen,soundscape,soundscapes")
    /** Schlagworte, hinter denen fast immer ein Beat steckt. */
    private val BEAT = w("techno,trance,psytrance,goa,psychill,psybient,psydub,noise,harsh noise,industrial,ebm,metal,punk,rock,post rock,dark ambient,black metal,hardcore,breakcore,breakbeat,breaks,jungle,drum and bass,drum n bass,dnb,dubstep,dub,garage,uk garage,bass music,rap,hip hop,hiphop,trap,beats,beat,beat tape,lofi,lo fi,chillhop,jazzhop,trip hop,triphop,downtempo,down tempo,house,deep house,minimal,electro,electro swing,edm,dance,club,disco,funk,reggae,ska,synthwave,synthpop,pop,idm,footwork,ambient techno,ambient house,tekk,tekno,tribe,psy,acid,hardtek,rave")

    private val SCHLAF = RUHIG + w("ambient,chill,chill out,chillout,calm,space music,new age,modern classical,neoclassical,neo classical")
    /** Könnte zum Einschlafen taugen, sobald es angehört ist? Danach richtet sich nur, was zuerst angehört wird. */
    fun schlafKandidat(marken: List<String>): Boolean { val m = marken.map { marke(it) }; return hat(m, SCHLAF) && !hat(m, BEAT) }
    /**
     * Darf ein Lied jemanden begleiten, der gerade einschläft? Kein hörbarer Puls (vorn, Mitte, hinten), insgesamt leise,
     * keine Stelle, die weit über dem Rest liegt, und kein plötzliches Anschwellen. Im Zweifel nein.
     */
    fun ruhig(a: Angaben): Boolean { if (maxOf(a.bpm, a.bpmVorn, a.bpmHinten) > 0f || a.lufs >= 0f || a.lufs > -14f) return false
        val p = DoubleArray(a.welle.size) { Math.pow(a.welle[it] / 127.0, 2.5) }; if (p.size < 40) return true      // Leistung je Balken; der lauteste ist 1
        if (-10 * Math.log10(p.average()) > 10) return false
        val v = p.size / 12; var s = 0.0; for (i in p.indices) { if (i >= p.size / 10 && i >= v && p[i] > 0.12 && 10 * Math.log10(p[i] / maxOf(s / v, 1e-4)) > 13) return false; s += p[i]; if (i >= v) s -= p[i - v] }
        return true }

    /** In welchem Tempo ein Stil zu Hause ist, das Genauere zuerst. Halbes Tempo steht dabei, wo man es so zählen kann. */
    private val TEMPO = listOf(PSYCORE to listOf(185f..330f, 92f..165f), HITECH to listOf(165f..260f, 82f..130f), DARKPSY to listOf(136f..190f, 68f..95f), PSY + "psychedelic" to listOf(125f..330f, 62f..112f), w("breakcore,speedcore") to listOf(150f..330f, 75f..165f),
        w("tekk,hardtek,tek,tekno,freetekno,tribe,tribecore,raggatek,acidcore") to listOf(138f..260f, 75f..110f), w("hard techno,schranz") to listOf(136f..200f), w("drum and bass,neurofunk,liquid funk,jungle") to listOf(155f..192f, 77f..96f), w("dubstep,riddim,brostep") to listOf(130f..152f, 65f..76f),
        w("trap,grime") to listOf(125f..182f, 60f..95f), w("trip hop") to listOf(50f..125f), LOFI to listOf(50f..115f, 130f..182f), HIPHOP to listOf(50f..118f), w("r and b,neo soul,soul") to listOf(50f..125f), w("dub techno") to listOf(95f..140f), w("psydub,psybient,psychill,downtempo,chillout,lounge") to listOf(40f..128f),
        w("trance") to listOf(116f..165f), w("techno") to listOf(95f..172f), w("house") to listOf(102f..140f), w("reggae,dub,steppa") to listOf(58f..105f, 116f..210f), w("disco") to listOf(95f..138f))
    /** Kann ein Stück in diesem Tempo so heißen? null = darüber sagt das Tempo nichts. */
    fun tempoPasst(wort: String, bpm: Float): Boolean? { if (bpm <= 0f) return null; val m = listOf(marke(wort)); return TEMPO.firstOrNull { hat(m, it.first) }?.second?.any { bpm in it } }
    /** Nennt ein Album mehrere Stile, die im Tempo weit auseinanderliegen, gelten für dieses Lied nur die, die dazu passen. Passt keiner, bleibt alles. */
    fun passende(marken: List<String>, a: Angaben?): List<String> { val b = a?.bpm ?: 0f; if (b <= 0f || marken.size < 2) return marken; val p = marken.map { tempoPasst(it, b) }; return if (p.none { it == true }) marken else marken.filterIndexed { i, _ -> p[i] != false } }

    /** Verzerrte Gitarren und Lärm. Steht so etwas am Album, kommt es nie auf den Balkon, auch wenn „ambient“ oder „experimental“ danebensteht. */
    private val LAERM = w("metal,punk,noise,noisecore,grindcore,screamo,sludge,doom,crust,powerviolence,blackgaze,mathcore,deathcore,metalcore,emoviolence,skramz,hardcore punk,noise rock,harsh noise,power electronics,post metal,stoner rock")
    /** Zu viel davon verzerrt und lärmend für etwas Gemütliches? Noch nicht Gemessenes zählt nur, wenn es schon in den alten Zahlen nach Lärm aussieht. */
    fun rau(a: Angaben?): Boolean = a != null && (Klangfarbe.rauteil(a.klang) >= 12 || Klangfarbe.verdacht(a))
    /** Überwiegend Lärm, da hilft auch kein „Hip-Hop“ am Album. */
    private fun laerm(a: Angaben?) = Klangfarbe.rauteil(a?.klang) >= 40
    private val GEMUETLICH = w("ambient,chill,chillout,downtempo,lounge,lofi,chillhop,jazzhop,trip hop,jazz,nu jazz,bossa nova,acoustic,folk,new age,neoclassical,classical,piano,handpan,meditation,balearic,organic house,deep house,psybient,psychill,r and b,soul,neo soul,reggae,dub,world,world music")
    /** Verspricht der Knopf [wort] etwas Sanftes und das Lied ist keins? Gilt für alle Genre-Knöpfe, auch die aus Schlagworten. */
    fun verfehlt(wort: String, a: Angaben?): Boolean = rau(a) && hat(listOf(marke(wort)), GEMUETLICH) && !hat(listOf(marke(wort)), LAERM)
    private val HART = PSYCORE + HITECH + DARKPSY + PSY + w("trance,tekk,hardtek,tek,tekno,freetekno,tribe,tribecore,raggatek,acidcore,mentalcore,hard techno,schranz,hardcore,gabber,gabba,frenchcore,speedcore,breakcore,terrorcore,neurofunk,uptempo,industrial techno,industrial metal") + LAERM
    private val WEICH = w("r and b,soul,neo soul,hip hop,lofi,chillhop,jazzhop,trip hop,chill,chillout,downtempo,lounge,jazz,nu jazz,bossa nova,acoustic,folk,singer songwriter,ambient,new age,neoclassical,classical,piano,handpan,meditation,sleep,balearic,sunset,reggae,balcony vibes,pop,indie,organic house,deep house,psybient,psychill")
    /** Grobe Richtung: 1 = hart und schnell, -1 = weich und ruhig, 0 = beides oder nichts davon. Was hart ist, passt nie zu etwas Weichem. */
    fun lager(marken: Collection<String>): Int { val m = marken.map { marke(it) }; val weich = hat(m, WEICH); val hart = m.any { x -> !hat(listOf(x), WEICH) && hat(listOf(x), HART) }; return if (hart == weich) 0 else if (hart) 1 else -1 }

    private val FLOW = listOf(
        Stil("Breakbeat", w("breakbeat,breaks,breakcore,big beat,nu skool breaks,jungle,uk garage")), Stil("Drum and Bass", w("drum and bass,drum n bass,drum bass,dnb,d and b,neurofunk,liquid funk,jungle,halftime,liquid")),
        Stil("Dubstep", w("dubstep,riddim,bass music,brostep,post dubstep,140,deep dubstep")), Stil("Dub", w("dub,dub techno,roots dub,steppa,steppers,dubwise,psydub,reggae dub"), LAERM) { f -> !rau(f.angaben) },
        Stil("Downtempo", w("downtempo,down tempo,trip hop,triphop,chillout,psybient,slow techno,glitch hop"), LAERM) { f -> !rau(f.angaben) }, Stil("Hip-Hop", HIPHOP, LAERM) { f -> !laerm(f.angaben) })

    val ALLE = listOf(
        Stil("Flow", FLOW.flatMap { it.worte }, teile = FLOW),
        // Zum Schlafen kommt nur, was angehört und für ruhig befunden ist (siehe [ruhig]). Unbekanntes bleibt immer draußen.
        Stil("Sleep", SCHLAF, BEAT) { f -> f.angaben?.let { ruhig(it) } == true },
        Stil("Darkpsy", DARKPSY, PSYCORE + HITECH) { f -> psyTempo(f.angaben).let { it <= 0f || it < 178f } },
        Stil("Tekk", w("tekk,hardtekk,hard tekk,hardtek,hard tek,tek,tekno,freetekno,free tekno,tribe,tribecore,acidcore,mentalcore,hardtechno,hard techno,schranz,raggatek")),
        Stil("Psycore", PSYCORE),
        Stil("Hi-Tech", HITECH, PSYCORE),
        Stil("Trance", w("trance,goa,goa trance,psytrance,psy trance,progressive trance,progressive psytrance,psychedelic trance,uplifting trance,acid trance,zenonesque,full on"), PSYCORE + HITECH + DARKPSY) { f -> psyTempo(f.angaben).let { it <= 0f || it < 168f } },
        Stil("Hip-Hop", HIPHOP, LOFI + LAERM) { f -> !laerm(f.angaben) },
        Stil("Lo-Fi", LOFI, LAERM) { f -> !rau(f.angaben) },
        Stil("Bands", w("rock,indie,indie rock,alternative,alternative rock,metal,punk,punk rock,post rock,post punk,stoner,stoner rock,doom,psychedelic rock,krautrock,garage rock,funk,soul,blues,folk,folk rock,ska,reggae,grunge,hardcore punk,math rock,prog,progressive rock,liedermacher,singer songwriter,jazz,brass,balkan,live band,band"),
            w("techno,trance,psytrance,electronic music,edm,drum and bass,dubstep,lofi,lo fi,future funk,liquid funk")),
        Stil("Instrumentals", w("instrumental,instrumentals,instrumental hip hop,post rock,neoclassical,neo classical,modern classical,classical,klassik,piano,solo piano,handpan,hang,hang drum,didgeridoo,acoustic guitar,fingerstyle,cello,score,soundtrack,beats"), w("rap,vocal,vocals,singer songwriter") + LAERM) { f -> !laerm(f.angaben) },
        Stil("Balcony Vibes", w("downtempo,down tempo,chill,chillout,chill out,chillhop,balearic,lounge,organic house,deep house,melodic house,trip hop,nu jazz,jazzhop,reggae,dub,psydub,psybient,world,world music,afro house,afrobeat,cumbia,electro swing,bossa nova,soul,sunset,summer,tropical,funk"),
            w("hardcore,darkpsy,psycore,techno,drone,dark ambient,horror,industrial") + LAERM) { f -> val a = f.angaben; a == null || !rau(a) && (a.bpm <= 0f || a.bpm in 66f..126f) },
    )
    private val nach = ALLE.associateBy { it.name }
    fun von(name: String) = nach[name]

    /** Steht dieses Schlagwort für den Stil? */
    fun gehoert(wort: String, s: Stil) = hat(listOf(marke(wort)), s.worte)
    private fun passtZu(s: Stil, m: List<String>, f: StilFrage): Boolean = hat(m, s.worte) && !hat(m, s.nicht) && s.klang(f) && (s.teile.isEmpty() || s.teile.any { passtZu(it, m, f) })
    /**
     * Zu welchen Knöpfen gehört ein Titel? [vonHand]: Stil → true (gehört dazu) oder false (gehört nicht dazu); das gilt immer zuerst.
     * Wer nur „Psytrance“ an sein Album schreibt, wird nach Tempo einsortiert.
     */
    fun zuordnen(f: StilFrage, vonHand: Map<String, Boolean> = emptyMap()): Set<String> {
        val m = passende(f.marken, f.angaben).map { marke(it) }; val o = LinkedHashSet<String>()
        for (s in ALLE) if (passtZu(s, m, f)) o += s.name
        if (hat(m, PSY) && f.angaben != null) { val t = psyTempo(f.angaben); if (t >= 190f) { o += "Psycore"; o -= "Trance"; o -= "Darkpsy" } else if (t >= 170f && "Psycore" !in o) { o += "Hi-Tech"; o -= "Trance"; o -= "Darkpsy" } }
        if (Regex("(?i)[(\\[ -]instrumental\\b").containsMatchIn(f.name)) o += "Instrumentals"
        for ((s, an) in vonHand) if (s == WEG) continue else if (an) o += s else o -= s
        return o
    }

    /** In welche Richtungen eines Stils (Flow) gehört ein Titel? */
    fun richtungen(s: Stil, f: StilFrage): List<Int> { val m = passende(f.marken, f.angaben).map { marke(it) }; return s.teile.indices.filter { passtZu(s.teile[it], m, f) } }
    /** Zum Einschlafen: vom Lauteren zum immer Leiseren. Unbekanntes in die Mitte. */
    fun schlafOrdnen(l: List<Titel>, angaben: (String) -> Angaben?): List<Titel> { val bekannt = l.mapNotNull { t -> angaben(t.id)?.lufs?.takeIf { it < 0 } }; val mitte = if (bekannt.isEmpty()) -20f else bekannt.sorted()[bekannt.size / 2]
        return l.sortedByDescending { t -> angaben(t.id)?.lufs?.takeIf { it < 0 } ?: mitte } }

    /** Reihenfolge der Knöpfe: Favoriten zuerst (zuletzt gesetzter vorn), dann nach Nutzung, sonst wie gehabt. */
    fun ordnen(namen: List<String>, favoriten: List<String>, nutzung: Map<String, Int>): List<String> { val f = favoriten.filter { it in namen }; return f + namen.filter { it !in f }.sortedByDescending { nutzung[it] ?: 0 } }
    /** Nutzung als Zeilen „Name, Tab, Zahl“. Beim Zählen verblasst Altes langsam, damit die Reihenfolge dem Geschmack folgt. */
    fun nutzung(s: String): Map<String, Int> = s.split('\n').mapNotNull { z -> z.substringBefore('\t', "").takeIf { it.isNotEmpty() }?.let { Pair(it, z.substringAfter('\t').toIntOrNull() ?: 0) } }.toMap()
    fun gezaehlt(s: String, name: String): String { val m = LinkedHashMap(nutzung(s)); for (k in m.keys.toList()) m[k] = m[k]!! * 97 / 100; m[name] = (m[name] ?: 0) + 100; return m.filterValues { it > 0 }.entries.joinToString("\n") { "${it.key}\t${it.value}" } }

    /** Kein Genre, sondern: Dieses Album will ich nicht mehr hören. Steht bei den Zuordnungen von Hand und reist darum mit dem Abgleich. */
    const val WEG = "Ausgeblendet"
    /** Schlüssel der ausgeblendeten Alben. */
    fun weg(vonHand: Map<String, Map<String, Boolean>>): Set<String> = vonHand.filterValues { it[WEG] == true }.keys
    /** Fürs Mischen: ohne Ausgeblendetes. Wer genau ein ausgeblendetes Album mischt, bekommt es trotzdem. */
    fun ohneWeg(l: List<Titel>, weg: Set<String>): List<Titel> = if (weg.isEmpty()) l else l.filter { it.albumId !in weg }.ifEmpty { l }

    // von Hand: „Album-Schlüssel, Tab, Stil, Tab, 1/0“
    fun vonHand(s: String): Map<String, Map<String, Boolean>> { val m = HashMap<String, HashMap<String, Boolean>>(); for (z in s.split('\n')) { val t = z.split('\t'); if (t.size == 3) m.getOrPut(t[0]) { HashMap() }[t[1]] = t[2] == "1" }; return m }
    fun vonHandSetzen(s: String, album: String, stil: String, an: Boolean?): String { val v = "$album\t$stil\t"; return (s.split('\n').filter { it.isNotEmpty() && !it.startsWith(v) } + (if (an == null) emptyList() else listOf(v + (if (an) "1" else "0")))).joinToString("\n") }
}
