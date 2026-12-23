#!/usr/bin/env bash
# Emulator UI test, run by GitHub Actions only. Opens Mirage, walks every bottom tab, opens the
# model picker and the target-apps picker, checks the expected screens and that nothing crashed.
set -eu
PKG=app.mirage.zh.km
# A failure must be readable from the Actions UI: turn it into a check annotation
# (the job log is long; the annotation is not).
STEP=start
onerr() {
  rc=$?
  [ "$rc" -eq 0 ] && return 0
  echo "::error::UI test failed (rc=$rc) at step: $STEP"
  adb shell pidof $PKG >/dev/null || echo "::error::Mirage is not running"
  adb logcat -d 2>/dev/null | grep -A20 'FATAL EXCEPTION' | head -40 || true
}
trap onerr EXIT
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null && adb pull /sdcard/ui.xml ui.xml >/dev/null; }
# tap the centre of the node whose text or content-desc is exactly $1
tap() {
  local b
  b=$(tr '>' '\n' < ui.xml | grep -F -e "text=\"$1\"" -e "content-desc=\"$1\"" | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no node '$1'"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}
# tap the first picker row (Compose testTag picker_row, exposed as resource-id)
tapfirst() {
  local b
  b=$(tr '>' '\n' < ui.xml | grep -F 'resource-id="picker_row"' | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no picker row"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}
# scroll the page up by most of a screen
swipeup() {
  local s w h
  s=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); w=${s%x*}; h=${s#*x}
  adb shell input swipe $((w / 2)) $((h * 3 / 4)) $((w / 2)) $((h / 4)) 300
  sleep 1
}
need() { grep -q "$1" ui.xml || { echo "FAIL: '$1' not on screen"; echo "::error::step $STEP: '$1' not on screen"; cat ui.xml | head -c 3000; exit 1; }; }
alive() { adb shell pidof $PKG >/dev/null || { echo "FAIL: Mirage died"; echo "::error::step $STEP: Mirage died"; adb logcat -d | grep -A30 "FATAL EXCEPTION" | head -60; exit 1; }; }

STEP=install
if ! adb install -r out/Mirage-debug.apk > ui_install.log 2>&1; then
  cat ui_install.log
  echo "::error::adb install failed: $(tr '\n' ' ' < ui_install.log | tail -c 400)"
  exit 1
fi
STEP=launch
adb logcat -c
adb shell am start -W -n $PKG/com.devicespoof.module.MainActivity >> ui.log 2>&1 || { echo "::error::am start failed"; exit 1; }
sleep 8
alive; dump
# tap the centre of the first node whose content-desc starts with $1
tapdesc() {
  local b
  b=$(tr '>' '\n' < ui.xml | grep -F "content-desc=\"$1" | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no node with content-desc '$1'"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}

STEP=first-screen
# Mirage opens on the Profiles home: hero status card + profile cards, no bottom tabs
need 'Mirage'; need 'Profiles · '; need 'text="New"'; need 'Live: '; need 'Default'; need 'How it works'
# 6.0.0 (A): Phone locks lives in the top card on Home, not in Settings
need 'Phone locks'; need 'Language'; need 'Time'
STEP=phone-locks
# 6.0.0 (D): pull down on Home re-links; it must not crash or leave the app
_s=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); _w=${_s%x*}; _h=${_s#*x}
adb shell input swipe $((_w / 2)) $((_h / 3)) $((_w / 2)) $((_h * 4 / 5)) 400
sleep 4; alive; dump; need 'Profiles · '
echo "OK phone locks on home + pull-to-refresh"
# KM edition: the Kernel spoof card is there even with no mirage_km module (greyed, LSPosed-only)
STEP=kernel-card
# the kernel card is the last item on Home: scroll to the bottom, check it, scroll back
for _i in 1 2 3 4 5 6; do swipeup; dump; grep -q 'Kernel spoof' ui.xml && break; done
need 'Kernel spoof'; need 'LSPosed only'; need 'mirage_km'; alive
echo "OK kernel card degrades without the module"
for _i in 1 2 3 4 5 6; do
  adb shell input swipe $((_w / 2)) $((_h / 4)) $((_w / 2)) $((_h * 3 / 4)) 200; sleep 1
done
dump; need 'Profiles · '
if grep -q 'text="SIM"' ui.xml || grep -q 'text="Network"' ui.xml; then echo 'FAIL: bottom tabs still there'; exit 1; fi
if grep -q 'text="+ New' ui.xml || grep -q '＋' ui.xml; then echo 'FAIL: double plus'; exit 1; fi
echo "OK opens on profiles home"

# a profile opens its own page: identity header with its apps strip, then every section
tapdesc 'Default'; alive; sleep 2; dump; need 'Country'; need 'Apps in this profile · 0'
tap 'Choose'; alive; dump; need 'Select shown'
tapfirst; alive; dump; tap 'Done · 1'; alive; sleep 2; dump; need 'Apps in this profile · 1'; need 'content-desc="App: '; echo "OK app picker + strip"
tapdesc 'App: '; alive; dump; need 'Main'; need 'Launch'; need 'Home'; need 'Remove from Mirage'
tapdesc 'New profile'; alive; dump; need 'New profile name'
tap 'Create'; alive; dump
[ "$(grep -o 'text="Launch"' ui.xml | wc -l)" -ge 2 ] || { echo "FAIL: second profile missing"; exit 1; }
echo "OK named sandbox profiles"
adb shell input keyevent KEYCODE_BACK; sleep 2; alive; dump; need 'Apps in this profile · 1'
cp ui.xml ui_all.xml
for i in 1 2 3 4 5 6 7 8; do swipeup; dump; cat ui.xml >> ui_all.xml; done
alive
for t in 'SIM 1' 'Location'; do grep -q "$t" ui_all.xml || { echo "FAIL: '$t' not on profile page"; exit 1; }; done
if grep -q 'Faked apps' ui_all.xml; then echo 'FAIL: old bottom apps section'; exit 1; fi
echo "OK profile page"

# back = home (autosaved), gear = settings
adb shell input keyevent KEYCODE_BACK; sleep 2; alive; dump; need 'Profiles · '; need '1 app'
tapdesc 'Settings'; sleep 3; alive; dump; need 'Live status'; need 'LSPosed'; need 'SYSTEM'; need 'System-wide'
cp ui.xml ui_set.xml; for i in 1 2 3 4 5 6 7 8; do swipeup; dump; cat ui.xml >> ui_set.xml; done; alive
for t in 'Live monitor' 'Export' 'Import'; do grep -q "$t" ui_set.xml || { echo "FAIL: '$t' not in settings"; exit 1; }; done
if grep -q 'Phone locks' ui_set.xml; then echo 'FAIL: Phone locks still in Settings'; exit 1; fi
echo "OK settings"
adb shell input keyevent KEYCODE_BACK; sleep 2; alive; dump; need 'Profiles · '
tapdesc 'Default'; alive; dump
if grep -q 'Use default' ui.xml; then echo 'FAIL: per-app editor showing on profile page'; exit 1; fi
tap 'Model'; alive; dump; need ' shown'; echo "OK model picker"
adb shell input keyevent KEYCODE_BACK; sleep 2; alive

# ScopeTool against both LSPosed database layouts (only where the emulator gives root + sqlite3)
if adb root >/dev/null 2>&1 && sleep 3 && adb shell which sqlite3 >/dev/null 2>&1; then
  APK=$(adb shell pm path $PKG | head -1 | cut -d: -f2 | tr -d '\r')
  for layout in new old; do
    adb shell "rm -rf /data/local/tmp/l; mkdir -p /data/local/tmp/l"
    if [ $layout = new ]; then
      adb shell "sqlite3 /data/local/tmp/l/m.db \"CREATE TABLE modules (module_pkg_name text PRIMARY KEY NOT NULL,apk_path text); CREATE TABLE scope (module_pkg_name text NOT NULL,app_pkg_name text NOT NULL,user_id integer NOT NULL,PRIMARY KEY (module_pkg_name, app_pkg_name, user_id)); INSERT INTO modules VALUES('$PKG','x');\""
    else
      adb shell "sqlite3 /data/local/tmp/l/m.db \"CREATE TABLE modules (mid integer PRIMARY KEY AUTOINCREMENT, module_pkg_name text NOT NULL UNIQUE, apk_path text, enabled int, auto_include int); CREATE TABLE scope (mid integer, app_pkg_name text, user_id integer, PRIMARY KEY (mid, app_pkg_name, user_id)); INSERT INTO modules (module_pkg_name,apk_path,enabled,auto_include) VALUES('$PKG','x',1,0);\""
    fi
    adb shell "printf '+com.example.a\n?\n' > /data/local/tmp/l/p.txt"
    out=$(adb shell "MIRAGE_DB=/data/local/tmp/l/m.db app_process -Djava.class.path=$APK /system/bin com.devicespoof.module.ScopeTool /data/local/tmp/l/p.txt")
    echo "$out"
    echo "$out" | grep -q "MIRAGE_OK added=1" && echo "$out" | grep -q "IN com.example.a" || { echo "FAIL: ScopeTool $layout layout"; exit 1; }
  done
  echo "OK scope tool (both LSPosed layouts)"
else
  echo "SKIP scope tool test: no root/sqlite3 on this emulator"
fi

# 6.1.2: the four real-phone bugs need their own pass (Google G, map, live monitor).
bash tools/ci_6_1_2.sh

if adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime: Process: $PKG"; then echo "FAIL: crash in log"; exit 1; fi
echo "UI test passed"
