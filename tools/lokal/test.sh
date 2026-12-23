#!/bin/bash
# Lokale Prüfung der reinen Kotlin-Logik (ohne Android-SDK): alle Quellen ohne android-Import + alle Tests.
set -e
cd "$(dirname "$0")/../.."
K=${KOTLINC:-/opt/kotlinc/bin/kotlinc}
Q=app/src/main/java/de/gansklebrig/mukke
T=app/src/test/java/de/gansklebrig/mukke
AUS=${TMPDIR:-/tmp}/mukke-lokal
rm -rf "$AUS"; mkdir -p "$AUS"
REIN=$(grep -L -E '^import (android|androidx)\.' $Q/*.kt || true)
if ! $K -nowarn -jvm-target 17 -d "$AUS" tools/lokal/JunitErsatz.kt tools/lokal/Laeufer.kt $REIN $T/*.kt > "$AUS.log" 2>&1; then
  grep -E 'error:' -A2 "$AUS.log" | head -40; echo "Übersetzen fehlgeschlagen"; exit 1
fi
KLASSEN=$(cd $T && ls *Test.kt | sed 's/\.kt$//; s/^/de.gansklebrig.mukke./')
java -cp "$AUS:$(dirname $K)/../lib/kotlin-stdlib.jar" LaeuferKt $KLASSEN
