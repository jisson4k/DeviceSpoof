#!/usr/bin/env bash
# Emulator UI test, run by GitHub Actions only. Opens Mirage, walks every bottom tab, opens the
# model picker and the target-apps picker, checks the expected screens and that nothing crashed.
set -eu
PKG=app.mirage.zh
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
# tap the first row of the open list
tapfirst() {
  local b
  b=$(tr '>' '\n' < ui.xml | awk '/class="android.widget.ListView"/{f=1;next} f && /bounds=/{print;exit}' | grep -o 'bounds="[^"]*"' | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -z "$b" ] && { echo "FAIL: no list row"; exit 1; }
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
need() { grep -q "$1" ui.xml || { echo "FAIL: '$1' not on screen"; cat ui.xml | head -c 3000; exit 1; }; }
alive() { adb shell pidof $PKG >/dev/null || { echo "FAIL: Mirage died"; adb logcat -d | grep -A30 "FATAL EXCEPTION" | head -60; exit 1; }; }

adb install -r out/Mirage-debug.apk
adb logcat -c
adb shell am start -W -n $PKG/com.devicespoof.module.MainActivity
sleep 8
alive; dump
# Mirage opens on the Profiles list: no bottom tabs
need 'Mirage'; need 'Profiles · '; need '+ New'; need 'Live: '; need 'Default'
if grep -q 'text="SIM"' ui.xml || grep -q 'text="Network"' ui.xml; then echo 'FAIL: bottom tabs still there'; exit 1; fi
if grep -q 'How to use' ui.xml || grep -q '设备伪装' ui.xml; then echo 'FAIL: old text'; exit 1; fi
echo "OK opens on profiles list"

# a profile opens its own page with every section on it
tap 'Default'; alive; dump; need 'Pick model'; need ' · live'
cp ui.xml ui_all.xml
for i in 1 2 3 4 5 6 7 8; do swipeup; dump; cat ui.xml >> ui_all.xml; done
alive
for t in 'SIM 1' 'Location' 'Apps in this profile' 'Faked apps'; do grep -q "$t" ui_all.xml || { echo "FAIL: '$t' not on profile page"; exit 1; }; done
if grep -q 'Manage' ui_all.xml; then echo 'FAIL: old Manage card'; exit 1; fi
echo "OK profile page"
tap 'Choose'; alive; dump; need 'Done'; need 'Select shown'
tapfirst; alive; dump; tap 'Done · 1'; alive; dump; need 'Default identity'; echo "OK target picker + faked app list"
tap 'Default identity'; alive; dump; need 'Main'; need 'Launch'; need 'Home'; need 'Remove from Mirage'
tap '+ New profile (new account + new ID)'; alive; dump; need 'New profile name'
tap 'OK'; alive; dump
[ "$(grep -o 'text="Launch"' ui.xml | wc -l)" -ge 2 ] || { echo "FAIL: second profile missing"; exit 1; }
echo "OK named sandbox profiles"
adb shell input keyevent KEYCODE_BACK; sleep 2; alive; dump; need ' profiles · live'; echo "OK app row shows profiles"

# back = home (autosaved), gear = settings
adb shell input keyevent KEYCODE_BACK; sleep 2; alive; dump; need 'Profiles · '; need '1 apps'
tap 'Settings'; sleep 3; alive; dump; need 'Live status'; need 'LSPosed'; need 'SYSTEM'; need 'System-wide'
swipeup; swipeup; swipeup; alive; dump; need 'Live monitor'; need 'Export'; need 'Import'; echo "OK settings"
adb shell input keyevent KEYCODE_BACK; sleep 2; alive; dump; need 'Profiles · '
tap 'Default'; alive; dump
if grep -q 'Use default' ui.xml; then echo 'FAIL: per-app editor showing on profile page'; exit 1; fi
tap 'Pick model'; alive; dump; need ' shown'; echo "OK model picker"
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

if adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime: Process: $PKG"; then echo "FAIL: crash in log"; exit 1; fi
echo "UI test passed"
