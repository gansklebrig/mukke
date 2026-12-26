# Testbericht

141 von 141 bestanden

- ✅ App installiert
- ✅ Musik auf dem Handy gefunden – `Bibliothek 5 Titel, 4 Alben auf dem Handy`
- ✅ Tempo erkannt – `Analyse Morgenrot bpm=124.0 ton=Am lufs=-18.7 ende=44950 ausklang=0 | Analyse Mittagslicht bpm=126.0 ton=Em lufs=-18.7 ende=44950 ausklang=0 | Analyse Abendnebel bpm=0.0 ton=Am lufs=-15.5 ende=49900 ausklang=3600`
- ✅ Tonart erkannt – `Analyse Abendnebel bpm=0.0 ton=Am lufs=-15.5 ende=49900 ausklang=3600`
- ✅ Titel spielt
- ✅ Übergang auf dem Beat geplant – `Geplant auf dem Beat, 8 Schläge 3870 ms bei 40645`
- ✅ Übergang ist gelaufen – `Wechsel Mittagslicht (auf dem Beat, 8 Schläge)`
- ✅ Spielt danach weiter
- ✅ Springen – `Spielt Abendnebel ab 30009`
- ✅ Spieler zeigt, was als Nächstes kommt
- ✅ Knopf „Klangbild“ da
- ✅ Klangbild: alle fünf Welten laufen – `Klangbild Nebel bereit | Klangbild Tunnel bereit | Klangbild Mandala bereit | Klangbild Dünen bereit | Klangbild Polarlicht bereit`
- ✅ Songtext aus der Datei
- ✅ Album läuft lückenlos am Stück – `Geplant Album am Stück 0 ms bei 0`
- ✅ … und wechselt
- ✅ … und hört am Ende auf
- ✅ Eigener Player in der Leiste mit großen Tasten – `(569, 960, 793, 1116)`
- ✅ Pause in der Leiste wirkt – `PAUSED`
- ✅ Abspielen in der Leiste wirkt – `PLAYING`
- ✅ Medientaste pausiert
- ✅ Medientaste spielt weiter
- ✅ Reihe „Zuletzt gehört“ da – `[('Am Stück von Flächenreh', 37, 1226), ('Nebelplatte von Flächenreh', 690, 1226)]`
- ✅ Nichts springt nach „Lieblingsalbum“ – `[('Am Stück von Flächenreh', 0, 1226), ('Nebelplatte von Flächenreh', 265, 1226), ('Testalbum 2 von Klickgans', 918, 1226)] → [('Am Stück von Flächenreh', 0, 1226), ('Nebelplatte von Flächenreh', 265, 1226), ('Testalbum 2 von Klickgans', 918, 1226)]`
- ✅ Nichts springt nach „Kein Lieblingsalbum mehr“ – `[('Am Stück von Flächenreh', 0, 1226), ('Nebelplatte von Flächenreh', 265, 1226), ('Testalbum 2 von Klickgans', 918, 1226)] → [('Am Stück von Flächenreh', 0, 1226), ('Nebelplatte von Flächenreh', 265, 1226), ('Testalbum 2 von Klickgans', 918, 1226)]`
- ✅ Heimserver steht nicht auf Start, solange er nicht eingerichtet ist
- ✅ Heimserver abgeglichen – `Bestand SERVER 2 Titel, 1 Alben, 1 Listen`
- ✅ Heimserver steht jetzt auf Start
- ✅ Ohne Schalter wird mobil nichts geholt – `Hinweis 1 Titel werden angehört, sobald WLAN da ist | Wechsel Mittagslicht (auf dem Beat, 8 Schläge)`
- ✅ Schalter für mobile Daten da
- ✅ Mit Schalter wird auch mobil angehört – `Hinweis 1 Titel werden angehört, sobald WLAN da ist | Wechsel Mittagslicht (auf dem Beat, 8 Schläge) | Analyse Zweitlied bpm=126.0 ton=Em lufs=-18.7 ende=44950 ausklang=0 Active default network: 102`
- ✅ Streamen vom Heimserver – `Wechsel Abendnebel (kurz und rund) | Spielt Serverlied ab 0 | Umschalten weich 2500 ms | Analyse Serverlied bpm=124.0 ton=Am lufs=-18.7 ende=44950 ausklang=0`
- ✅ Album heruntergeladen
- ✅ Dateien liegen im Musik-Ordner – `/sdcard/Music/Mukke: Netzdachs  /sdcard/Music/Mukke/Netzdachs: Aus dem Netz  /sdcard/Music/Mukke/Netzdachs/Aus dem Netz: 01 Netzdachs - Serverlied.mp3 02 Netzdachs - Zweitlied.mp3 `
- ✅ Lieblingsalbum gemerkt
- ✅ Titelzeile in der Playlist da
- ✅ Wischen nach rechts stellt in die Schlange, mit Rückgängig – `Hinweis „Zweitlied“ kommt ans Ende der Warteschlange`
- ✅ Gedrückt halten startet die Mehrfachauswahl
- ✅ Suche findet Titel und Album
- ✅ Mukke macht dabei Pause
- ✅ SoundCloud läuft bei ausgeschaltetem Bildschirm weiter – `3 Lebenszeichen in 35 s`
- ✅ Startet Mukke, hält SoundCloud an
- ✅ Freigabe für Piks weist Fremde ab – `Error while accessing provider:de.gansklebrig.mukke.musik
java.lang.SecurityException: Nur Piks darf hier lesen
	at android.os.Parcel.createExceptionOrNull(Parcel.java:3242)
	at android.os.Parcel.createException(Parcel.java:3226)
	at android.os.Parcel.readException(Parcel.java:3209)
	at android.data`
- ✅ Fremde SoundCloud-Anmeldung abgewiesen
- ✅ Anmeldung übersteht den Wechsel zur Mail-App
- ✅ Widget liegt auf dem Startbildschirm
- ✅ Widget-Taste wirkt
- ✅ Widget nach App-Ende – `Spielt Zweitlied ab 0 | Umschalten auf dem Beat, 8 Schläge 3870 ms`
- ✅ Emulator ist wirklich gesperrt – ` User "Owner" (id=0, flags=0x4c13) (current): trustState=UNTRUSTED, trustManaged=0, deviceLocked=1, isActiveUnlockRunnin`
- ✅ Ohne „Einmal tippen“ bleibt der Bildschirm aus
- ✅ Große Tasten erscheinen beim Aufwecken – `Sperrbild angefragt | Sperrbild Cover | Sperrbild da`
- ✅ Jede der vier Tasten ist mindestens 16 % des Bildschirms groß – `{'Pause': 17.3, 'Voriger Titel': 17.3, 'Nächster Titel': 17.3, 'Favorit': 17.3}`
- ✅ Pause auf dem Sperrbildschirm
- ✅ Titel weiter auf dem Sperrbildschirm
- ✅ Herz auf dem Sperrbildschirm
- ✅ Das Handy bleibt dabei gesperrt
- ✅ > zeichnen springt zum nächsten Titel
- ✅ Nach oben wischen fragt nach der PIN, statt einfach zu öffnen
- ✅ Nach der PIN ist die Fläche weg
- ✅ Große Tasten auch bei angehaltener Musik – `nach 0.9 s`
- ✅ Von dort lässt sich die Musik starten
- ✅ „Ansehen“ zeigt die Tasten ohne Sperren
- ✅ „Einmal tippen“: schwarze Fläche liegt bereit – `  mWakefulness=Awake
`
- ✅ Schwarz zeigt keine Tasten und keinen Hinweis
- ✅ Ein Tipp zeigt die Tasten, ohne etwas auszulösen
- ✅ Einschalttaste schaltet ganz aus
- ✅ Nach dem Entsperren ist die Fläche weg
- ✅ Sperrbildschirm insgesamt
- ✅ Langes Set spielt
- ✅ 20 Sekunden vor und zurück auf dem Sperrbildschirm – `[0, 44004, 66860, 49988]`
- ✅ Langes Set – `Spielt Langes Set ab 44004 | Analyse Langes Set bpm=0.0 ton=E lufs=-19.3 ende=659950 ausklang=0 | Spielt Langes Set ab 66860 | Spielt Langes Set ab 49988`
- ✅ Podcast über die Adresse gefunden – `Verzeichnis Gänsefunk 3`
- ✅ Podcast abonniert
- ✅ Zurück führt zur Suche, nicht zu einer zweiten Podcast-Seite
- ✅ Neue Folgen stehen in der Übersicht, alte nicht
- ✅ Folge spielt
- ✅ Folge geht dort weiter, wo sie war – `Spielt Folge zwei ab 27396`
- ✅ Folge heruntergeladen
- ✅ Folgen liegen nicht bei der Musik
- ✅ Gehörtes verschwindet aus den neuen Folgen
- ✅ Gehörte Folge trägt eine klare Markierung
- ✅ Balken im Spieler da
- ✅ Durchgehörte Folge wird von allein als gehört markiert
- ✅ Gehörte Folge beginnt wieder von vorn
- ✅ Folgen tauchen nicht zwischen der Musik auf – `1`
- ✅ Bei Podcasts ist Spulen groß – `15.1 %`
- ✅ Cover liegt hinter den Tasten
- ✅ Großes Spulen wirkt
- ✅ Lautstärke am rechten Rand hoch und runter – `['Lautstärke Handy 34.5 fein 0.68228954', 'Lautstärke Handy 36.0 fein 0.75726867', 'Lautstärke Handy 37.0 fein 0.8117784', 'Lautstärke Handy 38.0 fein 0.8702117', 'Lautstärke Handy 38.5 fein 0.90098745', 'Lautstärke Handy 39.5 fein 0.9658424'] ['Lautstärke Handy 38.5 fein 0.90098745', 'Lautstärke Handy 37.5 fein 0.8404874', 'Lautstärke Handy 36.5 fein 0.78404987', 'Lautstärke Handy 35.5 fein 0.73140204']`
- ✅ Lautstärke lässt sich feiner stellen als Androids Stufen – `[1.5, 1.0, 1.0, 0.5, 1.0, 1.0, 1.0, 1.0, 1.0]`
- ✅ Lautstärketaste stellt wieder ganze Stufen ein, davon geht es fein weiter – `35.5 → [47.5, 48.5, 49.5, 50.5]`
- ✅ Der nächste Titel steht unter dem Balken
- ✅ Podcasts insgesamt – `Spielt Morgenrot ab 0 | Umschalten Gesprochenes 750 ms | Sperrbild Cover | Sperrbild da`
- ✅ Kapitel gefunden
- ✅ Werbung wird übersprungen – `Kapitel Folge eins: 4 | Spielt Folge eins ab 0 | Hinweis Werbung übersprungen | Spielt Folge eins ab 40000`
- ✅ Laufendes Kapitel steht im Spieler
- ✅ Tippen springt ins Kapitel
- ✅ Von Hand angetippte Werbung bleibt – `Spielt Folge eins ab 8000`
- ✅ Spulen in der Leiste wirkt
- ✅ Klangregler da
- ✅ Klang wird für diesen Ausgang gemerkt – `Klang handy:Lautsprecher 5 0 0`
- ✅ Klang ist nach dem Neustart noch da – `Bass, 5`
- ✅ Reihe ausgeblendet
- ✅ Startseite folgt der eigenen Ordnung
- ✅ Zurück zur üblichen Ordnung
- ✅ Neues insgesamt – `Klang handy:Lautsprecher 5 0 0 | Kapitel Folge eins: 4 | Hinweis Wieder wie am Anfang`
- ✅ Anlage per Adresse gefunden und Strom kommt an – `1512960 Bytes, ['Stop', 'GetPositionInfo', 'SetAVTransportURI', 'Play', 'GetPositionInfo']`
- ✅ Titelwechsel vergrößern die Verzögerung der Anlage nicht – `Vorrat 0.90 s → 0.93 s`
- ✅ Auf der Anlage kommt wirklich Musik an
- ✅ Lautstärke lässt sich in Einerschritten stellen – `32 ['Lautstärke Testbox 31', 'Lautstärke Testbox 32', 'Lautstärke Testbox 31', 'Lautstärke Testbox 32']`
- ✅ Handy/Bluetooth lässt sich dazunehmen
- ✅ Testton kommt im Takt auf der Anlage an – `Abstand 6000.00 ms, Stärke 14153212/14153212`
- ✅ Messen läuft, ohne etwas zu erfinden
- ✅ Gleichlauf und Mikrofon – `Geplant Album am Stück 0 ms bei 0 | Wechsel Teil zwei (Album am Stück) | Geplant gekürzt 3561 ms bei 26480`
- ✅ Pause hält auch die Anlage an – `0 Bytes in 3 s`
- ✅ Verlorene Anlage lässt sich abschalten – `['GetPositionInfo', 'GetTransportInfo', 'Stop', 'GetTransportInfo']`
- ✅ Danach steht sie nicht mehr als „ausschalten“ da
- ✅ Anlage bekommt ihre gemerkte Lautstärke zurück – `32 Hinweis Spielt auf Testbox · Lautstärke 32 wie beim letzten Mal`
- ✅ Zurück aufs Handy – `['GetVolume', 'GetPositionInfo', 'Stop', 'GetTransportInfo']`
- ✅ Anlagen insgesamt – `Hinweis Spielt auf Testbox · Lautstärke 32 wie beim letzten Mal | Spielt Teil zwei ab 0 | Hinweis Testbox ist aus | Geplant kurz und rund 3600 ms bei 26350`
- ✅ Titel für die Fehlbedienung da
- ✅ Doppeltipp startet den Titel nur einmal – `1`
- ✅ Doppeltipp öffnet nur ein Menü
- ✅ Doppeltippen ohne Absturz – `Spielt Morgenrot ab 0`
- ✅ Anderes starten blendet weich über statt hart zu schneiden – `Umschalten auf dem Beat, 8 Schläge 3870 ms`
- ✅ Ersetzte Warteschlange kommt mit „Rückgängig“ zurück – `Hinweis Deine Warteschlange wurde ersetzt`
- ✅ Tasten-Gewitter im Spieler – `Spielt Zweitlied ab 24384 | Spielt Zweitlied ab 9180 | Spielt Zweitlied ab 0 | Spielt Zweitlied ab 0`
- ✅ Danach spielt ein neuer Titel ganz normal
- ✅ Drehen und Weglegen mit offenem Blatt
- ✅ Tastatur verdeckt den Knopf nicht – `True ('489', '1390', '591', '1437')`
- ✅ Playlist ohne Namen wird nicht angelegt
- ✅ Überlanger Playlist-Name – `Geplant klingt aus 3600 ms bei 46300 | Wechsel Teil eins (klingt aus)`
- ✅ Trennen fragt vorher nach
- ✅ Heimserver nach „Abbrechen“ noch da
- ✅ Ohne Netz bedienen – `Spielt Zweitlied ab 0 | Umschalten weich 3000 ms`
- ✅ Gelöschte Datei antippen – `Bibliothek 6 Titel, 5 Alben auf dem Handy`
- ✅ Ohne Zugriff auf die Musik starten
- ✅ Hart beendet und neu gestartet
- ✅ 3000 zufällige Eingaben ohne Absturz (Folge 7)
- ✅ 3000 zufällige Eingaben ohne Absturz (Folge 21)
- ✅ 3000 zufällige Eingaben ohne Absturz (Folge 99)
- ✅ Nie eingefroren

Nur zur Kenntnis (fremde Seite, im Emulator nicht verlässlich):

- ✅ SoundCloud-Player geladen
- ✅ SoundCloud-Player spielt

![01_erster_start.png](01_erster_start.png)
![02_zugriff.png](02_zugriff.png)
![03_start.png](03_start.png)
![04_musik_alben.png](04_musik_alben.png)
![05_musik_titel.png](05_musik_titel.png)
![06_musik_kuenstler.png](06_musik_kuenstler.png)
![07_kiste.png](07_kiste.png)
![08_kiste_gewischt.png](08_kiste_gewischt.png)
![09_sortieren.png](09_sortieren.png)
![10_spieler.png](10_spieler.png)
![11_vor_uebergang.png](11_vor_uebergang.png)
![12_nach_uebergang.png](12_nach_uebergang.png)
![13_uebergang.png](13_uebergang.png)
![14_schlafen.png](14_schlafen.png)
![15_anlage.png](15_anlage.png)
![16_klang_nebel.png](16_klang_nebel.png)
![17_klang_tunnel.png](17_klang_tunnel.png)
![18_klang_mandala.png](18_klang_mandala.png)
![19_klang_duenen.png](19_klang_duenen.png)
![20_klang_polarlicht.png](20_klang_polarlicht.png)
![21_schlange.png](21_schlange.png)
![22_mehr.png](22_mehr.png)
![23_ueben.png](23_ueben.png)
![24_text.png](24_text.png)
![25_album.png](25_album.png)
![26_benachrichtigung.png](26_benachrichtigung.png)
![27_benachrichtigung_pause.png](27_benachrichtigung_pause.png)
![28_reihe_vorher.png](28_reihe_vorher.png)
![29_reihe_mit_herz.png](29_reihe_mit_herz.png)
![30_reihe_ohne_herz.png](30_reihe_ohne_herz.png)
![31_server.png](31_server.png)
![32_mobil_schalter.png](32_mobil_schalter.png)
![33_server_album.png](33_server_album.png)
![34_offline.png](34_offline.png)
![35_listen.png](35_listen.png)
![36_playlist.png](36_playlist.png)
![37_gewischt.png](37_gewischt.png)
![38_auswahl.png](38_auswahl.png)
![39_hoerzeit.png](39_hoerzeit.png)
![40_start_voll.png](40_start_voll.png)
![41_einstellungen.png](41_einstellungen.png)
![42_suche.png](42_suche.png)
![43_soundcloud.png](43_soundcloud.png)
![44_soundcloud_verbinden.png](44_soundcloud_verbinden.png)
![45_soundcloud_player.png](45_soundcloud_player.png)
![46_bandcamp.png](46_bandcamp.png)
![47_bandcamp_anmeldung.png](47_bandcamp_anmeldung.png)
![48_bandcamp_zurueck.png](48_bandcamp_zurueck.png)
![49_bandcamp_hilfe.png](49_bandcamp_hilfe.png)
![50_widgetwahl.png](50_widgetwahl.png)
![51_widget_dialog.png](51_widget_dialog.png)
![52_widget.png](52_widget.png)
![53_widget_nach_tipp.png](53_widget_nach_tipp.png)
![54_sperrbild.png](54_sperrbild.png)
![55_sperrbild_herz.png](55_sperrbild_herz.png)
![56_pin_abfrage.png](56_pin_abfrage.png)
![57_entsperrt.png](57_entsperrt.png)
![58_sperrbild_pause.png](58_sperrbild_pause.png)
![59_sperr_einst.png](59_sperr_einst.png)
![60_sperr_ansehen.png](60_sperr_ansehen.png)
![61_sperr_schwarz.png](61_sperr_schwarz.png)
![62_sperr_getippt.png](62_sperr_getippt.png)
![63_sperr_lang.png](63_sperr_lang.png)
![64_podcasts_leer.png](64_podcasts_leer.png)
![65_podcast.png](65_podcast.png)
![66_podcasts.png](66_podcasts.png)
![67_podcasts_spielt.png](67_podcasts_spielt.png)
![68_folge_menue.png](68_folge_menue.png)
![69_podcast_marken.png](69_podcast_marken.png)
![70_podcast_zu_ende.png](70_podcast_zu_ende.png)
![71_start_podcast.png](71_start_podcast.png)
![72_sperr_podcast.png](72_sperr_podcast.png)
![73_sperr_laut.png](73_sperr_laut.png)
![74_sperr_laut.png](74_sperr_laut.png)
![75_sperr_laut.png](75_sperr_laut.png)
![76_sperr_danach.png](76_sperr_danach.png)
![77_kapitel.png](77_kapitel.png)
![78_kapitel_blatt.png](78_kapitel_blatt.png)
![79_leiste_podcast.png](79_leiste_podcast.png)
![80_klang.png](80_klang.png)
![81_start_ordnen.png](81_start_ordnen.png)
![82_start_eigen.png](82_start_eigen.png)
![83_anlage_wege.png](83_anlage_wege.png)
![84_gleichlauf.png](84_gleichlauf.png)
![85_testton.png](85_testton.png)
![86_mikrofon.png](86_mikrofon.png)
![87_messen.png](87_messen.png)
![88_verwaist.png](88_verwaist.png)
![89_ersetzt.png](89_ersetzt.png)
![90_zurueckgeholt.png](90_zurueckgeholt.png)
![91_nach_gewitter.png](91_nach_gewitter.png)
![92_eingabe.png](92_eingabe.png)
![93_langer_name.png](93_langer_name.png)
![94_server_da.png](94_server_da.png)
![95_ohne_netz.png](95_ohne_netz.png)
![96_ohne_erlaubnis.png](96_ohne_erlaubnis.png)
![97_nach_zufall.png](97_nach_zufall.png)
