package de.gansklebrig.mukke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AbgleichTest {
    private class Lager : Ablage { val d = LinkedHashMap<String, Pair<Int, String>>(); var aus = false; var n = 0
        override fun liste(): Map<String, String> { if (aus) throw java.io.IOException("weg"); return d.mapValues { "${it.value.first}" } }
        override fun lesen(name: String) = d[name]!!.second
        override fun schreiben(name: String, text: String) { if (aus) throw java.io.IOException("weg"); d[name] = Pair(++n, text) } }
    private class Geraet(val vorsatz: String, lieder: List<String>) : AbBestand {
        val t = LinkedHashMap<String, Titel>(); val h = LinkedHashMap<String, Long>(); val a = LinkedHashMap<String, Long>(); val l = LinkedHashMap<Long, Playliste>(); val s = HashMap<String, Long>(); val ab = HashMap<String, String>(); val g = HashSet<String>(); val st = HashMap<String, Boolean>(); var nr = 0L
        init { lieder.forEach { dazu(it) } }
        fun dazu(n: String, id: String = "$vorsatz$n") { t[id] = Titel(id, Quelle.LOKAL, n, "Reh", "A", "a", dauerMs = 60000) }
        override fun titel(id: String) = t[id]; var schnell: Map<String, String>? = null
        override fun finde(r: LiedRef) = schnell?.let { m -> m[r.schluessel]?.let { "$vorsatz$it" } } ?: t.values.firstOrNull { it.schluessel == r.schluessel }?.id
        override fun herzen() = h.toList(); override fun herz(id: String, an: Boolean, zeit: Long) { if (an) h[id] = zeit else h.remove(id) }
        override fun alben() = a.toList(); override fun album(schluessel: String, an: Boolean) { if (an) a[schluessel] = 1 else a.remove(schluessel) }
        override fun listen() = l.values.toList(); override fun listeNeu(name: String, titel: List<String>): Long { l[++nr] = Playliste(nr, name, "eigen", titel); return nr }
        override fun listeSetzen(nr: Long, name: String, titel: List<String>) { l[nr] = Playliste(nr, name, "eigen", titel) }; override fun listeWeg(nr: Long) { l.remove(nr) }
        override fun stellen() = s; override fun stelle(id: String, ms: Long) { if (ms > 0) s[id] = ms else s.remove(id) }
        override fun abos() = ab; override fun abo(adresse: String, an: Boolean) { if (an) ab[adresse] = "P" else ab.remove(adresse) }
        override fun gehoert() = g; override fun gehoert(id: String, an: Boolean) { if (an) g += id else g -= id }
        override fun stile() = st; override fun stil(k: String, an: Boolean?) { if (an == null) st.remove(k) else st[k] = an }
    }
    private var uhr = 1_000_000L
    private inner class Seite(val name: String, val g: Geraet, val lager: Lager) { var u = AbUebersetzer(g); var ab = Abgleicher(name, name, u) { ++uhr }; var platte = Pair("", "")
        fun los() = ab.abgleichen(lager) { platte = Pair(it, u.merken()) }
        fun neustart() { u = AbUebersetzer(g).also { it.erinnern(platte.second) }; ab = Abgleicher(name, name, u) { ++uhr }.also { it.erinnern(platte.first) } } }

    @Test fun herzenHinUndZurueck() { val lager = Lager(); val h = Seite("handy", Geraet("lokal:", listOf("Tau", "Moos")), lager); val p = Seite("pc", Geraet("C:/", listOf("Tau", "Farn")), lager)
        h.g.herz("lokal:Tau", true, 5); p.g.herz("C:/Farn", true, 6); h.los(); p.los(); h.los()
        assertEquals(setOf("C:/Tau", "C:/Farn"), p.g.h.keys); assertEquals(setOf("lokal:Tau"), h.g.h.keys)          // Farn gibt es auf dem Handy nicht
        p.g.herz("C:/Tau", false, 0); p.los(); h.los(); assertTrue(h.g.h.isEmpty())
        // Farn kommt später aufs Handy: das wartende Herz erscheint, und es wird nicht als „gelöscht“ missverstanden
        h.g.dazu("Farn"); h.neustart(); h.los(); assertEquals(setOf("lokal:Farn"), h.g.h.keys); p.los(); assertEquals(setOf("C:/Farn"), p.g.h.keys)
        assertTrue(!h.los()); val n = lager.n; h.los(); p.los(); assertEquals("ohne Änderung wird nichts geschrieben", n, lager.n) }
    @Test fun ohneNetzUndNeueste() { val lager = Lager(); val h = Seite("handy", Geraet("lokal:", listOf("Tau")), lager); val p = Seite("pc", Geraet("C:/", listOf("Tau")), lager); h.los(); p.los()
        lager.aus = true; h.g.herz("lokal:Tau", true, 9); try { h.los(); assertTrue(false) } catch (_: java.io.IOException) { }; assertTrue(h.ab.erfassen()); h.platte = Pair(h.ab.merken(), h.u.merken()); h.neustart(); lager.aus = false
        h.los(); p.los(); assertEquals(1, p.g.h.size)
        // beide ändern, das Spätere gilt – egal, wer zuerst abgleicht
        h.g.herz("lokal:Tau", false, 0); h.ab.erfassen(); p.g.h.clear(); p.g.herz("C:/Tau", true, 0); p.g.album("reh|a", true); p.ab.erfassen(); p.los(); h.los(); p.los(); assertTrue(h.g.h.isEmpty() && p.g.h.isEmpty() && h.g.a.size == 1) }
    @Test fun fehlendeDateiIstKeinLoeschen() { val lager = Lager(); val h = Seite("handy", Geraet("lokal:", listOf("Tau")), lager); val p = Seite("pc", Geraet("C:/", listOf("Tau")), lager)
        h.g.herz("lokal:Tau", true, 5); h.los(); p.los(); h.g.t.clear(); h.neustart(); h.los(); p.los(); assertEquals(1, p.g.h.size)
        lager.d["geraet-x.json"] = Pair(99, "{\"mukke\":1,\"ger"); lager.d["fremd.txt"] = Pair(1, "?"); p.los(); assertEquals(1, p.g.h.size) }
    @Test fun grosseSammlungBleibtFlott() { val lager = Lager(); val l = (1..4000).map { "Lied $it" }; val a = Seite("handy", Geraet("lokal:", l), lager); val b = Seite("pc", Geraet("C:/", l), lager); val nach = l.associateBy { "reh|" + normTitel(it) }
        l.forEach { a.g.herz("lokal:$it", true, 5) }; val t = System.nanoTime(); a.los(); b.g.schnell = nach; val schritte = ArrayList<Float>(); b.ab.schritt = { _, x -> schritte += x }; b.los(); val ms = (System.nanoTime() - t) / 1_000_000; assertEquals(4000, b.g.h.size); assertTrue("dauerte $ms ms", ms < 4000); assertTrue(schritte.size >= 4 && schritte == schritte.sorted()) }
    /** Die Oberfläche fragt nach den anderen Geräten, während ein Durchgang auf das Netz (oder auf sie selbst) wartet. */
    @Test fun anzeigeWartetNie() { val lager = Lager(); val h = Seite("handy", Geraet("lokal:", listOf("Tau")), lager); h.los(); val drin = java.util.concurrent.CountDownLatch(1); val auf = java.util.concurrent.CountDownLatch(1)
        val zaeh = object : Ablage by lager { override fun lesen(name: String): String { drin.countDown(); auf.await(); return lager.lesen(name) } }; val p = Seite("pc", Geraet("C:/", listOf("Tau")), lager); val f = Thread { p.ab.abgleichen(zaeh) { } }.apply { start() }; drin.await()
        var da: List<String>? = null; val o = Thread { da = p.ab.andere }.apply { start() }; o.join(1000); val gut = da != null; auf.countDown(); f.join(); assertTrue("Anzeige wartete auf den Durchgang", gut); assertEquals(listOf("handy"), p.ab.andere) }
    @Test fun ohneAenderungNichtsAufDiePlatte() { val lager = Lager(); val h = Seite("handy", Geraet("lokal:", listOf("Tau")), lager); h.g.herz("lokal:Tau", true, 5); h.los(); h.los(); var n = 0; repeat(5) { h.ab.abgleichen(lager) { n++ } }; assertEquals(0, n); h.g.herz("lokal:Tau", false, 0); h.ab.abgleichen(lager) { n++ }; assertTrue(n > 0) }
    @Test fun playlists() { val lager = Lager(); val h = Seite("handy", Geraet("lokal:", listOf("A", "B", "C")), lager); val p = Seite("pc", Geraet("C:/", listOf("A", "C")), lager)
        val a = h.g.listeNeu("Feuer", listOf("lokal:A", "lokal:B", "lokal:C")); p.g.listeNeu("Feuer", listOf("C:/C")); h.los(); p.los(); h.los()
        val b = p.g.l.values.single(); assertEquals(listOf("C:/A", "fern:reh|b", "C:/C"), b.titel)
        // am PC umsortiert: das dort unsichtbare B geht nicht verloren
        p.g.listeSetzen(b.id, "Feuer 2", sichtbarVerschieben(b.titel, { it in p.g.t }, 1, 0)); p.los(); h.los(); assertEquals("Feuer 2", h.g.l[a]!!.name); assertEquals(listOf("lokal:C", "lokal:A", "lokal:B"), h.g.l[a]!!.titel)
        h.g.listeWeg(a); h.los(); p.los(); assertTrue(p.g.l.isEmpty()); p.los(); h.los(); assertTrue(h.g.l.isEmpty())
        assertEquals(listOf("x", "?", "z"), sichtbarEntfernen(listOf("x", "?", "y", "z"), { it != "?" }, 1, "y")) }
    @Test fun github() { val d = HashMap<String, Pair<String, String>>(); var n = 0; var privat = true
        val w = object : Web { override fun ruf(url: String, methode: String, kopf: Map<String, String>, koerper: String?, wartenMs: Int): Antwort { assertEquals("Bearer k", kopf["Authorization"]); assertTrue(url.startsWith("https://api.github.com/repos/ich/ab"))
            val x = url.substringAfter("/contents/", "-")
            return when { x == "-" -> Antwort(200, "{\"private\":$privat}"); x == "" -> if (d.isEmpty()) Antwort(404, "{\"message\":\"This repository is empty.\"}") else Antwort(200, d.entries.joinToString(",", "[", "]") { "{\"type\":\"file\",\"name\":\"${it.key}\",\"sha\":\"${it.value.first}\"}" })
                methode == "PUT" -> { val m = Json.lesen(koerper!!) as Map<*, *>; if (d[x]?.first != m["sha"]) Antwort(409, "{}") else { d[x] = Pair("s${++n}", String(java.util.Base64.getDecoder().decode(m["content"] as String))); Antwort(200, "{\"content\":{\"sha\":\"s$n\"}}") } }
                else -> d[x]?.let { Antwort(200, it.second) } ?: Antwort(404, "{}") } } }
        val a = GitHubAblage("ich/ab", "k", w); a.pruefen(); assertTrue(a.liste().isEmpty()); a.schreiben("geraet-x.json", "Größe"); a.schreiben("geraet-x.json", "zwei ü"); assertEquals("zwei ü", a.lesen("geraet-x.json")); assertEquals("s2", a.liste()["geraet-x.json"])
        privat = false; try { a.pruefen(); assertTrue(false) } catch (_: QuellFehler) { }; try { GitHubAblage("../x", "k", w); assertTrue(false) } catch (_: QuellFehler) { }
        val g = listOf(Gehoert(5, "bct:1", 60, "Tau \"x\"", "Reh", "A")); assertEquals("Tau \"x\"", AbVerlauf.lesen(AbVerlauf.schreiben(g))[0].name) }
    @Test fun rest() { val lager = Lager(); val h = Seite("handy", Geraet("lokal:", listOf("Set")), lager); val p = Seite("pc", Geraet("C:/", listOf("Set")), lager); h.los(); p.los()
        h.g.stelle("lokal:Set", 90_000); h.g.stelle("pod:1", 5000); h.g.abo("https://x/f", true); h.g.gehoert("pod:2", true); h.g.stil("reh|a\tSleep", false); h.los(); p.los()
        assertEquals(90_000L, p.g.s["C:/Set"]); assertEquals(5000L, p.g.s["pod:1"]); assertEquals(setOf("https://x/f"), p.g.ab.keys); assertEquals(setOf("pod:2"), p.g.g); assertEquals(false, p.g.st["reh|a\tSleep"])
        p.g.stelle("C:/Set", 0); p.g.stil("reh|a\tSleep", null); p.g.abo("https://x/f", false); p.los(); h.los(); assertTrue(h.g.s.keys == setOf("pod:1") && h.g.st.isEmpty() && h.g.ab.isEmpty()) }
}
