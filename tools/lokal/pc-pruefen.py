#!/usr/bin/env python3
"""Selbsttest des Windows-Programms mit künstlicher Musik und nachgebautem GitHub. Aufruf: pc-pruefen.py <java-Befehl …> ; Bilder landen in $AUS (Vorgabe /tmp/pc-bilder)."""
import base64, hashlib, http.server, json, os, shutil, subprocess, sys, tempfile, threading, time, urllib.parse, zipfile
sys.stdout.reconfigure(encoding="utf-8")
AUS = os.environ.get("AUS", os.path.join(tempfile.gettempdir(), "pc-bilder")); ORT = os.path.join(tempfile.gettempdir(), "pc-probe"); shutil.rmtree(ORT, True); shutil.rmtree(AUS, True); os.makedirs(AUS)
FF = os.environ.get("FFMPEG", "ffmpeg"); musik = os.path.join(ORT, "Musik")
def lied(ordner, datei, name, wer, album, nr, sek, ton, farbe, genre="Ambient"):
    o = os.path.join(musik, ordner); os.makedirs(o, exist_ok=True)
    b = os.path.join(ORT, "bild.jpg"); subprocess.run([FF, "-loglevel", "error", "-y", "-f", "lavfi", "-i", f"color={farbe}:s=600x600:d=1,drawbox=x=90:y=120:w=300:h=260:color=0xE9D7A5:t=24", "-frames:v", "1", b], check=True)
    subprocess.run([FF, "-loglevel", "error", "-y", "-f", "lavfi", "-i", f"sine=frequency={ton}:duration={sek}", "-i", b, "-map", "0", "-map", "1", "-disposition:v", "attached_pic", "-filter:a", "tremolo=f=2:d=0.8" if genre != "Ambient" else "tremolo=f=0.13:d=0.5", "-metadata", f"title={name}", "-metadata", f"artist={wer}", "-metadata", f"album={album}", "-metadata", f"track={nr}", "-metadata", f"genre={genre}", "-metadata", "date=2024", os.path.join(o, datei)], check=True)
for i, n in enumerate(["Abendnebel", "Größe des Waldes", "Tau"]): lied("Flächenreh/Nebelplatte", f"{i + 1:02d} {n}.mp3", n, "Flächenreh", "Nebelplatte", i + 1, 32, 220 + 40 * i, "0x561019")
for i, n in enumerate(["Morgenrot", "Zweitlied"]): lied("Klickgans/Testalbum", f"{n}.flac", n, "Klickgans", "Testalbum", i + 1, 30, 330 + 60 * i, "0xA85A2C", "Psytrance")
for i in range(8): lied(f"Band {i}/Platte {i}", f"Stück {i}.mp3", f"Stück {i}", f"Band {i}", f"Platte {i}", 1, 45, 200 + 25 * i, ["0x3E5A3C", "0xC9A961", "0x201812", "0xDE4F25"][i % 4], ["Techno", "Dub", "Hip-Hop", "Rock"][i % 4])
open(os.path.join(musik, "Flächenreh/Nebelplatte/01 Abendnebel.lrc"), "w", encoding="utf-8").write("[00:00.50]Erste Zeile aus dem Test\n[00:04.00]Zweite Zeile, sie läuft mit\n[00:09.00]Dritte Zeile mit Ä und ß\n")
folge = os.path.join(ORT, "folge.mp3"); subprocess.run([FF, "-loglevel", "error", "-y", "-f", "lavfi", "-i", "sine=frequency=300:duration=90", "-b:a", "64k", folge], check=True); folge = open(folge, "rb").read()
class Box:
    log = []; daten = 0; laut = 30; laeuft = False; taub = False; zuletzt = 0
    @staticmethod
    def holen(url):
        import urllib.request
        try:
            with urllib.request.urlopen(url, timeout=20) as r:
                while Box.laeuft:
                    b = r.read(4096)
                    if not b: break
                    Box.daten += len(b); Box.zuletzt = max(Box.zuletzt, max(b[1::2][:200] or [0]))
        except Exception as x: Box.log.append(f"Strom: {x}")
class Hub(http.server.BaseHTTPRequestHandler):
    d = {"geraet-handy.json": ("s1", json.dumps({"mukke": 1, "geraet": "handy", "name": "Handy", "e": {"liste/abc": [5, {"n": "Vom Handy", "t": [["bct:1", "Klickgans", "Morgenrot", 30], ["bct:2", "Nur", "Auf dem Handy", 99], ["", "Flächenreh", "Tau", 32]]}], "abo/http://127.0.0.1:PORT/feed.xml": [6, True], "herz/klickgans|morgenrot": [6, ["bct:1", "Klickgans", "Morgenrot", 30]], **{f"herz/fern{i}|lied{i}": [7, ["", f"Fern {i}", f"Lied {i}", 200]] for i in range(4000)}}}))}; n = 1
    def log_message(self, *a): pass
    def neu(self):
        if self.path.endswith("version-pc.json"): b = json.dumps({"versionCode": 999999, "versionName": "Probe-Update", "sha256": Hub.summe}).encode(); c = 200
        else: Hub.ab = int((self.headers.get("Range") or "bytes=0-")[6:].split("-")[0]); b = Hub.jar[Hub.ab:]; c = 206 if Hub.ab else 200
        self.send_response(c); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def raus(self, b, art="text/xml", c=200, **k):
        self.send_response(c); self.send_header("Content-Type", art); self.send_header("Content-Length", str(len(b)))
        for n, v in k.items(): self.send_header(n.replace("_", "-"), v)
        self.end_headers(); self.wfile.write(b)
    def box(self):
        import html, re
        if "/taub/" in self.path: Box.taub = self.path.endswith("1"); return self.raus(b"ok")
        if self.path.endswith("d.xml"): return self.raus(f"""<root><device><friendlyName>Testbox</friendlyName><serviceList><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/box/av</controlURL></service><service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/box/rc</controlURL></service></serviceList></device></root>""".encode())
        k = self.rfile.read(int(self.headers.get("Content-Length", 0) or 0)).decode(); was = self.headers.get("SOAPACTION", "").strip('"').split("#")[-1]; Box.log.append(was); innen = ""
        if was == "SetAVTransportURI": Box.url = html.unescape(re.search(r"<CurrentURI>(.*?)</CurrentURI>", k, re.S).group(1))
        if was == "Play" and not Box.laeuft and not Box.taub: Box.laeuft = True; threading.Thread(target=Box.holen, args=(Box.url,), daemon=True).start()
        if was == "Stop": Box.laeuft = False
        if was == "GetVolume": innen = f"<CurrentVolume>{Box.laut}</CurrentVolume>"
        if was == "SetVolume": Box.laut = int(re.search(r"<DesiredVolume>(\d+)", k).group(1))
        if was == "GetPositionInfo": n = max(0, Box.daten // 192000 - 1); innen = f"<RelTime>0:{n // 60:02d}:{n % 60:02d}</RelTime>"
        if was == "GetTransportInfo": innen = f"<CurrentTransportState>{'PLAYING' if Box.laeuft else 'STOPPED'}</CurrentTransportState>"
        self.raus(f"<s:Envelope><s:Body><u:{was}Response>{innen}</u:{was}Response></s:Body></s:Envelope>".encode())
    def tun(self):
        if self.path.startswith("/neu/"): return self.neu()
        if self.path.startswith("/box/"): return self.box()
        if self.path == "/log": return self.raus(json.dumps({"log": Box.log, "daten": Box.daten, "pegel": Box.zuletzt, "laut": Box.laut}).encode(), "application/json")
        if self.path == "/feed.xml":
            h = self.headers["Host"]; from email.utils import formatdate
            f = "".join(f"<item><title>Folge {n}</title><guid>f{n}</guid><pubDate>{formatdate(time.time() - i * 86400)}</pubDate><itunes:duration>90</itunes:duration><description>00:00 Anfang\n00:20 Mitte\n01:00 Schluss</description><enclosure url='http://{h}/ton/{n}.mp3' type='audio/mpeg' length='{len(folge)}'/></item>" for i, n in enumerate(["drei", "zwei", "eins"]))
            return self.raus(f"<?xml version='1.0' encoding='UTF-8'?><rss xmlns:itunes='http://www.itunes.com/dtds/podcast-1.0.dtd'><channel><title>Gänsefunk</title><itunes:author>Klickgans</itunes:author><description>Geschnatter</description>{f}</channel></rss>".encode())
        if self.path.startswith("/ton/"):
            r = self.headers.get("Range"); a, z = 0, len(folge) - 1
            if r: x = r[6:].split("-"); a = int(x[0] or 0); z = int(x[1]) if x[1] else z
            return self.raus(folge[a:z + 1], "audio/mpeg", 206 if r else 200, Accept_Ranges="bytes", **({"Content_Range": f"bytes {a}-{z}/{len(folge)}"} if r else {}))
        n = int(self.headers.get("Content-Length", 0) or 0); k = self.rfile.read(n).decode() if n else ""; x = urllib.parse.unquote(self.path.split("/contents/", 1)[1]) if "/contents/" in self.path else None; c = 200
        if x is None: b = b'{"private":true}'
        elif x == "": b = json.dumps([{"type": "file", "name": a, "sha": s[0]} for a, s in Hub.d.items()]).encode()
        elif self.command == "PUT": m = json.loads(k); Hub.n += 1; Hub.d[x] = (f"s{Hub.n}", base64.b64decode(m["content"]).decode()); b = json.dumps({"content": {"sha": f"s{Hub.n}"}}).encode()
        else: time.sleep(1.5); b = Hub.d[x][1].encode()
        self.send_response(c); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    do_GET = do_PUT = do_POST = tun
srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Hub); threading.Thread(target=srv.serve_forever, daemon=True).start()
Hub.d = {k: (v[0], v[1].replace("PORT", str(srv.server_address[1]))) for k, v in Hub.d.items()}
daten = os.path.join(ORT, "Daten"); os.makedirs(daten); json.dump({"ordner": musik, "breite": 1240, "hoehe": 800}, open(os.path.join(daten, "einstellungen.json"), "w", encoding="utf-8"))
jar = next((os.path.join(o, n) for o in [os.path.dirname(sys.argv[1]), os.path.join(os.path.dirname(sys.argv[1]), "app"), os.path.dirname(sys.argv[-1])] if os.path.isdir(o or ".") for n in ["Mukke-PC.jar", "mukke.jar"] if os.path.isfile(os.path.join(o, n))))
neu = os.path.join(ORT, "neu.jar")          # dieselbe Fassung mit höherer Nummer als angebotenes Update
with zipfile.ZipFile(jar) as a, zipfile.ZipFile(neu, "w", zipfile.ZIP_DEFLATED) as b:
    for n in a.namelist(): b.writestr(n, "name=Probe-Update\nnummer=999999\n" if n == "fassung.properties" else a.read(n))
Hub.jar = open(neu, "rb").read(); Hub.summe = hashlib.sha256(Hub.jar).hexdigest(); Hub.ab = 0
os.makedirs(os.path.join(daten, "programm")); open(os.path.join(daten, "programm", Hub.summe + ".teil"), "wb").write(Hub.jar[:700000])
adr = f"http://127.0.0.1:{srv.server_address[1]}"
def start(aus, *mehr):
    opt = [f"-Dmukke.daten={daten}", f"-Dmukke.pruefung={aus}", *mehr, "-Dfile.encoding=UTF-8"]; b = sys.argv[1:]; u = dict(os.environ)
    if b[0].endswith("Mukke.exe"): u["JAVA_TOOL_OPTIONS"] = " ".join(opt)
    else: b = b[:1] + opt + b[1:]
    try: c = subprocess.run(b, env=u, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=420).returncode
    except subprocess.TimeoutExpired: c = 99; print("FEHLER Programm hat sich nicht beendet")
    p = os.path.join(aus, "protokoll.txt"); t = open(p, encoding="utf-8", errors="replace").read() if os.path.isfile(p) else "FEHLER kein Protokoll\n"; print(t[-7000:]); return c, t
c1, t = start(AUS, f"-Dmukke.hub={adr}", f"-Dmukke.update={adr}/neu/")
e = [json.loads(v[1]) for k, v in Hub.d.items() if k.startswith("geraet-") and k != "geraet-handy.json"]
gut = bool(e) and any(k == "herz/flächenreh|größedeswaldes" for k in e[0]["e"]) and any(k.startswith("liste/") and v[1]["n"] == "Feuerabend" for k, v in e[0]["e"].items()); print(("OK     " if gut else "FEHLER ") + "Herzen und Playlist vom PC liegen fürs Handy bereit", "" if gut else str(e)[:600])
fort = Hub.ab == 700000; print(("OK     " if fort else "FEHLER ") + "Download wurde fortgesetzt statt neu begonnen", Hub.ab)
c2, _ = start(os.path.join(AUS, "neustart"), "-Dmukke.nurfassung=ja"); sys.exit(0 if c1 == 0 and c2 == 0 and gut and fort else 1)
