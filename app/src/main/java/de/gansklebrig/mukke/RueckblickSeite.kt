package de.gansklebrig.mukke

import android.animation.ValueAnimator
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** Öffnet den Rückblick; gibt es mehrere Zeiträume, fragt vorher ein Blatt. */
fun rueckblickAuf(a: MainActivity) { App.im { val l = Rueckblick.zeitraeume(App.db.verlauf(), System.currentTimeMillis() / 1000, TimeZone.getDefault()); App.oben {
    if (l.isEmpty()) a.sp.hinweis("Hör erst ein bisschen Musik, dann gibt es etwas zu erzählen")
    else if (l.size == 1) rueckblickStarten(a, l[0])
    else { val b = Blatt(a, "Dein Rückblick", "Welche Zeit möchtest du ansehen?"); for (z in l) b.zeile(R.drawable.i_uhr, z.first) { rueckblickStarten(a, z) }; b.zeigen() } } } }
fun rueckblickStarten(a: Activity, z: Triple<String, Long, Long>) = a.startActivity(Intent(a, RueckblickActivity::class.java).putExtra("titel", z.first).putExtra("von", z.second).putExtra("bis", z.third))
/** Vom 1. Dezember bis 31. Januar: das Jahr, um das es geht, wenn mindestens eine Stunde Musik zusammenkam. Hintergrund-Faden. */
fun rueckblickSaison(jetzt: Long = System.currentTimeMillis()): Triple<String, Long, Long>? { val k = java.util.Calendar.getInstance().apply { timeInMillis = jetzt }; val m = k.get(java.util.Calendar.MONTH); if (m != 11 && m != 0) return null
    val jahr = k.get(java.util.Calendar.YEAR) - (if (m == 0) 1 else 0); val l = App.db.verlauf(); val z = Rueckblick.zeitraeume(l, jetzt / 1000, TimeZone.getDefault()).firstOrNull { it.first == "$jahr" } ?: return null
    return z.takeIf { l.sumOf { g -> if (g.zeit in z.second until z.third && !g.id.startsWith("pod:") && !g.id.startsWith("buch:")) g.sek else 0 } >= 3600 } }

/** Die Bühne: zeigt eine Szene nach der anderen, wischt schräg um und zählt die Zeit. Szenen entstehen erst, wenn sie dran sind. */
private class Buehne(ctx: Context, private val gewechselt: (Int, Szene) -> Unit, private val schliessen: () -> Unit) : View(ctx) {
    private var bau = listOf<SzBau>(); private var szenen = arrayOfNulls<Szene>(0); var nr = 0; private set
    private var alt: Szene? = null; private var altT = 0f; private var wechsel = 1f; private var richtung = 1; private var t = 0f; private var uhr = 0L
    private var mass = 1f; private var quer = 0f; private var hoch = 0f; private var ro = 0f; private var ru = 0f
    /** Ohne System-Animationen oder mit Vorlesefunktion: gleich das fertige Bild, weiter nur von Hand. */
    val still = !ValueAnimator.areAnimatorsEnabled() || ctx.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled
    private var haelt = false; var ruht = false; set(v) { field = v; uhr = 0; if (!v) postInvalidateOnAnimation() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val schnitt = Path()
    val jetzt: Szene? get() = szenen.getOrNull(nr); val anzahl get() = bau.size; val bauplan get() = bau.getOrNull(nr)
    init { isFocusable = true; setBackgroundColor(Rf.NACHT); isClickable = true }

    fun setzen(b: List<SzBau>) { bau = b; szenen = arrayOfNulls(b.size); nr = 0; t = 0f; if (hoch > 0) zeigen() }
    fun raender(o: Int, u: Int) { if (o.toFloat() == ro && u.toFloat() == ru) return; ro = o.toFloat(); ru = u.toFloat(); neuBauen() }
    fun neuBauen() { if (bau.isEmpty() || hoch <= 0) return; szenen = arrayOfNulls(bau.size); alt = null; zeigen() }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { if (w <= 0 || h <= 0) return; mass = minOf(w / RB, h / 600f); quer = (w - RB * mass) / 2; hoch = h / mass; neuBauen() }
    private fun holen(i: Int): Szene = szenen[i] ?: bau[i].f(hoch, ro / mass + 22, hoch - ru / mass - 14 - if (bau[i].knopf) 62 * resources.displayMetrics.density / mass else 0f).also { szenen[i] = it }
    private fun zeigen() { val s = holen(nr); if (still) t = s.dauer; contentDescription = "${s.sagt} Seite ${nr + 1} von ${bau.size}."; gewechselt(nr, s); invalidate()
        // die nächste Szene gleich vorbereiten, damit der Übergang nicht hakt
        if (nr + 1 < bau.size) { val n = nr + 1; val liste = szenen; postDelayed({ if (szenen === liste && isAttachedToWindow) holen(n) }, 900) } }
    fun gehe(um: Int): Boolean { val z = nr + um; if (z !in bau.indices) { if (um < 0) { t = 0f; invalidate() }; return false }; alt = jetzt; altT = t; wechsel = if (still) 1f else 0f; richtung = if (um < 0) -1 else 1; nr = z; t = 0f; zeigen(); return true }
    fun vonVorn() { alt = jetzt; altT = t; wechsel = if (still) 1f else 0f; richtung = -1; nr = 0; t = 0f; zeigen() }

    override fun onDraw(c: Canvas) { val s = jetzt ?: return; val n = SystemClock.uptimeMillis(); val dt = if (uhr == 0L) 0f else ((n - uhr) / 1000f).coerceIn(0f, 0.1f); uhr = n; val letzte = nr == bau.size - 1
        if (!haelt && !ruht && !still) { if (wechsel >= 0.35f) t += dt; if (t >= s.dauer && !letzte) { if (gehe(1)) { postInvalidateOnAnimation() } } }
        if (wechsel < 1f) wechsel = minOf(1f, wechsel + dt / 0.55f)
        c.save(); c.translate(quer, 0f); c.scale(mass, mass); c.clipRect(0f, 0f, RB, hoch); val a = alt; val z = jetzt!!
        if (a != null && wechsel < 1f) { a.malen(c, altT); val e = 1 - (1 - wechsel) * (1 - wechsel) * (1 - wechsel); val x = if (richtung > 0) RB + 90 - e * (RB + 180) else -90 + e * (RB + 180); schnitt.rewind()
            if (richtung > 0) { schnitt.moveTo(x + 90, 0f); schnitt.lineTo(RB + 200, 0f); schnitt.lineTo(RB + 200, hoch); schnitt.lineTo(x - 90, hoch) } else { schnitt.moveTo(x + 90, 0f); schnitt.lineTo(-200f, 0f); schnitt.lineTo(-200f, hoch); schnitt.lineTo(x - 90, hoch) }; schnitt.close()
            c.save(); c.clipPath(schnitt); z.malen(c, t); c.restore() } else { alt = null; z.malen(c, t) }
        // Fortschritt
        val f = if (z.hell) 0x000000 else 0xF1E7D3; val y = ro / mass + 9; val b = (RB - 24f) / bau.size; for (i in bau.indices) { val l = 12 + i * b + 1.2f; val r = 12 + (i + 1) * b - 1.2f; p.color = f or 0x40000000; c.drawRoundRect(l, y, r, y + 2.6f, 1.3f, 1.3f, p); val q = if (i < nr) 1f else if (i > nr) 0f else (t / z.dauer).coerceIn(0f, 1f); if (q > 0) { p.color = f or 0xE6000000.toInt(); c.drawRoundRect(l, y, l + (r - l) * q, y + 2.6f, 1.3f, 1.3f, p) } }
        c.restore(); if (!ruht && !still && isShown) postInvalidateOnAnimation() }

    // tippen rechts = weiter, links = zurück, halten = anhalten, nach unten = schließen
    private var x0 = 0f; private var y0 = 0f; private var ab = 0L
    override fun onTouchEvent(e: MotionEvent): Boolean { val px = resources.displayMetrics.density
        when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.rawY; ab = e.eventTime; haelt = true }
            // am Bildschirm messen: das Bild wandert beim Ziehen mit, an ihm gemessen springt der Wert
            MotionEvent.ACTION_MOVE -> { val dy = e.rawY - y0; if (dy > 20 * px && dy > Math.abs(e.x - x0)) translationY = (dy - 20 * px) * 0.6f }
            MotionEvent.ACTION_UP -> { haelt = false; val dx = e.x - x0; val dy = e.rawY - y0; val y = translationY; if (y > 72 * px) { schliessen(); return true }; if (y != 0f) animate().translationY(0f).setDuration(180).start()
                else if (Math.abs(dx) > 50 * px && Math.abs(dx) > 1.5f * Math.abs(dy)) gehe(if (dx < 0) 1 else -1) else if (e.eventTime - ab < 300 && Math.abs(dx) < 16 * px && Math.abs(dy) < 40 * px) gehe(if (e.x < width * 0.32f) -1 else 1) }
            MotionEvent.ACTION_CANCEL -> { haelt = false; animate().translationY(0f).setDuration(180).start() } }
        return true }
    override fun performClick(): Boolean { super.performClick(); return gehe(1) }
    override fun onKeyDown(k: Int, e: android.view.KeyEvent) = when (k) { android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_SPACE -> gehe(1); android.view.KeyEvent.KEYCODE_DPAD_LEFT -> gehe(-1); else -> super.onKeyDown(k, e) }
    override fun onInitializeAccessibilityNodeInfo(i: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(i); if (nr + 1 < bau.size) i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); if (nr > 0) i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD) }
    override fun performAccessibilityAction(a: Int, b: Bundle?) = when (a) { AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> gehe(1); AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> gehe(-1); else -> super.performAccessibilityAction(a, b) }
}

/** Der animierte Rückblick im Vollbild. Alle Zahlen kommen aus dem Verlauf auf dem Handy, nichts geht irgendwohin. */
class RueckblickActivity : Activity() {
    private val laut by lazy { LautGriff(this) }
    override fun dispatchKeyEvent(e: android.view.KeyEvent) = laut.taste(e) || super.dispatchKeyEvent(e)
    private lateinit var buehne: Buehne; private lateinit var unten: LinearLayout; private lateinit var teilen: ImageView; private lateinit var zu: ImageView; private lateinit var warten: View
    private var daten: RbDaten? = null; private var titel = ""; private var lieder = listOf<Titel>(); private var teiltGerade = false

    override fun onCreate(b: Bundle?) { super.onCreate(b)
        titel = intent.getStringExtra("titel") ?: ""; val von = intent.getLongExtra("von", 0); val bis = intent.getLongExtra("bis", 0)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); window.statusBarColor = 0; window.navigationBarColor = 0; if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        buehne = Buehne(this, { i, s -> gezeigt(i, s) }) { finish() }
        warten = text("Mukke blättert in deinem Verlauf …", 15f, F.MATT).apply { gravity = Gravity.CENTER }
        teilen = bild(R.drawable.i_teilen, "Diese Seite teilen", F.TEXT, 44, 11) { teilen() }.apply { visibility = View.GONE }; zu = bild(R.drawable.i_zu, "Schließen", F.TEXT, 44, 11) { finish() }
        val oben = waagrecht(teilen, zu); unten = waagrecht().apply { gravity = Gravity.CENTER }
        val ganz = FrameLayout(this).apply { setBackgroundColor(Rf.NACHT); addView(buehne, FrameLayout.LayoutParams(VOLL, VOLL)); addView(warten, FrameLayout.LayoutParams(VOLL, VOLL)); addView(oben, FrameLayout.LayoutParams(SOVIEL, SOVIEL, Gravity.TOP or Gravity.END)); addView(unten, FrameLayout.LayoutParams(VOLL, dp(48), Gravity.BOTTOM)) }
        ganz.setOnApplyWindowInsetsListener { _, i -> @Suppress("DEPRECATION") val o = maxOf(i.displayCutout?.safeInsetTop ?: 0, if (Build.VERSION.SDK_INT >= 30) 0 else i.systemWindowInsetTop); @Suppress("DEPRECATION") val u = i.systemWindowInsetBottom
            (oben.layoutParams as FrameLayout.LayoutParams).setMargins(0, o + dp(15), dp(6), 0); (unten.layoutParams as FrameLayout.LayoutParams).setMargins(dp(14), 0, dp(14), u + dp(14)); oben.requestLayout(); unten.requestLayout(); buehne.raender(o, u); i }
        setContentView(ganz)
        if (Build.VERSION.SDK_INT >= 30) { window.setDecorFitsSystemWindows(false); window.insetsController?.hide(WindowInsets.Type.statusBars()) } else @Suppress("DEPRECATION") run { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY }
        App.im { val d = try { laden(von, bis) } catch (e: Exception) { App.echo("Rückblick Fehler $e"); null }; App.oben { if (isDestroyed) return@oben
            if (d == null || d.r.sek < 60) { (warten as android.widget.TextView).text = "In dieser Zeit lief noch zu wenig Musik.\nSchau später nochmal vorbei."; return@oben }
            daten = d; warten.visibility = View.GONE; teilen.visibility = View.VISIBLE; val l = rbSzenen(d); App.echo("Rückblick bereit ${l.size} Szenen, ${d.r.minuten} Minuten"); buehne.setzen(l); buehne.requestFocus() } } }
    override fun onWindowFocusChanged(da: Boolean) { super.onWindowFocusChanged(da); buehne.ruht = !da }
    override fun onPause() { super.onPause(); buehne.ruht = true }
    override fun onResume() { super.onResume(); if (hasWindowFocus()) buehne.ruht = false }

    /** Hintergrund-Faden: rechnen und die Cover holen. Was nach ein paar Sekunden noch fehlt, bekommt ein Ersatzbild. */
    private fun laden(von: Long, bis: Long): RbDaten { val bib = App.bib; bib.laden(); val nach = HashMap<String, Platte>(); for (p in bib.allePlatten) for (x in p.alle) nach[x.id] = p
        val kaeufe = bib.alben.values.filter { it.quelle == Quelle.BANDCAMP && it.hinzu > 0 }.map { Kauf(it.hinzu, it.name, it.kuenstler, it.cover, it.schluessel) }
        val r = Rueckblick.rechnen(titel, App.db.verlauf(), von, bis, TimeZone.getDefault(), { bib.angaben(it) }, { i -> bib.titel[i]?.let { t -> t.genre.ifEmpty { nach[t.albumId]?.genre ?: "" } } ?: "" }, App.einst.handpan, kaeufe, bib.platten.map { it.haupt.schluessel })
        val alle0 = bib.sichtbar(emptySet(), true); val jeLied = alle0.associateBy { it.schluessel }; val jeAlbum = bib.allePlatten.associateBy { it.haupt.schluessel }; val jeKuenstler = bib.platten.groupBy { normName(it.haupt.kuenstler) }
        // was unter dieser Kennung nicht mehr da ist (neu geladen, andere Quelle), findet sich über Künstler und Namen
        lieder = r.topLieder.mapNotNull { bib.titel[it.id] ?: jeLied[normName(it.wer) + "|" + normTitel(it.name)] }.filter { !it.wort }.distinctBy { it.id }
        fun cover(x: Rang?): String = if (x == null) "" else bib.titel[x.id]?.let { t -> t.cover.ifEmpty { nach[t.albumId]?.cover ?: "" } }?.ifEmpty { null } ?: jeAlbum[normName(x.wer) + "|" + normTitel(x.name)]?.cover?.ifEmpty { null } ?: jeLied[normName(x.wer) + "|" + normTitel(x.name)]?.cover?.ifEmpty { null } ?: jeKuenstler[normName(x.wer.ifEmpty { x.name })]?.firstOrNull { it.cover.isNotEmpty() }?.cover ?: ""
        class Wunsch(val cover: String, val name: String, val px: Int)
        val alben = r.topAlben.take(5).map { Wunsch(cover(it), it.name, 480) }; val held = r.topKuenstler.firstOrNull(); val lied = r.topLieder.firstOrNull()
        val wand = (r.topAlben.map { Wunsch(cover(it), it.name, 480) } + bib.platten.sortedByDescending { it.hinzu }.map { Wunsch(it.cover, it.haupt.name, 480) }).distinctBy { it.cover.ifEmpty { it.name } }.sortedBy { it.cover.isEmpty() }.take(20)
        val alle = alben + listOf(Wunsch(cover(held), held?.name ?: titel, 480), Wunsch(cover(lied), lied?.name ?: titel, 480)) + wand
        val pool = java.util.concurrent.Executors.newFixedThreadPool(6); val f = try { pool.invokeAll(alle.map { w -> java.util.concurrent.Callable { App.bilder.laden(w.cover, w.px) } }, 7, TimeUnit.SECONDS) } finally { pool.shutdownNow() }
        val bilder = alle.mapIndexed { i, w -> Bild((if (f[i].isCancelled) null else try { f[i].get() } catch (_: Exception) { null }) ?: App.bilder.ersatz(w.name)) }; val n = alben.size
        return RbDaten(r, bilder.drop(n + 2).ifEmpty { listOf(Bild(App.bilder.ersatz(titel))) }, bilder[n], bilder[n + 1], bilder.take(n), lied?.let { bib.angaben(it.id)?.welle } ?: ByteArray(0), App.einst.albumPreis.coerceIn(1, 50), App.einst.handpan, resources.configuration.fontScale.coerceIn(1f, 1.2f), System.currentTimeMillis() / 1000) }

    private fun gezeigt(i: Int, s: Szene) { App.echo("Rückblick Szene ${i + 1} ${s.name}"); val f = if (s.hell) F.GRUND else F.TEXT; teilen.farbe(f); zu.farbe(f); unten.removeAllViews()
        fun dazu(v: View) { unten.addView(v, lp(SOVIEL, SOVIEL, l = dp(4), r = dp(4))) }
        /** Knöpfe auf hellem wie dunklem Grund gut zu sehen. */
        fun knopf(t: String, voll: Boolean, b: Int, f: (View) -> Unit): LinearLayout = this.knopf(t, voll, b, f).apply { setPadding(dp(14), 0, dp(14), 0); if (s.hell && voll) { val r = dp(23).toFloat(); background = tippbar(flaeche(F.GRUND, r), r); (getChildAt(0) as? ImageView)?.farbe(F.HELL); (getChildAt(childCount - 1) as android.widget.TextView).setTextColor(F.HELL) } }
        when (s) {
            is SzAuftakt -> if (lieder.isNotEmpty()) dazu(knopf(if (App.spieler.spielt) "Deine Top-Lieder dazu" else "Mit Musik", true, R.drawable.i_play) { v -> App.spieler.spiele(lieder); v.visibility = View.INVISIBLE; App.echo("Rückblick mit Musik") })
            is SzMuenzen, is SzPunkte -> dazu(knopf("Angenommen: ${daten?.preis} € je Album", true, R.drawable.i_stift) { preis() })
            is SzSchluss -> { dazu(knopf("Teilen", true, R.drawable.i_teilen) { teilen() }); if (lieder.isNotEmpty()) dazu(knopf("Als Playlist", false, 0) { v -> playlist(v as LinearLayout) }); dazu(knopf("Nochmal", false, 0) { buehne.vonVorn() }) }
            else -> { } } }

    private fun preis() { val b = Blatt(this, "Was kostet dich ein Album?", "Bandcamp nennt Mukke deine Preise nicht. Stell hier ein, was du im Schnitt zahlst, die Rechnung passt sich an."); val t = text("", 22f, F.HELL, LICHT); b.dazu(t).dazu(Regler(this, 1, 30, daten?.preis ?: 8, 8, { t.text = "$it € je Album" }) { App.einst.albumPreis = it; daten?.preis = it }.apply { was = "Preis in Euro" }).dazu(knopf("Fertig", true) { b.zu() })
        b.d.setOnDismissListener { if (!isDestroyed) buehne.neuBauen() }; b.zeigen() }
    private fun playlist(k: LinearLayout) { val n = "Rückblick $titel"; val ids = lieder.map { it.id }; App.bib.listen.firstOrNull { it.name == n && it.herkunft == "eigen" }?.let { App.bib.listeSetzen(it, ids) } ?: App.bib.listeNeu(n, ids)
        (k.getChildAt(k.childCount - 1) as android.widget.TextView).text = "Bei „Listen“"; k.contentDescription = "Playlist „$n“ liegt bei Listen"; k.isEnabled = false; App.echo("Rückblick Playlist ${ids.size}") }

    /** Die Seite als Bild, fertig ausgemalt und ohne Knöpfe, unter Bilder/Mukke ablegen und weitergeben. */
    private fun teilen() { val d = daten ?: return; val plan = buehne.bauplan ?: return; if (teiltGerade) return; teiltGerade = true; val name = "Mukke-Rückblick-${sauberName(titel)}-${buehne.nr + 1}"
        App.im { val uri = try { val h = 640f; val s = plan.f(h, 26f, 602f); val b = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.scale(3f, 3f); s.malen(c, s.dauer)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Rf.KLAR; textSize = 11f; color = if (s.hell) 0x99000000.toInt() else 0x99F1E7D3.toInt() }; c.drawText("Mukke · mein Rückblick · $titel", 24f, 625f, p)
            val w = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png"); put(MediaStore.Images.Media.MIME_TYPE, "image/png"); put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Mukke"); put(MediaStore.Images.Media.IS_PENDING, 1) }
            val u = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, w)!!; contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; contentResolver.update(u, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null); b.recycle(); u } catch (e: Exception) { App.echo("Rückblick teilen ging nicht: $e"); null }
            App.oben { teiltGerade = false; if (isDestroyed) return@oben; if (uri == null) { android.widget.Toast.makeText(this, "Das Bild ließ sich nicht speichern", android.widget.Toast.LENGTH_LONG).show(); return@oben }; App.echo("Rückblick Bild gespeichert")
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uri) }, "Rückblick teilen")) } } }
}
