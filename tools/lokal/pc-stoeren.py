#!/usr/bin/env python3
"""Störtest des Windows-Programms: kaputte und seltsame Dateien, beschädigte eigene Daten, wilde Bedienung. Aufruf: pc-stoeren.py <java …>"""
import json, os, shutil, subprocess, sys, tempfile
sys.stdout.reconfigure(encoding="utf-8")
ORT = os.path.join(tempfile.gettempdir(), "pc-stoer"); shutil.rmtree(ORT, True); musik = os.path.join(ORT, "Musik"); AUS = os.path.join(ORT, "aus"); daten = os.path.join(ORT, "Daten"); os.makedirs(daten); FF = os.environ.get("FFMPEG", "ffmpeg")
def lied(o, d, n, sek=25, ton=300):
    os.makedirs(os.path.join(musik, o), exist_ok=True); subprocess.run([FF, "-loglevel", "error", "-y", "-f", "lavfi", "-i", f"sine=frequency={ton}:duration={sek}", "-metadata", f"title={n}", "-metadata", f"artist={o.split('/')[0]}", "-metadata", f"album={o.split('/')[-1]}", os.path.join(musik, o, d)], check=True)
for i in range(3): lied("Flächenreh/Nebelplatte", f"{i + 1} Lied {i}.mp3", f"Lied {i}", 30, 200 + 50 * i)
for i in range(30): lied(f"Band {i % 7}/Platte {i % 11}", f"{i}.mp3", f"Stück {i}", 12, 150 + 20 * i)
lied("Sonder & Zeichen %TEMP% ! ^/A'b (c) [d]", "100% & laut! 'x' ^ ; = , ~.mp3", "Laut & 100% !"); lied("Emoji", "Ente 🦆 ひらがな.flac", "Ente 🦆"); lied("Opfer", "opfer.mp3", "Opfer"); lied("Lang", "x" * 150 + ".mp3", "Langer Name")
k = os.path.join(musik, "kaputt"); os.makedirs(k); heil = open(os.path.join(musik, "Opfer", "opfer.mp3"), "rb").read()
for n, b in {"leer.mp3": b"", "text.mp3": b"das ist keine Musik" * 50, "kopf.mp3": heil[:300], "zufall.flac": os.urandom(50000), "halb.mp3": heil[:9000] + os.urandom(3000), "id3lang.mp3": b"ID3\x03\x00\x00\x7f\x7f\x7f\x7f" + b"x" * 500, "nullen.wav": bytes(20000)}.items(): open(os.path.join(k, n), "wb").write(b)
os.makedirs(os.path.join(musik, "ordner.mp3"), exist_ok=True)
json.dump({"ordner": musik, "breite": 1200, "hoehe": 800, "laut": 20}, open(os.path.join(daten, "einstellungen.json"), "w", encoding="utf-8")); ende = 0
def start(name, *mehr, timeout=400):
    global ende; o = os.path.join(AUS, name); b = sys.argv[1:]; opt = [f"-Dmukke.daten={daten}", f"-Dmukke.stoer={o}", "-Dfile.encoding=UTF-8", *mehr]; u = dict(os.environ)
    if b[0].endswith("Mukke.exe"): u["JAVA_TOOL_OPTIONS"] = " ".join(opt)
    else: b = b[:1] + opt + b[1:]
    try: c = subprocess.run(b, env=u, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout).returncode
    except subprocess.TimeoutExpired: c = 99; print("FEHLER Programm blieb hängen")
    t = open(os.path.join(o, "protokoll.txt"), encoding="utf-8", errors="replace").read(); print(f"== {name}\n" + "\n".join(z for z in t.splitlines() if " ECHO " not in z)[-6000:], flush=True); ende |= c != 0
start("wild-7", "-Dmukke.saat=7")
# eigene Daten beschädigt: Sicherung muss greifen
m = json.load(open(os.path.join(daten, "meins.json"), encoding="utf-8")); m["listen"].append([999, "Wichtig", []]); s = os.path.join(daten, "sicherung"); os.makedirs(s, exist_ok=True); json.dump(m, open(os.path.join(s, "meins-2020-01-01.json"), "w", encoding="utf-8"))
for x in os.listdir(s):
    if x != "meins-2020-01-01.json": os.remove(os.path.join(s, x))
open(os.path.join(daten, "meins.json"), "w").write('{"herz":{"a":1'); open(os.path.join(daten, "bestand.json"), "w").write("[[[["); shutil.copy(os.path.join(daten, "einstellungen.json"), os.path.join(s, "einstellungen-2020-01-01.json")); open(os.path.join(daten, "einstellungen.json"), "a").write("}}kaputt"); open(os.path.join(daten, "podcasts.json"), "wb").write(os.urandom(500)); open(os.path.join(daten, "verlauf.json"), "w").write(""); open(os.path.join(daten, "analyse.txt"), "ab").write(os.urandom(3000))
start("beschaedigt", "-Dmukke.saat=21", "-Dmukke.erwarte=Wichtig")
# das wilde Klicken darf auch Einstellungen verstellen; für den letzten Durchgang zählt wieder der Musikordner
e = json.load(open(os.path.join(daten, "einstellungen.json"), encoding="utf-8")); e["ordner"] = musik; json.dump(e, open(os.path.join(daten, "einstellungen.json"), "w", encoding="utf-8"))
start("wild-99", "-Dmukke.saat=99", "-Dmukke.klicks=9000"); sys.exit(1 if ende else 0)
