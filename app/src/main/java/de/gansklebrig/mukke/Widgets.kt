package de.gansklebrig.mukke

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.RemoteViews

/** Die Tasten für den Startbildschirm: Leiste, Groß und Mini. */
open class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { App.im { App.bib.laden(); App.oben { App.spieler.wiederherstellen(); Widgets.zeichnen(c, true) } }; Widgets.zeichnen(c, true) }
}
class WidgetLeiste : Widget()
class WidgetGross : Widget()
class WidgetMini : Widget()

object Widgets {
    private var stand = ""
    val TASTEN = listOf("favorit" to "Favorit", "mischen" to "Zufall an/aus", "schlafen" to "Einschlaf-Timer 30 min", "starte:zufallsalbum" to "Zufallsalbum", "starte:fav" to "Favoriten spielen")

    fun zeichnen(c: Context, immer: Boolean = false) {
        val m = AppWidgetManager.getInstance(c) ?: return
        val s = App.spieler; val t = s.titel; val fav = t != null && App.bib.istFavorit(t)
        val neu = "${t?.id}|${s.spielt}|$fav|${s.schlange.zufall}|${s.schlafBis > 0}|${App.einst.widgetTaste}|${App.einst.widgetListen}|${App.bib.listen.size}|${App.einst.widgetGrund}|${App.einst.widgetRand}"
        if (neu == stand && !immer) return; stand = neu
        val bild = t?.let { App.bilder.da(it.cover, 200) }
        if (t != null && bild == null) App.bilder.holen(t.cover, 200) { if (App.spieler.titel?.id == t.id) { stand = ""; zeichnen(c) } }
        for ((k, l) in listOf(WidgetLeiste::class.java to R.layout.w_leiste, WidgetGross::class.java to R.layout.w_gross, WidgetMini::class.java to R.layout.w_mini)) try {
            val ids = m.getAppWidgetIds(ComponentName(c, k)); if (ids.isEmpty()) continue
            val v = RemoteViews(c.packageName, l)
            v.setInt(R.id.w_flaeche, "setImageAlpha", App.einst.widgetGrund.coerceIn(0, 100) * 255 / 100); v.setInt(R.id.w_rand, "setImageAlpha", App.einst.widgetRand.coerceIn(0, 100) * 255 / 100)
            v.setImageViewResource(R.id.w_play, if (s.spielt) R.drawable.i_pause else R.drawable.i_play)
            v.setContentDescription(R.id.w_play, if (s.spielt) "Pause" else "Abspielen")
            v.setOnClickPendingIntent(R.id.w_play, Dienst.absicht(c, "playpause")); v.setOnClickPendingIntent(R.id.w_weiter, Dienst.absicht(c, "next"))
            if (l != R.layout.w_mini) {
                v.setTextViewText(R.id.w_titel, t?.name ?: "Mukke"); v.setTextViewText(R.id.w_kuenstler, t?.kuenstler ?: "Tippen zum Öffnen")
                v.setImageViewBitmap(R.id.w_cover, rund(bild ?: App.bilder.ersatz(t?.album ?: "Mukke"), if (l == R.layout.w_gross) 260 else 150))
                for (i in listOf(R.id.w_cover, R.id.w_texte)) v.setOnClickPendingIntent(i, Dienst.oeffnen(c))
                v.setOnClickPendingIntent(R.id.w_zurueck, Dienst.absicht(c, "prev"))
                val taste = App.einst.widgetTaste
                v.setImageViewResource(R.id.w_extra, when (taste) { "mischen" -> R.drawable.i_zufall; "schlafen" -> R.drawable.i_mond; "starte:zufallsalbum" -> R.drawable.i_wuerfel; else -> if (fav || taste == "starte:fav") R.drawable.i_herz_voll else R.drawable.i_herz })
                v.setInt(R.id.w_extra, "setImageAlpha", if ((taste == "mischen" && !s.schlange.zufall) || (taste == "schlafen" && s.schlafBis == 0L)) 130 else 255)
                v.setOnClickPendingIntent(R.id.w_extra, Dienst.absicht(c, taste))
            }
            if (l == R.layout.w_gross) {
                val fest = App.einst.widgetListen.split(',').mapNotNull { n -> App.bib.listen.firstOrNull { it.id.toString() == n } }.ifEmpty { App.bib.listen }.take(3).map { Pair("starte:liste:${it.id}", it.name) }
                val alle = (listOf(Pair("starte:fav", "Favoriten")) + fest + listOf(Pair("starte:zufallsalbum", "Zufallsalbum"), Pair("starte:zuletzt", "Zuletzt"), Pair("starte:alles", "Alles gemischt"))).take(4)
                listOf(R.id.w_l1, R.id.w_l2, R.id.w_l3, R.id.w_l4).forEachIndexed { i, id -> val x = alle.getOrNull(i); v.setViewVisibility(id, if (x == null) View.GONE else View.VISIBLE); if (x != null) { v.setTextViewText(id, x.second); v.setOnClickPendingIntent(id, Dienst.absicht(c, x.first)) } }
            }
            m.updateAppWidget(ids, v)
        } catch (e: Exception) { android.util.Log.w("Mukke", "Widget", e) }
    }

    fun rund(b: Bitmap, n: Int): Bitmap {
        val aus = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val k = minOf(b.width, b.height)
        val q = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, (b.width - k) / 2, (b.height - k) / 2, k, k), n, n, true).let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
        Canvas(aus).drawRoundRect(0f, 0f, n.toFloat(), n.toFloat(), n * 0.13f, n * 0.13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(q, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }); return aus
    }
}
