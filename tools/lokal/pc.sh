#!/bin/bash
# Windows-Programm lokal übersetzen: gemeinsamer Kern (alles ohne Android) + pc/src → /tmp/mukke-pc/mukke.jar. Mit „pruefen“ läuft danach der Selbsttest unter Xvfb.
set -e
cd "$(dirname "$0")/../.."
K=${KOTLINC:-/opt/kotlinc/bin/kotlinc}; AUS=${AUS:-/tmp/mukke-pc}; rm -rf "$AUS"; mkdir -p "$AUS/k/zeichen"; AUS=$(cd "$AUS" && pwd); LIB=$(cd "$(dirname "$K")/../lib" && pwd)/kotlin-stdlib.jar
REIN=$(grep -L -E '^import (android|androidx)\.' app/src/main/java/de/gansklebrig/mukke/*.kt)
if ! $K -nowarn -jvm-target 17 -d "$AUS/k" $REIN pc/src/*.kt > "$AUS/log" 2>&1; then grep -E 'error:' -A2 "$AUS/log" | head -${ZEILEN:-40}; echo "Übersetzen fehlgeschlagen"; exit 1; fi
cp app/src/main/res/drawable/i_*.xml "$AUS/k/zeichen/"; printf 'name=%s\nnummer=%s\n' "${NAME:-Entwicklung}" "${NUMMER:-0}" > "$AUS/k/fassung.properties"
(cd "$AUS/k" && unzip -qo "$LIB" -x 'META-INF/*')
printf 'Main-Class: de.gansklebrig.mukke.pc.Start\n' > "$AUS/m"; jar cfm "$AUS/mukke.jar" "$AUS/m" -C "$AUS/k" . ; ls -la "$AUS/mukke.jar" | awk '{print "Windows-Programm übersetzt:",$5,"Bytes"}'
