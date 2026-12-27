# Mukke (Android-Musik-App)

Kotlin ohne Fremd-Bibliotheken, Oberfläche im Code. Quellen: `app/src/main/java/de/gansklebrig/mukke/`. Android 10+, Zielgerät Sony Xperia 1 VI.

- **Ton-Kern:** `Klang.kt` (Umrechnen, Mischer, Überblenden, Begrenzer) und `Analyse.kt` (Tempo, Tonart, Lautheit, `planen()` = Übergang wählen). Ohne `android.*`, im Ton-Faden nichts anlegen und nie sperren.
- `Motor.kt` Dekoder + Ton-Faden, `Spieler.kt` Ablauf (nur Haupt-Faden), `Dienst.kt` Hintergrund/Benachrichtigung/Auto, `Strom.kt` Streamen mit Zwischenspeicher.
- **Quellen:** `Bandcamp.kt` (inoffizielle Wege, wie Taschen-DJ und ZynSimple), `BcWeb.kt` (eingebauter Browser), `Quellen.kt` (Subsonic, WebDAV, OneDrive, lrclib, Zynthian), `Zugaenge.kt` (Verdrahtung), `Dlna.kt` (WiiM: endloser WAV-Strom vom Handy), `Lader.kt` (Downloads nach Musik/Mukke).
- **Oberfläche:** `Ui.kt` (Farben `F`, Bausteine), `MainActivity.kt`, `Seiten.kt`, `Kiste.kt`, `SpielerSeite.kt`, `Listen.kt` (Menüs, Einstellungen, Einrichten), `Widgets.kt`.
- `Klangbild.kt` + `Welten.kt` (Visualisierung im Spieler: AGSL-Schattierer ab Android 13, sonst `KlangAlt`; liest über `Motor.bildLesen` mit; Fehler im Schattierer zeigt erst der Emulator-Test), `Wiim` in `Dlna.kt` (Anlagen koppeln; ohne Zertifikatsprüfung, darum nur Heimnetz-Adressen und nie Geheimes), `listenOrdnen()` in `Modell.kt` (Playlist-Reihenfolge).
- **Gleichlauf** (`Gleichlauf.kt` reine Rechnung mit Tests, `Einmessen.kt` Mikrofon + Blatt): eine durchgehende `NetzUhr` je Strom (nie bei Titelwechsel/Pause neu starten, sonst wächst der Vorrat der Anlage), `Nebenweg` = verzögerter Handy-/Bluetooth-Weg, `Sender` mit zwei Wegen und Versatz, `Testton`/`Messung`. Der Emulator-Test spielt gegen eine nachgebaute Anlage (`Anlage` in `uitest.py`). Für WiiMs „Sync Audio“ ist kein HTTP-Befehl bekannt.
- **Sperrbildschirm** (`Sperrbild.kt`): `SperrActivity` kommt über eine Benachrichtigung mit Vollbild-Anzeige (`USE_FULL_SCREEN_INTENT`), nie über `SYSTEM_ALERT_WINDOW` (Verbotsliste). Erst zeigen, wenn das Handy wirklich gesperrt ist. Gesten in `gesteLesen()` (`Modell.kt`).
- Im Emulator-Test sind die zwei SoundCloud-Player-Prüfungen nur `merke()` (fremde Seite, dort nicht verlässlich); alles andere bleibt `pruefe()`.
- **SoundCloud** (`SoundCloud.kt`, `SoundCloudSeite.kt`, `ScPlayer.kt`): stöbern, abspielen nur mit SoundClouds offiziellem Einbett-Player im eigenen Bereich, nie gleichzeitig mit Mukke. Nie selbst streamen, mischen oder auf dem Handy ablegen – das verbieten die API-Regeln. Suche, Uploads und Leute über die Schnittstelle; „nacheinander“ nur über eine Playlist im Konto des Nutzers (`ScSitzung.schlange`), nie als eigene Warteschlange in Mukke. Fremde Playlists des Nutzers nie ändern. Im Emulator (`App.pruefstand`) antwortet `Wolke` aus `uitest.py`.
- Bedienung: `Liste` in `Seiten.kt` (Titelzeilen wischen), Mehrfachauswahl in `TitelListe` + `MainActivity.auswahlNeu`, Hinweise über `Spieler.hinweis(text, rueck)` (Leiste mit „Rückgängig“ in `MainActivity.meldung`).
- **Podcasts:** `Podcast.kt` (RSS lesen, Apple-Suche; ohne Android, mit Tests), `Podcasts.kt` (Abos, neue Folgen, gehört, Umleitungen), `PodcastSeite.kt`. Folgen sind Titel mit `Quelle.PODCAST`, dürfen aber nie in Musiklisten, Analyse oder Mischungen auftauchen (`MUSIKQUELLEN`, `Bibliothek.sichtbar`). Offline-Dateien liegen im eigenen Bereich, nicht unter Musik.
- **Kapitel** (`Kapitel.kt`, rein, Tests in `NeuesTest.kt`): Quellen in dieser Folge: Verzeichnis (psc, podcast:chapters), ID3 der MP3, Zeitangaben in der Beschreibung. `istWerbung` nur bei eindeutigen Namen; von Hand Angesprungenes nie überspringen (`Spieler.lassen`).
- **Lautstärke** (`Laut.kt`): `LautGriff` für Finger und Tasten, gemeinsam für Spieler, Sperrbildschirm und Rückblick; mehrere Lautsprecher immer relativ (`lautZusammen`/`lautSpanne` in `Modell.kt`). Die Tasten nur abfangen, wenn eine Anlage spielt.
- **Je Ausgang** (`Ausgang`/`Ausgaenge` in `Modell.kt`, `Spieler.ausgangPruefen`): Lautstärke und Klang je Gerät; Anlagen immer über `Spieler.boxLaut()` stellen. `Klangregler` in `Klang.kt` sitzt vor dem Begrenzer.
- **Neu auf Bandcamp:** `Bandcamp.angebot()` + `Zugaenge.neuesSuchen()`; inoffiziell, Fehler bleiben still. Nicht Gekauftes nie selbst streamen oder laden, nur bei Bandcamp öffnen.
- Reihen auf „Start“ stehen in `START_REIHEN`; neue Reihen dort eintragen, sonst lassen sie sich nicht ordnen.
- **Leiste** (`Dienst.eigene()`, `n_gross.xml`/`n_klein.xml`): eigene Anzeige ohne MediaStyle, Vordergrunddienst + `setColorized` hält sie oben. Höchstens 256 dp hoch samt Kopfzeile. Schalter `leisteEigen`.
- **Für Piks** (`Freigabe.kt`): Inhalte-Anbieter, über den die Bilder-App Lieder aus der Sammlung holt. Prüft Paket UND Unterschrift des Fragenden; gibt nie Adressen, Schlüssel oder Podcasts heraus. Spalten und Aufrufe nur ergänzen, nie umbenennen (Gegenstück: `MukkeBib.kt` in `gansklebrig/piks`).
- **Genre-Knöpfe** (`Stile.kt`, rein, Tests in `BuchUndStilTest.kt`): Zuordnung von Hand vor Schlagworten (`Bibliothek.marken`, Tabelle `marken`) vor Klang. Reihenfolge nur neu rechnen, wenn niemand hinsieht (`StartSeite.stilOrdnen`).
- **Von allein laden:** `autoPlan()` in `Podcast.kt`, `Podcasts.vonAllein()`, `HolAuftrag` (JobScheduler, alle 6 h, nur WLAN). Nur Folgen aus `podAuto` dürfen von allein gelöscht werden.
- **Hörbücher** (`Buecher.kt` rein, `HoerbuchSeite.kt`, Regal in `Podcasts.kt`): aus dem Internet Archive als `Quelle.PODCAST` mit `pod:lv-…`, eigene Dateien als `Quelle.BUCH` mit `buch:…`. Gesprochenes immer über `Titel.wort` prüfen, nie einzeln über die Quelle.
- **Rückblick** (`Rueckblick.kt` rein, `RueckblickSzenen.kt` Bilder, `RueckblickSeite.kt` Activity): Geldbeträge immer als Schätzung kennzeichnen.
- **Passende Titel** (`Aehnlich.kt`, rein): nur aus der eigenen Sammlung.
- **Schnellblättern:** eigener Griff statt Androids `isFastScrollEnabled` – der lag über den Mehr-Tasten.
- **Widgets:** Fläche und Rahmen sind eigene Bilder (`w_flaeche`, `w_rand`), Deckkraft über `setImageAlpha`; nur Aufrufe nutzen, die RemoteViews ab Android 10 kann.
- **Arbeitszweige:** `[nur: a, b]` in der Commit-Nachricht ruft im Emulator nur diese Funktionen aus `uitest.py` auf; Bericht in `testbericht-<zweig>`. Auf `main` läuft immer alles.
- **Abgleich** (`Abgleich.kt`, `Ablagen.kt` rein, Tests in `AbgleichTest.kt`; Android-Seite `Geraete.kt`): je Gerät eine eigene Datei, neueste Änderung je Schlüssel gilt, Änderungen werden durch Vergleich gefunden. Kern gilt für Handy und Windows zugleich: Schlüssel und Werte nur ergänzen, nie umdeuten. In Playlists können Platzhalter (`fern:…`) stehen, darum immer `sichtbarVerschieben`/`sichtbarEntfernen`.
- **App-Symbol:** `ic_vorn` in Farbe, `ic_mono` für eingefärbte Symbole (nur Linien, nie eine volle Fläche, sonst bleibt ein Kreis übrig).
- Kennungen: `pod:`, `lokal:`, `bct:` (Bandcamp-Titel), `bc:` (Bandcamp-Album), `srv:`, `dav:`, `od:`.

## Prüfen und ausliefern

- Lokal ohne SDK: `tools/lokal/test.sh` (Logik-Tests) und `tools/lokal/android-pruefen.sh` (alles übersetzen; braucht Kotlin-Compiler und eine android.jar aus Sable/android-platforms, `android-36`).
- Jeder Push baut, testet im Emulator (`tools/uitest.py`) und legt Bericht + Bilder in den Zweig `testbericht`. Auf `main` mit Secret `MUKKE_KEY` folgt ein Release; daraus holt sich die App ihre Updates (`releases/latest/download/version.json`).
- Vor jedem Push auf `main`: `NEU.md` anpassen (steht in der App beim Update), Hauptversion `basisVersion` in `app/build.gradle.kts` nur bei größeren Schritten.
- **Repo ist öffentlich:** nie Passwörter oder Schlüssel ablegen. `signing/mukke.p12` ist mit dem Secret verschlüsselt und darf nie neu erzeugt werden.
- Die App installiert sich nicht selbst (`tools/erlaubnis-pruefen.py` wacht darüber).

## Regeln

Deutsch, kein Blau, dezent Schwarz-Gold. Sichtbar ist, was man täglich braucht; Seltenes in Blättern und aufklappbaren Bereichen. Beim Tippen nie die ganze Seite neu aufbauen. **Nie die Blätterstelle verlieren:** Listen nur als `Liste`/`CoverRaster` (merken sich ihre Stelle beim Seitenwechsel), Reihen auf Start nur über `teileSetzen()`; der Emulator-Test „Nichts springt“ wacht darüber. Nachgeladenes nie über schon Sichtbares schieben (Blatt „Anlage“: feste Höhe, Funde unten), sonst tippt man daneben. Regler: doppelt tippen = Grundwert. `ANLEITUNG.md` bei neuen Funktionen mitpflegen.
