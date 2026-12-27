package de.gansklebrig.mukke

/** Abgleich über ein privates GitHub-Repository. [schluessel] = Fine-grained Token, nur für dieses eine Repository („Contents: Read and write“). */
class GitHubAblage(private val ort: String, private val schluessel: String, private val web: Web = Netz) : Ablage {
    companion object { /** Nur der Emulator-Test stellt das um. */ @Volatile var HEIM = "https://api.github.com" }
    private val basis = "$HEIM/repos/$ort"; private val sha = HashMap<String, String>()
    init { if (!Regex("[A-Za-z0-9-]+/[A-Za-z0-9._-]+").matches(ort)) throw QuellFehler("Das Repository bitte so angeben: name/repository") }
    private fun ruf(weg: String, wie: String = "GET", was: String? = null, art: String = "application/vnd.github+json") = try { web.ruf(basis + weg, wie, mapOf("Authorization" to "Bearer $schluessel", "Accept" to art, "X-GitHub-Api-Version" to "2022-11-28"), was, 30_000) } catch (_: java.io.IOException) { throw QuellFehler("GitHub nicht erreichbar") }
    private fun fehler(a: Antwort): Nothing = throw QuellFehler(when (a.code) { 401 -> "GitHub nimmt den Schlüssel nicht (mehr) an"; 403, 429 -> "GitHub bremst gerade oder der Schlüssel darf das nicht"; 404 -> "Repository nicht gefunden – Name und Schlüssel prüfen"; else -> "GitHub meldet ${a.code}" })
    /** Beim Einrichten: gibt es das Repository, und ist es wirklich privat? */
    fun pruefen() { val a = ruf(""); if (a.code != 200) fehler(a); val m = Json.lesen(a.text) as? Map<*, *>; if (m?.get("private") != true) throw QuellFehler("Das Repository ist öffentlich. Bitte ein privates nehmen, sonst kann jeder deine Listen lesen") }
    override fun liste(): Map<String, String> { val a = ruf("/contents/"); if (a.code == 404) { if (a.text.contains("empty")) return emptyMap(); fehler(a) }; if (a.code != 200) fehler(a)
        sha.clear(); for (x in Json.lesen(a.text) as? List<*> ?: emptyList<Any>()) { val m = x as? Map<*, *> ?: continue; if (m["type"] == "file") sha[m["name"] as String] = m["sha"] as String }; return HashMap(sha) }
    override fun lesen(name: String): String { val a = ruf("/contents/${kodiert(name)}", art = "application/vnd.github.raw+json"); if (a.code != 200) fehler(a); return a.text }
    override fun schreiben(name: String, text: String) { val b = java.util.Base64.getEncoder().encodeToString(text.toByteArray())
        val a = ruf("/contents/${kodiert(name)}", "PUT", "{\"message\":\"Abgleich\",\"content\":\"$b\"" + (sha[name]?.let { ",\"sha\":\"$it\"" } ?: "") + "}"); if (a.code == 409 || a.code == 422) throw QuellFehler("Ein anderes Gerät war gerade schneller, gleich noch einmal"); if (a.code != 200 && a.code != 201) fehler(a)
        (((Json.lesen(a.text) as? Map<*, *>)?.get("content") as? Map<*, *>)?.get("sha") as? String)?.let { sha[name] = it } }
}

/** Der Hörverlauf reist getrennt: Er wächst nur, und jedes Gerät gibt nur ab, was auf ihm selbst lief. */
object AbVerlauf {
    fun datei(geraet: String) = "verlauf-$geraet.json"
    fun schluessel(g: Gehoert) = "${g.zeit}|${g.name}"
    fun schreiben(l: List<Gehoert>) = l.joinToString(",\n", "[", "]") { AbText.wert(listOf(it.zeit.toDouble(), it.id, it.sek.toDouble(), it.name, it.kuenstler, it.album)) }
    fun lesen(t: String): List<Gehoert> = try { (Json.lesen(t) as List<*>).mapNotNull { x -> val l = x as? List<*>; if (l?.size != 6) null else Gehoert((l[0] as Double).toLong(), l[1] as String, (l[2] as Double).toInt(), l[3] as String, l[4] as String, l[5] as String) } } catch (_: Exception) { emptyList() }
}
