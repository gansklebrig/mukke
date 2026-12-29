#!/usr/bin/env python3
"""Selbsttest des SoundCloud-Bereichs am PC gegen eine nachgebaute Schnittstelle samt Anmeldung und Einbett-Player, mit echtem Browser. Aufruf: pc-soundcloud.py <java …>; Bilder in $AUS."""
import base64, hashlib, html, http.server, json, os, re, shutil, struct, subprocess, sys, tempfile, threading, time, urllib.parse, zlib
sys.stdout.reconfigure(encoding="utf-8")
AUS = os.environ.get("AUS", os.path.join(tempfile.gettempdir(), "pc-soundcloud-bilder")); ORT = os.path.join(tempfile.gettempdir(), "pc-soundcloud-probe"); shutil.rmtree(ORT, True); shutil.rmtree(AUS, True); os.makedirs(AUS); os.makedirs(ORT)
FF = os.environ.get("FFMPEG", "ffmpeg"); musik = os.path.join(ORT, "Musik"); os.makedirs(musik)
for i in range(3): subprocess.run([FF, "-loglevel", "error", "-y", "-f", "lavfi", "-i", f"sine=frequency={220 + 40 * i}:duration=60", "-metadata", f"title=Eigenes {i}", "-metadata", "artist=Ich", "-metadata", "album=Daheim", "-metadata", "genre=Dub", os.path.join(musik, f"{i}.mp3")], check=True)
WORTE = "Moos Funk Glut Tiefe Wasser Rost Farn Lichtung Nacht Zug Schwebe Hohl Raum Kreis Echo Nebel".split(); FARBEN = [(0xA8, 0x43, 0x1F), (0xC9, 0xA9, 0x61), (0x56, 0x10, 0x19), (0x56, 0x68, 0x3A), (0x3E, 0x5A, 0x3C), (0xE9, 0xD7, 0xA5), (0x7A, 0x3A, 0x20)]
def png(n):
    a, b = bytes(FARBEN[n % 7]), bytes(FARBEN[(n * 3 + 2) % 7]); z = b"".join(b"\0" + b"".join(b if ((x - 32) ** 2 + (y - 20 - n % 25) ** 2) // 90 % 3 == n % 3 else a for x in range(64)) for y in range(64))
    s = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d)); return b"\x89PNG\r\n\x1a\n" + s(b"IHDR", struct.pack(">IIBBBBB", 64, 64, 8, 2, 0, 0, 0)) + s(b"IDAT", zlib.compress(z)) + s(b"IEND", b"")
API_JS = """window.SC={Widget:function(id){var f=document.getElementById(id),h={},r={},n=0;addEventListener('message',function(e){if(e.source!==f.contentWindow)return;var m=JSON.parse(e.data);if(m.e)(h[m.e]||[]).forEach(function(c){c(m.d)});if(m.r)r[m.r]&&r[m.r](m.d)});
function s(w,a,c){var k=++n;if(c)r[k]=c;f.contentWindow.postMessage(JSON.stringify({w:w,a:a,r:c?k:0}),'*')}
return{bind:function(e,c){(h[e]=h[e]||[]).push(c)},play:function(){s('play')},pause:function(){s('pause')},toggle:function(){s('toggle')},setVolume:function(x){s('laut',x)},next:function(){s('next')},prev:function(){s('prev')},seekTo:function(x){s('seekTo',x)},getCurrentSound:function(c){s('sound',0,c)},getDuration:function(c){s('dauer',0,c)}}}};
SC.Widget.Events={READY:'ready',PLAY:'play',PAUSE:'pause',FINISH:'finish',ERROR:'error',PLAY_PROGRESS:'progress'};"""
PLAYER = """<body style="margin:0;background:#f2f2f2;font:16px sans-serif"><div style="padding:20px"><b>Nachgebauter SoundCloud-Player</b><p id=t></p></div><script>
var u=new URLSearchParams(location.search).get('url'),liste=/sets|playlists/.test(u),i=0,ms=0,an=false;function n(){return liste?'Listentitel '+(i+1):'Titel '+u.split('/').pop()}
function e(x,d){parent.postMessage(JSON.stringify({e:x,d:d}),'*')}function an_(){an=true;fetch('/spielt?'+encodeURIComponent(n()));e('play')}function aus(){an=false;e('pause')}
addEventListener('message',function(z){var m=JSON.parse(z.data),r=null;if(m.w=='play')an_();if(m.w=='pause')aus();if(m.w=='toggle')an?aus():an_();if(m.w=='next'){i++;ms=0;an_()}if(m.w=='prev'){i--;ms=0;an_()}if(m.w=='seekTo')ms=m.a;if(m.w=='laut')fetch('/laut?'+m.a);if(m.w=='sound')r={title:n(),user:{username:'Reh'}};if(m.w=='dauer')r=200000;if(m.r)parent.postMessage(JSON.stringify({r:m.r,d:r}),'*')});
setInterval(function(){document.getElementById('t').textContent=n()+' '+Math.floor(ms/1000);if(an){ms+=200;e('progress',{currentPosition:ms})}},200);setTimeout(function(){e('ready');if(/kaputt/.test(u))e('error');else an_()},400)</script>"""
class Sc(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"; log = []; gesendet = []; frage = {}; codes = {}; tokens = set(); erneuern = "r0"; nr = 0; was = "ok"; art = "form"; ablehnen = False; fremd = 0
    def log_message(self, *a): pass
    def raus(self, b, c=200, art=None, kopf=()):
        if isinstance(b, (dict, list)): b = json.dumps(b); art = "application/json"
        if isinstance(b, str): b = b.encode()
        self.send_response(c); self.send_header("Content-Type", art or "text/html; charset=utf-8"); self.send_header("Content-Length", str(len(b)))
        for k, v in kopf: self.send_header(k, v)
        self.end_headers(); self.wfile.write(b)
    def lied(self, i, von=3, **k): i = int(i); return {"kind": "track", "urn": f"soundcloud:tracks:{i}", "title": f"{WORTE[i % 16]} {WORTE[i // 16 % 16].lower()} {i}", "duration": 200000 + i % 90 * 1000, "sharing": "public", "access": "playable", "artwork_url": f"{B}/bild/{i % 40}-large.jpg", "permalink_url": f"https://soundcloud.com/x/t{i}", "user": {"username": f"{WORTE[von % 16]}reh", "urn": f"soundcloud:users:{von}", "permalink_url": f"https://soundcloud.com/u{von}"}, **k}
    def person(self, i): return {"kind": "user", "urn": f"soundcloud:users:{i}", "username": f"{WORTE[i % 16]}reh", "full_name": "", "track_count": 12 + i, "avatar_url": f"{B}/bild/{i % 40}-large.jpg", "permalink_url": f"https://soundcloud.com/u{i}"}
    def liste(self, i, name=None): return {"kind": "playlist", "urn": f"soundcloud:playlists:{i}", "title": name or f"Sammlung {i}", "sharing": "public", "track_count": 7, "artwork_url": f"{B}/bild/{i % 40}-large.jpg", "permalink_url": f"https://soundcloud.com/x/sets/s{i}", "user": {"username": "Ich", "urn": "soundcloud:users:1", "permalink_url": "https://soundcloud.com/ich"}}
    def tun(self):
        p = urllib.parse.urlparse(self.path); q = dict(urllib.parse.parse_qsl(p.query)); n = int(self.headers.get("Content-Length", 0) or 0); k = self.rfile.read(n).decode() if n else ""; w = p.path; Sc.log.append(f"{self.command} {urllib.parse.unquote(self.path)}")
        if w.startswith("/steuer/"): x = w[8:]; Sc.tokens = set() if x == "ablauf" else Sc.tokens; Sc.erneuern = "weg" if x == "rauswurf" else Sc.erneuern; Sc.was = x; return self.raus("ok")
        if w == "/log": return self.raus({"log": Sc.log, "gesendet": Sc.gesendet})
        if w.startswith("/bild/"): return self.raus(png(int(re.search(r"\d+", w)[0])), art="image/png")
        if w == "/player/api.js": return self.raus(API_JS, art="text/javascript")
        if w == "/player/": return self.raus(PLAYER)
        if w in ("/spielt", "/laut"): return self.raus("ok")
        if w == "/authorize":
            assert q["redirect_uri"] == "mukke://soundcloud" and q["code_challenge_method"] == "S256" and q["client_id"] == "meine-id"; Sc.frage = q; rueck = "mukke://soundcloud?" + urllib.parse.urlencode({"code": "c&1", "state": q["state"]}); Sc.codes["c&1"] = q["code_challenge"]
            if Sc.was == "nein": return self.raus("", 302, kopf=[("Location", "mukke://soundcloud?error=access_denied&state=" + q["state"])])
            if Sc.was == "js": return self.raus(f"<html>Verbinden<script>setTimeout(()=>location.href={json.dumps(rueck)},1200)</script></html>")
            if "sitzung=ja" not in (self.headers.get("Cookie") or ""): return self.raus("<html><body style='font-family:sans-serif'><h2>SoundCloud (nachgebaut)</h2><form method=post action='/sign-in'><input name=u><input type=password name=p value='KENNWORT-XY'><button>Continue</button></form><script>setTimeout(()=>document.forms[0].submit(),1800)</script></body></html>")
            return self.raus("", 302, kopf=[("Location", rueck)])
        if w == "/sign-in": return self.raus("", 303, kopf=[("Set-Cookie", "sitzung=ja; Path=/; Max-Age=9999; HttpOnly"), ("Location", "/authorize?" + urllib.parse.urlencode(Sc.frage))])
        if w == "/oauth/token":
            f = dict(urllib.parse.parse_qsl(k)); gut = f.get("client_id") == "meine-id" and f.get("client_secret") == "GEHEIM-123"
            if f["grant_type"] == "authorization_code": gut = gut and Sc.codes.pop(f["code"], None) == base64.urlsafe_b64encode(hashlib.sha256(f["code_verifier"].encode()).digest()).rstrip(b"=").decode()
            else: gut = gut and f["refresh_token"] == Sc.erneuern
            if not gut: return self.raus({"error": "invalid_grant"}, 401)
            Sc.nr += 1; Sc.erneuern = f"ERNEUERN-{Sc.nr}"; t = f"ZUGANG-{Sc.nr}"; Sc.tokens = {t}; return self.raus({"access_token": t, "refresh_token": Sc.erneuern, "expires_in": 3600})
        if (self.headers.get("Authorization") or "")[6:] not in Sc.tokens: return self.raus({}, 401)
        if Sc.was == "429": return self.raus({}, 429)
        if Sc.was == "kaputt": return self.raus("<html>Wartung")
        ab = int(q.get("ab", 0)); weiter = lambda bis: None if ab + 50 >= bis else f"{B}{w}?" + urllib.parse.urlencode({**q, "ab": ab + 50}); h = int(hashlib.md5((w + q.get("q", "") + q.get("genres", "")).encode()).hexdigest()[:6], 16)
        time.sleep(0.05)
        if w == "/me": return self.raus({"username": "Gansklebrig"})
        if w == "/disconnect": Sc.tokens = set(); return self.raus("", 204)
        if w in ("/tracks",) or w.endswith("/related"): return self.raus({"collection": [self.lied(10000 + (h + ab + i) % 900000, 3 + i % 9) for i in range(50)], "next_href": weiter(500)})
        if w == "/me/feed/tracks": return self.raus({"collection": [{"type": "track", "created_at": "x", "origin": self.lied(5000 + ab + i, 4)} for i in range(50)] + [{"type": "track", "origin": None}], "next_href": weiter(200)})
        if w == "/me/recently-played/tracks": return self.raus({"collection": [self.lied(600 + i) for i in range(12)]})
        if w == "/me/likes/tracks": return self.raus({"collection": [self.lied(700 + ab + i, access="blocked" if i == 5 else "playable") for i in range(50)], "next_href": weiter(150)})
        if w == "/me/tracks": return self.raus({"collection": [self.lied(41, 1), self.lied(42, 1, sharing="private", secret_uri="https://api.soundcloud.com/tracks/42?secret_token=s-abc"), self.lied(43, 1, sharing="private")]})
        if w == "/me/followings": return self.raus({"collection": [self.person(i) for i in range(2, 20)]})
        if w == "/users": return self.raus({"collection": [self.person(i) for i in range(30, 60)]})
        if w == "/me/playlists": return self.raus({"collection": [self.liste(1), self.liste(2)]})
        if w == "/playlists" and self.command == "GET" or w == "/me/likes/playlists": return self.raus({"collection": [self.liste(20 + i) for i in range(5)]})
        if re.fullmatch(r"/users/soundcloud:users:\d+/tracks|/playlists/soundcloud:playlists:\d+/tracks", w): return self.raus({"collection": [self.lied(800 + i, 7) for i in range(7)]})
        if w.startswith("/playlists") and self.command in ("POST", "PUT"): Sc.gesendet.append((self.command, w, json.loads(k))); return self.raus({**self.liste(99, "Mukke Warteschlange"), "sharing": "private", "secret_uri": "https://api.soundcloud.com/playlists/99?secret_token=s-xyz"}, 201)
        Sc.fremd += self.command != "GET"; self.raus({}, 404)
    do_GET = do_POST = do_PUT = do_DELETE = tun
class Srv(http.server.ThreadingHTTPServer):
    daemon_threads = True
    def handle_error(self, *a): pass
srv = Srv(("127.0.0.1", 0), Sc); B = f"http://127.0.0.1:{srv.server_address[1]}"; threading.Thread(target=srv.serve_forever, daemon=True).start()
daten = os.path.join(ORT, "Daten mit Leerzeichen"); os.makedirs(daten); json.dump({"ordner": musik, "breite": 1320, "hoehe": 860, "laut": 0, "analyse": False}, open(os.path.join(daten, "einstellungen.json"), "w", encoding="utf-8"))
def reste():
    if os.name == "nt": t = subprocess.run(["powershell", "-NoProfile", "-Command", "Get-CimInstance Win32_Process | Where-Object { $_.Name -in 'msedge.exe','chrome.exe' } | ForEach-Object { $_.CommandLine }"], capture_output=True, text=True, errors="replace").stdout
    else: t = subprocess.run(["ps", "axww", "-o", "args"], capture_output=True, text=True).stdout
    return [z for z in t.splitlines() if "--user-data-dir=" in z and daten in z]
def start(aus, teil, *mehr):
    os.makedirs(aus, exist_ok=True); opt = [f"-Dmukke.daten={daten}", f"-Dmukke.pruefung={aus}", f"-Dmukke.bcprobe={teil}", "-Dmukke.bandcamp=http://127.0.0.1:9", "-Dfile.encoding=UTF-8", *mehr]; b = sys.argv[1:]; u = dict(os.environ)
    if b[0].endswith("Mukke.exe"): u["JAVA_TOOL_OPTIONS"] = " ".join(f'"{o}"' for o in opt)
    else: b = b[:1] + opt + b[1:]
    try: c = subprocess.run(b, env=u, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=300).returncode
    except subprocess.TimeoutExpired: c = 99; print("FEHLER Programm hat sich nicht beendet")
    p = os.path.join(aus, "protokoll.txt"); t = open(p, encoding="utf-8", errors="replace").read() if os.path.isfile(p) else "FEHLER kein Protokoll\n"; print(t[-14000:], flush=True); return c
schlecht = 0
def pruefe(n, ok, i=""):
    global schlecht; schlecht += not ok; print(("OK     " if ok else "FEHLER ") + n, i if not ok else "", flush=True)
schlecht += start(AUS, "wolke", f"-Dmukke.soundcloud={B}") != 0; time.sleep(3); pruefe("Nach dem Beenden kein Browser übrig", not reste(), reste()[:2])
pruefe("Nur die eigene Spielfolge geschrieben", Sc.gesendet and all(g[1] in ("/playlists", "/playlists/soundcloud:playlists:99") and g[2]["playlist"]["sharing"] == "private" for g in Sc.gesendet) and not Sc.fremd, Sc.gesendet[:2]); pruefe("Nie einen Ton-Strom geholt", not [z for z in Sc.log if "/streams" in z or "/preview" in z])
funde = [(os.path.relpath(os.path.join(o, f), daten), w) for o, _, l in os.walk(daten) if "browser" not in os.path.relpath(o, daten) for f in l for w in (b"GEHEIM-123", b"ERNEUERN-", b"ZUGANG-", b"KENNWORT-XY") if w in open(os.path.join(o, f), "rb").read()]
if os.name != "nt": funde = [x for x in funde if x[0] != "soundcloud"]          # verschlüsseln kann nur Windows; sonst darf es wenigstens nur der Nutzer lesen
prot = open(os.path.join(AUS, "protokoll.txt"), encoding="utf-8", errors="replace").read(); pruefe("Kein Geheimnis im Klartext, weder in Dateien noch im Protokoll", not funde and not re.search("GEHEIM-123|ERNEUERN-|ZUGANG-|KENNWORT-XY|state=", prot), funde)
if os.environ.get("ECHT"): c = start(os.path.join(AUS, "echt"), "wolke-echt"); print("MERKE  echter SoundCloud-Player:", "alles wie erwartet" if c == 0 else "Abweichungen, siehe oben")
print("alles bestanden" if not schlecht else f"{schlecht} fehlgeschlagen"); sys.exit(1 if schlecht else 0)
