package de.gansklebrig.mukke

import android.media.MediaDataSource
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.BitSet

/**
 * Eine Datei aus dem Netz, die beim Abspielen auf dem Handy landet: Gelesen wird, was schon da ist; fehlt etwas, wird
 * genau dort weitergeladen. Ist sie vollständig, spielt sie beim nächsten Mal ohne Netz und kann analysiert werden.
 */
class StromDatei(val ziel: File, private val adresse: (Boolean) -> Adresse, private val vollstaendig: (File) -> Unit = {}) {
    /** Ein Leser auf diese Datei (je Dekoder einer); schließt nur sich selbst, nicht den Download. */
    inner class Blick : MediaDataSource() {
        @Volatile private var weg = false
        override fun getSize() = groesseWarten { weg }
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int) = lesen(position, buffer, offset, size) { weg }
        override fun close() { weg = true }
    }

    private val teil = File(ziel.path + ".teil")
    private val datei: RandomAccessFile
    private val riegel = Object()
    private val da = BitSet()
    private var groesse = -1L
    private var willBlock = 0
    private var zu = false
    private var fehler: String? = null
    private val B = 64 * 1024

    init { teil.parentFile?.mkdirs(); teil.delete(); datei = RandomAccessFile(teil, "rw"); Thread({ holen() }, "mukke-strom").apply { isDaemon = true; start() } }

    private fun groesseWarten(weg: () -> Boolean): Long = synchronized(riegel) { val bis = System.currentTimeMillis() + 20_000; while (groesse < 0 && fehler == null && !zu && !weg() && System.currentTimeMillis() < bis) riegel.wait(200); groesse }

    private fun lesen(position: Long, buffer: ByteArray, offset: Int, size: Int, weg: () -> Boolean): Int {
        if (size == 0) return 0
        val b = (position / B).toInt()
        synchronized(riegel) {
            while (true) {
                if (zu || weg()) return -1
                if (groesse in 0..position) return -1
                if (da[b]) break
                fehler?.let { throw IOException(it) }
                if (willBlock != b) { willBlock = b; riegel.notifyAll() }
                riegel.wait(200)
            }
            var n = minOf(size.toLong(), (b + 1L) * B - position)
            if (groesse >= 0) n = minOf(n, groesse - position)
            datei.seek(position); return datei.read(buffer, offset, n.toInt())
        }
    }

    private fun bloecke() = if (groesse < 0) Int.MAX_VALUE else ((groesse + B - 1) / B).toInt()

    private fun holen() {
        var pech = 0; var neu = false
        while (true) {
            var block = synchronized(riegel) {
                if (zu) return
                var n = da.nextClearBit(willBlock)
                if (n >= bloecke()) n = da.nextClearBit(0)
                if (n >= bloecke()) { fertigstellen(); return }
                n
            }
            try {
                val a = adresse(neu); neu = false
                val c = URL(a.url).openConnection() as HttpURLConnection
                c.connectTimeout = 12_000; c.readTimeout = 20_000
                c.setRequestProperty("User-Agent", Netz.AGENT); c.setRequestProperty("Accept-Encoding", "identity")
                for ((k, v) in a.kopf) c.setRequestProperty(k, v)
                if (block > 0) c.setRequestProperty("Range", "bytes=${block.toLong() * B}-")
                try {
                    val code = c.responseCode
                    if (code == 401 || code == 403 || code == 404 || code == 410) { neu = true; throw IOException("Server meldet $code") }
                    if (code != 200 && code != 206) throw IOException("Server meldet $code")
                    if (code == 200) block = 0
                    val lang = c.contentLengthLong
                    synchronized(riegel) { if (groesse < 0 && lang > 0) groesse = lang + (if (code == 206) block.toLong() * B else 0); riegel.notifyAll() }
                    val puf = ByteArray(B)
                    c.inputStream.use { ein ->
                        while (true) {
                            var n = 0; while (n < B) { val k = ein.read(puf, n, B - n); if (k < 0) break; n += k }
                            synchronized(riegel) {
                                if (zu) return
                                if (n > 0 && (n == B || groesse < 0 || block.toLong() * B + n >= groesse)) { datei.seek(block.toLong() * B); datei.write(puf, 0, n); da.set(block) }
                                if (n < B) { if (groesse < 0) groesse = block.toLong() * B + n; else if (block.toLong() * B + n < groesse) throw IOException("Verbindung riss ab") }
                                riegel.notifyAll()
                            }
                            pech = 0
                            if (n < B) break
                            block++
                            val springen = synchronized(riegel) { block >= bloecke() || da[block] || (!da[willBlock] && (willBlock < block || willBlock > block + 8)) }
                            if (springen) break
                        }
                    }
                } finally { c.disconnect() }
            } catch (e: Exception) {
                if (++pech > 5 || (e is QuellFehler && pech > 1) || e is BcFehler) { synchronized(riegel) { fehler = e.message ?: "Netzfehler"; riegel.notifyAll() }; return }
                if (e !is QuellFehler && (teil.parentFile?.usableSpace ?: Long.MAX_VALUE) < 1_000_000) { synchronized(riegel) { fehler = "Der Speicher des Handys ist voll"; riegel.notifyAll() }; return }
                try { Thread.sleep(500L * pech * pech) } catch (_: InterruptedException) { return }
            }
        }
    }

    private fun fertigstellen() {
        datei.fd.sync()
        val kopie = File(ziel.path + ".fertig")
        if (teil.renameTo(kopie)) { kopie.renameTo(ziel); App.im { vollstaendig(ziel) } }      // offene Leser behalten ihren Zugriff
    }

    val grund: String? get() = synchronized(riegel) { fehler }
    val offen: Boolean get() = synchronized(riegel) { !zu && fehler == null }
    fun close() { synchronized(riegel) { if (zu) return; zu = true; riegel.notifyAll(); try { datei.close() } catch (_: IOException) { }; teil.delete() } }
}

/** Der Zwischenspeicher fürs Streamen; das am längsten nicht Gehörte fliegt zuerst raus. */
object Puffer {
    private val ordner get() = File(App.ctx.cacheDir, "strom")
    fun datei(id: String) = File(ordner, MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) })
    fun vorhanden(id: String): File? = datei(id).takeIf { it.isFile && it.length() > 1000 }?.also { it.setLastModified(System.currentTimeMillis()) }
    fun aufraeumen() {
        val l = ordner.listFiles()?.filter { !it.name.contains('.') }?.sortedByDescending { it.lastModified() } ?: return
        var s = 0L; val grenze = App.einst.pufferMb * 1_000_000L
        for (f in l) { s += f.length(); if (s > grenze) f.delete() }
        ordner.listFiles()?.filter { it.name.contains('.') && System.currentTimeMillis() - it.lastModified() > 6 * 3600_000 }?.forEach { it.delete() }
    }
    fun groesse() = ordner.listFiles()?.sumOf { it.length() } ?: 0L
    fun leeren() { ordner.listFiles()?.forEach { it.delete() } }
}
