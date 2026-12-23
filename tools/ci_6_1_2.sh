#!/usr/bin/env bash
# Mirage 6.1.2 checks, run by GitHub Actions on the emulator after tools/ci_ui_test.sh.
# Proves on screen: the 4-colour Google G, the offline map (size, land, tap->coordinates), and the
# live monitor (off records nothing, on shows a hooked app). The time zone script is checked by the
# unit tests, because the emulator has no root and no /data/adb.
set -eu
PKG=app.mirage.zh
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null && adb pull /sdcard/ui.xml ui2.xml >/dev/null; }
tap() {
  local b
  b=$(tr '>' '\n' < ui2.xml | grep -F -e "text=\"$1\"" -e "content-desc=\"$1\"" | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no node '$1'"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}
tapcontains() {
  local b
  b=$(tr '>' '\n' < ui2.xml | grep 'text="' | grep -i -F "$1" | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no text containing '$1'"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}
tapdesc() {
  local b
  b=$(tr '>' '\n' < ui2.xml | grep -F "content-desc=\"$1" | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no node with content-desc '$1'"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}
text_on() { grep -F -q "$1" ui2.xml; }
desc_on() { tr '>' '\n' < ui2.xml | grep -F -q "content-desc=\"$1"; }
swipe() {
  local s w h
  s=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); w=${s%x*}; h=${s#*x}
  if [ "$1" = up ]; then adb shell input swipe $((w / 2)) $((h * 3 / 4)) $((w / 2)) $((h / 4)) 300; else adb shell input swipe $((w / 2)) $((h / 4)) $((w / 2)) $((h * 3 / 4)) 300; fi
  sleep 1
}
# find <pattern> [tries]: scroll down (swipe up) until the pattern is on the dump
find() {
  local p="$1" n="${2:-12}" i=1
  grep -F -q "$p" ui2.xml && return 0
  while [ "$i" -le "$n" ]; do
    swipe up; dump
    grep -F -q "$p" ui2.xml && return 0
    i=$((i+1))
  done
  return 1
}

# BUG 1: the packaged drawable, then the pixels on screen.
python3 tools/ci_assets.py logo-apk out/Mirage-debug.apk

adb shell am force-stop $PKG || true
adb logcat -c
adb shell am start -W -n $PKG/com.devicespoof.module.MainActivity
sleep 8; dump
tapdesc 'Default'; sleep 2; dump

# Open the model picker, pick a Pixel, then check the header tile pixels.
tap 'Model'; sleep 2; dump
find 'Pixel' 12 || true
tapcontains 'Pixel'; sleep 3
for i in 1 2 3 4 5; do swipe down; dump; text_on 'Pixel' && break; done
dump
if ! grep -q 'text="Google Pixel' ui2.xml; then echo 'FAIL: the Pixel profile title is not on screen'; head -c 2000 ui2.xml; exit 1; fi
adb exec-out screencap > google_tile.png
python3 tools/ci_assets.py logo-screen google_tile.png || { echo 'FAIL: Google tile is not the 4-colour G'; exit 1; }
echo "OK Google 4-colour G on screen"

# BUG 3: the offline map draws land, reports no JS error, and a tap sets the coordinates.
adb shell input keyevent KEYCODE_BACK; sleep 2; dump
tapdesc 'Default'; sleep 3; dump
find 'Map picker' 12 || true
desc_on 'Map picker' || { echo 'FAIL: no Map picker button on the profile page'; head -c 2000 ui2.xml; exit 1; }
tapdesc 'Map picker'; sleep 6; dump
text_on 'Offline map' || { echo 'FAIL: the map screen did not open'; head -c 2000 ui2.xml; exit 1; }
MAPLOG=$(adb logcat -d -s MirageMap:I | tail -1)
echo "$MAPLOG"
[ -n "$MAPLOG" ] || { echo 'FAIL: the map never reported its stats'; exit 1; }
MW=$(echo "$MAPLOG" | sed -n 's/.*w=\([0-9]*\).*/\1/p')
MP=$(echo "$MAPLOG" | sed -n 's/.*polys=\([0-9]*\).*/\1/p')
echo "map canvas width=$MW land polygons=$MP"
[ "${MW:-0}" -gt 0 ] || { echo 'FAIL: the map canvas width is 0'; exit 1; }
[ "${MP:-0}" -gt 100 ] || { echo 'FAIL: the map drew 100 or fewer land polygons'; exit 1; }
echo "$MAPLOG" | grep -q 'errors=\[\]' || { echo 'FAIL: the map reported a JS error'; exit 1; }
adb exec-out screencap > map_screen.png
python3 tools/ci_assets.py map-screen map_screen.png || { echo 'FAIL: no land colour on the map'; exit 1; }
echo "OK map draws land with no JS error"
BEFORE=$(tr '>' '\n' < ui2.xml | grep -o 'text="[0-9]\+\.[0-9]\+"' | head -2 | tr '\n' ' ')
B=$(tr '>' '\n' < ui2.xml | grep -F 'content-desc="Offline map"' | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
[ -z "$B" ] && { echo 'FAIL: the map view has no bounds'; exit 1; }
set -- $B
adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
sleep 3; dump
AFTER=$(tr '>' '\n' < ui2.xml | grep -o 'text="[0-9]\+\.[0-9]\+"' | head -2 | tr '\n' ' ')
echo "lat/lon before: $BEFORE"
echo "lat/lon after:  $AFTER"
[ "$BEFORE" != "$AFTER" ] || { echo 'FAIL: tapping the map did not change the coordinates'; exit 1; }
echo "OK map tap sets the coordinates"
adb shell input keyevent KEYCODE_BACK; sleep 2; dump
adb shell input keyevent KEYCODE_BACK; sleep 2; dump

# BUG 4: the monitor ignores events while off, and shows a hooked app's event when on.
probe() {
  local now
  now=$(date +%s%3N)
  adb shell "printf '%s' '{\"p\":\"com.example.mirageprobe\",\"prof\":\"p1\",\"ev\":[[$now,\"Build.getModel\",\"model\",\"Pixel 8\",\"2\"]]}' > /data/local/tmp/e.json"
  adb shell 'content call --uri content://app.mirage.zh.config --method monitor_event --arg "$(cat /data/local/tmp/e.json)"'
}
tapdesc 'Settings'; sleep 3; dump
find 'Live monitor' 12 || true
OFF=$(probe)
echo "monitor off inject: $OFF"
echo "$OFF" | grep -q 'value=off' || { echo 'FAIL: the provider stored an event while the monitor was off'; exit 1; }
tap 'Live monitor'; sleep 5; dump
if grep -q 'com.example.mirageprobe' ui2.xml; then echo 'FAIL: the monitor recorded an event while it was off'; exit 1; fi
echo "OK monitor off records nothing"
ON=$(probe)
echo "monitor on inject: $ON"
echo "$ON" | grep -q 'value=ok' || { echo 'FAIL: the provider did not store the event with the monitor on'; exit 1; }
sleep 8; dump
grep -q 'com.example.mirageprobe' ui2.xml || { echo 'FAIL: the hooked app is missing from the monitor'; head -c 2000 ui2.xml; exit 1; }
echo "OK monitor shows the hooked app"
tap 'Live monitor'; sleep 2
adb shell am force-stop $PKG || true
echo "6.1.2 checks passed"
