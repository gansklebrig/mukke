package de.gansklebrig.mukke

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Alle Einstellungen mit ihren Grundwerten. */
class Einstellungen(ctx: Context) {
    val p = ctx.getSharedPreferences("mukke", Context.MODE_PRIVATE)
    private fun an(grund: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = try { p.getBoolean(property.name, grund) } catch (_: ClassCastException) { grund }
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) = p.edit().putBoolean(property.name, value).apply() }
    private fun zahl(grund: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = try { p.getInt(property.name, grund) } catch (_: ClassCastException) { grund }
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) = p.edit().putInt(property.name, value).apply() }
    private fun text(grund: String) = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = try { p.getString(property.name, grund) ?: grund } catch (_: ClassCastException) { grund }
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) = p.edit().putString(property.name, value).apply() }
    private fun geheim() = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = try { p.getString("g_" + property.name, null)?.let { Tresor.auf(it) } ?: "" } catch (_: ClassCastException) { "" }
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) = p.edit().putString("g_" + property.name, if (value.isEmpty()) null else Tresor.zu(value)).apply() }

    // Übergänge und Ton
    var blendArt by text(BlendArt.KLUG.name)
    var blendSekunden by zahl(6)
    var albumLassen by an(true)
    var tempoZiehen by an(true)
    var weichWechseln by an(true)              // auch beim Umschalten von Hand überblenden
    var gleichLaut by an(true)
    /** Läuft gerade ein Schlaf-Mix? Gilt auch nach einem Neustart der App. */
    var nacht by an(false)
    var zielLaut by zahl(-14)
    val blende: BlendWunsch get() = BlendWunsch(BlendArt.entries.firstOrNull { it.name == blendArt } ?: BlendArt.KLUG, blendSekunden, albumLassen, tempoZiehen)
    var stelleMerken by an(true)
    var merkenAbMin by zahl(15)
    var werbungWeg by an(true)                 // Kapitel überspringen, die als Werbung benannt sind
    var ausgangMerken by an(true)              // Lautstärke und Klang je Kopfhörer, Box und Anlage
    var ausgaenge by text(""); var ausgangZuletzt by text("")
    var buchOrte by text("")                   // eigene Hörbücher: Ordner oder einzelne Dateien, je Zeile einer
    var buchSprache by text("de")
    var buchZuletzt by text("")                // je Buch das zuletzt gelaufene Kapitel, Neuestes zuerst
    var podLaden by an(true); var podLadenZahl by zahl(2)      // neue Podcast-Folgen im WLAN von allein laden, je Podcast so viele
    var podLadenAus by text("")                // Podcasts, die das nicht sollen (Kennungen, mit Komma)
    var podAuto by text(""); var podNicht by text("")          // von allein geladene Folgen; von Hand gelöschte, die nicht wiederkommen sollen (je Zeile)
    var stilNutzung by text(""); var stilFavoriten by text(""); var stilVonHand by text("")      // Genre-Knöpfe: wie oft, Favoriten (mit Komma), Zuordnung von Hand
    var albumPreis by zahl(8)                  // Annahme für den Rückblick, Euro je Album
    var podTempo by zahl(100)                  // Tempo für Podcasts in Prozent

    // Ansichten
    var ansicht by text("start")
    var startFolge by text(""); var startWeg by text("")      // Reihen auf „Start“: eigene Folge und Ausgeblendetes, mit Komma
    var quellenAus by text("")                 // ausgeblendete Quellen, mit Komma
    var albumSort by text("neu")
    var titelSort by text("name")
    var spalten by zahl(2)
    var handpan by text("")                    // Tonart der eigenen Handpan, z. B. „Dm“

    // Downloads
    var nurWlan by an(true)
    var streamWlan by an(false)
    var bcFormat by text("mp3-320")
    var limitGb by zahl(0)                     // 0 = ohne Grenze
    var aufSd by an(false)
    var musikOrdner by text(""); var buchOrdner by text(""); var podOrdner by text(""); var umzug by text("")          // eigene Orte (leer = Vorgabe); offener Umzug: was, von, nach
    var pufferMb by zahl(1500)
    var bcIndex by an(true)                    // Titel aller Bandcamp-Alben nach und nach holen (für die Suche)
    var bcNeues by an(true); var bcNeuesStand by zahl(0)      // nach neuen Veröffentlichungen der Künstler aus der Sammlung sehen
    var allesAnalysieren by an(true)
    var analyseMobil by an(false)              // Gewünschtes auch über mobile Daten holen
    var analyseWunsch by text("")              // ausdrücklich gewünschte Titel (Kennungen, je Zeile)
    var boxen by text("")                    // bekannte Anlagen, je Zeile Name, Steuer-Adressen und Ort (Tab)
    var boxGruppen by text("")               // gemerkte Gruppen (BoxGruppe)
    var boxenAn by text("")                  // Orte der Anlagen, die Mukke eingeschaltet und noch nicht sicher ausgeschaltet hat
    var gleichlauf by text("")               // gemerkte Versätze: „Weg|Anlage|Gerät=ms“, je Zeile einer
    var sperrbild by an(true); var sperrSchwarz by an(false)      // große Tasten auf dem Sperrbildschirm; Bildschirm dabei schwarz anlassen
    var sperrCover by an(true)                 // Cover statt Hintergrundbild
    var klangbild by an(false); var klangArt by zahl(0)
    var textNetz by an(true)

    // Zugänge
    var bcFan by text(""); var bcName by text("")
    var serverAdresse by text(""); var serverName by text(""); var serverWort by geheim(); var serverKbit by zahl(0)
    var davAdresse by text(""); var davName by text(""); var davWort by geheim()
    var odKennung by text(""); var odOrdner by text("Musik"); var odErneuern by geheim()
    var zynthian by text("")
    var scKennung by geheim(); var scGeheim by geheim(); var scErneuern by geheim(); var scStand by geheim(); var scPruef by geheim(); var scName by text(""); var scSchlange by text("")
    // Abgleich zwischen Geräten: "" oder "github"
    var abArt by text(""); var abOrt by text(""); var abGeraet by text(""); var abName by text(""); var abSchluessel by geheim(); var abVerlaufAb by text("0")
    var bcStand by zahl(0); var serverStand by zahl(0); var driveStand by zahl(0)

    // Bedienung (frei belegbar)
    var tippDoppelt by text("favorit"); var tippLang by text("menue"); var widgetTaste by text("favorit")
    var widgetListen by text("")               // angeheftete Playlists (Nummern, mit Komma)
    var widgetGrund by zahl(95); var widgetRand by zahl(25)      // Deckkraft in Prozent
    var leisteEigen by an(true)                // eigene Anzeige in der Benachrichtigungsleiste statt der von Android
    var updateAuto by an(true)

    // Zustand
    // was sich alle paar Sekunden ändert, liegt in einer eigenen kleinen Datei: sonst schriebe das Handy jedes Mal alle Einstellungen samt Warteschlange neu
    private val lauf = ctx.getSharedPreferences("lauf", Context.MODE_PRIVATE)
    var schlangeMs: Int get() = lauf.getInt("ms", try { p.getInt("schlangeMs", 0) } catch (_: ClassCastException) { 0 }); set(v) = lauf.edit().putInt("ms", v).apply()
    /** Angefangene Hörzeit („Kennung, Sekunden, Zeitpunkt“), falls Android die App mittendrin beendet. */
    var offenGehoert: String get() = lauf.getString("gehoert", "") ?: ""; set(v) = lauf.edit().putString("gehoert", v).apply()
    var schlange by text(""); var schlangeOrt by zahl(0); var wiederholung by text("AUS"); var zufall by an(false)
}

/** Passwörter liegen verschlüsselt auf dem Handy; der Schlüssel dazu steckt im Android-Schlüsselspeicher. */
object Tresor {
    private fun schluessel(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("mukke", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("mukke", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun zu(s: String): String { val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, schluessel()); return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP) }
    fun auf(s: String): String? = try { val b = Base64.decode(s, Base64.NO_WRAP); val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, schluessel(), GCMParameterSpec(128, b, 0, 12)); String(c.doFinal(b, 12, b.size - 12)) } catch (_: Exception) { null }
}
