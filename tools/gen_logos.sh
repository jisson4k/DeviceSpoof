#!/usr/bin/env bash
# Runs in GitHub Actions only (before the Gradle build). Fetches brand logos from Simple Icons
# (CC0 SVGs on a 24x24 grid) and writes each as a white Android VectorDrawable:
# app/src/main/res/drawable/logo_<slug>.xml. A brand Simple Icons doesn't carry is skipped and the
# app falls back to a coloured letter tile. Never fails the build.
set -u
OUT=app/src/main/res/drawable
mkdir -p "$OUT"
SLUGS="apple samsung google xiaomi huawei honor oneplus motorola sony asus lenovo htc lg nokia zte tcl meizu oppo vivo realme nothing nubia infinix coolpad gionee poco redmi"
n=0
for s in $SLUGS; do
  svg=""
  for ver in 15 14 13 latest; do
    svg=$(curl -fsSL --max-time 20 "https://cdn.jsdelivr.net/npm/simple-icons@${ver}/icons/${s}.svg" 2>/dev/null) && break
    svg=""
  done
  [ -z "$svg" ] && { echo "logo: no $s"; continue; }
  d=$(printf '%s' "$svg" | sed -n 's/.*<path d="\([^"]*\)".*/\1/p' | head -1)
  [ -z "$d" ] && { echo "logo: no path for $s"; continue; }
  cat > "$OUT/logo_${s}.xml" <<XML
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="#FFFFFFFF" android:pathData="$d"/>
</vector>
XML
  n=$((n+1)); echo "logo: $s"
done
echo "logos written: $n"
