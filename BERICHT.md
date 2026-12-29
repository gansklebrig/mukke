# Testbericht

150 von 150 bestanden

- ✅ App installiert
- ✅ Musik auf dem Handy gefunden – `Holen fertig | Bibliothek 5 Titel, 4 Alben auf dem Handy`
- ✅ Tempo erkannt – `Analyse Morgenrot bpm=124.0 ton=Am lufs=-18.7 ende=44950 ausklang=0 farbe=16 | Analyse Mittagslicht bpm=126.0 ton=Em lufs=-18.7 ende=44950 ausklang=0 farbe=16 | Analyse Abendnebel bpm=0.0 ton=Am lufs=-15.5 ende=49900 ausklang=3600 farbe=16`
- ✅ Tonart erkannt – `Analyse Abendnebel bpm=0.0 ton=Am lufs=-15.5 ende=49900 ausklang=3600 farbe=16`
- ✅ Titel spielt
- ✅ Übergang auf dem Beat geplant – `Geplant auf dem Beat, 8 Schläge 3870 ms bei 40645`
- ✅ Übergang ist gelaufen – `Wechsel Mittagslicht (auf dem Beat, 8 Schläge)`
- ✅ Spielt danach weiter
- ✅ Springen – `Spielt Mittagslicht ab 26980`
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
- ✅ Reihe „Zuletzt gehört“ da – `[('Am Stück von Flächenreh', 37, 1407), ('Testalbum 2 von Klickgans', 690, 1407)]`
- ✅ Nichts springt nach „Lieblingsalbum“ – `[('Am Stück von Flächenreh', 0, 1407), ('Testalbum 2 von Klickgans', 173, 1407), ('Testalbum von Klickgans', 826, 1407)] → [('Am Stück von Flächenreh', 0, 1407), ('Testalbum 2 von Klickgans', 173, 1407), ('Testalbum von Klickgans', 826, 1407)]`
- ✅ Nichts springt nach „Kein Lieblingsalbum mehr“ – `[('Am Stück von Flächenreh', 0, 1407), ('Testalbum 2 von Klickgans', 173, 1407), ('Testalbum von Klickgans', 826, 1407)] → [('Am Stück von Flächenreh', 0, 1407), ('Testalbum 2 von Klickgans', 173, 1407), ('Testalbum von Klickgans', 826, 1407)]`
- ✅ Heimserver steht nicht auf Start, solange er nicht eingerichtet ist
- ✅ Heimserver abgeglichen – `Bestand SERVER 2 Titel, 1 Alben, 1 Listen`
- ✅ Heimserver steht jetzt auf Start
- ✅ Ohne Schalter wird mobil nichts geholt – `Hinweis 1 Titel werden angehört, sobald WLAN da ist`
- ✅ Schalter für mobile Daten da
- ✅ Mit Schalter wird auch mobil angehört – `Hinweis 1 Titel werden angehört, sobald WLAN da ist | Analyse Zweitlied bpm=126.0 ton=Em lufs=-18.7 ende=44950 ausklang=0 farbe=16 Active default network: 102`
- ✅ Streamen vom Heimserver – `Hinweis 1 Titel werden angehört, sobald WLAN da ist | Analyse Zweitlied bpm=126.0 ton=Em lufs=-18.7 ende=44950 ausklang=0 farbe=16 | Spielt Serverlied ab 0 | Analyse Serverlied bpm=124.0 ton=Am lufs=-18.7 ende=44950 ausklang=0 farbe=16`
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
- ✅ Widget nach App-Ende – `Spielt Serverlied ab 0 | Umschalten auf dem Beat, 8 Schläge 3810 ms`
- ✅ Regler Fläche
- ✅ Regler Rahmen
- ✅ Widget noch bedienbar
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
- ✅ Sperrbildschirm insgesamt – `Holen fertig`
- ✅ Langes Set spielt
- ✅ 20 Sekunden vor und zurück auf dem Sperrbildschirm – `[0, 54249, 77309, 60259]`
- ✅ Langes Set – `Sperrbild da | Spielt Langes Set ab 54249 | Spielt Langes Set ab 77309 | Spielt Langes Set ab 60259`
- ✅ Podcast über die Adresse gefunden – `Verzeichnis Gänsefunk 3`
- ✅ Podcast abonniert
- ✅ Zurück führt zur Suche, nicht zu einer zweiten Podcast-Seite
- ✅ Neue Folgen stehen in der Übersicht, alte nicht
- ✅ Folge spielt
- ✅ Folge geht dort weiter, wo sie war – `Spielt Folge zwei ab 28008`
- ✅ Neue Folgen kommen von allein aufs Handy – `Von allein laden Folge drei, Folge zwei`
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
- ✅ Hintergrund-Auftrag für Podcasts läuft – `Holen fertig`
- ✅ Lautstärke am rechten Rand hoch und runter – `['Lautstärke Handy 35.0 fein 0.7064191', 'Lautstärke Handy 36.0 fein 0.75726867', 'Lautstärke Handy 37.5 fein 0.8404874', 'Lautstärke Handy 38.0 fein 0.8702117', 'Lautstärke Handy 39.0 fein 0.93285143', 'Lautstärke Handy 40.0 fein 1.0'] ['Lautstärke Handy 39.0 fein 0.93285143', 'Lautstärke Handy 37.5 fein 0.8404874', 'Lautstärke Handy 37.0 fein 0.8117784', 'Lautstärke Handy 36.0 fein 0.75726867']`
- ✅ Lautstärke lässt sich feiner stellen als Androids Stufen – `[1.0, 1.5, 0.5, 1.0, 1.0, 1.0, 1.5, 0.5, 1.0]`
- ✅ Lautstärketaste stellt wieder ganze Stufen ein, davon geht es fein weiter – `36.0 → [47.5, 48.5, 49.5, 50.5]`
- ✅ Der nächste Titel steht unter dem Balken
- ✅ Podcasts insgesamt – `Spielt Morgenrot ab 0 | Umschalten Gesprochenes 750 ms | Sperrbild Cover | Sperrbild da`
- ✅ Kapitel gefunden
- ✅ Werbung wird übersprungen – `Kapitel Folge eins: 4 | Spielt Folge eins ab 0 | Hinweis Werbung übersprungen | Spielt Folge eins ab 40000`
- ✅ Laufendes Kapitel steht im Spieler
- ✅ Tippen springt ins Kapitel
- ✅ Von Hand angetippte Werbung bleibt – `Spielt Folge eins ab 8000`
- ✅ Spulen in der Leiste wirkt – `Versuch 1`
- ✅ Klangregler da
- ✅ Klang wird für diesen Ausgang gemerkt – `Klang handy:Lautsprecher 6 0 0`
- ✅ Klang ist nach dem Neustart noch da – `Bass, 6`
- ✅ Reihe ausgeblendet
- ✅ Startseite folgt der eigenen Ordnung
- ✅ Zurück zur üblichen Ordnung
- ✅ Neues insgesamt – `Klang handy:Lautsprecher 6 0 0 | Holen fertig | Kapitel Folge eins: 4 | Hinweis Wieder wie am Anfang`
- ✅ Anlage per Adresse gefunden und Strom kommt an – `1466880 Bytes, ['GetVolume', 'Stop', 'GetPositionInfo', 'SetAVTransportURI', 'Play', 'GetPositionInfo']`
- ✅ Titelwechsel vergrößern die Verzögerung der Anlage nicht – `Vorrat 0.93 s → 0.93 s`
- ✅ Auf der Anlage kommt wirklich Musik an
- ✅ Lautstärketasten stellen die Anlage Schritt für Schritt – `30 → 33 → 28`
- ✅ Das Handy selbst bleibt dabei, wie es war – `[V] volume is 8 in range [0..15]`
- ✅ Am rechten Rand des Spielers ziehen macht die Anlage lauter – `28 → 35`
- ✅ Tasten wirken auch im offenen Blatt, und der Regler geht mit – `31 text="Testbox: Lautstärke 31" resource-id="" class="android.widget.TextView" pac`
- ✅ Lautstärke lässt sich in Einerschritten stellen – `32 ['Lautstärke Testbox 31', 'Lautstärke Testbox 32', 'Lautstärke Testbox 31', 'Lautstärke Testbox 32']`
- ✅ Handy/Bluetooth lässt sich dazunehmen
- ✅ Testton kommt im Takt auf der Anlage an – `Abstand 6000.00 ms, Stärke 14153212/14153212`
- ✅ Messen läuft, ohne etwas zu erfinden
- ✅ Gleichlauf und Mikrofon – `Geplant kurz und rund 3600 ms bei 26350`
- ✅ Pause hält auch die Anlage an – `0 Bytes in 3 s`
- ✅ Verlorene Anlage lässt sich abschalten – `['GetPositionInfo', 'GetTransportInfo', 'Stop', 'GetTransportInfo']`
- ✅ Danach steht sie nicht mehr als „ausschalten“ da
- ✅ Anlage bekommt ihre gemerkte Lautstärke zurück – `32 Hinweis Spielt auf Testbox · Lautstärke 32 wie beim letzten Mal`
- ✅ Zurück aufs Handy – `['GetVolume', 'GetPositionInfo', 'Stop', 'GetTransportInfo']`
- ✅ Anlagen insgesamt – `Spielt Serverlied ab 6258 | Geplant auf dem Beat, 8 Schläge 3870 ms bei 40645 | Wechsel Morgenrot (auf dem Beat, 8 Schläge) | Hinweis Testbox ist aus`
- ✅ Titel für die Fehlbedienung da
- ✅ Doppeltipp startet den Titel nur einmal – `1`
- ✅ Doppeltipp öffnet nur ein Menü
- ✅ Doppeltippen ohne Absturz – `Spielt Morgenrot ab 0`
- ✅ Anderes starten blendet weich über statt hart zu schneiden – `Umschalten auf dem Beat, 8 Schläge 3870 ms`
- ✅ Ersetzte Warteschlange kommt mit „Rückgängig“ zurück – `Hinweis Deine Warteschlange wurde ersetzt`
- ✅ Tasten-Gewitter im Spieler – `Spielt Mittagslicht ab 0 | Spielt Mittagslicht ab 0 | Spielt Mittagslicht ab 0 | Spielt Mittagslicht ab 0`
- ✅ Danach spielt ein neuer Titel ganz normal
- ✅ Drehen und Weglegen mit offenem Blatt
- ✅ Tastatur verdeckt den Knopf nicht – `True ('489', '1390', '591', '1437')`
- ✅ Playlist ohne Namen wird nicht angelegt
- ✅ Überlanger Playlist-Name – `Geplant klingt aus 3600 ms bei 46300 | Wechsel Teil eins (klingt aus)`
- ✅ Trennen fragt vorher nach
- ✅ Heimserver nach „Abbrechen“ noch da
- ✅ Ohne Netz bedienen – `Geplant kurz und rund 3600 ms bei 26350 | Spielt Zweitlied ab 0 | Umschalten weich 3000 ms`
- ✅ Gelöschte Datei antippen – `Bibliothek 6 Titel, 5 Alben auf dem Handy`
- ✅ Ohne Zugriff auf die Musik starten
- ✅ Hart beendet und neu gestartet – `Holen fertig`
- ✅ 3000 zufällige Eingaben ohne Absturz (Folge 7)
- ✅ 3000 zufällige Eingaben ohne Absturz (Folge 21)
- ✅ 3000 zufällige Eingaben ohne Absturz (Folge 99)
- ✅ Nie eingefroren

Nur zur Kenntnis (fremde Seite, im Emulator nicht verlässlich):

- ✅ SoundCloud-Player geladen
- ✅ SoundCloud-Player spielt
- ✅ Fenster immer rechtzeitig da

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
![54_widget_regler.png](54_widget_regler.png)
![55_widget_durchsichtig.png](55_widget_durchsichtig.png)
![56_sperrbild.png](56_sperrbild.png)
![57_sperrbild_herz.png](57_sperrbild_herz.png)
![58_pin_abfrage.png](58_pin_abfrage.png)
![59_entsperrt.png](59_entsperrt.png)
![60_sperrbild_pause.png](60_sperrbild_pause.png)
![61_sperr_einst.png](61_sperr_einst.png)
![62_sperr_ansehen.png](62_sperr_ansehen.png)
![63_sperr_schwarz.png](63_sperr_schwarz.png)
![64_sperr_getippt.png](64_sperr_getippt.png)
![65_sperr_lang.png](65_sperr_lang.png)
![66_podcasts_leer.png](66_podcasts_leer.png)
![67_podcast.png](67_podcast.png)
![68_podcasts.png](68_podcasts.png)
![69_podcasts_spielt.png](69_podcasts_spielt.png)
![70_folge_menue.png](70_folge_menue.png)
![71_podcast_marken.png](71_podcast_marken.png)
![72_podcast_zu_ende.png](72_podcast_zu_ende.png)
![73_start_podcast.png](73_start_podcast.png)
![74_sperr_podcast.png](74_sperr_podcast.png)
![75_sperr_laut.png](75_sperr_laut.png)
![76_sperr_laut.png](76_sperr_laut.png)
![77_sperr_laut.png](77_sperr_laut.png)
![78_sperr_danach.png](78_sperr_danach.png)
![79_kapitel.png](79_kapitel.png)
![80_kapitel_blatt.png](80_kapitel_blatt.png)
![81_leiste_podcast.png](81_leiste_podcast.png)
![82_klang.png](82_klang.png)
![83_start_ordnen.png](83_start_ordnen.png)
![84_start_eigen.png](84_start_eigen.png)
![85_laut_tasten.png](85_laut_tasten.png)
![86_laut_rand.png](86_laut_rand.png)
![87_laut_blatt.png](87_laut_blatt.png)
![88_anlage_wege.png](88_anlage_wege.png)
![89_gleichlauf.png](89_gleichlauf.png)
![90_testton.png](90_testton.png)
![91_mikrofon.png](91_mikrofon.png)
![92_messen.png](92_messen.png)
![93_verwaist.png](93_verwaist.png)
![94_ersetzt.png](94_ersetzt.png)
![95_zurueckgeholt.png](95_zurueckgeholt.png)
![96_nach_gewitter.png](96_nach_gewitter.png)
![97_eingabe.png](97_eingabe.png)
![98_langer_name.png](98_langer_name.png)
![99_server_da.png](99_server_da.png)
![100_ohne_netz.png](100_ohne_netz.png)
![101_ohne_erlaubnis.png](101_ohne_erlaubnis.png)
![102_nach_zufall.png](102_nach_zufall.png)
