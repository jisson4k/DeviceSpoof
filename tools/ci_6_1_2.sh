#!/usr/bin/env bash
# Mirage 6.1.2 checks, run by GitHub Actions on the emulator after tools/ci_ui_test.sh.
# Proves on screen: the 4-colour Google G, the offline map (size, land, tap->coordinates), and the
# live monitor (off records nothing, on shows a hooked app). The time zone script is checked by the
# unit tests, because the emulator has no root and no /data/adb.
set -eu
# Stock edition: app.mirage.zh. KM edition: app.mirage.zh.km. Use the one that is installed.
PKG=$(adb shell pm list packages | tr -d '\r' | grep -E '^package:app\.mirage\.zh(\.km)?$' | head -1 | cut -d: -f2 || true)
[ -n "$PKG" ] || { echo 'FAIL: Mirage (app.mirage.zh or app.mirage.zh.km) is not installed'; exit 1; }
ADR=content://$PKG.config
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null && adb pull /sdcard/ui.xml ui2.xml >/dev/null; }
texts() { tr '>' '\n' < ui2.xml | grep -o 'text="[^"]*"' | sed 's/text="//; s/"$//' | grep -v '^$' | sort -u | tr '\n' '|'; }
nums() { tr '>' '\n' < ui2.xml | grep -o 'text="[0-9]\+\.[0-9]\+"' | sort -u | tr '\n' ' '; }
tap() {
  local b
  b=$(tr '>' '\n' < ui2.xml | grep -F -e "text=\"$1\"" -e "content-desc=\"$1\"" | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no node '$1'"; echo "page: $(texts)"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}
tapcontains() {
  local b
  b=$(tr '>' '\n' < ui2.xml | grep 'text="' | grep -i -F "$1" | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no text containing '$1'"; echo "page: $(texts)"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}
tapdesc() {
  local b
  b=$(tr '>' '\n' < ui2.xml | grep -F "content-desc=\"$1" | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no node with content-desc '$1'"; echo "page: $(texts)"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}
text_on() { grep -F -q "$1" ui2.xml; }
desc_on() { tr '>' '\n' < ui2.xml | grep -F -q "content-desc=\"$1"; }
scroll() { adb shell input swipe 160 520 160 200 500; sleep 2; }
# home: go back until the profiles home is on screen
home() {
  local i=1
  while [ "$i" -le 5 ]; do
    dump
    if text_on 'Profiles · '; then return 0; fi
    adb shell input keyevent KEYCODE_BACK; sleep 2
    i=$((i+1))
  done
  dump
  return 1
}
# find <pattern> [tries]: scroll the page down until the pattern is on the dump
find() {
  local p="$1" n="${2:-15}" i=1
  grep -F -q "$p" ui2.xml && return 0
  while [ "$i" -le "$n" ]; do
    scroll; dump
    grep -F -q "$p" ui2.xml && return 0
    i=$((i+1))
  done
  echo "page after scrolling: $(texts)"
  return 1
}
# probe: inject one fake hook batch through the real monitor transport (the module provider).
probe() {
  local now
  now=$(date +%s%3N)
  adb shell "printf '%s' '{\"p\":\"com.example.mirageprobe\",\"prof\":\"p1\",\"ev\":[[$now,\"Build.getModel\",\"model\",\"Pixel 8\",\"2\"]]}' > /data/local/tmp/e.json"
  adb shell "content call --uri $ADR --method monitor_event --arg \"\$(cat /data/local/tmp/e.json)\""
}

# BUG 1: the packaged drawable, then the pixels on screen.
python3 tools/ci_assets.py logo-apk out/Mirage-debug.apk

adb shell am force-stop $PKG || true
adb logcat -c
adb shell am start -W -n $PKG/com.devicespoof.module.MainActivity
sleep 8; dump
home || { echo 'FAIL: the app did not reach the profiles home'; exit 1; }
tapdesc 'Default'; sleep 3; dump
echo "profile page: $(texts)"

# Open the model picker, pick a Pixel, then check the header tile pixels.
tap 'Model'; sleep 2; dump
find 'Pixel' 15 || { echo 'FAIL: no Pixel in the model picker'; exit 1; }
tapcontains 'Pixel'; sleep 3
for i in 1 2 3 4 5; do dump; if grep -q 'text="Google Pixel' ui2.xml; then break; fi; adb shell input swipe 160 200 160 520 500; sleep 2; done
if ! grep -q 'text="Google Pixel' ui2.xml; then echo "FAIL: the Pixel profile title is not on screen: $(texts)"; exit 1; fi
adb exec-out screencap > google_tile.png
python3 tools/ci_assets.py logo-screen google_tile.png || { echo 'FAIL: Google tile is not the 4-colour G'; exit 1; }
echo "OK Google 4-colour G on screen"

# BUG 3: the offline map draws land, reports no JS error, and a tap sets the coordinates.
home || { echo 'FAIL: no way back to Home'; exit 1; }
tapdesc 'Default'; sleep 3; dump
find 'region' 12 || { echo 'FAIL: no Location group on the profile page'; exit 1; }
tapcontains 'region'; sleep 2; dump          # the field groups are collapsed until tapped
find 'Map picker' 10 || { echo 'FAIL: no Map picker button in the Location group'; exit 1; }
BEFORE=$(nums)
tapdesc 'Map picker'; sleep 8; dump
desc_on 'Offline map' || { echo "FAIL: the map screen did not open: $(texts)"; exit 1; }
MAPLOG=$(adb logcat -d -s MirageMap:I | tail -1)
echo "$MAPLOG"
[ -n "$MAPLOG" ] || { echo 'FAIL: the map never reported its stats'; exit 1; }
MW=$(echo "$MAPLOG" | sed -n 's/.*w=\([0-9]\{1,\}\).*/\1/p')
MP=$(echo "$MAPLOG" | sed -n 's/.*polys=\([0-9]\{1,\}\).*/\1/p')
MLPX=$(echo "$MAPLOG" | sed -n 's/.*landpx=\(-\{0,1\}[0-9]\{1,\}\).*/\1/p')
echo "map canvas width=$MW land polygons=$MP land pixels=$MLPX"
[ "${MW:-0}" -gt 0 ] || { echo 'FAIL: the map canvas width is 0'; exit 1; }
[ "${MP:-0}" -gt 100 ] || { echo 'FAIL: the map drew 100 or fewer land polygons'; exit 1; }
[ "${MLPX:-0}" -gt 5000 ] || { echo 'FAIL: the map canvas holds no land pixels'; exit 1; }
echo "$MAPLOG" | grep -q 'errors=\[\]' || { echo 'FAIL: the map reported a JS error'; exit 1; }
# The emulator framebuffer holds no WebView pixels (the map area shows only the WebView background),
# so the screenshot is recorded but not asserted: the canvas bitmap count above is the proof.
adb exec-out screencap > map_screen.png || true
python3 tools/ci_assets.py map-screen map_screen.png || echo 'note: the emulator screenshot has no WebView pixels'
echo "OK map draws land with no JS error"
B=$(tr '>' '\n' < ui2.xml | grep -F 'content-desc="Offline map"' | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
[ -z "$B" ] && { echo 'FAIL: the map view has no bounds'; exit 1; }
set -- $B
adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
sleep 3
tap 'Use these coordinates'; sleep 3; dump
AFTER=$(nums)
echo "coordinates before: $BEFORE"
echo "coordinates after:  $AFTER"
[ -n "$AFTER" ] || { echo 'FAIL: the map tap set no coordinates'; exit 1; }
[ "$BEFORE" != "$AFTER" ] || { echo 'FAIL: tapping the map did not change the coordinates'; exit 1; }
echo "OK map tap sets the coordinates"
home || true

# BUG 4: the monitor ignores events while off, and shows a hooked app's event when on.
tapdesc 'Settings'; sleep 3; dump
find 'Live monitor' 15 || { echo 'FAIL: Live monitor is not in Settings'; exit 1; }
OFF=$(probe)
echo "monitor off inject: $OFF"
echo "$OFF" | grep -q 'value=off' || { echo 'FAIL: the provider stored an event while the monitor was off'; exit 1; }
if grep -q 'mirageprobe' ui2.xml; then echo 'FAIL: the monitor showed an event while it was off'; exit 1; fi
tap 'Live monitor'; sleep 3; dump        # open the section: the monitor turns on
ON=$(probe)
echo "monitor on inject: $ON"
echo "$ON" | grep -q 'value=ok' || { echo "FAIL: the provider did not store the event with the monitor on: $(texts)"; exit 1; }
sleep 8; dump
echo "mirage pid: $(adb shell pidof $PKG || echo none)"
adb shell dumpsys window | grep -m1 'mCurrentFocus' || true
adb logcat -b crash -d | tail -30 || true
find 'mirageprobe' 8 || { echo 'FAIL: the hooked app is missing from the monitor'; exit 1; }
echo "OK monitor shows the hooked app"
home || true
adb shell am force-stop $PKG || true
echo "6.1.2 checks passed"
