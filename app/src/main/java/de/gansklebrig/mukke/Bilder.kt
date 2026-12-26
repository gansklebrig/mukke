package de.gansklebrig.mukke

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import java.io.File
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Lädt Cover (Handy, Bandcamp, Server, Drive), merkt sie sich im Speicher und auf dem Handy. */
class Bilder(private val ctx: Context) {
    private val speicher = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount }
    // zuletzt Angefragtes zuerst: beim schnellen Blättern zählt, was gerade zu sehen ist
    private val schlange = object : LinkedBlockingDeque<Runnable>() { override fun offer(e: Runnable) = super.offerFirst(e) }
    private val faeden = ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS, schlange) { r -> Thread(r, "mukke-bild").apply { isDaemon = true; priority = 3 } }
    private val fehlt = java.util.Collections.synchronizedSet(HashSet<String>())
    private val ordner = File(ctx.cacheDir, "cover").apply { mkdirs() }

    private fun stufe(px: Int) = if (px <= 200) 200 else if (px <= 480) 480 else 1000

    /** Aus dem Speicher, ohne zu warten. */
    fun da(cover: String, px: Int): Bitmap? = speicher.get("${stufe(px)}|$cover")

    fun zeigen(v: ImageView, cover: String, name: String, px: Int) {
        val marke = "${stufe(px)}|$cover|$name"
        if (v.tag == marke && v.drawable != null) return
        v.tag = marke
        da(cover, px)?.let { v.setImageBitmap(it); return }
        v.setImageBitmap(da(cover, 200) ?: ersatz(name))
        holen(cover, px) { b -> if (v.tag == marke) { v.setImageBitmap(b); v.alpha = 0.4f; v.animate().alpha(1f).setDuration(140).start() } }
    }

    fun holen(cover: String, px: Int, dann: (Bitmap) -> Unit) {
        if (cover.isEmpty() || cover in fehlt) return
        da(cover, px)?.let { dann(it); return }
        faeden.execute { val b = laden(cover, px); if (b != null) App.haupt.post { dann(b) } }
    }

    /** Wartet (Hintergrund-Faden). */
    fun laden(cover: String, px: Int): Bitmap? {
        val s = stufe(px); da(cover, px)?.let { return it }
        if (cover.isEmpty() || cover in fehlt) return null
        val b = try {
            if (cover.startsWith("bild:")) ctx.contentResolver.loadThumbnail(ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, cover.substring(5).toLong()), Size(s, s), null)
            else if (cover.contains(".sndcdn.com/")) {                 // SoundCloud: nichts auf dem Handy ablegen
                val c = java.net.URL(cover.replace("-large.", if (s <= 200) "-t200x200." else "-t500x500.")).openConnection() as java.net.HttpURLConnection; c.connectTimeout = 12_000; c.readTimeout = 20_000
                try { c.inputStream.use { it.readBytes() }.let { BitmapFactory.decodeByteArray(it, 0, it.size) } } finally { c.disconnect() }
            } else {
                val f = File(ordner, "%08x%08x_%d".format(cover.hashCode(), cover.reversed().hashCode(), if (s <= 480) 480 else 1000))
                if (!f.isFile) { val t = File(f.path + "." + System.nanoTime()); try { if (Netz.laden(adresse(cover, s), t)) t.renameTo(f) } finally { t.delete() } }
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
                var teil = 1; while (minOf(o.outWidth, o.outHeight) / (teil * 2) >= s) teil *= 2
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = teil; inPreferredConfig = if (s <= 200) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888 }) ?: run { f.delete(); fehlt += cover; null }          // kein lesbares Bild: nicht bei jedem Blättern neu laden
            }
        } catch (e: java.io.FileNotFoundException) { fehlt += cover; null } catch (e: Exception) { if (cover.startsWith("bild:") || e.message?.startsWith("Server meldet 4") == true) fehlt += cover; null }
        if (b != null) speicher.put("$s|$cover", b)
        return b
    }

    private fun adresse(c: String, s: Int): Adresse = when {
        c.startsWith("srv:") -> App.quellen.server()!!.bild(c.substring(4), if (s <= 480) 480 else 1000)
        c.startsWith("od:") -> OneDrive(App.einst.odKennung).datei(c.substring(3), App.quellen.odSchluessel())
        c.startsWith("dav:") -> Adresse(c.substring(4), App.quellen.dav()!!.kopf)
        c.contains("bcbits.com") && s <= 480 -> Adresse(c.replace(Regex("_\\d+\\.jpg$"), "_2.jpg"))
        c.contains("bcbits.com") -> Adresse(c.replace(Regex("_\\d+\\.jpg$"), "_10.jpg"))
        else -> Adresse(c)
    }

    /** Beim Start (Hintergrund): Auf dem Handy bleiben höchstens 300 MB Cover, die ältesten gehen zuerst. */
    fun aufraeumen() { var s = 0L; for (f in ordner.listFiles()?.sortedByDescending { it.lastModified() } ?: return) { s += f.length(); if (s > 300_000_000 || f.name.contains('.')) f.delete() } }
    fun netzWiederDa() { fehlt.removeAll { !it.startsWith("bild:") } }

    /** Schlichtes Ersatzbild: dunkle Fläche mit goldenen Rillen und dem Anfangsbuchstaben. */
    private val ersatzBilder = LruCache<String, Bitmap>(40)
    fun ersatz(name: String): Bitmap {
        val z = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "♪"
        ersatzBilder.get(z)?.let { return it }
        val n = 200; val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, n.toFloat(), n.toFloat(), 0xFF221C12.toInt(), 0xFF100E0A.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, n.toFloat(), n.toFloat(), p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f; p.color = 0x30C9A961; for (r in 44..92 step 8) c.drawCircle(n / 2f, n / 2f, r.toFloat(), p)
        p.style = Paint.Style.FILL; p.color = 0xFFC9A961.toInt(); p.textSize = 58f; p.textAlign = Paint.Align.CENTER; p.typeface = android.graphics.Typeface.create("sans-serif-light", 0); c.drawText(z, n / 2f, n / 2f + 20, p)
        ersatzBilder.put(z, b); return b
    }
}
