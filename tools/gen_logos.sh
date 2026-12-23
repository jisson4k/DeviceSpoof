#!/usr/bin/env bash
# Runs in GitHub Actions only (before the Gradle build), never on a dev machine.
#  1. Brand logos from Simple Icons (CC0) -> res/drawable/logo_<slug>.xml (white vectors).
#  2. UI icons from Google Material Symbols (Apache 2.0, rounded) -> res/drawable/ic_m_<name>.xml.
# Anything that can't be fetched is skipped; the app falls back to a letter or glyph. Never fails the build.
set -u
OUT=app/src/main/res/drawable
mkdir -p "$OUT"

# $1 svg text, $2 output file
write_vector() {
  local svg="$1" out="$2"
  local vb d minx miny w h
  vb=$(printf '%s' "$svg" | sed -n 's/.*viewBox="\([^"]*\)".*/\1/p' | head -1)
  [ -z "$vb" ] && vb="0 0 24 24"
  read -r minx miny w h <<< "$vb"
  d=$(printf '%s' "$svg" | grep -o ' d="[^"]*"' | sed 's/^ d="//; s/"$//' | tr '\n' ' ')
  [ -z "${d// /}" ] && return 1
  cat > "$out" <<XML
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="$w" android:viewportHeight="$h">
    <group android:translateX="$(( 0 - ${minx%.*} ))" android:translateY="$(( 0 - ${miny%.*} ))">
        <path android:fillColor="#FFFFFFFF" android:pathData="$d"/>
    </group>
</vector>
XML
}

fetch() { curl -fsSL --max-time 20 "$1" 2>/dev/null; }

n=0
# google is NOT generated: Mirage ships the official 4-color G (ic_brand_google.xml and
# logo_google.xml in the repo). Simple Icons is one white path, which must not overwrite it.
for s in apple samsung xiaomi huawei honor oneplus motorola sony asus lenovo htc lg nokia zte tcl meizu oppo vivo realme nothing nubia infinix coolpad gionee poco redmi; do
  svg=""
  for ver in 15 14 13 latest; do
    svg=$(fetch "https://cdn.jsdelivr.net/npm/simple-icons@${ver}/icons/${s}.svg") && break
    svg=""
  done
  if [ -n "$svg" ] && write_vector "$svg" "$OUT/logo_${s}.xml"; then
    # same vector under the legacy name the tiles used before 6.1.0
    write_vector "$svg" "$OUT/ic_brand_${s}.xml" || true
    n=$((n+1)); echo "logo: $s"
  else echo "logo: no $s"; fi
done
echo "logos written: $n"
echo "logo files in res/drawable: $(ls "$OUT"/logo_*.xml 2>/dev/null | wc -l)"

m=0
for i in smartphone sim_card wifi apps settings content_copy casino check_circle cancel do_not_disturb_on refresh add; do
  svg=$(fetch "https://cdn.jsdelivr.net/npm/@material-symbols/svg-400/rounded/${i}.svg")
  if [ -n "$svg" ] && write_vector "$svg" "$OUT/ic_m_${i}.xml"; then m=$((m+1)); echo "icon: $i"; else echo "icon: no $i"; fi
done
echo "icons written: $m"
