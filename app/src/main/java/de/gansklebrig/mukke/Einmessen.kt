package de.gansklebrig.mukke

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.view.View
import android.widget.LinearLayout

/** Hört über das Handy-Mikrofon zu und reicht alles an die [Messung] weiter. Nichts wird gespeichert oder verschickt. */
class Mikro(private val messung: () -> Messung?, private val fehler: (String) -> Unit) {
    @Volatile private var zu = false
    init { Thread({ try { lauf() } catch (e: Throwable) { if (!zu) App.oben { fehler("Das Mikrofon lässt sich gerade nicht nutzen") } } }, "mukke-mikro").apply { isDaemon = true; start() } }
    fun schliessen() { zu = true }
    @android.annotation.SuppressLint("MissingPermission")
    private fun lauf() {
        val am = App.ctx.getSystemService(AudioManager::class.java)
        val art = if (am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true") MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(art, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE))
        try {
            check(r.state == AudioRecord.STATE_INITIALIZED)
            am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }?.let { r.preferredDevice = it }          // nie das Mikrofon eines Kopfhörers
            r.startRecording(); check(r.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            val s = ShortArray(4800); val f = FloatArray(4800); val ts = AudioTimestamp(); var n = 0L; var anker = 0.0; var hat = false
            while (!zu) {
                val k = r.read(s, 0, s.size); if (k <= 0) { check(k == 0); Thread.sleep(5); continue }
                for (i in 0 until k) f[i] = s[i] / 32768f
                // Lage der Aufnahme auf der System-Uhr – einmal genau bestimmt, danach nur nachgeführt
                if (r.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS && ts.framePosition > 0) { val a = ts.nanoTime * (RATE / 1e9) - ts.framePosition; anker = if (hat) anker + (a - anker) * 0.05 else a; hat = true }
                else if (!hat) anker = System.nanoTime() * (RATE / 1e9) - (n + k)
                messung()?.dazu(f, k, anker + n); n += k
            }
        } finally { try { r.stop() } catch (_: Exception) { }; r.release() }
    }
}

/** Alles zum Gleichlauf: Regler, Testton nach Gehör und Messen mit dem Mikrofon. */
fun gleichlaufBlatt(a: MainActivity) {
    val sp = a.sp; val haupt = sp.box ?: return; val m = sp.motor
    val art = if (m.lokalAn) 1 else if (sp.zweitBox != null) 2 else 3
    val anderer = when (art) { 1 -> sp.lokalName(); 2 -> sp.zweitBox!!.name; else -> sp.mitspieler.firstOrNull()?.name ?: "zweite Anlage" }
    val b = Blatt(a, "Gleichlauf", when (art) {
        1 -> "„$anderer“ und „${haupt.name}“ aufeinander abstimmen. Am genauesten geht es mit dem Testton und dem Mikrofon."
        2 -> "„$anderer“ bekommt einen eigenen Strom und lässt sich hier frei verschieben. Über Stunden können die Anlagen um ein paar Hundertstel auseinanderlaufen; dann kurz neu messen."
        else -> "Gekoppelte WiiM-Anlagen halten den Takt untereinander selbst. Hängt eine trotzdem hinterher, liegt es meist am Verstärker dahinter. Mukke misst dir den Unterschied." })
    val stand = a.text("", 15f, F.HELL).apply { setLineSpacing(0f, 1.2f) }
    var mikro: Mikro? = null; var messung: Messung? = null; var schritt = 0; var lageA = 0.0; var regler: Regler? = null
    val takt = if (art == 3) Testton.TAKT_GRUPPE else Testton.TAKT_ZWEI
    fun aus() { mikro?.schliessen(); mikro = null; messung = null; schritt = 0; sp.testton(0) }
    fun neueMessung() = Messung(takt, if (art == 3) listOf(Testton.AUF) else listOf(Testton.AUF, Testton.AB))
    fun setzen(ms: Int) { if (art == 1) sp.lokalVersatz(ms) else sp.zweitVersatz(ms) }
    fun ist() = if (art == 1) m.lokalVerzugMs else sp.zweitVersatzMs
    fun fertig(spaeter: Double) {
        val ms = Math.round(spaeter).toInt(); App.echo("Gleichlauf gemessen $ms")
        if (art == 3) { aus(); stand.text = if (Math.abs(ms) <= 8) "Unterschied: ${Math.abs(ms)} ms. Das hört man nicht, die beiden laufen gleich."
            else { val spaet = if (ms > 0) anderer else haupt.name; "„$spaet“ ist ${Math.abs(ms)} ms später dran.\n\nSo gleichst du es aus: WiiM-Home-App › Geräte › Zahnrad bei „$spaet“ › Sync Audio › Manual Sync, Wert um ${Math.abs(ms)} ms ändern, dann hier nochmal messen. Der Unterschied muss kleiner werden; wird er größer, in die andere Richtung stellen.\n\nFehlt der Punkt bei deinem Gerät, nimm unten „Getrennt senden“." }
            return }
        val neu = ist() - ms; setzen(neu); regler?.setzen(neu); aus(); stand.text = "Es waren $ms ms Unterschied, jetzt ausgeglichen. Zur Kontrolle kannst du nochmal messen."
    }
    fun schauen() { val x = messung ?: return; if (!b.d.isShowing) return
        if (art == 3) { val l = x.lage(0)
            if (l != null && schritt == 1) { lageA = l; schritt = 2; messung = null; stand.text = "„${haupt.name}“ gemessen. Geh jetzt mit dem Handy dicht an „$anderer“ und tippe auf „Weiter“." }
            else if (l != null) { fertig(x.spaeterMs(lageA, l)); return }
            else stand.text = "Handy dicht an „${if (schritt == 1) haupt.name else anderer}“ halten … ${x.anzahl(0)} von 3 Tönen gehört" }
        else { val l = x.lage(0); val k = x.lage(1); if (l != null && k != null) { fertig(x.spaeterMs(l, k)); return }
            stand.text = "Hört zu … ${haupt.name}: ${minOf(3, x.anzahl(0))} von 3, $anderer: ${minOf(3, x.anzahl(1))} von 3.\nStehen sie weit auseinander, geh erst zur einen, dann zur anderen." }
        if (mikro != null) App.haupt.postDelayed({ schauen() }, 500) }
    b.dazu(stand)
    if (art != 3) {
        val von = if (art == 1) 0 else -3000; val bis = if (art == 1) 9000 else 3000; val zahl = a.text("", 14f, F.MATT)
        val r = Regler(a, von, bis, ist(), ist().coerceIn(von, bis), { zahl.text = if (art == 1) "$anderer spielt $it ms verzögert" else if (it == 0) "$anderer: kein Versatz" else "$anderer ${Math.abs(it)} ms ${if (it > 0) "später" else "früher"}" }) { setzen(it) }; regler = r
        b.dazu(zahl).dazu(r).dazu(LinearLayout(a).apply { for (d in listOf(-50, -5, 5, 50)) addView(a.knopf(if (d > 0) "+$d" else "−${-d}") { val n = (r.wert + d).coerceIn(von, bis); r.setzen(n); setzen(n) }.apply { contentDescription = "$anderer ${Math.abs(d)} ms ${if (d > 0) "später" else "früher"}" }, lp(0, SOVIEL, 1f, r = a.dp(6))) })
    }
    b.dazu(a.knopf("Mit Testton messen", true) {
        if (art == 3 && schritt == 2 && messung == null) { messung = neueMessung(); schauen(); return@knopf }
        if (mikro != null) return@knopf
        a.mikroFragen { ok -> if (!ok) { stand.text = "Ohne Mikrofon geht es nach Gehör: Testton einschalten und den Regler schieben, bis beide zusammenfallen."; return@mikroFragen }
            if (!b.d.isShowing) return@mikroFragen
            sp.testton(art); schritt = 1; messung = neueMessung(); mikro = Mikro({ messung }) { f -> stand.text = f; aus() }; schauen()
            App.haupt.postDelayed({ if (schritt == 1 && messung?.let { it.anzahl(0) < 1 } == true) stand.text = "Noch nichts gehört. Mach die Lautsprecher etwas lauter und halte das Handy näher heran." }, 25_000) }
    }.also { k -> if (art == 3) { val t = (k as LinearLayout).getChildAt(k.childCount - 1) as android.widget.TextView; fun pruef() { if (!b.d.isShowing) return; t.text = if (schritt == 2 && messung == null) "Weiter" else "Mit Testton messen"; App.haupt.postDelayed({ pruef() }, 400) }; App.haupt.postDelayed({ pruef() }, 600) } })
    b.dazu(a.knopf("Testton nach Gehör an oder aus") { if (mikro == null) { val an = m.testton == 0; sp.testton(if (an) art else 0); stand.text = if (an) "Testton läuft. Er kommt nach ein paar Sekunden an." + (if (art == 3) " Hörst du ihn doppelt, laufen die Anlagen auseinander." else " Schieb den Regler, bis du nur noch einen Ton hörst.") else "" } })
    if (art == 3) b.zeile(R.drawable.i_blende, "Getrennt senden", "Mukke schickt „$anderer“ einen eigenen Strom, dann gibt es hier einen Regler") { val x = sp.mitspieler.firstOrNull() ?: run { sp.hinweis("Kopple die zweite Anlage zuerst in Mukke"); return@zeile }; sp.koppeln(x, false) { sp.zweitDazu(x) } }
    b.d.setOnDismissListener { aus() }
    b.zeigen()
}
