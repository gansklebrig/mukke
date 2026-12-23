#!/bin/bash
# Übersetzt ALLE Kotlin-Quellen gegen eine android.jar (lokal, ohne SDK). android.jar z. B. aus github.com/Sable/android-platforms (android-36).
set -e
cd "$(dirname "$0")/../.."
JAR=${ANDROID_JAR:-/tmp/ap/android-36/android.jar}
K=${KOTLINC:-/opt/kotlinc/bin/kotlinc}
AUS=${TMPDIR:-/tmp}/mukke-android
rm -rf "$AUS"; mkdir -p "$AUS"
python3 tools/lokal/r-attrappe.py /tmp/mukke-R.kt
if ! $K -nowarn -jvm-target 17 -cp "$JAR" -d "$AUS" app/src/main/java/de/gansklebrig/mukke/*.kt /tmp/mukke-R.kt > "$AUS.log" 2>&1; then
  grep -E 'error:' -A2 "$AUS.log" | head -60; echo "Übersetzen fehlgeschlagen"; exit 1
fi
echo "Android-Quellen übersetzen ohne Fehler"
