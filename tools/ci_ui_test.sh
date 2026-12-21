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
need 'Mirage'; need 'Pick model'; need 'Device'; need 'Network'; need 'Apps'; need 'Settings'
if grep -q 'How to use' ui.xml || grep -q '设备伪装' ui.xml; then echo 'FAIL: old text'; exit 1; fi
echo "OK device tab"

tap 'SIM'; alive; dump; need 'SIM 1'; echo "OK SIM tab"
tap 'Network'; alive; dump; need 'Location'; echo "OK network tab"
tap 'Apps'; alive; dump; need 'System-wide'; need 'All apps in scope'; need 'Target apps'; need 'App profiles'; echo "OK apps tab"
tap 'Manage'; alive; dump; need 'App profiles'
tapfirst; sleep 2; alive; dump; need 'Main'; need 'Launch'
tap '+ New profile (new account + new ID)'; alive; dump; need 'Profile 2'; echo "OK sandbox profiles"
adb shell input keyevent KEYCODE_BACK; sleep 2; alive; dump
tap 'Choose'; alive; dump; need 'Done'; need 'Select shown'
adb shell input keyevent KEYCODE_BACK; sleep 2; alive; dump; echo "OK target picker"
tap 'Settings'; sleep 3; alive; dump; need 'Live status'; need 'LSPosed'; need 'SYSTEM'
swipeup; swipeup; swipeup; alive; dump; need 'Live monitor'; need 'Export'; need 'Import'; echo "OK settings tab"
tap 'Device'; alive; dump
tap 'Pick model'; alive; dump; need ' shown'; echo "OK model picker"
adb shell input keyevent KEYCODE_BACK; sleep 2; alive

if adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime: Process: $PKG"; then echo "FAIL: crash in log"; exit 1; fi
echo "UI test passed"
