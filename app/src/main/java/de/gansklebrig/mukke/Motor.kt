package de.gansklebrig.mukke

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.PlaybackParams
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.util.Log
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue

/** Womit der Dekoder gefüttert wird. */
sealed class Eingabe {
    class Inhalt(val uri: Uri) : Eingabe()
    class Datei(val datei: File) : Eingabe()
    class Strom(val quelle: StromDatei) : Eingabe() { val blick = quelle.Blick() }
    fun an(ex: MediaExtractor) { when (this) { is Inhalt -> ex.setDataSource(App.ctx, uri, null); is Datei -> ex.setDataSource(datei.path); is Strom -> ex.setDataSource(blick) } }
    fun zu() { if (this is Strom) blick.close() }
    /** Ist die Quelle weggebrochen (Netz weg, Datei gelöscht, SD-Karte draußen)? Der Dekoder merkt das nicht, für ihn ist es einfach das Ende. */
    fun weggebrochen(): Boolean = when (this) { is Strom -> quelle.grund != null; is Datei -> !datei.isFile; is Inhalt -> try { App.ctx.contentResolver.openFileDescriptor(uri, "r")!!.close(); false } catch (_: Exception) { true } }
}

/** Dekodiert eine Eingabe häppchenweise nach 48-kHz-Stereo. [stueck] liefert false = aufhören. Rückgabe: Frame, bei dem es losging. */
fun dekodieren(e: Eingabe, abFrame: Long, laeuft: () -> Boolean, beginn: (Long) -> Unit = {}, laenge: (Long) -> Unit = {}, stueck: (FloatArray, Int) -> Boolean) {
    val ex = MediaExtractor(); var c: MediaCodec? = null
    try {
        e.an(ex)
        val spur = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: throw IllegalStateException("keine Musik in der Datei")
        val f = ex.getTrackFormat(spur); ex.selectTrack(spur); if (f.containsKey(MediaFormat.KEY_DURATION)) laenge(f.getLong(MediaFormat.KEY_DURATION) * 6 / 125)          // µs → Frames
        var rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); var kan = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT); var art = AudioFormat.ENCODING_PCM_16BIT
        val vonNull = abFrame <= 40L * RATE                              // nah am Anfang: von vorn zählen, dann stimmt es auf den Frame genau
        if (!vonNull) ex.seekTo(abFrame * 1_000_000 / RATE, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
        c.configure(f, null, null, 0); c.start()
        val info = MediaCodec.BufferInfo(); var einEnde = false; var leer = 0
        var um: Umrechner? = null; var ein = FloatArray(16384)
        var weg = if (vonNull) abFrame else -1L                          // noch zu verwerfende Frames (nach dem Umrechnen)
        var begonnen = false
        fun raus(n: Int): Boolean {
            var ab = 0; val u = um!!
            if (weg > 0) { val k = minOf(weg, n.toLong()).toInt(); weg -= k; ab = k }
            if (n - ab <= 0) return true
            if (!begonnen) { begonnen = true; beginn(abFrame) }
            return if (ab == 0) stueck(u.aus, n) else stueck(u.aus.copyOfRange(ab * 2, n * 2), n - ab)
        }
        while (laeuft()) {
            if (!einEnde) {
                val i = c.dequeueInputBuffer(5000)
                if (i >= 0) { val n = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                    if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); einEnde = true } else { c.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() } }
            }
            val o = c.dequeueOutputBuffer(info, 10_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val g = c.outputFormat; val r = g.getInteger(MediaFormat.KEY_SAMPLE_RATE); if (r != rate) { rate = r; um = null }
                kan = g.getInteger(MediaFormat.KEY_CHANNEL_COUNT); art = if (g.containsKey(MediaFormat.KEY_PCM_ENCODING)) g.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
            } else if (o >= 0) {
                leer = 0
                val ende = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                val b = c.getOutputBuffer(o)!!; b.position(info.offset); b.limit(info.offset + info.size); b.order(ByteOrder.LITTLE_ENDIAN)
                val breite = when (art) { AudioFormat.ENCODING_PCM_FLOAT, 22 /* 32 bit */ -> 4; 21 /* 24 bit */ -> 3; AudioFormat.ENCODING_PCM_8BIT -> 1; else -> 2 }
                val n = info.size / breite / kan
                if (ein.size < n * 2) ein = FloatArray(n * 2)
                for (i in 0 until n) {
                    var l = 0f; var r = 0f
                    for (k in 0 until kan) {
                        val x = when (art) { AudioFormat.ENCODING_PCM_FLOAT -> b.float; 22 -> b.int / 2147483648f; 21 -> { val a = b.get().toInt() and 255; val m = b.get().toInt() and 255; val h = b.get().toInt(); ((h shl 16) or (m shl 8) or a) / 8388608f }; AudioFormat.ENCODING_PCM_8BIT -> ((b.get().toInt() and 255) - 128) / 128f; else -> b.short / 32768f }
                        if (kan == 1) { l = x; r = x } else if (k == 0) l += x else if (k == 1) r += x else if (kan > 2 && k != 3) { l += x * 0.5f; r += x * 0.5f }      // Mitte und Surround dazumischen
                    }
                    ein[2 * i] = l; ein[2 * i + 1] = r
                }
                if (weg < 0 && n > 0) weg = maxOf(0, abFrame - info.presentationTimeUs * RATE / 1_000_000)
                c.releaseOutputBuffer(o, false)
                val u = um ?: Umrechner(rate).also { um = it }
                val m = u.rechne(ein, n, ende)
                if (m > 0 && !raus(m)) return
                if (ende) return
            } else if (einEnde && ++leer > 200) return
        }
    } finally { try { c?.stop() } catch (_: Exception) { }; try { c?.release() } catch (_: Exception) { }; ex.release() }
}

/** Ein geöffnetes Stück: Dekoder-Faden + Puffer + Stimme. */
class Spur(val titel: Titel, private val e: Eingabe, abFrame: Long, gain: Float, val nummer: Int, fehler: (Spur, String) -> Unit) {
    private val ring = RingStrom(RATE * 14)
    @Volatile private var zu = false
    val stimme = Stimme(ring, abFrame, gain, this)
    val gesamt: Long get() = ring.gesamt
    /** Länge laut Datei (Frames), 0 = unbekannt. */
    @Volatile var laenge = 0L; private set
    /** Hörte mittendrin auf, weil die Quelle wegbrach – das ist kein gehörtes Ende. */
    @Volatile var abgerissen = false; private set
    /** Warum gar nichts kam. */
    @Volatile var fehlschlag: String? = null; private set
    init {
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            var n = abFrame
            try { dekodieren(e, abFrame, { !zu }, laenge = { laenge = it }) { b, k -> n += k; ring.schreiben(b, k) }; if (!zu && n == abFrame && (abFrame == 0L || e.weggebrochen())) throw IllegalStateException("leer") }
            catch (x: Throwable) { if (!zu) { Log.w("Mukke", "Dekoder ${titel.name}", x); if (n == abFrame) { fehlschlag = (e as? Eingabe.Strom)?.quelle?.grund ?: "lässt sich nicht abspielen"; fehler(this, fehlschlag!!) } } }
            if (!zu && n > abFrame && (laenge <= 0 || n < laenge - RATE * 5) && e.weggebrochen()) abgerissen = true
            ring.beenden(if (abgerissen) -1 else n)
        }, "mukke-dekoder").apply { isDaemon = true; start() }
    }
    fun schliessen() { if (zu) return; zu = true; ring.schliessen(); e.zu() }
}

/** Ton-Faden: holt vom Mischer und gibt ans Handy oder an die Anlage. */
class Motor(private val ctx: Context, private val ereignis: (Ereignis, Spur?) -> Unit) {
    private val mischer = Mischer()
    private val auftraege = ConcurrentLinkedQueue<() -> Unit>()
    private val riegel = Object()
    @Volatile var spielt = false; private set
    @Volatile var puffert = false; private set
    @Volatile private var hoerMs = 0L
    @Volatile var sender: Sender? = null; private set
    /** Gesamt-Lautstärke fürs Einschlafen (0–1). */
    @Volatile var daempfung = 1f
    val nacht = Nachtbremse()
    /** Leiser innerhalb einer Lautstärke-Stufe des Handys. Wirkt sofort, ohne den Vorrat abzuwarten; für Anlagen gilt es nicht. */
    @Volatile var fein = 1f; set(v) { field = v; try { spur?.setVolume(v) } catch (_: Exception) { } }
    fun klang(bass: Int, mitte: Int, hoehen: Int) { mischer.klang.let { it.bass = bass.toFloat(); it.mitte = mitte.toFloat(); it.hoehen = hoehen.toFloat() } }
    /** Übungs-Tempo (0,5–1,5) und Schleife A–B in ms (-1 = aus). */
    @Volatile var tempo = 1f; private set
    @Volatile var schleifeA = -1L
    @Volatile var schleifeB = -1L
    @Volatile var schleifeSprung: ((Long) -> Unit)? = null
    val inBlende: Boolean get() = blendet
    @Volatile private var blendet = false
    private var spur: AudioTrack? = null
    private var geschrieben = 0L
    private var daempfIst = 1f
    val sitzung: Int = ctx.getSystemService(AudioManager::class.java).generateAudioSessionId()
    @Volatile private var uhr = NetzUhr(); private var netzSeit = 0L
    @Volatile private var neben: Nebenweg? = null; private var zweitspur: Zweitspur? = null
    /** So viele ms nach der Strom-Uhr spielt der zweite Weg (Handy, Kopfhörer, Bluetooth). */
    @Volatile var lokalVerzugMs = 3600; private set
    val lokalAn: Boolean get() = zweitspur != null
    /** 0 = aus, 1 = Anlage gegen Handy/Bluetooth, 2 = Anlage gegen getrennt beschickte zweite, 3 = beide Wege dasselbe (gekoppelte Anlagen). */
    @Volatile var testton = 0; private set
    fun testtonSetzen(art: Int) = auftrag { testton = art }
    fun lokal(an: Boolean) = auftrag { if (an && zweitspur == null) { val w = Nebenweg(uhr.gesamt); neben = w; zweitspur = Zweitspur(w) } else if (!an) { zweitspur?.schliessen(); zweitspur = null; neben = null } }
    fun lokalVerzug(ms: Int) { lokalVerzugMs = ms.coerceIn(0, 10_000); neben?.springen() }
    fun lokalLaut(v: Float) { zweitspur?.laut = v }

    /** Der zweite Weg: spielt am Handy-Ausgang dasselbe wie die Anlage, um [lokalVerzugMs] versetzt und auf die Strom-Uhr geführt. */
    private inner class Zweitspur(private val weg: Nebenweg) {
        @Volatile private var zu = false; @Volatile var laut = 1f
        init { Thread({ try { lauf() } catch (e: Throwable) { Log.e("Mukke", "Zweiter Weg", e) } }, "mukke-zweit").apply { isDaemon = true; start() } }
        fun schliessen() { zu = true }
        private fun lauf() {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            val f = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(f)
                .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT), RATE * 8 / 4)).setTransferMode(AudioTrack.MODE_STREAM).build()
            val b = FloatArray(960 * 2); val ts = android.media.AudioTimestamp(); var w = 0L; var an = false; var seit = 0L; var lautIst = 1f
            try {
                while (!zu) {
                    val u = uhr
                    if (!u.laeuft || u.steht) { if (an) { t.pause(); t.flush(); an = false }; Thread.sleep(15); continue }
                    if (!an) { w = 0; seit = System.nanoTime(); t.play(); an = true }
                    // wann wird der nächste geschriebene Frame wirklich zu hören sein? Der Zeitstempel kennt den Weg bis zum Ausgang, sonst zählt der Abspielkopf
                    val gut = t.getTimestamp(ts) && ts.nanoTime > seit && ts.framePosition in 1..w && System.nanoTime() - ts.nanoTime < 5_000_000_000L
                    val wann = if (gut) ts.nanoTime + (w - ts.framePosition) * 1_000_000_000L / RATE else System.nanoTime() + (w - (t.playbackHeadPosition.toLong() and 0xffffffffL)).coerceAtLeast(0) * 1_000_000_000L / RATE
                    weg.lesen(b, 960, u.frame(wann) - (lokalVerzugMs + (sender?.versatzMs(0) ?: 0)) * (RATE / 1000.0))
                    if (laut != lautIst) { lautIst = laut; t.setVolume(lautIst) }
                    var ab = 0; while (ab < b.size && !zu) { val k = t.write(b, ab, b.size - ab, AudioTrack.WRITE_BLOCKING); if (k <= 0) { Log.w("Mukke", "Zweiter Weg $k"); return }; ab += k }
                    w += 960
                }
            } finally { try { t.pause(); t.flush() } catch (_: Exception) { }; t.release() }
        }
    }
    private val stillB = FloatArray(1920 * 2); private val tonA = FloatArray(1920 * 2); private val tonB = FloatArray(1920 * 2)
    /** Ein Häppchen auf alle Wege, im Takt der Strom-Uhr. */
    private fun senden(netz: Sender, b: FloatArray, n: Int, zweit: FloatArray? = null, lokal: FloatArray = b) {
        val u = uhr; u.beginnen(System.nanoTime()); netz.geben(b, n, zweit); neben?.schreiben(lokal, n); u.geben(n)
        val v = u.vorausMs(System.nanoTime()); if (v > 0) Thread.sleep(v)
    }
    private fun testSenden(netz: Sender, art: Int) {
        val g = uhr.gesamt; val takt = if (art == 3) Testton.TAKT_GRUPPE else Testton.TAKT_ZWEI
        Testton.fuellen(tonA, 960, g, takt, Testton.AUF); if (art == 3) { senden(netz, tonA, 960, null, stillB); return }
        Testton.fuellen(tonB, 960, g, takt, Testton.AB); senden(netz, tonA, 960, if (art == 2) tonB else stillB, if (art == 1) tonB else stillB)
    }
    /** So weit hängt die Anlage hinter dem Handy (ms); der Spieler misst nach. */
    @Volatile var netzVerzugMs = 4500
    /** Die Anlage ist selbst angehalten: dann keine Stille nachschieben. */
    @Volatile var netzStill = false
    // die letzten elf Sekunden Ton fürs Klangbild; nur der Ton-Faden schreibt
    private val bild = FloatArray(1 shl 19)
    @Volatile private var bildPos = 0L
    @Volatile private var nachFrames = 0L
    @Volatile private var bildZeit = 0L
    /** Füllt [ziel] mit dem, was gerade aus dem Lautsprecher kommt (Mono). */
    fun bildLesen(ziel: FloatArray): Boolean {
        // zwischen zwei Häppchen des Ton-Fadens läuft die Uhr weiter: sonst stünde das Bild und spränge dann
        val seit = ((System.nanoTime() - bildZeit) * RATE / 1_000_000_000L).coerceIn(0, RATE / 2L)
        val ab = minOf(bildPos, bildPos - nachFrames + seit) - ziel.size
        if (ab < 0 || !spielt || puffert) { java.util.Arrays.fill(ziel, 0f); return false }
        for (i in ziel.indices) ziel[i] = bild[((ab + i) and (bild.size - 1L)).toInt()]
        return true
    }

    init { Thread({ lauf() }, "mukke-ton").apply { isDaemon = true; start() } }

    /** Was der Ton-Kern gerade wirklich spielt; null = nichts. */
    @Volatile private var dran: Spur? = null
    /** Alle Aufträge sind durch, und trotzdem läuft etwas anderes als [s] (oder gar nichts). */
    fun verloren(s: Spur) = auftraege.isEmpty() && dran !== s
    private fun auftrag(f: () -> Unit) { auftraege += f; synchronized(riegel) { riegel.notifyAll() } }

    val positionMs: Long get() = hoerMs

    private fun neueSpur(): AudioTrack {
        val f = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(f).setBufferSizeInBytes(maxOf(min * 2, RATE * 8 * 4 / 10)).setTransferMode(AudioTrack.MODE_STREAM).setSessionId(sitzung).build().also {
                it.setVolume(fein); geschrieben = 0; if (tempo != 1f) it.playbackParams = PlaybackParams().setSpeed(tempo).setPitch(1f)
                ctx.sendBroadcast(Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sitzung).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, ctx.packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)) }
    }

    /** Neues Stück sofort; [spielen] = gleich hörbar. */
    fun starten(s: Spur, spielen: Boolean) = auftrag { startenJetzt(s, spielen) }
    private fun startenJetzt(s: Spur, spielen: Boolean) {
        leise(80); val war = listOf(mischer.laufend, mischer.naechste, mischer.rest); restSpur = null; blendAlt = null
        blendet = false; mischer.starten(s.stimme, if (s.stimme.pos > 0) 1500 else 240); war.forEach { (it?.kennung as? Spur)?.takeIf { x -> x !== s }?.schliessen() }
        spur?.let { it.pause(); it.flush(); geschrieben = 0; kopfAlt = 0; kopfPlus = 0 }
        hoerMs = (s.stimme.pos * 1000 / RATE).toLong(); spielt = spielen
        if (spielen) spur?.let { it.setVolume(fein); it.play() }
    }
    /** Von Hand umgeschaltet: aus dem Laufenden weich ins neue. Läuft gerade nichts Hörbares, wird einfach gestartet. */
    fun wechseln(s: Spur, planen: (Spur, Long) -> Plan) { blendet = true; auftrag {
        val hoerbar = mischer.laufend?.kennung as? Spur
        if (!spielt || puffert || hoerbar == null || hoerbar.titel.id == s.titel.id || schleifeB != -1L) { startenJetzt(s, true); return@auftrag }          // auch aus der Pause heraus: Umgeschaltet wird immer, um zu hören
        val altRest = mischer.rest?.kennung as? Spur; val offen = if (mischer.wartet) mischer.naechste?.kennung as? Spur else null
        val a = mischer.platzMachen()!!; val von = a.kennung as Spur
        if (altRest !== mischer.rest?.kennung) altRest?.schliessen(); offen?.schliessen(); mischer.rest?.let { restSpur = it.kennung as? Spur }; blendAlt = null
        val p = planen(von, (a.pos * 1000 / RATE).toLong())
        mischer.wechseln(s.stimme, p); hoerMs = (s.stimme.pos * 1000 / RATE).toLong(); App.echo("Umschalten ${p.grund} ${p.dauer * 1000L / RATE} ms")
    } }
    private var restSpur: Spur? = null
    fun vormerken(s: Spur?, p: Plan?) = auftrag {
        val alt = mischer.naechste?.kennung as? Spur
        if (mischer.inBlende || mischer.wartet) s?.takeIf { it !== alt }?.schliessen() else { mischer.vormerken(s?.stimme, p); if (alt !== s) alt?.schliessen() }
    }
    fun spielen() = auftrag { if (mischer.laufend != null) { spielt = true; spur?.let { it.setVolume(fein); it.play() } } }
    fun pause() = auftrag { if (spielt) { leise(140); spielt = false; spur?.pause(); if (mischer.wartet) { val alt = mischer.laufend?.kennung as? Spur; mischer.abkuerzen(); alt?.schliessen() } } }
    fun halt() = auftrag { spielt = false; leise(60); (mischer.laufend?.kennung as? Spur)?.schliessen(); (mischer.naechste?.kennung as? Spur)?.schliessen(); (mischer.rest?.kennung as? Spur)?.schliessen(); restSpur = null; blendet = false; mischer.starten(null); spur?.let { it.pause(); it.flush() }; hoerMs = 0 }
    fun gain(s: Spur, g: Float) = auftrag { s.stimme.gain = g }
    fun tempoSetzen(t: Float) = auftrag { tempo = t; try { spur?.let { val lief = it.playState == AudioTrack.PLAYSTATE_PLAYING; it.playbackParams = PlaybackParams().setSpeed(t).setPitch(1f); if (!lief) it.pause() } } catch (e: Exception) { Log.w("Mukke", "Tempo", e) } }
    /** null = wieder am Handy. */
    fun ausgabe(s: Sender?) = auftrag { sender?.takeIf { it !== s }?.schliessen(); sender = s; uhr = NetzUhr(); netzSeit = System.nanoTime(); testton = 0; if (neben != null) { zweitspur?.schliessen(); zweitspur = null; neben = null }; spur?.let { it.pause(); it.flush(); it.release() }; spur = null; kopfAlt = 0; kopfPlus = 0; if (s == null && spielt) spur = neueSpur().also { it.play() } }

    private fun leise(ms: Int) { val t = spur ?: return; if (t.playState != AudioTrack.PLAYSTATE_PLAYING) return; for (i in 7 downTo 0) { t.setVolume(fein * i / 8f); Thread.sleep((ms / 8).toLong()) } }

    private var kopfAlt = 0L; private var kopfPlus = 0L
    private fun kopf(t: AudioTrack): Long { val k = t.playbackHeadPosition.toLong() and 0xffffffffL; if (k < kopfAlt) kopfPlus += 1L shl 32; kopfAlt = k; return k + kopfPlus }

    private fun lauf() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        val b = FloatArray(1920 * 2); var leerSeit = 0L
        while (true) {
            try {
                while (true) { val f = auftraege.peek() ?: break; try { f() } finally { auftraege.poll(); dran = mischer.gilt?.kennung as? Spur } }
                val netz = sender
                if (netz != null) { if (netzStill) uhr.anhalten(System.nanoTime()) else uhr.weiter(System.nanoTime()) }
                if (netz != null && !netzStill && testton != 0 && netz.anzahl > 0) { testSenden(netz, testton); continue }
                if (netz != null && spielt && (netzStill || !uhr.laeuft && netz.anzahl == 0 && System.nanoTime() - netzSeit < 10_000_000_000L)) { Thread.sleep(10); continue }       // erst losspielen, wenn die Anlage zuhört – sonst fehlt der Anfang
                if (!spielt || mischer.laufend == null) {
                    if (netz != null && netz.anzahl > 0 && !netzStill) { java.util.Arrays.fill(b, 0f); senden(netz, b, 960) }       // Verbindung zur Anlage offen halten
                    else synchronized(riegel) { if (auftraege.isEmpty()) riegel.wait(if (netz == null) 0 else 1000) }
                    continue
                }
                val s0 = mischer.gilt; val alt = mischer.laufend; val wartete = mischer.wartet
                if (schleifeB > 0 && s0 != null && s0.pos * 1000 / RATE >= schleifeB) { val a = schleifeA; schleifeB = -schleifeB; App.oben { schleifeSprung?.invoke(a) }; spielt = false; continue }
                val n = mischer.rendern(b, 1920) { e ->
                    if (e != Ereignis.PUFFERT) ereignis(e, (when (e) { Ereignis.UEBERGANG_BEGINNT -> mischer.naechste; Ereignis.WECHSEL -> mischer.gilt; else -> mischer.laufend })?.kennung as? Spur)
                    if (e == Ereignis.WECHSEL && !mischer.inBlende || e == Ereignis.UEBERGANG_FERTIG && wartete) (alt?.kennung as? Spur)?.takeIf { it !== mischer.laufend?.kennung }?.schliessen()
                    if (e == Ereignis.UEBERGANG_FERTIG) alteSchliessen()
                }
                blendeMerken(); blendet = mischer.inBlende || mischer.wartet; if (restSpur != null && mischer.rest == null) { restSpur?.schliessen(); restSpur = null }
                dran = mischer.gilt?.kennung as? Spur
                if (n == 0) { if (leerSeit == 0L) leerSeit = System.nanoTime(); if (System.nanoTime() - leerSeit > 300_000_000 && !puffert) { puffert = true; ereignis(Ereignis.PUFFERT, null) }; if (netz != null && uhr.laeuft && uhr.vorausMs(System.nanoTime()) < -400) senden(netz, stillB, 960) else if (mischer.laufend != null) Thread.sleep(15); continue }
                leerSeit = 0; if (puffert) { puffert = false; ereignis(Ereignis.NICHTS, null) }
                nacht.lauf(b, n)
                for (i in 0 until n) { daempfIst += (daempfung - daempfIst) * 0.0004f; if (daempfIst != 1f) { b[2 * i] *= daempfIst; b[2 * i + 1] *= daempfIst } }
                val bp = bildPos; for (i in 0 until n) bild[((bp + i) and (bild.size - 1L)).toInt()] = (b[2 * i] + b[2 * i + 1]) * 0.5f; bildPos = bp + n
                var nach = 0L
                if (netz != null) {
                    senden(netz, b, n)
                    nach = netzVerzugMs * RATE / 1000L
                } else {
                    val t = spur ?: neueSpur().also { spur = it; it.play() }
                    var ab = 0; while (ab < n * 2) { val k = t.write(b, ab, n * 2 - ab, AudioTrack.WRITE_BLOCKING); if (k < 0) { Log.w("Mukke", "Ausgabe $k"); t.release(); spur = null; kopfAlt = 0; kopfPlus = 0; break }; ab += k; if (k == 0) break }
                    geschrieben += n; spur?.let { nach = (geschrieben - kopf(it)).coerceIn(0, RATE.toLong()) }
                }
                nachFrames = nach; bildZeit = System.nanoTime()
                mischer.gilt?.let { hoerMs = ((it.pos - nach) * 1000 / RATE).toLong().coerceAtLeast(0) }
            } catch (e: Throwable) { Log.e("Mukke", "Ton-Faden", e); Thread.sleep(50) }
        }
    }

    private var blendAlt: Spur? = null
    private fun blendeMerken() { if (mischer.inBlende) blendAlt = mischer.laufend?.kennung as? Spur }
    private fun alteSchliessen() { blendAlt?.takeIf { it !== mischer.laufend?.kennung }?.schliessen(); blendAlt = null }
}
