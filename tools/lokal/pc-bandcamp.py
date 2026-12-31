#!/usr/bin/env python3
"""Selbsttest des Bandcamp-Bereichs am PC gegen ein nachgebautes Bandcamp auf 127.0.0.1, mit echtem Browser (Edge/Chrome). Aufruf: pc-bandcamp.py <java …>; Bilder in $AUS."""
import hashlib, html, http.server, io, json, os, re, shutil, subprocess, sys, tempfile, threading, time, urllib.parse, zipfile
sys.stdout.reconfigure(encoding="utf-8")
AUS = os.environ.get("AUS", os.path.join(tempfile.gettempdir(), "pc-bandcamp-bilder")); ORT = os.path.join(tempfile.gettempdir(), "pc-bandcamp-probe"); shutil.rmtree(ORT, True); shutil.rmtree(AUS, True); os.makedirs(AUS); os.makedirs(ORT)
FF = os.environ.get("FFMPEG", "ffmpeg"); musik = os.path.join(ORT, "Musik"); ziel = os.path.join(ORT, "Geladen")
def lied(datei, name, wer, album, nr, sek=40, ton=220, genre="Dub"):
    os.makedirs(os.path.dirname(datei), exist_ok=True); subprocess.run([FF, "-loglevel", "error", "-y", "-f", "lavfi", "-i", f"sine=frequency={ton}:duration={sek}", "-filter:a", "tremolo=f=2:d=0.8", "-metadata", f"title={name}", "-metadata", f"artist={wer}", "-metadata", f"album={album}", "-metadata", f"track={nr}", "-metadata", f"genre={genre}", datei], check=True); return open(datei, "rb").read()
for i, n in enumerate(["Abendnebel", "Größe des Waldes", "Tau"]): lied(os.path.join(musik, "Flächenreh", "Nebelplatte", f"{i + 1:02d} {n}.mp3"), n, "Flächenreh", "Nebelplatte", i + 1, 40, 200 + 40 * i)
for i in range(5): lied(os.path.join(musik, f"Band {i}", "Einzeln", f"Stück {i}.mp3"), f"Stück {i}", f"Band {i}", "Einzeln", 1, 30, 300 + 30 * i, "Ambient")
TON = lied(os.path.join(ORT, "ton.mp3"), "Ton", "x", "y", 1, 40, 260)
MARKEN = [["electronic", "Dub", "Dub Techno", "Berlin"], ["Psytrance", "Goa", "München"], ["Ambient", "Drone", "Handpan", "Freiburg"], ["Tekk", "Hardtek", "Leipzig"], ["Dub", "Reggae", "Köln"]]
WORTE = "Moos Funk Glut Tiefe Wasser Rost Farn Lichtung Nacht Zug Schwebe Hohl Raum Kreis Echo Nebel Obertöne Zeitlupe Stein Welle".split()
class A:                                        # die Käufe
    def __init__(s, nr): s.nr = 1000 + nr; s.name = "Nebelplatte" if nr == 1 else f"{WORTE[nr % 20]}{WORTE[nr * 7 % 20].lower()}"; s.wer = "Flächenreh" if nr == 1 else f"{WORTE[nr * 3 % 20]}geister {nr % 9}"; s.marken = MARKEN[nr % 5]; s.einzeln = nr == 4; s.slug = f"a{s.nr}"; s.haus = f"/haus{nr % 9}"; s.host = "127.0.0.1" if nr % 2 == 0 else "localhost"
    def lieder(s): return ["Abendnebel", "Größe des Waldes", "Tau"] if s.nr == 1001 else [s.name] if s.einzeln else [f"{s.name} Teil {i}" for i in range(1, 5)]
KAUF = [A(i) for i in range(int(os.environ.get("KAEUFE", "36")))]; NACH = {a.slug: a for a in KAUF}
def zipdatei(a):
    b = io.BytesIO()
    with zipfile.ZipFile(b, "w") as z:
        for i, n in enumerate(a.lieder()): p = os.path.join(ORT, "z.mp3"); z.writestr(f"{a.wer} - {a.name} - {i + 1:02d} {n}.mp3", lied(p, n, a.wer, a.name, i + 1, 40, 240 + 30 * i))
        z.writestr("../../boese.mp3", TON[:4000]); z.writestr("cover.jpg", b"\xff\xd8\xff")
    return b.getvalue()
class Bc(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"; log = []; was = "ok"; abbrechen = True; zips = {}; ranges = []
    def log_message(self, *a): pass
    def raus(self, b, art="text/html; charset=utf-8", c=200, kopf=()):
        if isinstance(b, (dict, list)): b = json.dumps(b); art = "application/json"
        if isinstance(b, str): b = b.encode()
        self.send_response(c); self.send_header("Content-Type", art); self.send_header("Content-Length", str(len(b)))
        for k, v in kopf: self.send_header(k, v)
        self.end_headers()
        if self.command != "HEAD": self.wfile.write(b)
    @property
    def angemeldet(self): return "identity=geheim" in (self.headers.get("Cookie") or "")
    def stueck(self, daten, art):
        r = self.headers.get("Range"); a = 0
        if r: a = int(r[6:].split("-")[0] or 0); Bc.ranges.append((self.path, a))
        if a >= len(daten): return self.raus(b"", c=416)
        self.raus(daten[a:], art, 206 if r else 200, [("Accept-Ranges", "bytes")] + ([("Content-Range", f"bytes {a}-{len(daten) - 1}/{len(daten)}")] if r else []))
    def album(self, titel, wer, marken, lieder, strom, v0):
        d = {"artist": wer, "id": 1, "item_type": "album", "album_release_date": "01 Jan 2020 00:00:00 GMT", "trackinfo": [{"track_id": nr, "track_num": i + 1, "title": n, "duration": 40.0, "file": {**({"mp3-v0": f"{B}/strom/{strom}-{nr}-v0"} if v0 else {}), "mp3-128": f"{B}/strom/{strom}-{nr}"}} for i, (nr, n) in enumerate(lieder)]}
        self.raus(f'<html><title>{titel}</title><script data-tralbum="{html.escape(json.dumps(d))}"></script>' + "".join(f'<a class="tag" href="x">{m}</a>' for m in marken) + "</html>")
    def tun(self):
        n = int(self.headers.get("Content-Length", 0) or 0); k = self.rfile.read(n).decode() if n else ""; p = urllib.parse.unquote(self.path); Bc.log.append((p, "Headless" in (self.headers.get("User-Agent") or ""), self.headers.get("User-Agent") or ""))
        if p.startswith("/steuer/"): Bc.was = p[8:]; return self.raus("ok")
        if p == "/log": return self.raus({"log": [x[0] for x in Bc.log], "browser": [x[0] for x in Bc.log if "Mozilla" in x[2]], "ranges": Bc.ranges, "kennung": sorted({x[2] for x in Bc.log if "Mozilla" not in x[2]})})
        if p == "/robots.txt": return self.raus("User-agent: *", "text/plain")
        if Bc.was == "429": return self.raus("langsam", c=429)
        if Bc.was == "kaputt": return self.raus("<html>Wartung</html>")
        if Bc.was == "pruefung" and "mensch=1" not in (self.headers.get("Cookie") or "") and "Mozilla" in (self.headers.get("User-Agent") or ""):
            # Der „Mensch“ löst die Prüfung nur im sichtbaren Fenster
            return self.raus("<html><title>Client Challenge</title><div id=_fs-ch-1>Bist du ein Mensch?</div><script>if(!navigator.userAgent.includes('Headless'))setTimeout(()=>{document.cookie='mensch=1;path=/;max-age=9999';location.href='/'},1500)</script></html>")
        if p == "/": return self.raus("<html>Bandcamp</html>")
        if p == "/login": return self.raus("<html><body style='font-family:sans-serif'><h2>Log in</h2><form method=post action=/login><input name=u><input name=p type=password><button>Log in</button></form><script>setTimeout(()=>document.forms[0].submit(),2500)</script></body></html>") if self.command == "GET" else self.raus("", c=303, kopf=[("Set-Cookie", "identity=geheim; Path=/; Max-Age=99999; HttpOnly"), ("Location", "/")])
        if p == "/mail?t=einmal": return self.raus("", c=303, kopf=[("Set-Cookie", "identity=geheim; Path=/; Max-Age=99999; HttpOnly"), ("Location", "/")])
        if p == "/api/fan/2/collection_summary": return self.raus({"fan_id": 4242, "collection_summary": {"username": "gans"}} if self.angemeldet else {"error": True, "error_message": "must be logged in"})
        if p == "/api/discover/1/discover_web":
            f = json.loads(k); t = "-".join(f["tag_norm_names"]); s = 0 if f["cursor"] == "*" else int(f["cursor"]); assert f["slice"] in ("new", "top", "rand") and f["include_result_types"] == ["a", "s"]
            def fund(i): h = int(hashlib.md5(f"{t}{f['slice']}{i}".encode()).hexdigest()[:8], 16); return {"itemId": 5_000_000 + h % 90_000_000, "resultType": "a", "title": f"{WORTE[h % 20]} {WORTE[h // 20 % 20].lower()}", "itemUrl": f"{B}/fremd/album/{h}?from=discover_page", "primaryImage": {"imageId": 1 + h % 40, "isArt": True}, "albumArtist": None, "bandName": f"{WORTE[h // 400 % 20]}kollektiv", "releaseDate": "2026-12-20 00:00:00 UTC"}
            a = KAUF[7]; l = [fund(i) for i in range(s, s + f["size"])]; l[3] = {**l[3], "itemId": a.nr, "title": a.name, "bandName": a.wer}; time.sleep(0.05); return self.raus({"results": l, "result_count": 9999, "cursor": str(s + f["size"]) if s < 4000 else None})
        if p == "/api/bcsearch_public_api/1/autocomplete_elastic": return self.raus({"auto": {"results": [{"type": "a", "id": 77_000_000 + i, "art_id": 1 + i, "name": f"Fund {i}", "band_name": "Suchband", "item_url_path": f"{B}/fremd/album/{i}"} for i in range(9)] + [{"type": "b", "id": 88, "img_id": 5, "name": "Suchband", "item_url_root": f"{B.replace('127.0.0.1', 'localhost')}/haus1"}]}})
        if p.startswith("/fremd/album/"): return self.album("Fremd", "Fremde", ["Dub", "Ambient", "Wien"], [(990000 + i, f"Fremdes Lied {i}") for i in range(6)], "fremd", False)
        if p.startswith("/EmbeddedPlayer/"): return self.raus("<html><title>Player</title><body style='background:#0b0a08;color:#c9a961;font:20px sans-serif'><div id=big_play_button>Play</div><ol>" + "".join(f"<li><span>{i}.</span> <a href='#' onclick='los({i - 1});return false'><span>Probelied {i}</span></a></li>" for i in (1, 2, 3)) + "</ol><script>var a;function los(i){if(!a){a=document.createElement('audio');document.body.appendChild(a);a.onended=function(){los(k+1)}};var L=document.querySelectorAll('li');if(!L[i])return;k=i;L.forEach(function(x,j){x.className=j==i?'currenttrack':''});a.src='/strom/fremd-'+i;a.play()};var k=0;document.getElementById('big_play_button').onclick=function(){los(0)}</script></body></html>") if "=404/" not in p else self.raus("<html><body>Sorry, this track or album is not available.</body></html>")
        m = re.fullmatch(r"(/haus\d+)/(music|album/(\w+))", p)
        if m and m[2] == "music": return self.raus(f'<meta property="og:site_name" content="Haus"><ol>' + "".join(f'<li data-item-id="album-{x}" class="x"><a href="/album/{s}"><img src="https://f4.bcbits.com/img/a{3 + j:010d}_2.jpg"><p class="title">{t}</p></a></li>' for j, (x, s, t) in enumerate([(660000 + int(m[1][5:]), "frisch", "Ganz frisch")] + [(a.nr, a.slug, a.name) for a in KAUF if a.haus == m[1]])) + "</ol>")
        if m and m[3] == "frisch": d = {"current": {"title": "Ganz frisch"}, "album_release_date": time.strftime("%d %b %Y 00:00:00 GMT", time.gmtime(time.time() + 86400 * 9))}; return self.raus(f'<script data-tralbum="{html.escape(json.dumps(d))}"></script>')
        if m: a = NACH[m[3]]; return self.album(a.name, a.wer, a.marken, [(a.nr * 100 + i, n) for i, n in enumerate(a.lieder())], a.slug, self.angemeldet)
        if p.startswith("/strom/"): return self.stueck(TON, "audio/mpeg")
        if p.startswith("/statdownload/"): return self.raus(json.dumps({"download_url": f"{B}/datei/" + p[14:]}), "text/javascript")
        if p.startswith("/datei/"):
            nr = int(p.split("/")[-1]); a = NACH[f"a{nr}"]; b = Bc.zips.get(nr) or (TON if a.einzeln else zipdatei(a)); Bc.zips[nr] = b
            if Bc.abbrechen and not a.einzeln:
                Bc.abbrechen = False; self.send_response(200); self.send_header("Content-Type", "application/zip"); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b[:len(b) // 2]); self.wfile.flush(); self.close_connection = True; self.connection.close(); return
            return self.stueck(b, "application/octet-stream")
        if not self.angemeldet: return self.raus({"error": True}, c=401)
        if p == "/api/fancollection/1/collection_items":
            s = json.loads(k)["older_than_token"]; i = 0 if "::a::" in s else int(s[1:]) + 1; l = KAUF[i:i + 20]
            return self.raus({"items": [{"item_id": a.nr, "band_name": a.wer, "item_title": a.name, "item_type": "track" if a.einzeln else "album", "tralbum_id": a.nr, "sale_item_type": "p", "sale_item_id": a.nr, "item_art_id": 1 + a.nr % 40, "purchased": time.strftime("%d %b %Y 10:00:00 GMT", time.gmtime(1790000000 - 864000 * (a.nr - 1000))), "item_url": f"http://{a.host}:{PORT}{a.haus}/album/{a.slug}", "token": f"t{a.nr - 1000}"} for a in l], "more_available": i + 20 < len(KAUF), "redownload_urls": {f"p{a.nr}": f"{B}/download?id={a.nr}" for a in l}})
        if p == "/api/fancollection/1/hidden_items": return self.raus({"items": []})
        if p == "/api/fan_collection/1/playlists": return self.raus({"items": [{"itemId": 77, "title": "Feuerinsel", "itemUrl": f"{B}/gans/playlist/77"}]})
        if p == "/gans/playlist/77": d = {"appData": {"playlistId": 77, "tracks": [{"id": KAUF[i].nr * 100, "title": KAUF[i].lieder()[0], "artistName": KAUF[i].wer, "album": {"id": KAUF[i].nr, "title": KAUF[i].name}} for i in (2, 5, 9)] + [{"id": 31337, "title": "Nicht gekauft", "artistName": "Fremde", "album": {"id": 31, "title": "Fremd"}}]}}; return self.raus(f'<div id="PlaylistPage" data-blob="{html.escape(json.dumps(d))}"></div>')
        if p.startswith("/download?"): nr = int(re.search(r"\d+", p)[0]); d = {"digital_items": [{"item_id": nr, "downloads": {"mp3-320": {"url": f"{B}/download/album/mp3-320/{nr}"}, "flac": {"url": f"{B}/download/album/flac/{nr}"}}}]}; return self.raus(f'<div id="pagedata" data-blob="{html.escape(json.dumps(d))}"></div>')
        self.raus("nichts", c=404)
    do_GET = do_POST = do_HEAD = tun
class Srv(http.server.ThreadingHTTPServer):
    daemon_threads = True
    def handle_error(self, *a): pass
srv = Srv(("127.0.0.1", 0), Bc); PORT = srv.server_address[1]; B = f"http://127.0.0.1:{PORT}"; threading.Thread(target=srv.serve_forever, daemon=True).start()
daten = os.path.join(ORT, "Daten mit Leerzeichen"); os.makedirs(daten); json.dump({"ordner": musik, "breite": 1320, "hoehe": 860, "laut": 10, "bcOrdner": ziel}, open(os.path.join(daten, "einstellungen.json"), "w", encoding="utf-8"))
def reste():
    if os.name == "nt": t = subprocess.run(["powershell", "-NoProfile", "-Command", "Get-CimInstance Win32_Process | Where-Object { $_.Name -in 'msedge.exe','chrome.exe' } | ForEach-Object { $_.CommandLine }"], capture_output=True, text=True, errors="replace").stdout
    else: t = subprocess.run(["ps", "axww", "-o", "args"], capture_output=True, text=True).stdout
    return [z for z in t.splitlines() if "--user-data-dir=" in z and daten in z]
def start(aus, teil, *mehr):
    os.makedirs(aus, exist_ok=True); opt = [f"-Dmukke.daten={daten}", f"-Dmukke.pruefung={aus}", f"-Dmukke.bcprobe={teil}", f"-Dmukke.bandcamp={B}", "-Dmukke.bctakt=150", "-Dmukke.browserruhe=4", "-Dfile.encoding=UTF-8", *mehr]; b = sys.argv[1:]; u = dict(os.environ)
    if b[0].endswith("Mukke.exe"): u["JAVA_TOOL_OPTIONS"] = " ".join(f'"{o}"' for o in opt)
    else: b = b[:1] + opt + b[1:]
    try: c = subprocess.run(b, env=u, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=420).returncode
    except subprocess.TimeoutExpired: c = 99; print("FEHLER Programm hat sich nicht beendet")
    p = os.path.join(aus, "protokoll.txt"); t = open(p, encoding="utf-8", errors="replace").read() if os.path.isfile(p) else "FEHLER kein Protokoll\n"; print(t[-14000:], flush=True); return c
schlecht = 0
def pruefe(n, ok, i=""):
    global schlecht; schlecht += not ok; print(("OK     " if ok else "FEHLER ") + n, i if not ok else "", flush=True)
if os.environ.get("TEIL"): sys.exit(start(os.path.join(AUS, "teil"), os.environ["TEIL"]))
c = start(AUS, "alles"); schlecht += c != 0; time.sleep(3); pruefe("Nach dem Beenden kein Browser übrig", not reste(), reste()[:2])
pruefe("Mukke streamt Fremdes nie selbst, nur Bandcamps Player", not [x for x in Bc.log if x[0].startswith("/strom/fremd") and "Mozilla" not in x[2]]); pruefe("Pfade im Zip brechen nicht aus", not [d for d, _, f in os.walk(ORT) if "boese.mp3" in f and "Geladen" not in d])
Bc.was = "ok"; c = start(os.path.join(AUS, "absturz"), "absturz"); time.sleep(4); pruefe("Absturz: Browser lief", c == 7, c); pruefe("Nach einem Absturz kein Browser übrig", not reste(), reste()[:2])
alles = open(os.path.join(AUS, "protokoll.txt"), encoding="utf-8", errors="replace").read() + "".join(open(os.path.join(daten, f), encoding="utf-8", errors="replace").read() for f in os.listdir(daten) if f.endswith(".json")); pruefe("Cookie steht nirgends bei Mukke", "geheim" not in alles)
if os.environ.get("ECHT"):                      # fremde Seite: Ergebnis nur melden, nie daran scheitern
    B = "https://bandcamp.com"; c = start(os.path.join(AUS, "echt"), "echt"); print("MERKE  echtes Bandcamp:", "alles wie erwartet" if c == 0 else "Abweichungen, siehe oben")
print("alles bestanden" if not schlecht else f"{schlecht} fehlgeschlagen"); sys.exit(1 if schlecht else 0)
