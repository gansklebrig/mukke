#!/usr/bin/env python3
"""Erzeugt eine R-Klasse aus den Ressourcen, damit sich die Quellen ohne Android-SDK übersetzen lassen. Prüft nebenbei, ob jedes XML lesbar ist."""
import glob, os, re, sys, xml.dom.minidom
W = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/")
g = {}
for f in glob.glob(W + "res/*/*.xml") + [W + "AndroidManifest.xml"]:
    xml.dom.minidom.parse(f); s = open(f, encoding="utf-8").read(); art = os.path.basename(os.path.dirname(f)).split("-")[0]
    if art not in ("values", "main"): g.setdefault(art, set()).add(os.path.basename(f)[:-4])
    for i in re.findall(r'"@\+id/(\w+)"', s): g.setdefault("id", set()).add(i)
    for a, n in re.findall(r'<(style|color|string) name="(\w+)"', s): g.setdefault(a, set()).add(n)
fehlt = [(os.path.basename(f), a, n) for f in glob.glob(W + "res/*/*.xml") + [W + "AndroidManifest.xml"] for a, n in re.findall(r'"@(\w+)/(\w+)"', open(f, encoding="utf-8").read()) if n not in g.get(a, ())]
if fehlt: sys.exit("Ressource fehlt: " + str(fehlt))
n = 1; aus = ["package de.gansklebrig.mukke", "object R {"]
for a in sorted(g):
    aus.append(f"    object {a} {{")
    for x in sorted(g[a]): aus.append(f"        const val {x} = {n}"); n += 1
    aus.append("    }")
open(sys.argv[1], "w").write("\n".join(aus) + "\n}\n")
