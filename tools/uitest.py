#!/usr/bin/env python3
"""
Emulator-Test für Mukke (GitHub Actions). Legt Testmusik an, startet einen nachgebauten Musikserver auf dem Rechner,
bedient die App über die echte Oberfläche und liest im Protokoll (Zeilen „ECHO …“) mit.
Bericht: <out>/BERICHT.md + Bildschirmfotos. Aufruf: python3 tools/uitest.py <out-ordner> <apk>
"""
import http.server, json, os, re, subprocess, sys, threading, time, urllib.parse, urllib.request, wave
import numpy as np

PKG = "de.gansklebrig.mukke"
OUT = sys.argv[1]; APK = sys.argv[2]
os.makedirs(OUT + "/_musik", exist_ok=True)
erg = []; fotos = []; R = 44100


def run(c, t=120):
    try: return subprocess.run(c, shell=True, capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: return ""
class EmulatorWeg(Exception): pass
def adb(c, t=60):
    o = run(f"adb shell {c}", t)
    # stirbt der Emulator, soll der Lauf das sagen, statt eine Stunde lang ins Leere zu tippen
    if not o and "device" not in run("adb get-state", 20) and not time.sleep(8) and "device" not in run("adb get-state", 20): raise EmulatorWeg(f"Der Emulator antwortet nicht mehr (bei: {c[:80]})")
    return o
def pruefe(name, ok, info=""):
    erg.append((name, ok, info)); print(("OK     " if ok else "FEHLER ") + name + (" – " + info if info else ""), flush=True); return ok
offen = []
# Teile, die für sich stehen können, laufen auf eigenen Emulatoren (TEIL=2, 3); Teil 1 ist der lange Rundgang
TEILE = {"2": ["genres", "passendes", "hoerbuecher", "kern", "wolke", "abgleich", "teilen", "scleiste", "speicher"], "3": ["bedienung", "rueckblick"]}
NUR = TEILE.get(os.environ.get("TEIL", "1")) or ([x.strip() for x in (re.search(r"\[nur:([\w, ]+)\]", os.environ.get("NACHRICHT", "")) or [0, ""])[1].split(",") if x.strip()] if os.environ.get("ZWEIG") != "main" else [])      # die Klammer zählt: Teil 2 und 3 gelten auch auf main
def merke(name, ok, info=""):
    """Liegt nicht an Mukke allein (fremde Seite im Emulator): steht im Bericht, hält die Ausgabe aber nicht auf."""
    offen.append((name, ok, info)); print(("OK     " if ok else "OFFEN  ") + name + (" – " + info if info else ""), flush=True); return ok
def foto(name):
    p = f"{len(fotos) + 1:02d}_{name}.png"; run(f"adb exec-out screencap -p > '{OUT}/{p}'", 40); fotos.append(p)
def echos(): return [z.split("ECHO ", 1)[1].strip() for z in run("adb logcat -d -s Mukke:I", 60).splitlines() if "ECHO " in z]
def warte(muster, sek, ab=0):
    bis = time.time() + sek
    while time.time() < bis:
        for z in echos()[ab:]:
            if re.search(muster, z): return z
        time.sleep(1)
    return ""
def baum():
    for _ in range(4):
        adb("rm -f /sdcard/ui.xml"); run("adb shell uiautomator dump /sdcard/ui.xml", 40); x = run("adb exec-out cat /sdcard/ui.xml", 30)
        if "responding" in x and (m := re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)): tippe(m); continue
        if x.strip().endswith("</hierarchy>"): return x
        time.sleep(1)
    return ""
def tippe(m, lang=False, doppelt=False):
    a, b, c, d = map(int, m.groups()[-4:]); x, y = (a + c) // 2, (b + d) // 2
    if lang: adb(f"input swipe {x} {y} {x} {y} 900")
    elif doppelt: adb(f"'input tap {x} {y}; input tap {x} {y}'")
    else: adb(f"input tap {x} {y}")
    return x, y
def finde(s, x=None, letzte=False):
    """letzte=True: der Spieler liegt über der Liste, deren Knöpfe stehen im Baum davor."""
    s = re.escape(s).replace('"', "&quot;"); x = x or baum()
    for feld in ("text", "content-desc"):
        alle = re.findall(r"<node [^>]*>", x)
        for z in (reversed(alle) if letzte else alle):
            if re.search(rf'{feld}="{s}"', z) and (m := re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', z)): return m
    return None
def klick(s, pause=1.2, versuche=4, letzte=False, rollen=True, **k):
    for i in range(versuche):
        x = baum(); m = x and finde(s, x, letzte=letzte)
        if m: tippe(m, **k); time.sleep(pause); return True
        if not x: continue          # nichts gelesen: nicht blind wischen, das schließt sonst den Spieler
        if i and rollen: adb("input swipe 540 900 540 1700 250" if i == 2 else "input swipe 540 1700 540 900 250")
        time.sleep(0.8)
    pruefe(f"Knopf „{s}“ gefunden", False); foto("fehlt"); return False
def start():
    """Zur Startseite, ganz nach oben: Der zweite Tipp auf den aktiven Reiter springt an den Anfang."""
    klick("Start", 0.9); m = finde("Start"); m and tippe(m); time.sleep(1.2)
def zurueck(n=1):
    for _ in range(n): adb("input keyevent 4"); time.sleep(0.8)
def lebt(): return adb(f"pidof {PKG}").strip()


def wav(name, x):
    x = np.clip(x, -1, 1); s = np.repeat((x * 32000).astype("<i2")[:, None], 2, 1)
    with wave.open(name, "wb") as w: w.setnchannels(2); w.setsampwidth(2); w.setframerate(R); w.writeframes(s.tobytes())
def beat(bpm, sek, akkord):
    t = np.arange(int(sek * R)) / R; p = (t % (60 / bpm)); x = 0.6 * np.sin(2 * np.pi * 55 * p) * np.exp(-p * 22)
    return x + sum(0.06 * np.sin(2 * np.pi * f * t) for f in akkord)
def musik():
    am = (220, 261.63, 329.63); em = (164.81, 196, 246.94); t = np.arange(50 * R) / R
    stuecke = {
        "01": ("Morgenrot", "Klickgans", "Testalbum", 1, "Techno", beat(124, 45, am)),
        "02": ("Mittagslicht", "Klickgans", "Testalbum 2", 1, "Techno", beat(126, 45, em)),
        "03": ("Abendnebel", "Flächenreh", "Nebelplatte", 1, "Ambient", sum(0.12 * np.sin(2 * np.pi * f * t) for f in am) * np.minimum(1, np.minimum(t / 6, (50 - t) / 9))),
        "04": ("Teil eins", "Flächenreh", "Am Stück", 1, "Ambient", 0.3 * np.sin(2 * np.pi * 220 * np.arange(30 * R) / R)),
        "05": ("Teil zwei", "Flächenreh", "Am Stück", 2, "Ambient", 0.3 * np.sin(2 * np.pi * 220 * np.arange(30 * R, 60 * R) / R)),
    }
    for i, (farbe) in enumerate(("0xB88A3A", "0x7A2E1E", "0x3E5A3C", "0x6B4A7A")): run(f"ffmpeg -loglevel error -y -f lavfi -i 'gradients=s=600x600:c0={farbe}:c1=0xE8D8B0:x0=60:y0=40:x1=560:y1=580:type=radial:d=1' -frames:v 1 {OUT}/_musik/c{i}.jpg")
    for k, (n, kue, alb, nr, g, x) in stuecke.items():
        wav(f"{OUT}/_musik/{k}.wav", x); c = {"Testalbum": 0, "Testalbum 2": 1, "Nebelplatte": 2, "Am Stück": 3}[alb]
        run(f"ffmpeg -loglevel error -y -i {OUT}/_musik/{k}.wav -i {OUT}/_musik/c{c}.jpg -map 0 -map 1 -b:a 192k -id3v2_version 3 -disposition:v attached_pic -metadata title='{n}' -metadata artist='{kue}' -metadata album='{alb}' -metadata track={nr} -metadata genre='{g}' '{OUT}/_musik/{k}.mp3'")
    from mutagen.id3 import ID3, USLT
    for k in ("01", "02", "03", "04", "05"): i = ID3(f"{OUT}/_musik/{k}.mp3"); i.add(USLT(encoding=1, lang="deu", desc="", text="Erste Zeile\nZweite Zeile äöü")); i.save(v2_version=3)
    open(OUT + "/_musik/kaputt.mp3", "wb").write(os.urandom(60000))
    adb("mkdir -p /sdcard/Music/Test")
    for k in stuecke: run(f"adb push {OUT}/_musik/{k}.mp3 /sdcard/Music/Test/{k}.mp3")
    adb("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(6)


class Server(http.server.BaseHTTPRequestHandler):
    """Kleiner nachgebauter Subsonic-Server mit einem Album und einer Playlist."""
    log = []; stau = False
    def log_message(self, *a): pass
    def do_GET(self):
        u = urllib.parse.urlparse(self.path); q = {k: v[0] for k, v in urllib.parse.parse_qs(u.query).items()}; w = u.path.rsplit("/", 1)[-1]; Server.log.append(w)
        def song(i): return {"id": f"s{i}", "title": ["Serverlied", "Zweitlied"][i - 1], "artist": "Netzdachs", "album": "Aus dem Netz", "albumId": "a1", "track": i, "duration": 45, "suffix": "mp3", "coverArt": "a1", "genre": "Downtempo", "created": "2026-12-01T10:00:00Z"}
        if w == "feed.xml":
            kap = '<psc:chapters version="1.2"><psc:chapter start="00:00:00.000" title="Begrüßung"/><psc:chapter start="00:00:08" title="Werbung"/><psc:chapter start="00:00:40" title="Das Thema"/><psc:chapter start="00:02:00" title="Verabschiedung"/></psc:chapters>'
            def item(n, name, tage): return f'<item><title>{name}</title>{kap if n == 1 else ""}<guid>gf{n}</guid><pubDate>{time.strftime("%a, %d %b %Y %H:%M:%S GMT", time.gmtime(time.time() - tage * 86400))}</pubDate><itunes:duration>3:00</itunes:duration><description>&lt;p&gt;Worum es geht: Gans {n}&lt;/p&gt;</description><enclosure url="http://10.0.2.2:4533/weiter/{n}.mp3" type="audio/mpeg" length="1"/></item>'
            return self.aus(f'<?xml version="1.0" encoding="UTF-8"?><rss xmlns:psc="http://podlove.org/simple-chapters" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" version="2.0"><channel><title>Gänsefunk</title><itunes:author>Gans und Ente</itunes:author><description>Alles rund um Gänse.</description><itunes:image href="http://10.0.2.2:4533/rest/getCoverArt"/>{item(3, "Folge drei", 1)}{item(2, "Folge zwei", 3)}{item(1, "Folge eins", 60)}</channel></rss>'.encode(), "text/xml")
        if w == "kern.xml": return self.aus('<?xml version="1.0"?><rss version="2.0"><channel><title>Kernfunk</title><item><title>Lange Leitung</title><guid>k1</guid><enclosure url="http://10.0.2.2:4533/stau/1.mp3" type="audio/mpeg" length="1"/></item></channel></rss>'.encode(), "text/xml")
        if u.path.startswith("/stau/"):          # liefert nur den Anfang, solange Server.stau an ist
            b = open(OUT + "/_musik/stau.mp3", "rb").read(); m = re.match(r"bytes=(\d+)-(\d*)", self.headers.get("Range", "")); ab = int(m.group(1)) if m else 0
            if Server.stau and ab >= 393216: self.send_response(503); self.send_header("Content-Length", "0"); self.end_headers(); return
            self.send_response(206 if m else 200); self.send_header("Content-Type", "audio/mpeg"); self.send_header("Content-Length", str(len(b) - ab)); self.end_headers()
            try: self.wfile.write(b[ab:393216] if Server.stau else b[ab:])
            except OSError: pass
            self.close_connection = True; return
        if u.path.startswith("/weiter/"): self.send_response(302); self.send_header("Location", "/ton/" + w); self.send_header("Content-Length", "0"); self.end_headers(); return
        if u.path.startswith("/ton/"): return self.aus(open(OUT + "/_musik/pod.mp3", "rb").read(), "audio/mpeg")
        r = {"ping": {}, "getAlbumList2": {"albumList2": {"album": [{"id": "a1", "name": "Aus dem Netz", "artist": "Netzdachs", "coverArt": "a1", "created": "2026-12-01T10:00:00Z", "genre": "Downtempo"}]}}, "search3": {"searchResult3": {"song": [song(1), song(2)]}},
             "getPlaylists": {"playlists": {"playlist": [{"id": "p1", "name": "Serverliste"}]}}, "getPlaylist": {"playlist": {"entry": [song(2)]}}}.get(w)
        if r is not None: b = json.dumps({"subsonic-response": {"status": "ok", "version": "1.16.1", **r}}).encode(); return self.aus(b, "application/json")
        if w == "getCoverArt": return self.aus(open(OUT + "/_musik/c3.jpg", "rb").read(), "image/jpeg")
        if w in ("stream", "download"): return self.aus(open(OUT + ("/_musik/01.mp3" if q.get("id") == "s1" else "/_musik/02.mp3"), "rb").read(), "audio/mpeg")
        self.aus(b'{"subsonic-response": {"status": "failed", "error": {"code": 70, "message": "gibt es nicht"}}}', "application/json")
    def aus(self, b, art):
        m = re.match(r"bytes=(\d+)-", self.headers.get("Range", "")); ab = int(m.group(1)) if m else 0
        self.send_response(206 if m else 200); self.send_header("Content-Type", art); self.send_header("Content-Length", str(len(b) - ab))
        if m: self.send_header("Content-Range", f"bytes {ab}-{len(b) - 1}/{len(b)}")
        self.end_headers()
        try: self.wfile.write(b[ab:])
        except OSError: pass


def heil(was, n):
    """App lebt, nichts ist abgestürzt, und sie lässt sich danach noch bedienen."""
    abst = run("adb logcat -d -b crash", 60); return pruefe(was, bool(lebt()) and PKG not in abst, abst[-900:] if PKG in abst else " | ".join(echos()[n:][-4:]))
def frisch():
    adb(f"am force-stop {PKG}"); time.sleep(1); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(3.5)
def mitte(m): a, b, c, d = map(int, m.groups()[-4:]); return (a + c) // 2, (b + d) // 2
def fehlbedienung():
    """Versehentliches Drücken und falsche Bedienung."""
    adb("logcat -b crash -c"); frisch(); klick("Musik"); klick("Titel"); time.sleep(1.5)
    # Doppeltipp auf Titel, Menü und Album
    n = len(echos()); m = finde("Morgenrot von Klickgans")
    if pruefe("Titel für die Fehlbedienung da", bool(m)): x, y = mitte(m); adb(f"'input tap {x} {y}; input tap {x} {y}'"); time.sleep(3); g = sum("Spielt Morgenrot" in e for e in echos()[n:]); pruefe("Doppeltipp startet den Titel nur einmal", g == 1, str(g))
    klick("Mehr"); zurueck(); m = finde("Mehr"); x, y = mitte(m); adb(f"'input tap {x} {y}; input tap {x} {y}'"); time.sleep(2.5); zurueck(); time.sleep(1); x = baum(); pruefe("Doppeltipp öffnet nur ein Menü", bool(finde("Sortieren", x))) or ("Album öffnen" in x and zurueck()); heil("Doppeltippen ohne Absturz", n)
    # Warteschlange von Hand gebaut, dann versehentlich anderen Titel gestartet
    for s in ("Abendnebel von Flächenreh", "Teil eins von Flächenreh"):
        m = finde(s); x, y = mitte(m); adb(f"input swipe 150 {y} 850 {y} 220"); time.sleep(1.2)
    n = len(echos()); klick("Mittagslicht von Klickgans", 0.8); w = warte("Deine Warteschlange wurde ersetzt", 6, n); foto("ersetzt"); r = finde("Rückgängig"); r and tippe(r); time.sleep(2.5); g = [z for z in echos()[n:] if z.startswith("Umschalten ")]; pruefe("Anderes starten blendet weich über statt hart zu schneiden", bool(g), " | ".join(g))
    klick("Laufender Titel"); time.sleep(1); klick("Schlange"); time.sleep(1.5); x = baum(); foto("zurueckgeholt"); pruefe("Ersetzte Warteschlange kommt mit „Rückgängig“ zurück", bool(w) and all(finde(s, x) for s in ("Morgenrot von Klickgans", "Abendnebel von Flächenreh", "Teil eins von Flächenreh")), w); zurueck()
    # Tasten-Gewitter im Spieler
    klick("Laufender Titel"); time.sleep(1); n = len(echos())
    for t, k in (("Pause", 9), ("Nächster Titel", 14), ("Voriger Titel", 14), ("15 Sekunden vor", 12), ("15 Sekunden zurück", 12)):
        m = finde(t, letzte=True) or finde("Abspielen", letzte=True)
        if m: x, y = mitte(m); adb("'" + "; ".join([f"input tap {x} {y}"] * k) + "'"); time.sleep(0.5)
    time.sleep(3); foto("nach_gewitter"); heil("Tasten-Gewitter im Spieler", n)
    for _ in range(6): adb("input keyevent 85"); adb("input keyevent 87")
    n = len(echos()); zurueck(3); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(2); klick("Musik"); klick("Titel"); klick("Abendnebel von Flächenreh"); pruefe("Danach spielt ein neuer Titel ganz normal", bool(warte("Spielt Abendnebel", 10, n)))
    # Drehen mit offenem Blatt und offenem Spieler, zwischendrin Home
    n = len(echos()); klick("Laufender Titel"); klick("Schlafen"); adb("settings put system accelerometer_rotation 0")
    for d in (1, 0, 3, 0): adb(f"settings put system user_rotation {d}"); time.sleep(1.2)
    adb("input keyevent 3"); time.sleep(1); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(1.5); heil("Drehen und Weglegen mit offenem Blatt", n); zurueck(2)
    # leere und unsinnige Eingaben
    adb(f"am start -n {PKG}/.MainActivity"); time.sleep(1); klick("Listen"); n = len(echos()); klick("Neue Playlist"); adb("settings put secure show_ime_with_hard_keyboard 1"); klick("Neue leere Playlist"); time.sleep(2.5); foto("eingabe"); m = finde("Fertig"); da = "mInputShown=true" in adb("dumpsys input_method"); pruefe("Tastatur verdeckt den Knopf nicht", bool(m) and int(m.groups()[-1]) < 1560, f"{da} {m and m.groups()}"); adb("settings put secure show_ime_with_hard_keyboard 0"); adb("input keyevent 66"); time.sleep(1); pruefe("Playlist ohne Namen wird nicht angelegt", bool(finde("Fertig"))); adb("input text " + "a%sB" * 90); time.sleep(1); klick("Fertig"); time.sleep(1); foto("langer_name"); heil("Überlanger Playlist-Name", n)
    start(); klick("Einstellungen"); klick("Musikquellen"); klick("Heimserver"); foto("server_da"); klick("Verbindung entfernen"); time.sleep(1); pruefe("Trennen fragt vorher nach", bool(finde("Heimserver trennen?"))); klick("Abbrechen"); zurueck(); time.sleep(1); pruefe("Heimserver nach „Abbrechen“ noch da", bool(finde("Heimserver")))
    # kein Netz: Server-Titel antippen
    adb("cmd connectivity airplane-mode enable"); time.sleep(3); n = len(echos()); klick("Suche"); time.sleep(1); adb("input text lied"); time.sleep(2); m = finde("Zweitlied von Netzdachs"); m and tippe(m); time.sleep(5); foto("ohne_netz"); heil("Ohne Netz bedienen", n); adb("cmd connectivity airplane-mode disable"); time.sleep(4)
    # Datei verschwindet, während die App sie noch kennt
    zurueck(2); adb("rm /sdcard/Music/Test/03.mp3"); n = len(echos()); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(1); klick("Musik"); klick("Titel"); time.sleep(1); m = finde("Abendnebel von Flächenreh"); m and tippe(m); time.sleep(4); heil("Gelöschte Datei antippen", n)
    # Erlaubnis entzogen, dann wieder da
    adb(f"pm revoke {PKG} android.permission.READ_MEDIA_AUDIO"); time.sleep(1); n = len(echos()); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(4); foto("ohne_erlaubnis"); heil("Ohne Zugriff auf die Musik starten", n); adb(f"pm grant {PKG} android.permission.READ_MEDIA_AUDIO"); frisch(); heil("Hart beendet und neu gestartet", n)

def sperrbild():
    """Große Tasten auf dem Sperrbildschirm, normal und mit schwarz anbleibendem Bildschirm."""
    vorn = lambda: "SperrActivity" in adb("dumpsys activity activities | grep -E 'ResumedActivity|mResumed'")
    wach = lambda: "mWakefulness=Awake" in adb("dumpsys power")
    zu = lambda: "deviceLocked=1" in adb("dumpsys trust")
    def auf():
        adb("input keyevent 224"); time.sleep(1.5); adb("wm dismiss-keyguard"); time.sleep(2)
        if zu(): adb("input text 1234"); adb("input keyevent 66"); time.sleep(2.5)
    print("SPERRE " + adb("locksettings set-disabled false").strip() + " " + adb("locksettings set-pin 1234").strip(), flush=True)
    frisch(); klick("Musik"); klick("Titel"); klick("Morgenrot von Klickgans"); time.sleep(2); n = len(echos())
    adb("input keyevent 223"); time.sleep(4); pruefe("Emulator ist wirklich gesperrt", zu(), adb("dumpsys trust | grep -i devicelocked")[:120]); pruefe("Ohne „Einmal tippen“ bleibt der Bildschirm aus", not wach()); adb("input keyevent 224"); time.sleep(4); foto("sperrbild")
    if pruefe("Große Tasten erscheinen beim Aufwecken", bool(vorn()), " | ".join(echos()[n:][-3:])):
        x = baum(); ma = {s: finde(s, x) for s in ("Pause", "Voriger Titel", "Nächster Titel", "Favorit")}; an = {s: round((int(m.groups()[-2]) - int(m.groups()[-4])) * (int(m.groups()[-1]) - int(m.groups()[-3])) / (1080 * 2400) * 100, 1) if m else 0 for s, m in ma.items()}
        pruefe("Jede der vier Tasten ist mindestens 16 % des Bildschirms groß", min(an.values()) >= 16, str(an))
        # nie rollen: Wischen nach oben entsperrt
        klick("Pause", 1.5, rollen=False); pruefe("Pause auf dem Sperrbildschirm", bool(finde("Abspielen"))); klick("Abspielen", 1.5, rollen=False); n = len(echos()); klick("Nächster Titel", 2, rollen=False); pruefe("Titel weiter auf dem Sperrbildschirm", bool(warte("Spielt ", 6, n)))
        klick("Favorit", 1.2, rollen=False); pruefe("Herz auf dem Sperrbildschirm", bool(finde("Kein Favorit mehr"))); foto("sperrbild_herz"); klick("Kein Favorit mehr", 1, rollen=False); pruefe("Das Handy bleibt dabei gesperrt", zu())
        n = len(echos()); adb("input motionevent DOWN 300 900"); [adb(f"input motionevent MOVE {x} {y}") for x, y in ((450, 960), (600, 1020), (720, 1080), (600, 1150), (450, 1220), (310, 1290))]; adb("input motionevent UP 300 1300"); pruefe("> zeichnen springt zum nächsten Titel", bool(warte("Spielt ", 6, n)))
        adb("input swipe 540 2000 540 700 250"); time.sleep(3); foto("pin_abfrage"); pruefe("Nach oben wischen fragt nach der PIN, statt einfach zu öffnen", zu()); adb("input text 1234"); adb("input keyevent 66"); time.sleep(3); foto("entsperrt"); pruefe("Nach der PIN ist die Fläche weg", not vorn() and not zu())
    # Musik auf Pause, Mukke offen, dann sperren: Die Tasten müssen trotzdem da sein
    auf(); frisch(); klick("Laufender Titel"); (finde("Pause", letzte=True) and klick("Pause", letzte=True)); time.sleep(1.5); adb("input keyevent 223"); time.sleep(5); adb("input keyevent 224"); t0 = time.time(); da = False
    while not da and time.time() - t0 < 9: time.sleep(0.7); da = vorn()
    t0 = time.time() - t0; time.sleep(1); foto("sperrbild_pause"); pruefe("Große Tasten auch bei angehaltener Musik", bool(da) and bool(finde("Abspielen")) and zu(), f"nach {t0:.1f} s"); n = len(echos()); klick("Abspielen", 2); pruefe("Von dort lässt sich die Musik starten", bool(finde("Pause")))
    auf(); frisch(); start(); klick("Einstellungen"); klick("Sperrbildschirm"); foto("sperr_einst"); klick("Ansehen", 2); foto("sperr_ansehen"); pruefe("„Ansehen“ zeigt die Tasten ohne Sperren", bool(vorn()) and bool(finde("Favorit"))); zurueck(); m = teil("Einmal tippen genügt"); m and tippe(m); time.sleep(1); klick("Laufender Titel"); (finde("Abspielen", letzte=True) and klick("Abspielen", letzte=True)); time.sleep(2)
    adb("input keyevent 223"); time.sleep(8); foto("sperr_schwarz"); da = vorn() and wach(); pruefe("„Einmal tippen“: schwarze Fläche liegt bereit", da, adb("dumpsys power | grep mWakefulness=")[:60])
    if da: x = baum(); pruefe("Schwarz zeigt keine Tasten und keinen Hinweis", not finde("Pause", x) and "full screen" not in x); adb("input tap 540 1200"); time.sleep(1.5); foto("sperr_getippt"); pruefe("Ein Tipp zeigt die Tasten, ohne etwas auszulösen", bool(finde("Pause"))); adb("input keyevent 223"); time.sleep(6); pruefe("Einschalttaste schaltet ganz aus", not wach())
    auf(); pruefe("Nach dem Entsperren ist die Fläche weg", not vorn()); n = len(echos())
    frisch(); start(); klick("Einstellungen"); klick("Sperrbildschirm"); m = teil("Einmal tippen genügt"); m and tippe(m); zurueck(); heil("Sperrbildschirm insgesamt", n); print("SPERRE WEG " + adb("locksettings clear --old 1234").strip() + adb("locksettings set-disabled true").strip(), flush=True)
def langes_set():
    """Ab zehn Minuten bekommt der Sperrbildschirm Tasten für 20 Sekunden vor und zurück."""
    p = f"{OUT}/_musik/lang.mp3"; run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency=330:duration=660' -b:a 64k -metadata title='Langes Set' -metadata artist='Gans' -metadata album='Lang' '{p}'"); run(f"adb push {p} /sdcard/Music/Test/lang.mp3"); adb("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(5)
    frisch(); klick("Suchen"); time.sleep(1); adb("input text langes"); time.sleep(2); n = len(echos()); klick("Langes Set von Gans"); pruefe("Langes Set spielt", bool(warte("Spielt Langes Set", 10, n))); zurueck(2); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(2)
    start(); klick("Einstellungen"); klick("Sperrbildschirm"); klick("Ansehen", 2); foto("sperr_lang"); klick("20 Sekunden vor", 1.5, rollen=False); klick("20 Sekunden vor", 1.5, rollen=False); klick("20 Sekunden zurück", 1.5, rollen=False)
    ab = [int(m.group(1)) for z in echos()[n:] if (m := re.search(r"Spielt Langes Set ab (\d+)", z))]; pruefe("20 Sekunden vor und zurück auf dem Sperrbildschirm", len(ab) >= 4 and 19000 < ab[2] - ab[1] < 32000 and -20500 < ab[3] - ab[2] < -8000, str(ab)); heil("Langes Set", n)
    adb("rm /sdcard/Music/Test/lang.mp3"); adb("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(3); frisch()
def podcasts():
    """Podcast über seine Adresse öffnen, abonnieren, hören, weiterhören, offline – und der Sperrbildschirm dazu."""
    run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency=300:duration=180' -b:a 64k '{OUT}/_musik/pod.mp3'")
    frisch(); start(); klick("Podcasts"); foto("podcasts_leer"); klick("Podcast suchen"); time.sleep(1); adb("input text http://10.0.2.2:4533/feed.xml"); n = len(echos()); adb("input keyevent 66"); w = warte("Verzeichnis Gänsefunk", 15, n); time.sleep(1.5); foto("podcast"); pruefe("Podcast über die Adresse gefunden", w.endswith(" 3"), w)
    klick("Abonnieren"); pruefe("Podcast abonniert", bool(warte("Podcast Gänsefunk 3 Folgen", 8, n))); zurueck(); pruefe("Zurück führt zur Suche, nicht zu einer zweiten Podcast-Seite", not finde("Abonniert")); zurueck(); time.sleep(1); foto("podcasts"); x = baum(); pruefe("Neue Folgen stehen in der Übersicht, alte nicht", bool(finde("Folge drei", x)) and bool(finde("Folge zwei", x)) and not finde("Folge eins", x))
    klick("Folge zwei"); pruefe("Folge spielt", bool(warte("Spielt Folge zwei ab 0", 15, n))); time.sleep(28); foto("podcasts_spielt"); n = len(echos()); klick("Folge drei"); warte("Spielt Folge drei", 15, n); time.sleep(3); klick("Folge zwei"); w = warte("Spielt Folge zwei ab", 15, n); pruefe("Folge geht dort weiter, wo sie war", bool(w) and int(w.split()[-1]) > 10000, w)
    pruefe("Neue Folgen kommen von allein aufs Handy", bool(warte("Von allein laden .*Folge drei", 5)) and bool(warte("Geladen Gänsefunk", 40)), " | ".join(z for z in echos() if "allein" in z)); klick("Folge drei", lang=True); klick("Vom Handy löschen"); time.sleep(1); klick("Folge drei", lang=True); time.sleep(1); foto("folge_menue"); n = len(echos()); klick("Offline verfügbar machen"); pruefe("Folge heruntergeladen", bool(warte("Geladen Gänsefunk", 25, n))); pruefe("Folgen liegen nicht bei der Musik", "nsefunk" not in adb("'ls -R /sdcard/Music'"))
    klick("Folge drei", lang=True); klick("Als gehört markieren"); time.sleep(1); pruefe("Gehörtes verschwindet aus den neuen Folgen", not finde("Folge drei"))
    # von allein zu Ende hören: Folge zwei kurz vor den Schluss setzen und auslaufen lassen
    klick("Gänsefunk"); time.sleep(1); foto("podcast_marken"); x = baum(); pruefe("Gehörte Folge trägt eine klare Markierung", bool(finde("Folge drei, gehört", x)) and bool(finde("Gehört", x))); klick("Pause", 1); klick("Laufender Titel"); time.sleep(1.5); m = finde("Stelle im Titel", letzte=True)      # angehalten: Bewegtes lässt sich nicht verlässlich auslesen
    if pruefe("Balken im Spieler da", bool(m)): a1, b1, c1, d1 = map(int, m.groups()); adb(f"input tap {a1 + (c1 - a1) * 92 // 100} {(b1 + d1) // 2}"); time.sleep(1); klick("Abspielen", 22, letzte=True, rollen=False)
    zurueck(); time.sleep(1); foto("podcast_zu_ende"); pruefe("Durchgehörte Folge wird von allein als gehört markiert", bool(finde("Folge zwei, gehört"))); n = len(echos()); klick("Folge zwei, gehört"); pruefe("Gehörte Folge beginnt wieder von vorn", bool(warte("Spielt Folge zwei ab 0", 12, n))); time.sleep(2); zurueck(2); klick("Musik"); klick("Titel"); time.sleep(1); x = baum(); pruefe("Folgen tauchen nicht zwischen der Musik auf", "nsefunk" not in x.split("Laufender Titel")[0] or x.count("nsefunk") <= 2, str(x.count("nsefunk"))); start(); foto("start_podcast")
    # Sperrbildschirm: Spulen groß, was kommt, Cover, Lautstärke am Rand
    klick("Einstellungen"); klick("Sperrbildschirm"); n = len(echos()); klick("Ansehen", 3); foto("sperr_podcast"); x = baum(); m = finde("20 Sekunden vor", x); an = (int(m.groups()[-2]) - int(m.groups()[-4])) * (int(m.groups()[-1]) - int(m.groups()[-3])) / (1080 * 24) if m else 0
    pruefe("Bei Podcasts ist Spulen groß", an >= 14 and bool(finde("Nächster Titel", x)), f"{an:.1f} %"); pruefe("Cover liegt hinter den Tasten", bool(warte("Sperrbild Cover", 3, n)))
    klick("20 Sekunden vor", 2, rollen=False); pruefe("Großes Spulen wirkt", bool(warte("Spielt Folge zwei ab [1-9]", 5, n)))
    # Hintergrund-Auftrag von Android: läuft durch und lässt Gehörtes verschwinden
    adb("svc wifi enable"); n9 = len(echos()); adb(f"cmd jobscheduler run -f {PKG} 5"); pruefe("Hintergrund-Auftrag für Podcasts läuft", bool(warte("Holen fertig", 60, n9)), " | ".join(echos()[n9:][-3:]))
    lautstaerke(); zurueck(); n = len(echos()); klick("Musik"); klick("Titel"); klick("Morgenrot von Klickgans"); time.sleep(2); start(); klick("Einstellungen"); klick("Sperrbildschirm"); klick("Ansehen", 3); foto("sperr_danach"); pruefe("Der nächste Titel steht unter dem Balken", 'content-desc="Danach: ' in baum()); zurueck(); heil("Podcasts insgesamt", n)
def gold():
    """Die goldene Play-Taste im Bild. Die Leiste lässt sich nicht als Baum lesen, weil ihre Uhr jede Sekunde weiterläuft."""
    from PIL import Image
    run("adb exec-out screencap -p > /tmp/gold.png"); b = np.asarray(Image.open("/tmp/gold.png").convert("RGB")).astype(int); g = np.abs(b - [201, 169, 97]).max(axis=2) < 12
    y = np.where(g.sum(axis=1) > 120)[0]; y = max(np.split(y, np.where(np.diff(y) > 1)[0] + 1), key=len) if len(y) else y
    if len(y) < 60: return None
    x = np.where(g[y[0]:y[-1] + 1].sum(axis=0) > len(y) * 0.4)[0]; return (int(x[0]), int(y[0]), int(x[-1]), int(y[-1])) if len(x) else None
def neues():
    """Kapitel mit Werbung, Klangregler je Ausgang, eigene Startseite."""
    frisch(); start(); klick("Podcasts"); klick("Gänsefunk"); time.sleep(1); n = len(echos()); klick("Folge eins"); pruefe("Kapitel gefunden", bool(warte("Kapitel Folge eins: 4", 15, n)))
    pruefe("Werbung wird übersprungen", bool(warte("Hinweis Werbung übersprungen", 25, n)) and bool(warte("Spielt Folge eins ab 40000", 8, n)), " | ".join(echos()[n:][-4:])); klick("Laufender Titel"); time.sleep(1.5); foto("kapitel"); x = baum(); pruefe("Laufendes Kapitel steht im Spieler", bool(finde("Kapitel: Das Thema", x)) or bool(finde("Das Thema", x)))
    klick("Das Thema", letzte=True); time.sleep(1); foto("kapitel_blatt"); n = len(echos()); klick("Verabschiedung", letzte=True); pruefe("Tippen springt ins Kapitel", bool(warte("Spielt Folge eins ab 120000", 8, n)))
    time.sleep(1); adb("input keyevent 127"); time.sleep(1)      # angehalten lesen: sonst ist die Folge zu Ende, bevor der Bildschirm gelesen ist
    klick("Verabschiedung", letzte=True); time.sleep(1); n = len(echos()); klick("Werbung", letzte=True); adb("input keyevent 126"); time.sleep(7); e = echos()[n:]; pruefe("Von Hand angetippte Werbung bleibt", any("Spielt Folge eins ab 8000" in z for z in e) and not any("übersprungen" in z for z in e), " | ".join(e[-4:]))
    adb("cmd statusbar expand-notifications"); time.sleep(2); foto("leiste_podcast"); n = len(echos()); g = gold(); v = 0
    while g and v < 2:          # im langsamen Emulator geht ein einzelner Tipp auf die Leiste manchmal verloren
        v += 1; adb(f"input tap {g[2] + (g[2] - g[0]) // 3} {(g[1] + g[3]) // 2}")
        if warte("Spielt Folge eins ab", 8, n): break
        g = gold()
    pruefe("Spulen in der Leiste wirkt", bool(warte("Spielt Folge eins ab", 1, n)), f"Versuch {v}"); adb("cmd statusbar collapse"); time.sleep(1.5)
    klick("Equalizer", letzte=True); time.sleep(1); foto("klang"); n = len(echos()); m = teil("Bass, ")
    if pruefe("Klangregler da", bool(m)): a, b, c, d = map(int, m.groups()); y = (b + d) // 2; adb(f"input swipe {(a + c) // 2} {y} {a + (c - a) * 3 // 4} {y} 500"); w = warte("Klang ", 5, n); pruefe("Klang wird für diesen Ausgang gemerkt", w.startswith("Klang handy:Lautsprecher ") and int(w.split()[2]) >= 4, w)
    zurueck(); frisch(); klick("Laufender Titel"); klick("Equalizer", letzte=True); time.sleep(1); m = re.search(r"Bass, (-?\d+)", baum()); pruefe("Klang ist nach dem Neustart noch da", bool(m) and int(m.group(1)) >= 4, m and m.group(0)); zurueck(2)
    start(); klick("Einstellungen"); klick("Bedienung"); klick("Startseite ordnen"); klick("Für jetzt nach unten"); klick("Zuletzt gehört, sichtbar"); time.sleep(0.5); foto("start_ordnen"); pruefe("Reihe ausgeblendet", bool(finde("Zuletzt gehört, ausgeblendet"))); zurueck(2); start(); time.sleep(1); foto("start_eigen"); x = baum(); p, q = finde("Playlists", x), finde("Für jetzt", x)
    pruefe("Startseite folgt der eigenen Ordnung", bool(p) and (not q or int(q.groups()[-3]) > int(p.groups()[-3])) and not finde("Zuletzt gehört", x)); klick("Einstellungen"); klick("Bedienung"); klick("Startseite ordnen"); klick("Wieder wie am Anfang"); pruefe("Zurück zur üblichen Ordnung", bool(finde("Zuletzt gehört, sichtbar"))); zurueck(2); start(); heil("Neues insgesamt", n)
def genres():
    """Genre-Knöpfe: ruhiger Mix, Favorit durch Halten, von Hand zuordnen."""
    frisch(); start(); [adb("input swipe 540 1700 540 1100 250") or time.sleep(0.8) for _ in range(6) if not finde("Sleep")]; time.sleep(1); foto("genres"); n = len(echos()); klick("Sleep")
    if warte("Hinweis Zum Einschlafen", 4, n): pruefe("Sleep hört erst an, statt Ungeprüftes zu spielen", bool(warte("Analyse Abendnebel", 120, 0))); n = len(echos()); klick("Sleep")
    (finde("Jetzt abspielen") and klick("Jetzt abspielen")); w = warte("Spielt ", 12, n); pruefe("Sleep spielt etwas Ruhiges", "Abendnebel" in w or "Teil" in w, w)
    pruefe("Schlaf-Mix läuft gebremst", bool(warte("Nacht true", 3, n))); klick("Laufender Titel"); time.sleep(1.5); klick("Mehr", letzte=True); time.sleep(0.8); n = len(echos()); klick("30 ähnliche Lieder spielen"); w = warte("Ähnlich zu ", 15, n); pruefe("Sucht ähnliche Lieder", bool(w), w); frisch()
    klick("Musik"); klick("Alben"); time.sleep(1); n = len(echos()); klick("Testalbum von Klickgans"); time.sleep(1); klick("Abspielen"); w = warte("Nacht false", 8, n); pruefe("Etwas anderes hebt die Bremse auf", bool(w)); frisch(); start(); [adb("input swipe 540 1700 540 1100 250") or time.sleep(0.8) for _ in range(6) if not finde("Tekk")]
    klick("Tekk"); pruefe("Leeres Genre sagt, was zu tun ist", bool(warte("Hinweis Zu „Tekk“ kennt Mukke", 5, n))); m = finde("Nach Genre mischen"); a = int(m.groups()[-3]) if m else 0; klick("Darkpsy", lang=True); time.sleep(1); foto("genre_favorit"); x = baum(); m = finde("Nach Genre mischen", x); b = int(m.groups()[-3]) if m else -999
    pruefe("Gedrückt halten macht zum Favoriten", bool(finde("Darkpsy, Favorit", x))); pruefe("Dabei springt die Seite nicht", abs(a - b) < 8, f"{a} → {b}"); klick("Alle"); time.sleep(1.5) if not finde("Playlists", x) else None; foto("genre_seite"); frisch()
    klick("Musik"); klick("Alben"); klick("Testalbum von Klickgans", lang=True); klick("Genre festlegen"); time.sleep(1.5); foto("genre_festlegen"); klick("Tekk, aus"); time.sleep(0.5); pruefe("Von Hand zugeordnet", bool(finde("Tekk, an"))); zurueck(); start(); time.sleep(1.5); [adb("input swipe 540 1700 540 1100 250") or time.sleep(0.8) for _ in range(6) if not finde("Darkpsy, Favorit")]
    m1 = finde("Darkpsy, Favorit"); m2 = finde("Flow"); pruefe("Favorit steht nach dem Neustart vorn", bool(m1) and bool(m2) and int(m1.groups()[0]) < int(m2.groups()[0])); n = len(echos()); klick("Tekk"); (finde("Jetzt abspielen") and klick("Jetzt abspielen")); w = warte("Spielt Morgenrot", 12, n); pruefe("Von Hand zugeordnetes Album spielt", bool(w), w); w = warte("Gewürfelt Tekk", 5, n); pruefe("Tekk ist gewürfelt", bool(w), w); w = warte("Analyse .* farbe=16", 60, 0); pruefe("Klangfarbe auf dem Handy gemessen", bool(w), w); heil("Genres insgesamt", n)
def widget():
    start(); klick("Einstellungen"); klick("Bedienung"); klick("Widget auf den Startbildschirm legen"); time.sleep(1); foto("widgetwahl"); klick("Groß"); time.sleep(2.5); foto("widget_dialog"); (finde("Add to home screen") and klick("Add to home screen")) or (finde("Add automatically") and klick("Add automatically")); time.sleep(2); adb("input keyevent 3"); time.sleep(3); foto("widget")
    x = baum(); m = finde("Pause", x) or finde("Abspielen", x)
    if pruefe("Widget liegt auf dem Startbildschirm", bool(m)):
        vor = "Pause" if finde("Pause", x) else "Abspielen"; tippe(m); time.sleep(3); pruefe("Widget-Taste wirkt", bool(finde("Abspielen" if vor == "Pause" else "Pause"))); foto("widget_nach_tipp")
        # App ganz weg: das Widget muss sie wieder wecken
        adb(f"am kill {PKG}"); adb(f"am stopservice {PKG}/.Dienst"); time.sleep(1); n5 = len(echos()); x = baum(); m = finde("Nächster Titel", x) or finde("Weiter", x); m and tippe(m); time.sleep(4); pruefe("Widget nach App-Ende", bool(lebt()), " | ".join(echos()[n5:]))
    # Durchsichtigkeit: Regler ganz nach rechts macht die Fläche unsichtbar
    adb(f"am start -n {PKG}/.MainActivity"); time.sleep(3); start(); klick("Einstellungen"); klick("Bedienung"); klick("Durchsichtigkeit der Widgets"); time.sleep(1); foto("widget_regler")
    for was, wo in (("Fläche, ", 0.7), ("Rahmen, ", 0.02)):
        m = teil(was)
        if pruefe(f"Regler {was[:-2]}", bool(m)): a, b, c, d = map(int, m.groups()); y = (b + d) // 2; adb(f"input swipe {(a + c) // 2} {y} {int(a + (c - a) * wo)} {y} 400"); time.sleep(0.6)
    adb("input keyevent 3"); time.sleep(2.5); foto("widget_durchsichtig"); pruefe("Widget noch bedienbar", bool(finde("Pause") or finde("Abspielen")))
def viele(n=150):
    """Viele winzige Titel, damit Listen und Raster wirklich lang sind."""
    from mutagen.id3 import ID3, TIT2, TPE1, TALB, TRCK, TCON
    o = f"{OUT}/_musik/viele"; os.makedirs(o, exist_ok=True); run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency=330:duration=25' -b:a 32k {o}/000.mp3"); roh = open(f"{o}/000.mp3", "rb").read(); os.remove(f"{o}/000.mp3")
    for i in range(1, n + 1):
        f = f"{o}/v{i:03d}.mp3"; open(f, "wb").write(roh); t = ID3()
        for x in (TIT2(encoding=3, text=f"{chr(65 + (i * 7) % 26)}-Stück {i:03d}"), TPE1(encoding=3, text=f"{chr(65 + i % 25)}-Band {i % 50:02d}"), TALB(encoding=3, text=f"Platte {i // 3:02d}"), TRCK(encoding=3, text=str(i % 3 + 1)), TCON(encoding=3, text="Kurzware")): t.add(x)
        t.save(f, v2_version=3)
    k = len(echos()); run(f"adb push {o} /sdcard/Music/Test/", 200); adb("content call --method scan_volume --uri content://media --arg external_primary", 120); time.sleep(8); frisch(); return warte(rf"Bibliothek 1[5-9]\d Titel", 30, k)
def knoten(x):
    """Alle Knoten mit Bereich: (text, beschreibung, klickbar, (l, o, r, u))."""
    for z in re.findall(r"<node [^>]*>", x):
        m = re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', z); f = lambda n: re.search(rf' {n}="([^"]*)"', z).group(1).replace("&quot;", '"').replace("&amp;", "&")
        yield f("text"), f("content-desc"), 'clickable="true"' in z, tuple(map(int, m.groups()))
def titelzeilen(x):
    """Sichtbare Titelzeilen mit ihrer Mehr-Taste: [(name, oben, (x, y) der Taste)], ohne angeschnittene."""
    k = list(knoten(x)); m = [b for t, d, kl, b in k if d == "Mehr" and b[3] - b[1] > 100]; r = []
    for t, d, kl, b in k:
        if " von " in d and b[2] - b[0] > 900 and (g := [q for q in m if q[1] >= b[1] - 2 and q[3] <= b[3] + 2]): r.append((d.split(" von ")[0], b[1], ((g[0][0] + g[0][2]) // 2, (g[0][1] + g[0][3]) // 2)))
    return r
def griff():
    """Sieht man den Griff des Schnellblätterns? Liefert seine Mitte (y)."""
    from PIL import Image
    run("adb exec-out screencap -p > /tmp/griff.png"); b = np.asarray(Image.open("/tmp/griff.png").convert("RGB")).astype(int)[:, -14:-10]; g = (b[:, :, 0] > 100) & (b[:, :, 0] - b[:, :, 2] > 45)
    y = np.where(g.all(axis=1))[0]; y = max(np.split(y, np.where(np.diff(y) > 1)[0] + 1), key=len) if len(y) else y
    return int(y[0] + y[-1]) // 2 if len(y) > 60 else None
def menue_von():
    """Der Titel, dessen Menü gerade offen ist."""
    x = baum(); return next((t for t, d, k, b in knoten(x) if t), "") if finde("Als Nächstes spielen", x) else ""
def mehr_tasten(wo, alle=False):
    """Jede (oder drei) sichtbare Mehr-Taste, dann mitten im Blättern genau auf dem Griff."""
    for _ in range(4):
        z = titelzeilen(baum())
        if z: break
        time.sleep(1.5)
    vor = [q[:2] for q in z]; falsch = []
    for name, o, (a, b) in (z if alle else [z[0], z[len(z) // 2], z[-1]] if z else []):
        adb(f"input tap {a} {b}"); time.sleep(0.9); w = menue_von(); (w != name) and falsch.append((name, w)); w and zurueck()
    nach = [q[:2] for q in titelzeilen(baum())]
    if not nach: time.sleep(1.5); nach = [q[:2] for q in titelzeilen(baum())]      # das Auslesen klappt gleich nach dem Schließen nicht immer
    pruefe(f"{wo}: Mehr öffnet immer das richtige Menü", len(z) > 4 and not falsch, f"{len(z)} Zeilen, falsch: {falsch}"); pruefe(f"{wo}: dabei springt nichts", nach == vor, f"{vor[:2]} → {nach[:2]}" if nach != vor else "")
    gut = 0; info = []
    for i in range(4):
        adb("input swipe 1015 1500 1015 1150 200" if i % 2 == 0 else "input swipe 540 1150 540 1400 200"); g = griff()
        if not g: info.append("kein Griff"); continue
        adb(f"input tap 1017 {g}"); time.sleep(1); w = menue_von()
        if w: zurueck()
        z = [q[0] for q in titelzeilen(baum()) if abs(q[2][1] - g) <= 85]; info.append(f"{g}: {w or 'nichts'} / {z}"); gut += w in z
    pruefe(f"{wo}: Tipp auf Mehr direkt nach dem Blättern, wo der Griff liegt", gut >= 3 and not any("nichts" in s for s in info), " | ".join(info))
def schnell(wo, bild=False):
    """Am Griff ganz nach unten und wieder nach oben ziehen."""
    def wach():
        """Der Griff verschwindet nach kurzer Zeit wieder: erst ein Stück blättern, dann gleich greifen."""
        for i in range(4):
            adb("input swipe 540 1300 540 1180 250" if i % 2 == 0 else "input swipe 540 1180 540 1300 250"); g = griff()
            if g: return g
    g = wach()
    if not pruefe(f"{wo}: Griff erscheint beim Blättern", bool(g)): return
    def zieh(a, b, f=None):
        s = 1 if b > a else -1; adb("'" + f"input swipe 540 1250 540 1290 150; input motionevent DOWN 1050 {a}; sleep 0.15; " + "; ".join(f"input motionevent MOVE 1050 {y}" for y in list(range(a + 40 * s, b, 90 * s)) + [b]) + "'"); f and foto(f); adb(f"input motionevent UP 1050 {b}"); time.sleep(0.5)
    vor = baum(); g = wach() or g; zieh(g, 1250, bild and "schnell_" + bild); mitte_ = baum(); g = wach() or 1250; zieh(g, 2300); unten = baum(); foto("schnell_unten"); g = wach(); g and zieh(g, 100); oben = baum()
    n = lambda x: [d or t for t, d, k, b in knoten(x) if " von " in d or "-Band" in t]; pruefe(f"{wo}: Schnell durch die ganze Liste und zurück", n(mitte_) != n(vor) and n(unten) != n(mitte_) and n(oben) != n(unten) and bool(g), f"{n(vor)[:1]} → {n(mitte_)[:1]} → {n(unten)[-1:]} → {n(oben)[:1]}"); return n(unten), n(oben)
def stelle_bleibt():
    """Tief ins Raster blättern, ein Album öffnen, zurück: Alles muss stehen, wo es war."""
    adb("input swipe 540 1700 540 700 900"); time.sleep(1.5); adb("input swipe 540 1700 540 700 900"); time.sleep(2.5)
    l = lambda: [(d, b[1]) for t, d, k, b in knoten(baum()) if " von " in d and "Platte" in d and 700 < b[1] < 2000]; vor = l(); foto("raster_vorher")
    if not pruefe("Alben: tief geblättert", bool(vor), str(vor)): return
    adb(f"input tap 300 {vor[0][1] + 150}"); time.sleep(2); foto("raster_album"); drin = l(); zurueck(); time.sleep(1.5); nach = l(); foto("raster_nachher"); pruefe("Alben: Stelle bleibt nach dem Zurück", vor == nach and drin != vor, f"{vor[:2]} → {nach[:2]}")
def zu_klein(wo, dichte):
    """Berührflächen unter 44 dp – angeschnittene am Rand einer Liste zählen nicht."""
    k = list(knoten(baum())); l = [(d or t, round((b[2] - b[0]) / dichte), round((b[3] - b[1]) / dichte)) for t, d, kl, b in k if kl and b[3] > b[1] and 200 < b[1] and b[3] < 1950 and b[0] > 0 and b[2] < 1080 and (b[2] - b[0] < 43.5 * dichte or b[3] - b[1] < 43.5 * dichte)]
    merke(f"Berührflächen {wo}", not l, str(l[:8]) if l else ""); return l
def rundgang(kennung, dichte, tief=True):
    """Alle wichtigen Seiten und Blätter einmal ansehen."""
    q = dict(rollen=False, versuche=2); f = lambda n: (foto(f"{kennung}_{n}"), zu_klein(f"{kennung} {n}", dichte))
    frisch(); klick("Start", 1, **q); f("start"); klick("Musik", 1.5, **q); klick("Alben", 1.5, **q); f("alben"); klick("Titel", 1.5, **q); f("titel"); m = finde("Mehr"); m and tippe(m); time.sleep(1); f("menue"); zurueck(); klick("Künstler", 1.2, **q); f("kuenstler"); klick("Kiste", 2, **q); f("kiste"); klick("Listen", 1.2, **q); f("listen"); klick("Meine Hörzeit", 1.2); f("hoerzeit"); zurueck()
    klick("Musik", 1, **q); klick("Alben", 1.5, **q); m = teil("Testalbum von"); 
    if not m: klick("Suchen", 1.5, **q); adb("input text testalbum"); time.sleep(2); f("suche"); kennung == "quer" and pruefe("quer: Suche bleibt beim Tippen sichtbar", bool(finde("testalbum"))); adb("input keyevent 111"); time.sleep(1); m = teil("Testalbum von")
    if m: a, b, c, d = map(int, m.groups()); adb(f"input tap {a + 60} {b + 60}"); time.sleep(1.5); f("album"); zurueck()
    zurueck(); klick("Laufender Titel", 1.5, **q); f("spieler"); x = baum(); fehlt = [s for s in ("Stelle im Titel", "Voriger Titel", "Nächster Titel", "Equalizer", "Schlange") if not finde(s, x, letzte=True)]; pruefe(f"{kennung}: alle Tasten im Spieler zu sehen", not fehlt or kennung == "quer", str(fehlt))
    for s, n in (("Equalizer", "klang"), ("Übergang", "uebergang"), ("Schlafen", "schlafen"), ("Anlage", "anlage")):
        if finde(s, letzte=True): klick(s, 1.2, letzte=True, **q); f(n); zurueck()
    zurueck(); klick("Start", 1, **q); klick("Einstellungen", 1.2, **q); klick("Übergänge und Ton", 1, **q); f("einstellungen"); zurueck()
def bedienung():
    """Bedienfehler: Mehr-Tasten unter dem Schnellblättern, streitende Gesten, kleine Flächen, große Schrift, quer."""
    if not pruefe("Lange Bibliothek angelegt", bool(viele())): return
    n = len(echos())
    klick("Musik"); klick("Titel"); time.sleep(1.5); mehr_tasten("Musik › Titel", alle=True); e = schnell("Musik › Titel", "titel"); e and pruefe("Schnellblättern erreicht wirklich Ende und Anfang", "Z-St" in str(e[0]) and "A-St" in str(e[1]), f"{e[0][-1:]} {e[1][:1]}")
    klick("Alben"); time.sleep(1); klick("Sortieren"); klick("Albumname"); time.sleep(1); schnell("Musik › Alben", "alben"); stelle_bleibt(); klick("Sortieren"); klick("Neueste zuerst")
    klick("Listen"); klick("Auf dem Handy"); time.sleep(1.5); mehr_tasten("Auf dem Handy")
    # Aus einer langen Auswahl eine eigene Playlist: dort liegt neben Mehr auch noch der Griff zum Verschieben
    m = teil("-St"); tippe(m, lang=True); time.sleep(1); klick("Alle", 0.8); klick("Playlist", 1.2, letzte=True); klick("Neue Playlist"); time.sleep(1); adb("input text Lang"); klick("Fertig", 2); zurueck(); klick("Listen"); klick("Lang"); time.sleep(1.5); foto("playlist_lang"); mehr_tasten("Eigene Playlist")
    z = titelzeilen(baum()); z and adb(f"input tap {z[0][2][0]} {z[0][2][1]}"); time.sleep(1); k = len(echos()); klick("Hier entfernen", 1); pruefe("Aus Playlist entfernt, mit Rückgängig", bool(warte("aus „Lang“ entfernt", 5, k)) and bool(finde("Rückgängig"))); klick("Rückgängig", 1.2); pruefe("Rückgängig stellt die Zeile an ihre Stelle", [q[:2] for q in titelzeilen(baum())] == [q[:2] for q in z])
    # Warteschlange
    klick("Abspielen", 1.5); klick("Laufender Titel", 1.2); klick("Pause", 1, letzte=True); klick("Schlange", 1.5, letzte=True); mehr_tasten("Warteschlange"); zurueck(2)
    klick("Suchen" if finde("Suchen") else "Suche", 1.5); adb("input text band"); time.sleep(2); adb("input keyevent 111"); time.sleep(1); foto("suche_lang"); adb("input swipe 540 1700 540 900 300"); time.sleep(2); mehr_tasten("Suche"); zurueck()
    # Rückmeldung
    klick("Musik"); klick("Titel"); time.sleep(1); klick("Mehr"); k = len(echos()); klick("Zu Favoriten", 0.8); foto("favorit_hinweis"); pruefe("„Zu Favoriten“ gibt eine Rückmeldung", bool(warte("Ist jetzt ein Favorit", 4, k)))
    # Doppeltipp auf Mehr ganz unten: Der zweite Tipp darf keine Zeile des Menüs treffen
    for _ in range(8):      # die Hinweisleiste liegt kurz über den untersten Zeilen
        if not finde("Rückgängig"): break
        time.sleep(1)
    z = titelzeilen(baum()); k = len(echos()); a, b = z[-1][2]; adb(f"'input tap {a} {b}; input tap {a} {b}'"); time.sleep(1.5); w = menue_von(); pruefe("Doppeltipp auf Mehr löst nichts im Menü aus", w == z[-1][0] and not any("Hinweis" in e for e in echos()[k:]), f"{w} {echos()[k:]}"); w and zurueck()
    # Regler in Blättern
    klick("Suche", 1); adb("input text morgenrot"); time.sleep(2); klick("Morgenrot von Klickgans", 2); zurueck(2); klick("Laufender Titel", 1.5); klick("Equalizer", 1.2, letzte=True); m = teil("Bass, "); wert = lambda s="Bass": int(re.search(rf"{s}, (-?\d+) von", baum()).group(1))
    if pruefe("Bass-Regler da", bool(m)):
        l, o, r, u = map(int, m.groups()); y = (o + u) // 2; x = l + (r - l) * 4 // 5; adb(f"input swipe {x} {y} {x + 10} {y - 500} 400"); time.sleep(1); pruefe("Hochwischen über einem Regler verstellt ihn nicht", wert() == 0, str(wert()))
        m = teil("Bass, "); l, o, r, u = map(int, m.groups()); y = (o + u) // 2; adb(f"input swipe {(l + r) // 2} {y} {x} {y} 400"); time.sleep(0.8); a = wert(); pruefe("Seitlich ziehen stellt", a >= 3, str(a)); adb(f"'input tap {x} {y} & sleep 0.14; input tap {x} {y}; wait'"); time.sleep(1); pruefe("Doppeltipp stellt den Grundwert her", wert() == 0, str(wert()))
    zurueck(); m = finde("Stelle im Titel", letzte=True); l, o, r, u = map(int, m.groups()); k = len(echos()); adb(f"input swipe {(l + r) // 2} {(o + u) // 2} {(l + r) // 2 + 20} {u + 500} 300"); time.sleep(1.5); pruefe("Runterwischen über der Welle springt nicht im Titel", not any("Spielt " in e for e in echos()[k:]), str(echos()[k:])); adb(f"input tap {l + (r - l) // 2} {(o + u) // 2}"); pruefe("Tippen auf die Welle springt weiterhin", bool(warte("Spielt Morgenrot ab [1-9]", 6, k)))
    # Drehen bei offenem Spieler
    adb("settings put system accelerometer_rotation 0"); adb("settings put system user_rotation 1"); time.sleep(3); foto("quer_gedreht"); x = baum(); pruefe("Quer: Spieler baut sich passend um", all(finde(s, x, letzte=True) for s in ("Spieler schließen", "Stelle im Titel", "Nächster Titel")), ""); adb("settings put system user_rotation 0"); time.sleep(3); foto("hoch_gedreht"); x = baum(); pruefe("Zurück ins Hochformat: alles wieder da", all(finde(s, x, letzte=True) for s in ("Stelle im Titel", "Nächster Titel", "Schlange", "Equalizer"))); zurueck()
    heil("Bedienung bis hierher", n)
    # große Schrift, schmal, quer
    rundgang("normal", 2.625); adb("settings put system font_scale 1.3"); adb("wm density 480"); time.sleep(4); rundgang("s13", 3); adb("settings put system font_scale 1.5"); time.sleep(3); rundgang("s15", 3)
    adb("settings put system font_scale 1.0"); adb("wm density reset"); time.sleep(3); frisch(); adb("settings put system user_rotation 1"); time.sleep(3); rundgang("quer", 2.625); adb("settings put system user_rotation 0"); time.sleep(3)
    heil("Bedienung insgesamt", n); adb("rm -r /sdcard/Music/Test/viele"); adb("content call --method scan_volume --uri content://media --arg external_primary", 120); time.sleep(5); frisch()
def hoerbuecher():
    """Eigene Hörbücher: finden, der Reihe nach hören, Stelle nach dem Neustart, Musik zum Hörbuch machen und zurück. Dazu das echte Archiv."""
    M = OUT + "/_musik"; suche = "content call --method scan_volume --uri content://media --arg external_primary"
    def regal(): start(); klick("Hörbücher"); time.sleep(1.2)
    def sek(z): return int(z.split()[-1]) if z else -1
    frisch(); start(); foto("start_mit_buechern"); x = baum(); p, q = finde("Podcasts", x), finde("Hörbücher", x); pruefe("Hörbücher stehen auf Start neben den Podcasts", bool(p) and bool(q) and abs(int(p.groups()[-3]) - int(q.groups()[-3])) < 5)
    klick("Hörbücher"); time.sleep(1); foto("regal_leer"); x = baum(); pruefe("Leeres Regal zeigt beide Wege", bool(finde("Freie Hörbücher suchen", x)) and bool(finde("Eigene Hörbücher", x)))
    # drei Kapitel auf zwei CDs, dazu eine M4B mit eingebauten Kapiteln
    adb("'mkdir -p \"/sdcard/Audiobooks/Gansbuch/CD 1\" \"/sdcard/Audiobooks/Gansbuch/CD 2\"'")
    for cd, nr, name, lang, ton in ((1, 1, "Aufbruch", 42, 260), (1, 2, "Unterwegs", 80, 300), (2, 1, "Heimkehr", 100, 340)):
        run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency={ton}:duration={lang}' -i {M}/c1.jpg -map 0 -map 1 -b:a 64k -id3v2_version 3 -disposition:v attached_pic -metadata title='{name}' -metadata artist='Erna Ente' -metadata album='Das Gansbuch' -metadata track={nr} '{M}/b.mp3'"); run(f"adb push {M}/b.mp3 '/sdcard/Audiobooks/Gansbuch/CD {cd}/0{nr}.mp3'")
    open(M + "/kap.txt", "w").write(";FFMETADATA1\ntitle=Igelnacht\nartist=Ida Igel\nalbum=Igelnacht\n" + "".join(f"[CHAPTER]\nTIMEBASE=1/1000\nSTART={a * 1000}\nEND={b * 1000}\ntitle={n}\n" for a, b, n in ((0, 30, "Dämmerung"), (30, 60, "Mitternacht"), (60, 90, "Morgen"))))
    run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency=380:duration=90' -i {M}/kap.txt -map 0:a -map_metadata 1 -map_chapters 1 -c:a aac -b:a 64k -f mp4 {M}/igel.m4b"); run(f"adb push {M}/igel.m4b /sdcard/Audiobooks/Igelnacht.m4b")
    n = len(echos()); adb(suche); w = warte("Bibliothek .* 2 Hörbücher", 40, n); pruefe("Ordner „Audiobooks“ wird von allein gefunden", bool(w), w or " | ".join(echos()[n:][-3:])); regal(); foto("regal_neu"); x = baum(); pruefe("Beide Bücher stehen im Regal", bool(finde("Das Gansbuch", x)) and bool(finde("Igelnacht", x)))
    klick("Das Gansbuch", letzte=True); time.sleep(1.5); foto("buch"); x = baum(); o = [finde(s, x) for s in ("Aufbruch", "Unterwegs", "Heimkehr")]; pruefe("Kapitel stehen in Lesefolge, auch über zwei CDs", all(o) and [int(m.groups()[-3]) for m in o] == sorted(int(m.groups()[-3]) for m in o))
    n = len(echos()); klick("Von Anfang an"); pruefe("Buch beginnt vorn", bool(warte("Spielt Aufbruch ab 0", 12, n))); w = warte("Wechsel Unterwegs", 65, n); pruefe("Nach dem Kapitel kommt das nächste", bool(w), w); time.sleep(27); foto("buch_zweites_kapitel"); pruefe("Zu Ende gehörtes Kapitel ist markiert", bool(finde("Aufbruch, gehört")))
    # hart beenden: Stelle und Kapitel müssen wieder da sein
    frisch(); regal(); foto("regal_weiter"); x = baum(); k = re.search(r'content-desc="(Weiterhören: Das Gansbuch, Kapitel 2 von 3)"', x); n = len(echos()); pruefe("Regal zeigt nach dem Neustart das richtige Kapitel", bool(k), " ".join(re.findall(r'content-desc="(Weiterhören[^"]*)"', x)))
    if k: klick(k.group(1)); w = warte("Spielt Unterwegs ab", 12, n); pruefe("Weiter genau an der gemerkten Stelle", 14000 < sek(w) < 45000, w)
    time.sleep(1.5); foto("buch_spieler"); adb("input keyevent 127"); time.sleep(1); x = baum(); pruefe("Im Buch gibt es weder Zufall noch Wiederholen", not finde("Zufall", x) and not finde("Wiederholen", x)); klick("Erna Ente · Das Gansbuch", letzte=True); time.sleep(1.2); pruefe("Tipp auf den Autor führt zum Buch", bool(finde("Heimkehr")) and bool(finde("Weiterhören · Kapitel 2")))
    # ins letzte Kapitel hineinhören, zurück, zu Ende hören: Das letzte beginnt dann trotzdem vorn
    n = len(echos()); klick("Heimkehr"); warte("Spielt Heimkehr", 10, n); time.sleep(1); adb("input keyevent 127"); time.sleep(1); klick("Laufender Titel"); time.sleep(1); klick("15 Sekunden vor", 1.5, letzte=True); klick("15 Sekunden vor", 1.5, letzte=True); klick("15 Sekunden vor", 1.5, letzte=True); zurueck(); n = len(echos()); klick("Unterwegs"); warte("Spielt Unterwegs", 10, n); time.sleep(1.5); pruefe("Ein Blick nach hinten verstellt „Weiterhören“ nicht", "Kapitel 3" not in "".join(re.findall(r'text="(Weiterhören[^"]*)"', baum())))
    # beim Lesen des Baums Pause: Er braucht bei laufender Zeitanzeige bis zu einer Minute, so lange liefe das Kapitel weiter
    adb("input keyevent 127"); time.sleep(1); klick("Laufender Titel"); time.sleep(1.5); m = finde("Stelle im Titel", letzte=True)
    if pruefe("Sprungleiste da", bool(m)): a1, b1, c1, d1 = map(int, m.groups()); n = len(echos()); adb(f"input tap {a1 + (c1 - a1) * 80 // 100} {(b1 + d1) // 2}"); time.sleep(1.5); adb("input keyevent 126"); w = warte("Wechsel Heimkehr", 40, n); adb("input keyevent 127"); time.sleep(0.6); n = len(echos()); klick("15 Sekunden vor", 0.5, letzte=True); z = warte("Spielt Heimkehr ab", 8, n); pruefe("Nach dem Kapitelende beginnt das nächste vorn", bool(w) and 14000 < sek(z) < 32000, f"{w} / {z}")
    adb("input keyevent 126"); time.sleep(12); adb("input keyevent 127"); time.sleep(1); zurueck(); start(); time.sleep(1.5); foto("start_weiterhoeren"); pruefe("„Weiterhören“ auf Start nennt das Buch", bool(finde("Das Gansbuch · Kapitel 3")) or bool(teil("Das Gansbuch · Kapitel 3"))); pruefe("Kachel zeigt den Stand", bool(finde("1 angefangen")))
    # nichts davon zwischen der Musik
    klick("Musik"); klick("Titel"); time.sleep(1.5); foto("musik_ohne_buecher"); x = baum(); pruefe("Kapitel tauchen nicht bei der Musik auf", not any(f"{s} von Erna Ente" in x for s in ("Aufbruch", "Unterwegs", "Heimkehr")) and bool(finde("Abendnebel von Flächenreh", x))); klick("Genres"); time.sleep(1.2); pruefe("Kein Genre „Hörbuch“", not finde("Hörbuch"))
    klick("Listen"); klick("Zuletzt gehört"); time.sleep(1.5); foto("zuletzt_ohne_buecher"); pruefe("Kapitel stehen nicht unter „Zuletzt gehört“", "Erna Ente von" not in baum() and "von Erna Ente" not in baum()); zurueck(); klick("Suchen" if finde("Suchen") else "Suche"); time.sleep(1); adb("input text heimkehr"); time.sleep(2); pruefe("Suche nach Musik findet keine Kapitel", "Heimkehr von" not in baum()); zurueck(2)
    regal(); klick("Igelnacht", letzte=True); time.sleep(1); n = len(echos()); klick("Von Anfang an"); w = warte("Kapitel Igelnacht: 3", 15, n); pruefe("Kapitel aus der M4B", bool(w) and bool(warte("Spielt Igelnacht ab 0", 5, n)), w); klick("Laufender Titel"); time.sleep(1.5); foto("m4b_spieler"); zurueck(); time.sleep(1); foto("m4b_seite"); n = len(echos()); klick("Mitternacht"); w = warte("Spielt Igelnacht ab 30000", 8, n); time.sleep(2); adb("input keyevent 127"); pruefe("Eingebautes Kapitel auf der Buchseite springt dorthin", bool(w), " | ".join(echos()[n:][-2:])); klick("Laufender Titel"); time.sleep(1.5); pruefe("Laufendes Kapitel der M4B steht im Spieler", bool(finde("Kapitel: Mitternacht", letzte=True))); foto("m4b_kapitel"); zurueck()
    # Album aus der Musik als Hörbuch führen und zurück
    klick("Musik"); klick("Alben"); time.sleep(1); klick("Nebelplatte von Flächenreh", lang=True); time.sleep(1); foto("als_hoerbuch"); n = len(echos()); klick("Als Hörbuch führen"); w = warte("Als Hörbuch", 5, n); pruefe("Album in gemischtem Ordner: nur die eigene Datei", w.endswith("/Music/Test/03.mp3"), w); pruefe("Bibliothek zieht um", bool(warte("Bibliothek .* 3 Hörbücher", 15, n))); time.sleep(1.5); pruefe("Album ist aus der Musik verschwunden", not finde("Nebelplatte von Flächenreh"))
    regal(); foto("regal_drei"); pruefe("… und steht im Regal", bool(finde("Nebelplatte"))); klick("Nebelplatte", letzte=True); time.sleep(1); klick("Mehr"); time.sleep(1); foto("buch_menue"); n = len(echos()); klick("Wieder als Musik führen"); pruefe("Zurück zur Musik", bool(warte("Bibliothek .* 2 Hörbücher", 15, n))); time.sleep(1); pruefe("Regal ohne das Album", not finde("Nebelplatte"))
    klick("Eigene Hörbücher"); time.sleep(1.5); foto("buch_ordner"); n = len(echos()); klick("Test, Musik"); pruefe("Ganzer Ordner wird zum Hörbuch", bool(warte("Bibliothek 0 Titel.* 3 Hörbücher", 15, n)), " | ".join(echos()[n:][-3:])); n = len(echos()); r = finde("Rückgängig")
    if r: tippe(r)
    else: klick("Test, Hörbuch")
    pruefe("Rückgängig holt die Musik zurück", bool(warte("Bibliothek [5-9] Titel.* 2 Hörbücher", 15, n)), f"{bool(r)} " + " | ".join(echos()[n:][-3:])); zurueck()
    # das echte Archiv: fremder Dienst, darum nur zur Kenntnis
    n = len(echos()); klick("Hörbuch suchen"); da = merke("Archiv zeigt beliebte deutsche Bücher", bool(warte("Buchsuche „“ Seite 1: [1-9]", 40, n)), " | ".join(echos()[n:][-2:])); time.sleep(5); foto("buch_suche"); m = finde("Deutsch"); pruefe("Sprachwahl sitzt direkt unter dem Suchfeld", bool(m) and int(m.groups()[-3]) < 420, str(m and m.groups()))
    if da:
        for _ in range(6): adb("input swipe 540 1700 540 500 200"); time.sleep(0.6)
        merke("Beim Blättern kommen weitere Bücher", bool(warte("Buchsuche „“ Seite 2", 30, n))); time.sleep(3); foto("buch_suche_weiter"); n = len(echos()); klick("Titel oder Autor", rollen=False); adb("input text kafka"); w = warte("Buchsuche „kafka“ Seite 1: [1-9]", 40, n); merke("Suche nach Kafka", bool(w), w); time.sleep(4); foto("buch_suche_kafka"); x = baum(); m = re.search(r'content-desc="([^"]* von [^"]*Kafka[^"]*)"', x)
        if m:
            n = len(echos()); klick(m.group(1)); w = warte("Buch .* Kapitel", 40, n); time.sleep(3); foto("buch_archiv")
            if merke("Buch aus dem Archiv geöffnet", bool(w), w):
                klick("Von Anfang an"); merke("Kapitel wird gestreamt", bool(warte("Spielt .* ab 0", 45, n)), " | ".join(echos()[n:][-3:])); pruefe("Abspielen stellt das Buch von allein ins Regal", bool(warte("Regal ", 5, n))); time.sleep(12); klick("Laufender Titel"); time.sleep(1); foto("archiv_spieler"); (finde("Pause", letzte=True) and klick("Pause", letzte=True)); zurueck()
                frisch(); regal(); foto("regal_archiv"); pruefe("Buch aus dem Archiv steht nach dem Neustart noch im Regal", "Kafka" in baum())
    # Gekauftes ZIP über die Dateiauswahl ins Regal
    import zipfile
    with zipfile.ZipFile(M + "/Die_Eule.zip", "w") as z:
        for i in (1, 2): run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency={300 + i * 40}:duration=40' -metadata title='Nacht {i}' -metadata artist='Uhu' -metadata album='Die Eule' -metadata track={i} '{M}/e.mp3'"); z.write(M + "/e.mp3", f"Die Eule/CD 1/Nacht {i}.mp3")
    run(f"adb push {M}/Die_Eule.zip /sdcard/Download/Die_Eule.zip"); adb("content call --method scan_volume --uri content://media --arg external_primary", 120); frisch(); regal(); klick("Kaufen oder hinzufügen"); time.sleep(1.2); foto("buch_dazu"); x = baum()
    pruefe("Blatt zeigt Läden, Import und Nextory", all(finde(t, x) for t in ("Bei Thalia kaufen", "Bei Libro.fm kaufen", "Gekauftes ins Regal stellen", "Nextory öffnen"))); n = len(echos()); klick("Gekauftes ins Regal stellen"); time.sleep(4); foto("buch_auswahl")
    if not finde("Die_Eule.zip", baum()): klick("Show roots"); time.sleep(1.5); klick("Downloads", letzte=True); time.sleep(2); foto("buch_auswahl2")
    klick("Die_Eule.zip"); w = warte("Buch holen: .*Die Eule.* steht gleich", 40, n); pruefe("Gekauftes ZIP wird ausgepackt", bool(w), w or " | ".join(echos()[n:][-4:])); time.sleep(8); frisch(); regal(); foto("buch_gekauft"); pruefe("Gekauftes Buch steht im Regal", bool(finde("Die Eule", baum()))); adb("rm -r '\"/sdcard/Audiobooks/Die Eule\"' /sdcard/Download/Die_Eule.zip")
    n = len(echos()); heil("Hörbücher insgesamt", n); adb("rm -r /sdcard/Audiobooks/Gansbuch /sdcard/Audiobooks/Igelnacht.m4b"); adb(suche); time.sleep(5); frisch()
def lautstaerke():
    def zieh(ys):
        n = len(echos()); adb(f"input motionevent DOWN 1040 {ys[0]}"); [adb(f"input motionevent MOVE 1040 {y}") for y in ys[1:]]; foto("sperr_laut"); adb(f"input motionevent UP 1040 {ys[-1]}"); time.sleep(1)
        return [z for z in echos()[n:] if z.startswith("Lautstärke Handy") or z.startswith("Spielt")]
    a = zieh([1500, 1440, 1380, 1330, 1290, 1260, 1230, 1200]); b = zieh([1200, 1260, 1310, 1350, 1380, 1410]); w = [float(z.split()[2]) for z in a + b if z.startswith("Lautstärke")]
    pruefe("Lautstärke am rechten Rand hoch und runter", len(a) > 2 and len(b) > 2 and w[len(a) - 1] > w[0] and w[-1] < w[len(a) - 1] and not any(z.startswith("Spielt") for z in a + b), f"{a} {b}")
    schritt = [abs(p - q) for p, q in zip(w, w[1:])]; pruefe("Lautstärke lässt sich feiner stellen als Androids Stufen", any(s2 < 3 for s2 in schritt) and any(float(z.split()[4]) < 0.999 for z in a + b), str(schritt))
    adb("input keyevent 24"); time.sleep(6); c = zieh([1500, 1440, 1400, 1360, 1320, 1280]); v = [float(z.split()[2]) for z in c if z.startswith("Lautstärke")]; pruefe("Lautstärketaste stellt wieder ganze Stufen ein, davon geht es fein weiter", bool(v) and v[0] > w[-1] + 4, f"{w[-1]} → {v}")
class Anlage(http.server.BaseHTTPRequestHandler):
    """Nachgebaute WLAN-Anlage: holt sich den Strom von Mukke wie ein echter Lautsprecher und schreibt mit, was wann ankommt."""
    log = []; daten = bytearray(); erste = 0.0; laut = 30; an = False
    def log_message(self, *a): pass
    def do_GET(self):
        d = "".join(f"<service><serviceType>urn:schemas-upnp-org:service:{s}:1</serviceType><controlURL>/{s}</controlURL></service>" for s in ("AVTransport", "RenderingControl"))
        self.aus(f"<root><device><friendlyName>Testbox</friendlyName><serviceList>{d}</serviceList></device></root>")
    def do_POST(self):
        k = self.rfile.read(int(self.headers.get("Content-Length", 0))).decode(); was = self.headers.get("SOAPACTION", "").strip('"').split("#")[-1]; Anlage.log.append(was)
        if was == "SetVolume": Anlage.laut = int(re.search(r"<DesiredVolume>(\d+)", k).group(1))
        if was == "SetAVTransportURI": Anlage.url = re.search(r"<CurrentURI>(.*?)</CurrentURI>", k).group(1)
        if was == "Play" and "Pause" not in Anlage.log[-2:-1]: threading.Thread(target=Anlage.holen, daemon=True).start()
        if was == "Play": Anlage.an = True
        if was in ("Stop", "Pause"): Anlage.an = False
        self.aus(f"<ok><CurrentVolume>{Anlage.laut}</CurrentVolume><CurrentTransportState>{'PLAYING' if Anlage.an else 'STOPPED'}</CurrentTransportState></ok>")
    def aus(self, s): b = s.encode(); self.send_response(200); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    @staticmethod
    def holen():
        u = urllib.parse.urlparse(Anlage.url); p = run(f"adb forward tcp:0 tcp:{u.port}").strip().splitlines()[-1]; Anlage.daten = bytearray(); Anlage.erste = 0.0
        try:
            r = urllib.request.urlopen(f"http://127.0.0.1:{p}{u.path}", timeout=60); r.read(44)
            while True:
                x = r.read(3840)
                if not x: break
                Anlage.erste = Anlage.erste or time.time(); Anlage.daten += x
        except Exception as x: print("Anlage: Strom zu Ende", x, flush=True)
    @staticmethod
    def vorrat(): return len(Anlage.daten) / 192000 - (time.time() - Anlage.erste)
class Wolke(http.server.BaseHTTPRequestHandler):
    """Nachgebaute SoundCloud-Schnittstelle: Anmeldung, Suche, eigene Uploads, Leute, private Playlist."""
    log = []; gesendet = []
    def log_message(self, *a): pass
    def lied(self, i, name, wer="Moosfunk", privat=False): return {"kind": "track", "urn": f"soundcloud:tracks:{i}", "title": name, "duration": 200000, "sharing": "private" if privat else "public", "access": "playable", "permalink_url": "https://soundcloud.com/forss/flickermood" if i == 293 else f"https://soundcloud.com/x/t{i}", "user": {"username": wer, "urn": "soundcloud:users:3", "permalink_url": "https://soundcloud.com/forss"}}
    def antwort(self):
        u = urllib.parse.urlparse(self.path); q = dict(urllib.parse.parse_qsl(u.query)); n = int(self.headers.get("Content-Length", 0) or 0); k = self.rfile.read(n).decode() if n else ""; Wolke.log.append(f"{self.command} {self.path}")
        ab = int(q.get("ab", 0)); hier = "http://10.0.2.2:4545"
        if u.path == "/oauth/token": x = {"access_token": "z", "refresh_token": "r", "expires_in": 3600}
        elif self.headers.get("Authorization") != "OAuth z": return self.raus(401, {})
        elif u.path == "/me": x = {"username": "Gansklebrig"}
        elif u.path == "/tracks": x = {"collection": [self.lied(293 if ab + i == 0 else 1000 + ab + i, f"Fund {ab + i:03d}") for i in range(50)], "next_href": f"{hier}/tracks?q={q.get('q', '')}&ab={ab + 50}" if ab < 100 else None}
        elif u.path == "/users" or u.path == "/me/followings": x = {"collection": [{"kind": "user", "urn": "soundcloud:users:3", "username": "Freundin Reh", "track_count": 2, "permalink_url": "https://soundcloud.com/forss"}]}
        elif u.path.startswith("/users/"): x = {"collection": [self.lied(31, "Lied der Freundin", "Freundin Reh"), self.lied(32, "Noch eins", "Freundin Reh")]}
        elif u.path == "/me/tracks": x = {"collection": [self.lied(41, "Altes Werk", "Gansklebrig"), self.lied(42, "Heimlich", "Gansklebrig", True)]}
        elif u.path.startswith("/playlists") and self.command in ("POST", "PUT"): Wolke.gesendet.append((self.command, json.loads(k))); x = {"kind": "playlist", "urn": "soundcloud:playlists:5", "title": "Mukke Warteschlange", "sharing": "public", "track_count": 2, "permalink_url": "https://soundcloud.com/forss/sets/ecclesia"}
        else: x = {"collection": []}
        self.raus(200, x)
    def raus(self, code, x): b = json.dumps(x).encode(); self.send_response(code); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    do_GET = do_POST = do_PUT = antwort
def wolke():
    """Ganz SoundCloud durchsuchen, eigene Uploads, Leute, nacheinander hören – gegen die nachgebaute Schnittstelle."""
    srv = http.server.ThreadingHTTPServer(("0.0.0.0", 4545), Wolke); threading.Thread(target=srv.serve_forever, daemon=True).start()
    frisch(); start(); klick("SoundCloud"); klick("Verbinden"); n = len(echos())
    for feld, wert in (("Client ID", "id"), ("Client Secret", "geheim")): klick(feld, 0.8); adb(f"input text {wert}"); time.sleep(0.6)
    adb("input keyevent 111"); time.sleep(1); klick("Verbinden", 3, letzte=True); s = warte("SoundCloud Stand ", 10, n).split(" ")[-1]
    adb(f"am start -a android.intent.action.VIEW -d 'mukke://soundcloud?code=x\\&state={s}' {PKG}")
    if not pruefe("SoundCloud verbunden", bool(warte("Verbunden als Gansklebrig", 15, n)), " | ".join(echos()[n:][-3:]) + str(Wolke.log[-3:])): foto("wolke_fehlt"); return
    time.sleep(2); foto("wolke_leer"); n = len(echos()); klick("Ganz SoundCloud durchsuchen", 0.8); adb("input text gans"); w = warte("SoundCloud Seite 50", 12, n); adb("input keyevent 111"); time.sleep(1); foto("wolke_suche"); pruefe("Suche in ganz SoundCloud findet Titel", bool(w) and bool(finde("Fund 000 von Moosfunk")) and any("/tracks?q=gans" in z for z in Wolke.log), str(Wolke.log[-2:]))
    for _ in range(7): adb("input swipe 540 1700 540 700 120"); time.sleep(0.5)
    pruefe("Weitere Treffer kommen beim Blättern von allein", bool(warte("SoundCloud Seite 100", 10, n))); time.sleep(2)
    z = lambda: [(d, b[1]) for t, d, k, b in knoten(baum()) if d.startswith("Fund ")]; vor = z(); m = finde(vor[len(vor) // 2][0]) if vor else None
    if pruefe("Treffer sichtbar", bool(m)):
        for _ in range(3):      # kurz nach dem Blättern kommt ein langer Druck nicht immer an
            tippe(m, lang=True); time.sleep(1.2)
            if finde("Mehr von diesem Profil"): break
        foto("wolke_menue"); klick("Mehr von diesem Profil", 2, rollen=False); foto("wolke_person"); pruefe("Titel eines Profils", bool(finde("Lied der Freundin von Freundin Reh"))); zurueck(); time.sleep(1.5); nach = z(); pruefe("Zurück zur Suche: die Stelle bleibt", nach == vor, f"{vor[:2]} → {nach[:2]}")
    klick("Leute", 2, letzte=True); foto("wolke_leute"); pruefe("Leute auf SoundCloud finden", bool(finde("Freundin Reh"))); klick("Freundin Reh", 2); pruefe("Deren Titel stehen da", bool(finde("Noch eins von Freundin Reh"))); zurueck()
    klick("Meine Uploads", 2); foto("wolke_meine"); x = baum(); pruefe("Eigene Uploads, auch private", bool(finde("Altes Werk von Gansklebrig", x)) and "· privat" in x)
    m = finde("Altes Werk von Gansklebrig"); m and tippe(m, lang=True); time.sleep(1); klick("Originaldatei zurückholen"); foto("wolke_original"); pruefe("Weg zur Originaldatei ist erklärt", "Download file" in baum()); zurueck()
    n = len(echos()); klick("Alle nacheinander"); foto("wolke_frage"); pruefe("Vor der ersten Playlist wird gefragt", not Wolke.gesendet and bool(finde("Anlegen"))); klick("Anlegen", 1); pruefe("Spielfolge angelegt, privat und in der richtigen Reihenfolge", bool(warte("SoundCloud Folge 2", 12, n)) and Wolke.gesendet[-1][0] == "POST" and Wolke.gesendet[-1][1]["playlist"]["sharing"] == "private" and [t["urn"] for t in Wolke.gesendet[-1][1]["playlist"]["tracks"]] == ["soundcloud:tracks:41", "soundcloud:tracks:42"], str(Wolke.gesendet[-1:]))
    merke("Playlist im SoundCloud-Player geladen", bool(warte("SoundCloud bereit", 40, n))); time.sleep(4)
    if not warte("SoundCloud spielt", 2, n): m = finde("Listen in browser", letzte=True); tippe(m) if m else adb("input tap 540 1803"); time.sleep(5)
    foto("wolke_folge"); merke("Playlist spielt im SoundCloud-Player", bool(warte("SoundCloud spielt", 20, n)), " | ".join(echos()[n:][-4:]))
    if any("SoundCloud spielt" in z for z in echos()[n:]):          # das erste Stück dauert 1:38; Bildschirm aus und abwarten
        k = len(echos()); adb("input keyevent 223"); time.sleep(125); e = [z for z in echos()[k:] if z.startswith("SoundCloud")]; i = next((j for j, z in enumerate(e) if "ende" in z or "pause" in z), None)
        merke("Bei ausgeschaltetem Bildschirm geht es von selbst mit dem nächsten Titel weiter", i is not None and "SoundCloud läuft" in e[i + 1:], " | ".join(z.replace("SoundCloud ", "") for z in e)); adb("input keyevent 224"); adb("wm dismiss-keyguard"); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(3); foto("wolke_weiter")
    n = len(echos()); klick("Alle nacheinander", 1); pruefe("Danach wird dieselbe Playlist neu gefüllt", bool(warte("SoundCloud Folge 2", 12, n)) and Wolke.gesendet[-1][0] == "PUT", str([g[0] for g in Wolke.gesendet])); time.sleep(3); finde("SoundCloud-Player schließen") and klick("SoundCloud-Player schließen")
    klick("Mehr"); klick("Verbindung trennen"); klick("Trennen", 2, letzte=True); pruefe("Trennen räumt auf", bool(finde("Verbinden")) and any("disconnect" in z for z in Wolke.log), str(Wolke.log[-2:])); heil("SoundCloud insgesamt", n); start(); srv.shutdown()
class Hub(http.server.BaseHTTPRequestHandler):
    """Nachgebautes GitHub-Repository für den Abgleich."""
    d = {}; n = 0; zaeh = 0
    def log_message(self, *a): pass
    def antwort(self):
        import base64
        time.sleep(Hub.zaeh); n = int(self.headers.get("Content-Length", 0) or 0); k = self.rfile.read(n).decode() if n else ""; x = urllib.parse.unquote(self.path.split("/contents/", 1)[1]) if "/contents/" in self.path else None
        if self.headers.get("Authorization") != "Bearer github_pat_test": return self.raus(401, b"{}")
        if x is None: return self.raus(200, b'{"private":true}')
        if x == "": return self.raus(200, json.dumps([{"type": "file", "name": a, "sha": b[0]} for a, b in Hub.d.items()]).encode())
        if self.command == "PUT":
            m = json.loads(k)
            if m.get("sha") != (Hub.d[x][0] if x in Hub.d else None): return self.raus(409, b"{}")
            Hub.n += 1; Hub.d[x] = (f"s{Hub.n}", base64.b64decode(m["content"]).decode()); return self.raus(200, json.dumps({"content": {"sha": f"s{Hub.n}"}}).encode())
        self.raus(200, Hub.d[x][1].encode()) if x in Hub.d else self.raus(404, b"{}")
    def raus(self, code, b): self.send_response(code); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    do_GET = do_PUT = antwort
def abgleich():
    """Herzen, Playlists und Hörzeit mit einem zweiten Gerät (hier nachgebaut) gleich halten."""
    srv = http.server.ThreadingHTTPServer(("0.0.0.0", 4546), Hub); threading.Thread(target=srv.serve_forever, daemon=True).start()
    hier = lambda: next((json.loads(v[1]) for k, v in Hub.d.items() if k.startswith("geraet-") and k != "geraet-pc.json"), {"e": {}})["e"]
    zeit = lambda: int(time.time() * 1000) + 5000; e = {}
    def pc(**neu):
        e.update({k: [zeit(), v] for k, v in neu.pop("e").items()}); Hub.n += 1; Hub.d["geraet-pc.json"] = (f"s{Hub.n}", json.dumps({"mukke": 1, "geraet": "pc", "name": "Windows-PC", "e": e}))
    pc(e={f"herz/fern{i}|lied{i}": ["", f"Fern {i}", f"Lied {i}", 200] for i in range(4000)}); Hub.zaeh = 3          # so groß und so langsam wie im echten Leben
    frisch(); start(); klick("Einstellungen"); klick("Sichern und Teilen", 1); klick("Geräte abgleichen", 1); foto("abgleich_einrichten")
    klick("Schlüssel (github_pat_…)", 1.5)
    for _ in range(4):          # im langsamen Emulator gehen beim Tippen Zeichen verloren: Punkte zählen
        adb("input text github_pat_test"); time.sleep(1); z = max([len(p) for p in re.findall(r'text="(•+)"', baum())] or [0]); print(f"Schlüssel: {z} Zeichen", flush=True)
        if z == 15: break
        adb("input keyevent 123"); [adb("input keyevent 67 67 67 67 67 67 67 67 67 67") for _ in range(2)]; time.sleep(0.5)
    adb("input keyevent 111"); time.sleep(1); n = len(echos()); vorher = len(staue()); klick("Verbinden", 0.5); time.sleep(3); foto("abgleich_balken"); x = baum(); pruefe("Fortschritt beim ersten Abgleich zu sehen", bool(re.search(r"Abgleich \d+ Prozent|(Holt|Übernimmt|Fragt|Vergleicht|Gibt)[^\"]* · \d+ %", x)), " | ".join(re.findall(r'text="([^"]*%[^"]*)"', x)))
    pruefe("Abgleich eingerichtet", bool(warte("Abgleich fertig|Abgleich übernommen", 25, n)) and any(k.startswith("geraet-") and k != "geraet-pc.json" for k in Hub.d), str(list(Hub.d)))
    Hub.zaeh = 0; lang = [z for z in staue()[vorher:] if "Geraete" in z or "Abgleich" in z or "3000 ms" in z]; pruefe("App bleibt beim großen Abgleich bedienbar", not lang, " | ".join(lang[:2])[:600])
    herzen = lambda: [k for k, v in hier().items() if k.startswith("herz/") and v[1]]; vor = herzen()          # frühere Prüfungen können schon Herzen vergeben haben
    frisch(); klick("Musik"); klick("Titel"); time.sleep(1); klick("Mehr"); n = len(echos()); klick("Zu Favoriten", 1); warte("Abgleich", 15, n); time.sleep(3)
    herz = [k for k in herzen() if k not in vor]; pruefe("Herz vom Handy kommt beim anderen Gerät an", len(herz) == 1, f"{vor} + {herz}")
    if herz:
        n = len(echos()); pc(e={**{k: None for k in vor + herz}, "liste/abc": {"n": "Vom Computer", "t": [["", "Klickgans", "Morgenrot", 60], ["", "Unbekannt", "Gibt es hier nicht", 200]]}}); w = warte("Abgleich übernommen", 40, n); klick("Listen"); time.sleep(1.5); foto("abgleich_listen"); x = baum()
        pruefe("Playlist vom Computer erscheint von allein", bool(w) and bool(teil("Vom Computer", x)), w); pruefe("Am Computer entferntes Herz ist auch hier weg", bool(re.search(r'Favoriten[^>]*>.*?0 Titel', x, re.S)) or "0 Titel" in x)
        klick("Vom Computer", 1.5); foto("abgleich_playlist"); pruefe("Nur vorhandene Lieder sind zu sehen", bool(teil("Morgenrot", baum())) and "Gibt es hier nicht" not in baum()); zurueck()
        time.sleep(25); pruefe("Das fehlende Lied bleibt in der Playlist erhalten", "liste/abc" not in hier(), str(hier().get("liste/abc")))
    n = len(echos()); srv.shutdown(); srv.server_close(); klick("Musik"); klick("Titel"); time.sleep(1); klick("Mehr"); klick("Zu Favoriten", 1); pruefe("Ohne Verbindung geht alles normal weiter", bool(warte("Abgleich Fehler", 40, n)) and bool(lebt()))
    start(); klick("Einstellungen"); klick("Sichern und Teilen", 1); klick("Geräte abgleichen", 1); foto("abgleich_status"); klick("Abgleich beenden"); klick("Beenden", 1); zurueck(2); heil("Abgleich insgesamt", n)
def teil(s, x=None):
    m = re.search(rf'(?:text|content-desc)="[^"]*{re.escape(s)}[^"]*"[^>]*bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', x or baum()); return m
def anlagen():
    """Spielen auf einer WLAN-Anlage, zweiter Weg übers Handy, Testton."""
    srv = http.server.ThreadingHTTPServer(("0.0.0.0", 4540), Anlage); threading.Thread(target=srv.serve_forever, daemon=True).start()
    frisch(); klick("Musik"); klick("Titel"); klick("Morgenrot von Klickgans"); klick("Laufender Titel"); klick("Anlage"); n = len(echos()); time.sleep(5); klick("Nicht dabei? Adresse eingeben"); time.sleep(3); time.sleep(1); klick("Fertig")
    if not pruefe("Anlage per Adresse gefunden und Strom kommt an", bool(warte("Spielt auf Testbox", 15, n)) and (time.sleep(6) or len(Anlage.daten) > 500000), f"{len(Anlage.daten)} Bytes, {Anlage.log}"): return
    a = Anlage.vorrat(); m = finde("Nächster Titel", letzte=True)
    for i in range(3): m and tippe(m); time.sleep(1.5)
    time.sleep(2); c = Anlage.vorrat(); pruefe("Titelwechsel vergrößern die Verzögerung der Anlage nicht", abs(c - a) < 0.35, f"Vorrat {a:.2f} s → {c:.2f} s")
    w = np.frombuffer(bytes(Anlage.daten[: len(Anlage.daten) // 4 * 4]), "<i2")[0::2]; pruefe("Auf der Anlage kommt wirklich Musik an", w.size > 48000 and np.abs(w[-48000 * 3:].astype(int)).max() > 500)
    # Tasten des Handys und Ziehen am rechten Rand stellen die Anlage, solange Mukke offen ist
    Anlage.laut = 30; time.sleep(2); android = adb("cmd media_session volume --stream 3 --get | grep 'volume is'"); [adb("input keyevent 24") for _ in range(3)]; time.sleep(0.4); foto("laut_tasten"); time.sleep(1); hoch = Anlage.laut; [adb("input keyevent 25") for _ in range(5)]; time.sleep(2)
    pruefe("Lautstärketasten stellen die Anlage Schritt für Schritt", hoch == 33 and Anlage.laut == 28, f"30 → {hoch} → {Anlage.laut}")
    pruefe("Das Handy selbst bleibt dabei, wie es war", "volume is" in android and android == adb("cmd media_session volume --stream 3 --get | grep 'volume is'"), android.strip())
    s = [z for z in echos() if z.startswith("Spielt ")][-1:]; adb("input motionevent DOWN 1050 1000"); [adb(f"input motionevent MOVE 1050 {y}") for y in (960, 900, 840, 780, 720)]; foto("laut_rand"); adb("input motionevent UP 1050 720"); time.sleep(2); hoch = Anlage.laut
    pruefe("Am rechten Rand des Spielers ziehen macht die Anlage lauter", 30 < hoch < 80 and bool(finde("Laufender Titel") or finde("Spieler schließen")) and s == [z for z in echos() if z.startswith("Spielt ")][-1:], f"28 → {hoch}")
    klick("Anlage"); time.sleep(2.5); n = len(echos()); Anlage.laut = 30; adb("input keyevent 24"); time.sleep(2.5); m = teil("Testbox: Lautstärke"); foto("laut_blatt"); pruefe("Tasten wirken auch im offenen Blatt, und der Regler geht mit", Anlage.laut == 31 and "Testbox: Lautstärke 31" in baum(), f"{Anlage.laut} {m and m.group(0)[:80]}"); zurueck(); time.sleep(1)
    klick("Anlage"); time.sleep(2.5); Anlage.laut = 31; klick("Testbox leiser", 1); n = len(echos())
    for s in ("Testbox lauter", "Testbox lauter", "Testbox leiser", "Testbox lauter"): klick(s, 0.7)
    pruefe("Lautstärke lässt sich in Einerschritten stellen", Anlage.laut == 32, f"{Anlage.laut} {[e for e in echos()[n:] if 'Lautst' in e]}"); m = teil("spielt mit"); foto("anlage_wege")
    if pruefe("Handy/Bluetooth lässt sich dazunehmen", bool(m)): tippe(m); time.sleep(3)
    klick("Anlage"); time.sleep(1.5); n = len(echos()); klick("Gleichlauf"); time.sleep(1); foto("gleichlauf"); klick("+50"); klick("Testton nach Gehör an oder aus"); time.sleep(15); foto("testton")
    w = np.frombuffer(bytes(Anlage.daten[: len(Anlage.daten) // 4 * 4]), "<i2")[0::2][-48000 * 13:].astype(float); t = np.arange(5760) / 48000; d = 0.12; ton = np.hanning(5760) * np.sin(2 * np.pi * (800 * t + 5200 * t * t / (2 * d)))
    k = np.abs(np.fft.irfft(np.fft.rfft(w, 1 << 20) * np.conj(np.fft.rfft(ton, 1 << 20)))[: w.size]); o1 = int(k.argmax()); k2 = k.copy(); k2[max(0, o1 - 9000): o1 + 9000] = 0; o2 = int(k2.argmax())
    pruefe("Testton kommt im Takt auf der Anlage an", abs(abs(o1 - o2) - 288000) < 3, f"Abstand {abs(o1 - o2) / 48:.2f} ms, Stärke {k[o1]:.0f}/{k[o2]:.0f}")
    klick("Testton nach Gehör an oder aus"); klick("Mit Testton messen"); time.sleep(2); foto("mikrofon"); (finde("While using the app") and klick("While using the app")); time.sleep(6); foto("messen"); pruefe("Messen läuft, ohne etwas zu erfinden", "Hört zu" in baum()); zurueck(); time.sleep(1); heil("Gleichlauf und Mikrofon", n)
    if not finde("Pause", letzte=True): klick("Voriger Titel", 2, letzte=True); (finde("Pause", letzte=True) or klick("Abspielen", 5, letzte=True))      # die kurzen Titel können inzwischen zu Ende sein
    klick("Pause", letzte=True); time.sleep(4); v = len(Anlage.daten); time.sleep(3); pruefe("Pause hält auch die Anlage an", "Pause" in Anlage.log and len(Anlage.daten) - v < 200000, f"{len(Anlage.daten) - v} Bytes in 3 s"); klick("Abspielen", letzte=True); time.sleep(4); c = Anlage.vorrat() + 0
    # Verbindung verloren: App weg, die Anlage spielt weiter – sie muss sich danach trotzdem abschalten lassen
    frisch(); Anlage.an = True; time.sleep(1); klick("Laufender Titel"); klick("Anlage"); time.sleep(3); foto("verwaist"); n = len(echos()); klick("Testbox ausschalten"); w = warte("Testbox ist aus", 20, n); pruefe("Verlorene Anlage lässt sich abschalten", bool(w) and not Anlage.an, str(Anlage.log[-4:]))
    klick("Anlage"); time.sleep(3); pruefe("Danach steht sie nicht mehr als „ausschalten“ da", not finde("Testbox ausschalten")); klick("Nicht dabei? Adresse eingeben"); time.sleep(1); Anlage.laut = 55; n = len(echos()); klick("Fertig"); w = warte("Hinweis Spielt auf Testbox", 12, n); pruefe("Anlage bekommt ihre gemerkte Lautstärke zurück", Anlage.laut == 32, f"{Anlage.laut} {w}"); time.sleep(3); (finde("Abspielen", letzte=True) and klick("Abspielen", letzte=True)); time.sleep(3)
    klick("Anlage"); klick("Dieses Handy"); time.sleep(2); time.sleep(4); pruefe("Zurück aufs Handy", not Anlage.an, str(Anlage.log[-4:])); heil("Anlagen insgesamt", n); zurueck()

def wlan():
    """Der Emulator verliert gern sein WLAN; Mukke lädt dann absichtlich nichts."""
    adb("svc data disable"); time.sleep(3)          # sonst nimmt Android zeitweise den Mobilfunk, und Mukke wartet zu Recht
    for i in range(4):
        if "Wifi is connected" in adb("cmd wifi status"): return True
        adb("svc wifi disable"); time.sleep(2); adb("svc wifi enable"); time.sleep(12)
    print("WLAN fehlt: " + adb("cmd wifi status")[:300], flush=True); return False
def passendes():
    """Eine Stunde dazu, Vorschläge unter der Playlist, Playlist erweitern."""
    stuecke = [(f"Takt {i}", f"Tekkhuhn {i}", f"Platte T{i}", "Techno") for i in range(1, 15)] + [(f"Wolke {i}", f"Leisente {i}", f"Platte W{i}", "Ambient") for i in range(1, 7)] + [(f"Krach {i}", f"Rockhahn {i}", f"Platte R{i}", "Rock") for i in range(1, 5)]
    for i, (n, k, al, g) in enumerate(stuecke):
        p = f"{OUT}/_musik/p{i}.mp3"; run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency={200 + i * 7}:duration={240 + i * 11}' -b:a 32k -metadata title='{n}' -metadata artist='{k}' -metadata album='{al}' -metadata track=1 -metadata genre='{g}' {p}"); run(f"adb push {p} /sdcard/Music/Test/p{i}.mp3")
    adb("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(8); adb("logcat -b crash -c"); frisch()
    adb("dumpsys battery unplug"); adb("dumpsys battery set level 30")   # bei wenig Akku hört Mukke nichts nebenbei an: sonst ist ein Hinweis weg, bevor der Emulator ihn abliest
    def listen(): klick("Listen"); time.sleep(1.2)
    def neue(name): klick("Neue Playlist"); klick("Neue leere Playlist"); time.sleep(1); adb(f"input text {name}"); time.sleep(0.6); klick("Fertig"); time.sleep(1.2)
    def vorschlaege(z): return [(m.group(1), m.group(2)) for t in z.split("): ", 1)[-1].split(" | ") if (m := re.match(r"(.+) \[(.*)\]$", t))]
    def lagen(x): return {m.group(1): int(m.group(2)) for m in re.finditer(r'content-desc="(Vorschlag [^"]+)"[^>]*bounds="\[-?\d+,(-?\d+)\]', x)}
    # leere Playlist: Hinweis statt Vorschlägen
    listen(); neue("Leer"); klick("Leer"); time.sleep(1.5); foto("passt_leer"); pruefe("Leere Playlist erklärt, woher Vorschläge kommen", "Hier ist noch nichts drin" in baum()); zurueck()
    # Playlist aus Techno und Ambient
    klick("Musik"); klick("Titel"); time.sleep(1.5); klick("Morgenrot von Klickgans", lang=True); klick("Abendnebel von Flächenreh"); klick("Playlist"); klick("Neue Playlist"); time.sleep(1); adb("input text Gemischt1"); time.sleep(0.6); klick("Fertig"); time.sleep(1)
    listen(); n = len(echos()); klick("Gemischt1"); w = warte(r"Passt dazu \(Gemischt1\)", 20, n); v = vorschlaege(w); time.sleep(1); foto("passt_dazu"); print(w, flush=True); namen = [a for a, _ in v]
    pruefe("Zehn Vorschläge unter der Playlist", len(v) == 10, w); pruefe("Vorschläge treffen beide Richtungen, nichts Fremdes", any("Takt" in a or a == "Mittagslicht" for a in namen) and any("Wolke" in a or "Teil" in a for a in namen) and not any("Krach" in a for a in namen), " ".join(namen)); pruefe("Jeder Vorschlag nennt einen Grund", bool(v) and all(g for _, g in v))
    adb("input swipe 540 1500 540 800 500"); time.sleep(1.5); vor = lagen(baum()); foto("passt_gerollt"); k = next((a for a in sorted(vor, key=vor.get)[1:] if finde(re.match(r"Vorschlag (.+?) von ", a).group(1) + " hinzufügen")), "")
    if pruefe("Vorschlag zum Hinzufügen da", bool(k)):
        name = re.match(r"Vorschlag (.+?) von ", k).group(1); n = len(echos()); tippe(finde(name + " hinzufügen")); time.sleep(1.8); foto("passt_genommen"); x = baum(); nach = lagen(x); gleich = [a for a in vor if a in nach and a != k]
        pruefe("Hinzugefügt, mit Rückgängig", bool(warte(f"Hinweis „{name}“ in „Gemischt1“", 5, n)) and bool(finde("Rückgängig", x))); pruefe("Der Hinzugefügte ist aus den Vorschlägen weg, ein neuer steht an seinem Platz", k not in nach and any(abs(y - vor[k]) < 4 for y in nach.values()), f"{vor} -> {nach}"); pruefe("Beim Hinzufügen springt nichts", len(gleich) >= 2 and all(abs(vor[a] - nach[a]) < 4 for a in gleich), f"{vor} -> {nach}")
        r = finde("Rückgängig", x); r and tippe(r); time.sleep(1.8); z = lagen(baum()); foto("passt_zurueck"); pruefe("Rückgängig bringt den Vorschlag an seinen Platz zurück", abs(z.get(k, -99) - vor[k]) < 4, f"{z}")
        n = len(echos()); tippe(finde(name + " hinzufügen")); time.sleep(1.5); zurueck(); time.sleep(1); pruefe("Playlist hat den Titel wirklich", "3 Titel" in baum()); n = len(echos()); klick("Gemischt1"); namen = [a for a, _ in vorschlaege(warte("Passt dazu", 10, n))]; time.sleep(1)
    n = len(echos()); klick("Andere Vorschläge"); w = warte("Passt dazu", 10, n); time.sleep(1); foto("passt_andere"); andere = [a for a, _ in vorschlaege(w)]; pruefe("„Andere Vorschläge“ zeigt andere", bool(andere) and not set(andere) & set(namen), " ".join(andere))
    x = baum(); m = next(iter(lagen(x)), ""); n = len(echos()); name = re.match(r"Vorschlag (.+?) von ", m).group(1) if m else "?"; m and klick(m, rollen=False); pruefe("Tippen spielt den Vorschlag an", bool(m) and bool(warte(f"Spielt {name}", 10, n)), name)
    # Playlist erweitern
    adb("input swipe 540 700 540 1700 200"); time.sleep(1); n = len(echos()); klick("Mehr"); foto("passt_menue"); klick("Um passende Titel erweitern"); time.sleep(0.8); foto("erweitern"); klick("30 Minuten"); w = warte("Erweitert Gemischt1", 15, n); time.sleep(1.2); foto("erweitert"); s = re.search(r"(\d+) Titel, (\d+) s", w)
    pruefe("Playlist um etwa 30 Minuten erweitert", bool(s) and abs(int(s.group(2)) - 1800) < 180 and "Krach" not in w, w); r = finde("Rückgängig"); r and tippe(r); time.sleep(1.5); zurueck(); time.sleep(1); foto("listen_danach"); pruefe("Erweitern lässt sich zurücknehmen", bool(r) and "3 Titel" in baum())
    # eine Stunde rund um ein Lied: aus dem Spieler
    klick("Laufender Titel"); time.sleep(1.5); klick("Mehr", letzte=True); time.sleep(0.8); foto("spieler_menue"); n = len(echos()); klick("Eine Stunde dazu"); w = warte("Rund um .* 60 min", 15, n); time.sleep(0.8); foto("stunde"); s = re.search(r"(\d+) Titel, (\d+) s", w); pruefe("Eine Stunde rund um ein Lied", bool(s) and 3200 < int(s.group(2)) < 3900 and "Krach" not in w, w)
    n = len(echos()); klick("30 Min"); warte("Rund um .* 30 min", 10, n); klick("Als Playlist"); pruefe("Wird zur Playlist", bool(warte("Hinweis „Rund um .* angelegt", 8, n))); zurueck(); time.sleep(1)
    # und um ein Album, gleich abspielen
    klick("Musik"); time.sleep(1.5); klick("Alben"); time.sleep(1.5); klick("Sortieren"); klick("Albumname"); time.sleep(1); klick("Am Stück von Flächenreh"); time.sleep(1); klick("Mehr"); n = len(echos()); klick("Eine Stunde dazu"); w = warte("Rund um Am Stück", 10, n); foto("stunde_album"); klick("Jetzt spielen"); pruefe("Album: beginnt mit seinem ersten Titel", bool(warte("Spielt Teil eins", 10, n)) and ": Teil eins | Teil zwei" in w, w); zurueck()
    # Favoriten haben auch Vorschläge
    listen(); n = len(echos()); klick("Laufender Titel"); time.sleep(1.2); f = finde("Favorit", letzte=True) or finde("Zu Favoriten", letzte=True); f and tippe(f); time.sleep(0.8); zurueck(); klick("Favoriten"); w = warte(r"Passt dazu \(Favoriten\)", 12, n); foto("passt_favoriten"); pruefe("Vorschläge unter den Favoriten", len(vorschlaege(w)) >= 3, w); zurueck(); heil("Passendes insgesamt", n)
    adb("'rm /sdcard/Music/Test/p*.mp3'"); adb("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(4); frisch()
    adb("dumpsys battery reset")

def verlauf_anlegen(zeilen, mehr=None):
    """Hörverlauf direkt in die Datenbank schreiben: [(zeit, id, sekunden, name, kuenstler, album)]. Danach ist die App beendet."""
    import sqlite3
    db = f"/data/data/{PKG}/databases/mukke.db"; adb(f"am force-stop {PKG}"); run("adb root"); time.sleep(3); run("adb wait-for-device", 60)
    for e in ("", "-wal", "-shm"): run(f"rm -f /tmp/m.db{e}; adb pull {db}{e} /tmp/m.db{e}")
    c = sqlite3.connect("/tmp/m.db"); c.executemany("INSERT INTO gehoert(zeit, id, sekunden, name, kuenstler, album) VALUES(?,?,?,?,?,?)", zeilen); mehr and mehr(c); c.commit(); c.execute("PRAGMA wal_checkpoint(TRUNCATE)"); n = c.execute("SELECT COUNT(*) FROM gehoert").fetchone()[0]; c.close()
    wer = adb(f"stat -c %U:%G {db}").strip(); adb(f"rm -f {db}-wal {db}-shm"); run(f"adb push /tmp/m.db {db}"); adb(f"chown {wer} {db}"); adb(f"chmod 660 {db}"); adb(f"restorecon {db}"); run("adb unroot"); time.sleep(3); run("adb wait-for-device", 60); return n
def kern():
    """Der Kern in ungemütlichen Lagen: Strom reißt ab, Länge unbekannt, App wird beendet, Ruhe nach der Pause, große Sicherung."""
    run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency=360:duration=180' -b:a 64k '{OUT}/_musik/stau.mp3'")
    Server.stau = True; frisch(); start(); klick("Podcasts"); klick("Podcast suchen"); time.sleep(1); adb("input text http://10.0.2.2:4533/kern.xml"); n = len(echos()); adb("input keyevent 66"); warte("Verzeichnis Kernfunk", 15, n); time.sleep(1.5); klick("Abonnieren"); warte("Podcast Kernfunk", 8, n)
    klick("Lange Leitung"); pruefe("Folge ohne Längenangabe spielt", bool(warte("Spielt Lange Leitung ab 0", 15, n))); time.sleep(3); n = len(echos()); adb("input keyevent 90"); w = warte("Spielt Lange Leitung ab", 10, n); pruefe("Spulen geht auch ohne bekannte Länge", bool(w) and int(w.split()[-1]) > 14000, w)
    w = warte("Abgerissen Lange Leitung", 110, n); pruefe("Abgerissener Strom wird erkannt", bool(w), " | ".join(echos()[n:][-4:])); w2 = warte("ist bei .* abgerissen|Hinweis Lange Leitung", 110, n); time.sleep(2); foto("kern_abgerissen"); pruefe("Danach steht die Folge und gilt nicht als gehört", bool(w2) and not finde("Lange Leitung, gehört"), w2)
    Server.stau = False; n = len(echos()); adb("input keyevent 126"); w = warte("Spielt Lange Leitung ab", 15, n); pruefe("Play macht an der Abrissstelle weiter", bool(w) and int(w.split()[-1]) > 25000, w)
    # Titel eins mit einer Schlange, dann beenden wie Android es täte
    start(); klick("Musik"); klick("Titel"); n = len(echos()); klick("Morgenrot von Klickgans"); warte("Spielt Morgenrot", 10, n); time.sleep(24); frisch(); n = len(echos()); adb("input keyevent 126"); w = warte("Spielt .* ab", 10, n); pruefe("Nach dem Beenden geht es an derselben Stelle weiter", bool(re.search(r"Spielt Morgenrot ab (1\d|2\d)\d{3}$", w)), w)
    adb("input keyevent 3"); time.sleep(2); n = len(echos()); adb("input keyevent 127"); pruefe("Nach der Pause läuft im Hintergrund kein Takt mehr", bool(warte("Takt aus", 5, n))); x = adb("dumpsys power"); pruefe("Kein Wachhalter nach der Pause", "mukke:ton" not in x.split("Wake Locks:")[-1].split("Suspend Blockers")[0]); n = len(echos()); adb("input keyevent 126"); time.sleep(3); pruefe("Aus dem Hintergrund geht es wieder los", "state=PLAYING" in adb("dumpsys media_session") or "state=3" in adb("dumpsys media_session")); adb("input keyevent 127")
    # Sicherung mit einem langen Hörverlauf hin und zurück
    j = int(time.time()) - 86400 * 900; vorher = verlauf_anlegen([(j + i * 1200, "lokal:999999", 180, f"Altes Lied {i % 500}", "Klickgans", "Früher") for i in range(45000)])
    frisch(); start(); klick("Einstellungen"); klick("Sichern und Teilen"); n = len(echos()); klick("Sicherung speichern"); time.sleep(3); foto("kern_speichern"); (finde("SAVE") and klick("SAVE")) or klick("Save"); pruefe("Große Sicherung gespeichert", bool(warte("Hinweis Gesichert", 40, n)), " | ".join(echos()[n:][-3:]))
    klick("Hörzeit löschen"); klick("Löschen", letzte=True); time.sleep(2); foto("kern_geloescht")
    for mal in ("nach dem Löschen", "ein zweites Mal"):          # der Name selbst, nicht die Vorschau-Taste daneben
        n = len(echos()); klick("Sicherung einspielen"); time.sleep(3); foto("kern_oeffnen"); m = re.search(r'text="Mukke-Sicherung[^"]*"[^>]*bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', baum()); m and tippe(m); pruefe(f"Große Sicherung eingespielt, {mal}", bool(warte("Sicherung eingespielt", 60, n)), " | ".join(echos()[n:][-3:])); time.sleep(3); heil("Nach dem Einspielen", n)
    nachher = verlauf_anlegen([]); pruefe("Hörverlauf ist vollständig und nicht doppelt", vorher - 1 <= nachher <= vorher + 5, f"{vorher} → {nachher}"); frisch(); heil("Kern insgesamt", 0)
def rueckblick():
    """Der animierte Rückblick: erst mit ganz wenig, dann mit reichlich künstlichem Verlauf, dazu Preis, Playlist, Teilen und Gesten."""
    import random, sqlite3
    z = random.Random(5); jetzt = int(time.time()); jahr = time.localtime().tm_year; neujahr = int(time.mktime((jahr, 1, 1, 0, 0, 0, 0, 0, -1)))
    kue = ["Moosfunk", "Karl und die Kupferkessel vom Oberen Weiher", "Abendlicht", "Tiefdruck", "Nachtfalter", "Sandbank", "Glutkern", "Waldrand"]; gen = ["Ambient", "Downtempo", "Dub", "Techno", "Psychill"]; far = ["0xC9A961", "0xDE4F25", "0x561019", "0xA85A2C", "0xF0A63A", "0x3E5A3C", "0x201812", "0xF1E7D3"]
    for i, k in enumerate(kue):
        c = f"{OUT}/_musik/r{i}"; b = [z.choice(far) for _ in range(5)]; form = ",".join(f"drawbox=x={z.randint(0, 400)}:y={z.randint(0, 400)}:w={z.randint(60, 380)}:h={z.randint(40, 300)}:color={x}:t={'fill' if n % 2 else 18}" for n, x in enumerate(b[1:]))
        run(f"ffmpeg -loglevel error -y -f lavfi -i 'color={far[i]}:s=600x600:d=1,{form}' -frames:v 1 {c}.jpg")
        for n in range(3): run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency={200 + 30 * i + 9 * n}:duration=25' -i {c}.jpg -map 0 -map 1 -b:a 96k -id3v2_version 3 -disposition:v attached_pic -metadata title='{['Flussbett', 'Unter dem Nussbaum im Regen', 'Zenit'][n]} {i + 1}' -metadata artist='{k}' -metadata album='{['Moor', 'Kessel und Kohle', 'Halbdunkel', 'Tief', 'Lampenfieber', 'Ebbe', 'Glühen', 'Waldkante'][i]}' -metadata track={n + 1} -metadata genre='{gen[i % 5]}' {c}_{n}.mp3; adb push {c}_{n}.mp3 /sdcard/Music/Test/r{i}_{n}.mp3")
    n = len(echos()); adb("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(6); frisch(); w = warte(r"Bibliothek \d\d\d? Titel", 25, n); pruefe("Zusätzliche Testlieder gefunden", bool(w), w); time.sleep(5)
    def oeffnen(was):
        frisch(); klick("Listen"); time.sleep(1); n = len(echos()); klick("Rückblick"); time.sleep(1.5); foto("rueckblick_zeitraum"); klick(was, 0.2); return n
    # ganz wenig: ein einziges Lied
    verlauf_anlegen([(jetzt - 7200, "lokal:0", 240, "Morgenrot", "Klickgans", "Testalbum")]); n = oeffnen("Letzte 30 Tage"); w = warte("Rückblick bereit", 25, n); pruefe("Rückblick mit ganz wenig Verlauf öffnet", bool(w), w); time.sleep(4); foto("rb_wenig_1")
    adb("input tap 900 1300"); time.sleep(4.5); foto("rb_wenig_2"); [(adb("input tap 900 1300"), time.sleep(0.7)) for _ in range(20)]; time.sleep(3); foto("rb_wenig_schluss"); pruefe("Rückblick bleibt am Schluss stehen", bool(finde("Nochmal"))); heil("Rückblick mit wenig Verlauf", n)
    # reichlich: Verlauf, Klangangaben und Käufe
    def mehr(c):
        t = c.execute("SELECT id, name, kuenstler, album, cover, albumId FROM titel WHERE quelle='LOKAL' ORDER BY kuenstler, name").fetchall(); t.sort(key=lambda x: (kue.index(x[2]) if x[2] in kue else 99, x[1])); z.shuffle(kue); ton = ["Am", "Dm", "Em", "C", "G", "F", "Gm", "F#m"]
        for i, x in enumerate(t):
            welle = bytes(min(127, int((30 + 70 * abs(np.sin(j * 0.03 + i)) + z.random() * 27) * min(1, j / 40, (400 - j) / 60))) for j in range(400)); c.execute("INSERT OR REPLACE INTO angaben(id,bpm,tonart,lufs,anfang,ende,einklang,ausklang,bpmV,beatV,bpmH,beatH,dauer,welle,stand) VALUES(?,?,?,?,0,12000,0,0,?,0,?,0,12000,?,1)", (x[0], 74 + i * 13 % 90, ton[i * 5 % 8], -12.0, 90, 90, welle))
        o = []
        for _ in range(1500):
            x = t[min(len(t) - 1, int(abs(z.gauss(0, 1)) * len(t) / 3))]; tag = int((jetzt - neujahr) / 86400 * z.random() ** 0.7); zeit = neujahr + tag * 86400 + int(z.gauss(21, 3) % 24 * 3600); o.append((min(zeit, jetzt - 60), x[0], z.randint(180, 420), x[1], x[2], x[3]))
        o += [(jetzt - 40 * 86400 + i * 330, t[1][0], 320, *t[1][1:4]) for i in range(24)] + [(neujahr - z.randint(1, 300) * 86400, t[5][0], 2400, *t[5][1:4]) for _ in range(130)] + [(jetzt - 86400 * i - 999, "pod:x", 1500, "Folge", "Gans", "Gänsefunk") for i in range(1, 9)]
        c.executemany("INSERT INTO gehoert(zeit, id, sekunden, name, kuenstler, album) VALUES(?,?,?,?,?,?)", o)
        for i in range(140): x = t[i % len(t)]; c.execute("INSERT OR REPLACE INTO album(id,quelle,name,kuenstler,cover,jahr,hinzu,genre,seite,laden,da) VALUES(?,'BANDCAMP',?,?,?,2020,?,'Ambient','','',1)", (f"bc:rb{i}", f"Platte {i}", x[2], x[4], jetzt - int(z.random() ** 1.6 * 7 * 31557600)))
    verlauf_anlegen([], mehr); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(4); start(); time.sleep(2); foto("rb_start"); da = time.localtime().tm_mon in (12, 1); pruefe("Rückblick steht im Dezember und Januar auf Start", bool(finde("Rückblick")) == da)
    n = oeffnen(str(jahr)); w = warte("Rückblick bereit", 30, n); m = re.search(r"bereit (\d+)", w); g = int(m.group(1)) if m else 0; pruefe("Reicher Rückblick hat mindestens 15 Szenen", g >= 15, w)
    # läuft von allein durch; je Szene ein Bild kurz vor ihrem Ende
    alle = 0
    for i in range(1, g + 1):
        if not warte(f"Rückblick Szene {i} ", 25, n): break
        alle = i; time.sleep(3.6); foto(f"rb_{i:02d}")
    pruefe("Alle Szenen laufen von allein durch", alle == g and g > 0, f"{alle} von {g}"); time.sleep(3); foto("rb_schluss"); x = baum(); pruefe("Schluss mit Teilen, Playlist und Nochmal", all(finde(k, x) for k in ("Teilen", "Als Playlist", "Nochmal"))); pruefe("Die Seite ist vorlesbar", "Dein Rückblick auf einen Blick" in x)
    klick("Als Playlist", rollen=False); pruefe("Playlist aus den Top-Liedern", bool(warte("Rückblick Playlist [1-9]", 5, n))); klick("Teilen", 1, rollen=False); pruefe("Bild zum Teilen gespeichert", bool(warte("Rückblick Bild gespeichert", 25, n))); time.sleep(3); foto("rb_teilen"); zurueck(); time.sleep(1)
    d = adb("ls /sdcard/Pictures/Mukke").split(); d and run(f"adb pull '/sdcard/Pictures/Mukke/{d[0]}' '{OUT}/rb_geteilt.png'"); pruefe("Das Bild liegt unter Bilder/Mukke", bool(d), str(d))
    # von Hand: vor, zurück, halten, Preis ändern, nach unten schließen
    k = len(echos()); klick("Nochmal", 1, rollen=False); pruefe("Nochmal beginnt von vorn", bool(warte("Rückblick Szene 1 ", 5, k))); adb("input tap 900 1300"); pruefe("Rechts tippen geht weiter", bool(warte("Rückblick Szene 2 ", 5, k))); k = len(echos()); adb("input tap 120 1300"); pruefe("Links tippen geht zurück", bool(warte("Rückblick Szene 1 ", 5, k)))
    k = len(echos()); adb("input swipe 700 1300 700 1300 11000"); e = [y for y in echos()[k:] if "Rückblick Szene" in y]; pruefe("Halten hält an", not e, str(e))
    for _ in range(g):
        if any("Streaming gegen Kaufen" in y for y in echos()[k:]): break
        adb("input tap 900 1300"); time.sleep(1)
    time.sleep(0.5); m = teil("je Album"); m and tippe(m); time.sleep(1.5); foto("rb_preis"); m = teil("Preis in Euro")
    if pruefe("Preis lässt sich im Bild ändern", bool(m)): a, b, c, e = map(int, m.groups()); adb(f"input tap {a + (c - a) // 2} {(b + e) // 2}"); time.sleep(0.6); klick("Fertig", 5, rollen=False); foto("rb_preis_neu"); m = re.search(r"Angenommen: (\d+) €", baum()); pruefe("Neuer Preis steht auf dem Knopf", bool(m) and int(m.group(1)) > 10, m and m.group(0))
    adb("input swipe 540 700 540 1700 250"); time.sleep(1.5); pruefe("Nach unten wischen schließt", bool(finde("Meine Hörzeit"))); heil("Rückblick insgesamt", n)
    # ohne System-Animationen: fertiges Bild, nichts läuft weiter
    adb("settings put global animator_duration_scale 0"); n = oeffnen(str(jahr)); warte("Rückblick bereit", 30, n); time.sleep(11); e = [y for y in echos()[n:] if "Rückblick Szene" in y]; pruefe("Ohne Animationen läuft nichts von allein", len(e) == 1, str(e)); foto("rb_still"); adb("settings put global animator_duration_scale 1"); zurueck()
def main():
    run("adb wait-for-device", 300); adb("settings put system screen_off_timeout 1800000"); adb("settings put global hide_error_dialogs 1"); time.sleep(20);        # der Emulator-Startbildschirm hängt gern mal: Meldung aus, kurz ankommen lassen
    adb("settings put global window_animation_scale 1")
    musik(); srv = http.server.ThreadingHTTPServer(("0.0.0.0", 4533), Server); threading.Thread(target=srv.serve_forever, daemon=True).start()
    pruefe("App installiert", "Success" in run(f"adb install -r '{APK}'", 300))
    run("adb logcat -G 16M"); run("adb logcat -c"); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(5); foto("erster_start")
    klick("Handy"); time.sleep(1); foto("zugriff"); (finde("Allow") and klick("Allow")); (finde("Allow") and klick("Allow"))
    pruefe("Musik auf dem Handy gefunden", bool(warte(r"Bibliothek [5-9] Titel", 25)), " | ".join(echos()[-3:])); time.sleep(2); foto("start")
    if NUR:          # auf Arbeitszweigen: nur einzelne Abschnitte, „[nur: a, b]“ in der Commit-Nachricht
        for n in NUR: globals()[n]()
        return bericht()
    a = [warte(rf"Analyse {n}", 90) for n in ("Morgenrot", "Mittagslicht", "Abendnebel")]
    pruefe("Tempo erkannt", "bpm=124.0" in a[0] and "bpm=126.0" in a[1] and "bpm=0.0" in a[2], " | ".join(a)); pruefe("Tonart erkannt", "ton=Am" in a[2], a[2])

    klick("Musik"); time.sleep(1.5); foto("musik_alben"); klick("Titel"); time.sleep(1); foto("musik_titel"); klick("Künstler"); time.sleep(1); foto("musik_kuenstler"); klick("Kiste"); time.sleep(2); foto("kiste")
    adb("input swipe 800 1000 300 1000 160"); time.sleep(1.5); foto("kiste_gewischt")

    # kluger Übergang: Morgenrot → Mittagslicht über eine selbst gesicherte Warteschlange
    klick("Musik"); klick("Titel"); n0 = len(echos()); klick("Sortieren"); foto("sortieren"); klick("Tempo (BPM)"); time.sleep(1); klick("Morgenrot von Klickgans"); pruefe("Titel spielt", bool(warte("Spielt Morgenrot", 10, n0)))
    klick("Laufender Titel"); time.sleep(1.5); foto("spieler"); w = warte("Geplant", 45, n0); foto("vor_uebergang"); pruefe("Übergang auf dem Beat geplant", "auf dem Beat" in w, w); w = warte("Wechsel Mittagslicht", 30, n0); pruefe("Übergang ist gelaufen", bool(w), w); foto("nach_uebergang")
    x = finde("Pause"); pruefe("Spielt danach weiter", bool(x))
    if (m := finde("Stelle im Titel")): a1, b1, c1, d1 = map(int, m.groups()); n1 = len(echos()); adb(f"input tap {a1 + (c1 - a1) * 6 // 10} {(b1 + d1) // 2}"); w = warte("Spielt .* ab [1-9]", 8, n1); pruefe("Springen", bool(w) and 24000 < int(w.split()[-1]) < 32000, w)
    adb("input keyevent 127"); time.sleep(1)      # Pause, damit beim Durchsehen nichts weiterläuft
    klick("Übergang"); time.sleep(1); foto("uebergang"); zurueck(); klick("Schlafen"); time.sleep(1); foto("schlafen"); zurueck(); klick("Anlage"); time.sleep(6); foto("anlage"); zurueck()
    # Klangbild: bewegt sich ständig, darum per Ort wieder ausschalten statt über den Baum
    pruefe("Spieler zeigt, was als Nächstes kommt", "Tippen öffnet die Warteschlange" in baum())
    klick("15 Sekunden vor", 0.8); klick("15 Sekunden zurück", 0.8); m = finde("Klangbild")
    if pruefe("Knopf „Klangbild“ da", bool(m)):
        an = finde("Abspielen", letzte=True); an and tippe(an); time.sleep(1.5); nk = len(echos())      # mit laufender Musik
        kx, ky = tippe(m); time.sleep(4); foto("klang_nebel")
        for n in ("tunnel", "mandala", "duenen", "polarlicht"): adb("input tap 540 800"); time.sleep(3.5); foto("klang_" + n)
        z = [x for x in echos()[nk:] if "Klangbild" in x]; pruefe("Klangbild: alle fünf Welten laufen", sum("bereit" in x for x in z) == 5 and not any("Fehler" in x for x in z) and bool(lebt()), " | ".join(z))
        adb(f"input tap {kx} {ky}"); time.sleep(1.5)
        if an: adb("input keyevent 127"); time.sleep(1)
    klick("Schlange"); time.sleep(1.5); foto("schlange"); zurueck()
    klick("Laufender Titel"); klick("Mehr", letzte=True); time.sleep(1); foto("mehr"); klick("Üben: Tempo und Schleife"); time.sleep(1); foto("ueben"); zurueck(); klick("Text", letzte=True); time.sleep(4); foto("text"); pruefe("Songtext aus der Datei", bool(finde("Zweite Zeile äöü"))); zurueck(2)

    # Album am Stück: ohne Blende
    klick("Musik"); klick("Alben"); klick("Am Stück von Flächenreh"); time.sleep(1.5); foto("album"); n2 = len(echos()); klick("Abspielen"); w = warte("Geplant", 40, n2); pruefe("Album läuft lückenlos am Stück", "Album am Stück" in w, w); pruefe("… und wechselt", bool(warte("Wechsel Teil zwei", 30, n2))); pruefe("… und hört am Ende auf", bool(warte("Ende$", 45, n2))); zurueck(); klick("Laufender Titel"); klick("Wiederholen", letzte=True); zurueck()

    # Hintergrund, Benachrichtigung, Medientasten
    n3 = len(echos()); klick("Musik"); klick("Titel"); klick("Abendnebel von Flächenreh"); warte("Spielt Abendnebel", 10, n3); adb("input keyevent 3"); time.sleep(1)
    adb("cmd statusbar expand-notifications"); time.sleep(2); foto("benachrichtigung"); g = gold(); pruefe("Eigener Player in der Leiste mit großen Tasten", bool(g) and (g[3] - g[1]) / 2.625 >= 56, str(g))
    def zustand(): m = re.search(r"package=de\.gansklebrig\.mukke.*?state=PlaybackState \{state=(\w+)", adb("dumpsys media_session"), re.S); return m.group(1) if m else ""
    if g: adb(f"input tap {(g[0] + g[2]) // 2} {(g[1] + g[3]) // 2}"); time.sleep(2); foto("benachrichtigung_pause"); z = zustand(); pruefe("Pause in der Leiste wirkt", z in ("PAUSED", "2"), z); adb(f"input tap {(g[0] + g[2]) // 2} {(g[1] + g[3]) // 2}"); time.sleep(2.5); z = zustand(); pruefe("Abspielen in der Leiste wirkt", z in ("PLAYING", "3"), z)
    adb("cmd statusbar collapse"); time.sleep(1); adb("input keyevent 85"); time.sleep(2)
    s = adb("dumpsys media_session"); pruefe("Medientaste pausiert", bool(re.search(r"package=de\.gansklebrig\.mukke.*?state=PlaybackState \{state=(PAUSED|2)", s, re.S)), "")
    adb("input keyevent 126"); time.sleep(2); s = adb("dumpsys media_session"); pruefe("Medientaste spielt weiter", bool(re.search(r"package=de\.gansklebrig\.mukke.*?state=PlaybackState \{state=(PLAYING|3)", s, re.S)))

    # Nichts springt: Reihe auf Start zur Seite blättern, Album öffnen, Herz setzen, zurück – alles steht noch da
    adb("cmd statusbar collapse"); time.sleep(1)
    adb(f"am start -n {PKG}/.MainActivity"); time.sleep(2); start(); time.sleep(1.5)
    def reihe():
        x = baum(); m = finde("Zuletzt gehört", x)
        if not m: return []
        o = int(m.groups()[-1]); return [(d, int(l), int(p)) for d, l, p, r2, u in re.findall(r'content-desc="([^"]+ von [^"]+)"[^>]*bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', x) if o <= int(p) < o + 120]
    adb("input keyevent 127"); time.sleep(3)      # sonst rückt „Zuletzt gehört“ von selbst weiter, während verglichen wird
    for _ in range(4):
        if reihe(): break
        adb("input swipe 540 1500 540 1050 400"); time.sleep(1)
    vor = reihe()
    if pruefe("Reihe „Zuletzt gehört“ da", len(vor) > 1, str(vor)):
        y = vor[0][2] + 150; adb(f"input swipe 900 {y} 420 {y} 500"); time.sleep(1.5); vor = reihe(); foto("reihe_vorher")
        for was in ("Lieblingsalbum", "Kein Lieblingsalbum mehr"):
            ziel = [z for z in vor if 0 <= z[1] < 700]; adb(f"input tap {ziel[0][1] + 120} {y}"); time.sleep(1.5); klick(was); zurueck(); time.sleep(2.5); nach = reihe(); foto("reihe_" + ("mit_herz" if was[0] == "L" else "ohne_herz"))
            pruefe("Nichts springt nach „" + was + "“", bool(vor) and nach == vor, f"{vor} → {nach}")
    wlan()
    # Heimserver
    adb(f"am start -n {PKG}/.MainActivity"); time.sleep(2); start(); pruefe("Heimserver steht nicht auf Start, solange er nicht eingerichtet ist", not finde("Heimserver") and not finde("Online-Drive")); klick("Einstellungen"); klick("Musikquellen"); klick("Heimserver"); time.sleep(1)
    for f, t in (("Adresse, z. B. 192.168.0.42:4533", "10.0.2.2:4533"), ("Benutzername", "gans"), ("Passwort", "geheim")):
        klick(f, 0.6); adb(f"input text {t}"); time.sleep(0.5); adb("input keyevent 111"); time.sleep(0.6)
    foto("server"); klick("Verbinden"); w = warte("Bestand SERVER", 25); pruefe("Heimserver abgeglichen", "2 Titel, 1 Alben, 1 Listen" in w, w); zurueck(); start(); pruefe("Heimserver steht jetzt auf Start", bool(finde("Heimserver")))
    # Anhören über mobile Daten: ohne Schalter wartet der Titel, mit Schalter wird er geholt
    adb("svc data enable"); adb("svc wifi disable"); time.sleep(12); klick("Listen"); klick("Serverliste", lang=True); n = len(echos()); klick("Analysieren"); w = warte("sobald WLAN da ist", 5, n); time.sleep(8)
    pruefe("Ohne Schalter wird mobil nichts geholt", bool(w) and not any("Analyse Zweitlied" in e for e in echos()[n:]), " | ".join(echos()[n:][-3:])); start(); klick("Einstellungen"); klick("Übergänge und Ton"); m = None
    for _ in range(4):
        m = teil("Auch über mobile Daten analysieren")
        if m: break
        adb("input swipe 540 1500 540 1000 400"); time.sleep(1)
    if pruefe("Schalter für mobile Daten da", bool(m)): tippe(m); time.sleep(1); foto("mobil_schalter"); ok = bool(warte("Analyse Zweitlied", 60, n)); netz = adb("dumpsys connectivity | grep -m1 'Active default'").strip(); (merke if not ok and "none" in netz else pruefe)("Mit Schalter wird auch mobil angehört", ok, " | ".join(echos()[n:][-3:]) + " " + netz)      # ohne jedes Mobilnetz im Emulator nicht prüfbar
    zurueck(); wlan(); start()
    klick("Musik"); klick("Alben"); time.sleep(1); n4 = len(echos()); klick("Aus dem Netz von Netzdachs"); time.sleep(1.5); foto("server_album"); klick("Abspielen"); pruefe("Streamen vom Heimserver", bool(warte("Spielt Serverlied", 15, n4)) and bool(warte("Analyse Serverlied", 30, n4)), " | ".join(echos()[-4:]))
    klick("Lieblingsalbum"); klick("Offline"); pruefe("Album heruntergeladen", bool(warte("Geladen Netzdachs", 30, n4))); time.sleep(4); pruefe("Dateien liegen im Musik-Ordner", adb("'ls /sdcard/Music/Mukke/Netzdachs/*/ | wc -l'").strip() == "2", adb("'ls -R /sdcard/Music/Mukke'").replace("\n", " ")); foto("offline"); zurueck()
    klick("Listen"); time.sleep(1.5); foto("listen"); pruefe("Lieblingsalbum gemerkt", bool(finde("1 Album"))); klick("Serverliste"); time.sleep(1); foto("playlist")
    # Wischen, Rückgängig und Mehrfachauswahl
    m = finde("Zweitlied von Netzdachs"); n5 = len(echos())
    if pruefe("Titelzeile in der Playlist da", bool(m)):
        y = (int(m.groups()[-3]) + int(m.groups()[-1])) // 2; adb(f"input swipe 150 {y} 850 {y} 220"); w = warte("ans Ende der Warteschlange", 6, n5); time.sleep(0.6); foto("gewischt")
        r = finde("Rückgängig"); pruefe("Wischen nach rechts stellt in die Schlange, mit Rückgängig", bool(w) and bool(r), w); r and tippe(r); time.sleep(1)
        tippe(m, lang=True); time.sleep(1.2); foto("auswahl"); pruefe("Gedrückt halten startet die Mehrfachauswahl", "1 Titel gewählt" in baum()); klick("Fertig"); time.sleep(0.8)
    zurueck()
    klick("Meine Hörzeit"); time.sleep(1.5); foto("hoerzeit"); zurueck(); start(); time.sleep(1.5); foto("start_voll"); klick("Einstellungen"); time.sleep(1); klick("Übergänge und Ton"); time.sleep(1); foto("einstellungen"); zurueck()
    klick("Suchen"); time.sleep(1.5); adb("input text nebel"); time.sleep(2); foto("suche"); x = baum(); pruefe("Suche findet Titel und Album", bool(finde("Abendnebel von Flächenreh", x)) and bool(finde("Nebelplatte von Flächenreh", x))); zurueck(2)

    # SoundCloud: Bereich, Einrichten, und eine untergeschobene Anmeldung wird abgewiesen
    start(); klick("SoundCloud"); time.sleep(1); foto("soundcloud"); klick("Verbinden"); time.sleep(1); foto("soundcloud_verbinden"); zurueck()
    # echter SoundCloud-Player mit dem Beispieltitel aus SoundClouds eigener Doku; Mukke läuft vorher und muss Pause machen
    adb("input keyevent 126"); time.sleep(2); n7 = len(echos()); klick("Link abspielen"); time.sleep(1); klick("Fertig")
    merke("SoundCloud-Player geladen", bool(warte("SoundCloud bereit", 40, n7))); time.sleep(4)
    if not warte("SoundCloud spielt", 2, n7):          # SoundClouds eigene Nachfrage auf Handys, wie ein Mensch antippen
        m = finde("Listen in browser", letzte=True); print("NACHFRAGE", bool(m), flush=True)
        if m: tippe(m)
        else: adb("input tap 540 1862")
    ok = merke("SoundCloud-Player spielt", bool(warte("SoundCloud spielt", 30, n7)), " | ".join(echos()[n7:])); time.sleep(3); foto("soundcloud_player")
    if ok:
        s = adb("dumpsys media_session"); pruefe("Mukke macht dabei Pause", bool(re.search(r"package=de\.gansklebrig\.mukke.*?state=PlaybackState \{state=(PAUSED|2)", s, re.S)))
        n8 = len(echos()); adb("input keyevent 3"); adb("input keyevent 223"); time.sleep(35); l = sum("SoundCloud läuft" in z for z in echos()[n8:]); pruefe("SoundCloud läuft bei ausgeschaltetem Bildschirm weiter", l >= 2, f"{l} Lebenszeichen in 35 s")
        adb("input keyevent 224"); adb("wm dismiss-keyguard"); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(3); n9 = len(echos()); adb("input keyevent 126"); pruefe("Startet Mukke, hält SoundCloud an", bool(warte("SoundCloud pause", 10, n9))); adb("input keyevent 127")
    # Lieder für Piks: Fremde (hier die Kommandozeile) bekommen nichts
    x = run("adb shell content query --uri content://de.gansklebrig.mukke.musik/titel 2>&1", 30) + run("adb shell content call --uri content://de.gansklebrig.mukke.musik --method holen --arg x 2>&1", 30)
    pruefe("Freigabe für Piks weist Fremde ab", x.count("Nur Piks") >= 2 and "Row:" not in x, x[:300])
    n6 = len(echos())
    adb(f"am start -a android.intent.action.VIEW -d 'mukke://soundcloud?code=x' {PKG}"); pruefe("Fremde SoundCloud-Anmeldung abgewiesen", bool(warte("kam nicht von Mukke", 10, n6))); zurueck()

    # Bandcamp: kommt die echte Anmeldeseite im eingebauten Browser?
    start(); klick("Bandcamp"); time.sleep(1); foto("bandcamp"); klick("Bei Bandcamp anmelden"); time.sleep(15); foto("bandcamp_anmeldung"); print("ANMELDUNG " + " | ".join(z for z in echos() if "Anmeldung:" in z), flush=True)
    adb("input keyevent 3"); time.sleep(2); adb(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {PKG}/.MainActivity"); time.sleep(3); pruefe("Anmeldung übersteht den Wechsel zur Mail-App", bool(finde("Bei Bandcamp anmelden"))); foto("bandcamp_zurueck")
    klick("Hilfe zur Anmeldung"); time.sleep(1); foto("bandcamp_hilfe"); zurueck(); klick("Schließen")

    # Widget auf den Startbildschirm
    widget()
    sperrbild(); adb("locksettings clear --old 1234"); adb("locksettings set-disabled true"); adb("input keyevent 224"); adb("wm dismiss-keyguard")
    langes_set()
    podcasts()
    neues()
    anlagen()
    fehlbedienung()
    zufall()
    foto("nach_zufall"); adb("settings put system user_rotation 0")
    bericht()
def speicher():
    """Ordner wählen und umziehen: gleicher Speicher, SD-Karte, Abbruch mittendrin, fremde Dateien. Herzen, Playlists und Stellen müssen bleiben."""
    def orte(was): start(); klick("Einstellungen"); klick("Offline und Daten"); time.sleep(1); [adb("input swipe 540 1700 540 1100 250") or time.sleep(0.8) for _ in range(5) if not teil(f"Ordner für {was}")]; m = teil(f"Ordner für {was}"); m and tippe(m); time.sleep(1.5)
    def liste(o): return sorted(z for z in adb(f"'cd \"{o}\" 2>/dev/null && find . -type f'").splitlines() if z.strip())
    def herz(): start(); klick("Listen"); klick("Favoriten"); time.sleep(1.5); return bool(teil("Umzugslied"))
    # Mukke gehören nur Dateien, die es selbst abgelegt hat: ein Album vom nachgebauten Heimserver laden
    frisch(); M = OUT + "/_musik"; run(f"ffmpeg -loglevel error -y -i {M}/01.mp3 -map 0:a -c copy -metadata title=Umzugslied -metadata artist=Wandergans -metadata album=Unterwegs {M}/um.mp3"); adb("mkdir -p /sdcard/Music/Mukke/Klickgans"); run(f"adb push {M}/um.mp3 /sdcard/Music/Mukke/Klickgans/Umzugslied.mp3"); n = len(echos()); adb("content call --method scan_volume --uri content://media --arg external_primary"); warte("Bibliothek ", 20, n); time.sleep(1)
    klick("Musik"); klick("Titel"); time.sleep(1); klick("Umzugslied von Wandergans", lang=True); time.sleep(1); foto("umzug_lied"); m = teil("Favorit"); m and tippe(m); time.sleep(1); pruefe("Favorit gesetzt", herz())
    n = len(echos()); orte("Musik"); foto("umzug_ort"); klick("Anderer Ordner …"); time.sleep(3); foto("umzug_frage"); pruefe("Frage nach dem Bisherigen", bool(finde("Alles umziehen")) and bool(finde("Nur Neues dorthin")))
    klick("Alles umziehen"); w = warte("Umzug fragt nach", 30, n); time.sleep(3); foto("umzug_erlaubnis"); (finde("Allow") and klick("Allow")); w = warte("Umzug: (Umgezogen|.*blieben)", 60, n); pruefe("Umzug läuft durch, Android fragt bei fremden Dateien", w.startswith("Umzug: Umgezogen"), w or " | ".join(echos()[n:][-5:]))
    pruefe("Datei liegt am neuen Ort und nur dort", liste("/sdcard/Music/Neuer Ort") == ["./Klickgans/Umzugslied.mp3"] and not liste("/sdcard/Music/Mukke"), f'{liste("/sdcard/Music/Neuer Ort")} {liste("/sdcard/Music/Mukke")}')
    # jetzt gehört die Datei Mukke: zurück ganz ohne Frage, dazwischen hart beendet
    time.sleep(2); n = len(echos()); orte("Musik"); klick("Handy › Music › Mukke"); time.sleep(2.5); klick("Alles umziehen"); time.sleep(0.2); adb(f"am force-stop {PKG}"); time.sleep(1); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(8); w = warte("Umzug: Umgezogen", 40, n)
    pruefe("Nach hartem Beenden zieht es zu Ende um", liste("/sdcard/Music/Mukke") == ["./Klickgans/Umzugslied.mp3"] and not liste("/sdcard/Music/Neuer Ort"), f'{w} {liste("/sdcard/Music/Mukke")}'); pruefe("Dabei keine unnötige Frage", not any("Umzug fragt" in z for z in echos()[n:]))
    # SD-Karte: der Emulator kann eine nachbilden
    adb("sm set-virtual-disk true"); time.sleep(6); d = adb("sm list-disks").strip().splitlines(); (d and adb(f"sm partition {d[-1].strip()} public")); time.sleep(12); v = [z.split()[-1] for z in adb("sm list-volumes public").splitlines() if "mounted" in z]
    if not v: merke("SD-Karte nachgebildet", False, f"{d}"); heil("Umzug insgesamt", n); return
    karte = "/storage/" + v[0]; frisch(); time.sleep(4); n = len(echos()); klick("Musik"); klick("Titel"); time.sleep(1); orte("Musik"); foto("umzug_sd"); klick("SD-Karte › Music › Mukke"); time.sleep(3); klick("Alles umziehen"); w = warte("Umzug: Umgezogen", 60, n); pruefe("Umzug auf die SD-Karte", bool(w) and liste(karte + "/Music/Mukke") == ["./Klickgans/Umzugslied.mp3"] and not liste("/sdcard/Music/Mukke"), f'{w or echos()[n:][-6:]} {liste(karte + "/Music/Mukke")}'); w = warte("Umzug: \\d+ Lieder", 3, n); pruefe("Kennungen ziehen mit", bool(w) and " 0 Lieder" not in w, w); pruefe("Favorit ist nach allen Umzügen noch da", herz()); foto("umzug_favorit"); n = len(echos()); m = teil("Umzugslied"); m and tippe(m); pruefe("Lied spielt von der SD-Karte", bool(warte("Spielt Umzugslied", 10, n)))
    n = len(echos()); orte("Podcasts"); foto("umzug_podcasts"); zurueck(2); adb(f"rm -r {karte}/Music/Mukke"); adb("sm set-virtual-disk false"); heil("Umzug insgesamt", n)
def bpm():
    """BPM tippen im Spieler."""
    frisch(); klick("Musik"); klick("Titel"); klick("Morgenrot von Klickgans"); klick("Laufender Titel"); time.sleep(3); foto("bpm_spieler"); klick("Mehr", 1.5, letzte=True); foto("bpm_menue"); klick("BPM tippen"); time.sleep(1); m = finde("Tempo tippen"); pruefe("Tippfläche ist da", bool(m)); a, b, c, d = map(int, m.groups()[-4:]); adb(f"'for i in 1 2 3 4 5 6 7 8; do input tap {(a + c) // 2} {(b + d) // 2}; sleep 0.4; done'"); foto("bpm_tippen"); x = baum(); pruefe("Tempo steht da", bool(re.search(r'text="\d{2,3}"[^>]*content-desc="Tempo tippen"', x)), " ".join(re.findall(r'text="([^"]*)"[^>]*content-desc="Tempo tippen"', x)))
def mehrvon():
    """Vom Album und vom Podcast zu dem, der es gemacht hat."""
    run(f"ffmpeg -loglevel error -y -f lavfi -i 'sine=frequency=300:duration=180' -b:a 64k '{OUT}/_musik/pod.mp3'")
    frisch(); klick("Musik"); klick("Alben"); time.sleep(1); n = len(echos()); klick("Testalbum von Klickgans", lang=True); time.sleep(1); foto("mehr_album"); klick("Künstler öffnen"); time.sleep(1.5); foto("mehr_kuenstler"); x = baum(); pruefe("Album führt zum Künstler", bool(finde("Klickgans", x)) and bool(finde("Gemischt abspielen", x)))
    start(); klick("Podcasts"); klick("Podcast suchen"); time.sleep(1); adb("input text http://10.0.2.2:4533/feed.xml"); time.sleep(4); foto("mehr_adresse"); n = len(echos()); adb("input keyevent 66"); warte("Verzeichnis Gänsefunk", 15, n); time.sleep(1.5); klick("Gans und Ente"); time.sleep(3); foto("mehr_podcast"); pruefe("Podcast führt zur Suche nach der Person", bool(re.search(r'text="Gans und Ente"[^>]*class="android\.widget\.EditText"', baum()))); heil("Mehr von insgesamt", n)
def ausblenden():
    """Album ausblenden: weg aus der Sammlung, in den Einstellungen wieder zu holen."""
    frisch(); klick("Musik"); klick("Alben"); time.sleep(1); n = len(echos()); klick("Testalbum von Klickgans", lang=True); time.sleep(1); foto("ausblenden_menue"); klick("Album ausblenden"); pruefe("Album wird ausgeblendet", bool(warte("Hinweis .*ist ausgeblendet", 6, n))); time.sleep(1.5)
    pruefe("Steht nicht mehr bei den Alben", not finde("Testalbum von Klickgans")); klick("Titel"); time.sleep(1); foto("ausgeblendet_titel"); pruefe("Auch seine Titel sind weg", not finde("Morgenrot von Klickgans"))
    start(); klick("Einstellungen"); klick("Bedienung"); klick("Ausgeblendete Alben"); time.sleep(1); foto("ausgeblendet"); klick("Testalbum von Klickgans", lang=True); n = len(echos()); klick("Wieder einblenden"); warte("Hinweis .*ist wieder da", 6, n); time.sleep(1); zurueck(2)
    klick("Musik"); klick("Alben"); time.sleep(1); pruefe("Ist wieder da", bool(finde("Testalbum von Klickgans"))); heil("Ausblenden insgesamt", n)
def teilen():
    """Ein Lied als Datei über Androids Teilen weitergeben, einzeln und mehrere."""
    frisch(); klick("Musik"); klick("Titel"); time.sleep(1); n = len(echos()); m = finde("Morgenrot von Klickgans"); a1, b1, c1, d1 = map(int, m.groups()[-4:]); adb(f"input tap 1017 {(b1 + d1) // 2}"); time.sleep(1.5); (finde("Datei teilen") or adb("input swipe 540 2100 540 1000 250")); time.sleep(1); foto("teilen_menue"); x = baum(); pruefe("Ohne Bandcamp-Seite kein Link im Angebot", bool(finde("Datei teilen", x)) and not finde("Bandcamp-Link teilen", x))
    klick("Datei teilen"); w = warte("Teilt 1 Datei content://media/", 5, n); time.sleep(3); foto("teilen_datei"); v = adb("'dumpsys activity activities | grep -m3 -i resumed'"); pruefe("Androids Teilen geht auf", bool(w) and "hooser" in v, f"{w} {v[:200]}"); zurueck(); frisch(); klick("Musik"); klick("Titel"); time.sleep(1); n = len(echos()); klick("Morgenrot von Klickgans", lang=True); time.sleep(1); klick("Alle"); time.sleep(1); foto("teilen_auswahl"); m = teil("Teilen"); m and tippe(m); time.sleep(1.2); foto("teilen_blatt"); klick("Dateien teilen"); pruefe("Mehrere Dateien auf einmal", bool(warte("Teilt 5 Datei content://media/", 5, n))); time.sleep(2); foto("teilen_mehrere"); zurueck(); heil("Teilen insgesamt", n)
def scleiste():
    """SoundCloud-Leiste: bleibt beim Seitenwechsel da und lässt sich von Mukke aus bedienen."""
    frisch(); start(); klick("SoundCloud"); time.sleep(1); n = len(echos()); klick("Link abspielen"); time.sleep(1); foto("scleiste_adresse"); klick("Fertig")
    merke("SoundCloud bereit", bool(warte("SoundCloud bereit", 40, n))); time.sleep(5); foto("scleiste"); ok = merke("SoundCloud startet ohne Nachfrage", any("SoundCloud spielt" in z for z in echos()[n:]), " | ".join(echos()[n:][-4:]))
    x = baum(); pruefe("Leiste mit Knöpfen ist da", bool(finde("SoundCloud: mehr", x)) and bool(finde("SoundCloud-Player schließen", x))); start(); klick("Musik"); time.sleep(1); foto("scleiste_musik"); pruefe("Leiste bleibt beim Seitenwechsel", bool(finde("SoundCloud: mehr")))
    if ok:
        n = len(echos()); klick("SoundCloud anhalten"); merke("Pause aus der Leiste", bool(warte("SoundCloud pause", 8, n))); n = len(echos()); klick("SoundCloud abspielen"); merke("Weiter aus der Leiste", bool(warte("SoundCloud spielt", 8, n)))
    klick("SoundCloud: mehr"); time.sleep(1); foto("scleiste_mehr"); m = teil("Player von SoundCloud zeigen"); m and tippe(m); time.sleep(3); foto("scleiste_offen"); klick("SoundCloud-Player schließen"); time.sleep(1); pruefe("Leiste geht zu", not finde("SoundCloud: mehr")); heil("SoundCloud-Leiste insgesamt", n)
def zufall():
    """Wild herumtippen, auch mit zwei Fingern und Drehen. Allein aufgerufen (Fehlersuche) mit mehr Folgen."""
    adb("logcat -G 16M")          # sonst ist das Protokoll schneller voll, als man es lesen kann
    for saat in (7, 21, 99) + ((3, 5, 8, 13) if NUR else ()):
        adb("logcat -b crash -c"); adb(f"am start -n {PKG}/.MainActivity"); time.sleep(2); adb(f"monkey -p {PKG} -s {saat} --throttle 40 --pct-syskeys 0 --pct-anyevent 0 --pct-pinchzoom 8 --pct-rotation 2 -v 3000", 400); time.sleep(2)
        abst = run("adb logcat -d -b crash", 60); pruefe(f"3000 zufällige Eingaben ohne Absturz (Folge {saat})", PKG not in abst, abst[-1500:] if PKG in abst else "")
def staue(): return [z.split("STAU ", 1)[1] for z in run("adb logcat -d -s Mukke:W", 60).splitlines() if "STAU " in z]
def bericht():
    stau = [z.split("STAU ", 1)[1] for z in run("adb logcat -d -s Mukke:W", 60).splitlines() if "STAU " in z]; open(OUT + "/stau.txt", "w").write("\n".join(stau)); print(f"STAU {len(stau)} Einträge", flush=True)
    alle = [z for z in run("adb logcat -d", 60).splitlines() if "ANR in Window" in z and PKG in z]
    # „kein Fenster mit Fokus“: Das Testgerät wechselt schneller zwischen Startbildschirm und App, als es zeichnen kann; die App selbst steht dabei nicht (der Wächter hätte es gemeldet)
    haenger = [z for z in alle if "does not have a focused window" not in z or any("3000 ms" in x for x in stau)]; pruefe("Nie eingefroren", not haenger, " | ".join(haenger[:3])); merke("Fenster immer rechtzeitig da", not alle, f"{len(alle)}-mal gewartet, {len(stau)} Stau-Einträge")
    run(f"adb logcat -d > {OUT}/protokoll.txt", 60); t = open(OUT + "/protokoll.txt", errors="replace").read().splitlines(); open(OUT + "/protokoll.txt", "w").write("\n".join([z for z in t if "Mukke" in z or "AndroidRuntime" in z or PKG in z][-1500:]))
    fehler = [e for e in erg if not e[1]]
    with open(OUT + "/BERICHT.md", "w") as f:
        f.write(f"# Testbericht\n\n{len(erg) - len(fehler)} von {len(erg)} bestanden\n\n" + "\n".join(f"- {'✅' if o else '❌'} {n}" + (f" – `{i}`" if i else "") for n, o, i in erg) + "\n\nNur zur Kenntnis (fremde Seite, im Emulator nicht verlässlich):\n\n" + "\n".join(f"- {'✅' if o else '⚪'} {n}" for n, o, i in offen) + "\n\n" + "\n".join(f"![{p}]({p})" for p in fotos) + "\n")
    sys.exit(1 if fehler else 0)


try: main()
except Exception:
    import traceback
    traceback.print_exc(); foto("abbruch"); open(OUT + "/BERICHT.md", "w").write("Abbruch\n\n" + traceback.format_exc() + "\n" + "\n".join(map(str, erg))); run(f"adb logcat -d > {OUT}/protokoll.txt", 60); sys.exit(1)
