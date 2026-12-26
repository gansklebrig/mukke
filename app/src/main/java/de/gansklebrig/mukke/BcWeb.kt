package de.gansklebrig.mukke

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bandcamp über den eingebauten Browser: er meldet sich wie ein echter Browser und hält die Anmeldung selbst.
 * JSON-Wege per fetch auf bandcamp.com, Seiten (Album, Playlist, Download) in einem zweiten, unsichtbaren Browser.
 * Alle Aufrufe nur aus Hintergrund-Fäden (sie warten auf den Browser). Verfahren aus dem Taschen-DJ.
 */
@SuppressLint("SetJavaScriptEnabled")
class BcWeb(private val ctx: Context) : BcNetz {
    private val antworten = ConcurrentHashMap<Int, Pair<CountDownLatch, Array<String?>>>()
    private val nummer = AtomicInteger()
    private var api: WebView? = null
    private var seiten: WebView? = null
    @Volatile private var apiBereit = CountDownLatch(1)
    @Volatile private var seiteLatch: CountDownLatch? = null
    @Volatile private var seiteHtml: String? = null
    @Volatile private var einLatch = CountDownLatch(1)

    private inner class Bruecke {
        @JavascriptInterface fun antwort(id: Int, text: String?) { antworten[id]?.let { it.second[0] = text; it.first.countDown() } }
        @JavascriptInterface fun html(text: String?) { seiteHtml = text; seiteLatch?.countDown() }
    }

    /** Android räumt den unsichtbaren Browser bei wenig Speicher weg. Ohne diese Antwort beendete es die ganze App samt Musik. */
    private fun weggeraeumt(v: WebView): Boolean {
        if (v === api || v === seiten) { val l = listOfNotNull(api, seiten); api = null; seiten = null; einLatch = CountDownLatch(1); apiBereit = CountDownLatch(1); l.forEach { it.destroy() }; seiteLatch?.countDown(); antworten.values.forEach { it.first.countDown() } }
        return true
    }

    private fun browser(): WebView = WebView(ctx).apply {
        settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.loadsImagesAutomatically = false
        settings.allowFileAccess = false; settings.allowContentAccess = false; settings.mediaPlaybackRequiresUserGesture = true
        addJavascriptInterface(Bruecke(), "Mukke")
    }

    private fun einrichten() {
        if (einLatch.count == 0L) return
        App.oben { try {
            if (api == null) {
                CookieManager.getInstance().setAcceptCookie(true)
                api = browser().apply { webViewClient = object : WebViewClient() { override fun onPageFinished(v: WebView, url: String) { apiBereit.countDown() }; override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail) = weggeraeumt(v) }; loadUrl("https://bandcamp.com/robots.txt") }
                seiten = browser().apply { webViewClient = object : WebViewClient() {
                    override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail) = weggeraeumt(v)
                    override fun onPageFinished(v: WebView, url: String) {
                        if (seiteLatch == null || url == "about:blank") return
                        // Bandcamp prüft manchmal erst und leitet dann weiter – dann auf die nächste Seite warten
                        v.evaluateJavascript("(function(){var h=document.documentElement.outerHTML; if(h.indexOf('Client Challenge')>=0 && h.indexOf('_fs-ch-')>=0) return; Mukke.html(h);})()", null)
                    }
                } }
                einLatch.countDown()
            }
        } catch (e: Exception) { android.util.Log.w("Mukke", "Browser fehlt", e) } }          // wird das Browser-Modul gerade aktualisiert, gibt es kurz keins
        einLatch.await(20, TimeUnit.SECONDS)
    }

    /** Nach dem An-/Abmelden: die Anfragen sollen die neue Anmeldung benutzen. */
    fun neu() { App.oben { if (api != null) { apiBereit = CountDownLatch(1); api?.loadUrl("https://bandcamp.com/robots.txt") } } }
    fun angemeldet(): Boolean = CookieManager.getInstance().getCookie("https://bandcamp.com")?.contains("identity=") == true
    fun abmelden() { for (k in listOf("identity", "session", "js_logged_in", "logout")) for (d in listOf("; Domain=.bandcamp.com", "")) CookieManager.getInstance().setCookie("https://bandcamp.com", "$k=; Max-Age=0; Path=/$d"); CookieManager.getInstance().flush(); neu() }

    private fun fetch(url: String, json: String?): String? {
        einrichten()
        if (!apiBereit.await(30, TimeUnit.SECONDS)) { neu(); return null }
        val id = nummer.incrementAndGet(); val latch = CountDownLatch(1)
        antworten[id] = Pair(latch, arrayOfNulls(1))
        val opt = if (json != null) "{method:'POST',credentials:'include',headers:{'Content-Type':'application/json'},body:${Json.text(json)}}" else "{credentials:'include'}"
        App.oben { api?.evaluateJavascript("fetch(${Json.text(url)},$opt).then(function(r){return r.text()}).then(function(t){Mukke.antwort($id,t)}).catch(function(e){Mukke.antwort($id,null)});", null) }
        val ok = latch.await(60, TimeUnit.SECONDS)
        val r = antworten.remove(id)?.second?.get(0)
        if (!ok || r == null) neu()          // die Seite dahinter kann eine Fehlerseite von vorhin ohne Netz sein: von dort ginge es nie wieder
        return if (ok) r else null
    }

    @Synchronized private fun seite(url: String): String? {
        einrichten()
        val l = CountDownLatch(1); seiteHtml = null; seiteLatch = l
        App.oben { seiten?.loadUrl(url) }
        val ok = l.await(45, TimeUnit.SECONDS); seiteLatch = null
        val h = seiteHtml; seiteHtml = null
        App.oben { seiten?.loadUrl("about:blank") }
        return if (ok) h else null
    }

    override fun text(url: String): String? = if (url.contains("bandcamp.com/api/")) fetch(url, null) else if (url.contains("/statdownload/")) try { Netz.ruf(url).text } catch (_: Exception) { null } else seite(url)
    override fun post(url: String, json: String): String? = fetch(url, json)
    override fun datei(url: String, ziel: File, fortschritt: (Float) -> Unit) = BcDatei(false, "", "")     // lädt der [Lader]
}
