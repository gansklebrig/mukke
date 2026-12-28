#!/usr/bin/env python3
"""Misst, wie sehr das Windows-Programm den Rechner belastet: Prozessor (mit allen Hilfsprogrammen), Dateizugriffe, Prozesse, Speicher. Aufruf: pc-last.py <java …>"""
import json, os, shutil, subprocess, sys, tempfile, time, psutil
sys.stdout.reconfigure(encoding="utf-8")
ZAHL = int(os.environ.get("ZAHL", "1500")); ORT = os.path.join(tempfile.gettempdir(), "pc-last"); shutil.rmtree(ORT, True); m = os.path.join(ORT, "Musik"); os.makedirs(m)
FF = os.environ.get("FFMPEG", "ffmpeg"); vor = []
for i in range(6): p = os.path.join(ORT, f"v{i}.mp3"); subprocess.run([FF, "-loglevel", "error", "-f", "lavfi", "-i", f"anoisesrc=d=90:c=pink:a=0.3,tremolo=f={2 + i * 0.3}", "-b:a", "192k", "-metadata", f"title=Lied {i}", "-metadata", "artist=Band", "-metadata", "genre=Ambient", p], check=True); vor.append(open(p, "rb").read())
for i in range(ZAHL):
    o = os.path.join(m, f"Band {i // 40}", f"Platte {i // 10}"); os.makedirs(o, exist_ok=True); open(os.path.join(o, f"{i % 10 + 1:02d} Lied {i}.mp3"), "wb").write(vor[i % 6])
d = os.path.join(ORT, "Daten"); os.makedirs(d); json.dump({"ordner": m}, open(os.path.join(d, "einstellungen.json"), "w"))
b = sys.argv[1:]; opt = [f"-Dmukke.daten={d}"] + (["-Dmukke.lasttest=ja"]); u = dict(os.environ)
if b[0].endswith("Mukke.exe"): u["JAVA_TOOL_OPTIONS"] = " ".join(opt)
else: b = b[:1] + opt + b[1:]
p = subprocess.Popen(b, env=u, stdout=open(os.path.join(ORT, "log"), "w"), stderr=subprocess.STDOUT); h = psutil.Process(p.pid); kerne = psutil.cpu_count()
def stand():
    s = h.cpu_times(); t = s.user + s.system + s.children_user + s.children_system; kinder = h.children(recursive=True)
    for k in kinder:
        try: x = k.cpu_times(); t += x.user + x.system
        except psutil.Error: pass
    try: io = h.io_counters().read_count
    except Exception: io = 0
    return t, len(kinder), io, h.memory_info().rss
def messen(name, sek):
    a = stand(); z = time.time(); viele = 0
    while time.time() - z < sek: time.sleep(0.25); viele = max(viele, len(h.children(recursive=True)))
    e = stand(); dt = time.time() - z; print(f"{name:34s} Prozessor {100 * (e[0] - a[0]) / dt / kerne:5.1f} % vom Rechner ({(e[0] - a[0]) / dt:.2f} Kerne) · höchstens {viele} Hilfsprogramme · {(e[2] - a[2]) / dt:7.0f} Lesezugriffe/s · {e[3] / 1e6:4.0f} MB", flush=True)
log = lambda: open(os.path.join(d, "mukke.log"), errors="replace").read() if os.path.isfile(os.path.join(d, "mukke.log")) else ""
messen("Einlesen", 12)
z = time.time()
while "ECHO Bibliothek" not in log() and time.time() - z < 300: time.sleep(1)
print(f"eingelesen nach {time.time() - z + 12:.0f} s: " + (log().split("ECHO Bibliothek")[1].split("\n")[0] if "ECHO Bibliothek" in log() else "NICHT FERTIG"))
zahl = lambda: sum(1 for _ in open(os.path.join(d, "analyse.txt"), "rb")) if os.path.isfile(os.path.join(d, "analyse.txt")) else 0
n = zahl(); messen("Lieder anhören, schonend", 15); print(f"   {(zahl() - n) * 4} Lieder je Minute"); open(os.path.join(d, "befehl"), "w").write("schnell"); time.sleep(3); n = zahl(); messen("Lieder anhören, schnell", 15); print(f"   {(zahl() - n) * 4} Lieder je Minute"); open(os.path.join(d, "befehl"), "w").write("spiele"); time.sleep(4); messen("Musik läuft, hört nebenbei an", 15)
open(os.path.join(d, "befehl"), "w").write("ohne"); time.sleep(6); messen("Musik läuft, sonst nichts", 15); open(os.path.join(d, "befehl"), "w").write("pause"); time.sleep(3); messen("Ruhe", 15); open(os.path.join(d, "befehl"), "w").write("klein"); time.sleep(2); messen("Ruhe, Fenster minimiert", 8)
for k in h.children(recursive=True): k.kill()
p.kill()
