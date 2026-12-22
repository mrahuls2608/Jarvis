#!/usr/bin/env bash
# Installs the React Native Jarvis on the emulator, opens it, taps START, and prints
# screenshots (base64 between SHOT/END lines) plus app errors from the log.
set -u
PKG=com.jarvis.app
adb install -r Jarvis-App.apk || exit 1
for p in RECORD_AUDIO READ_CONTACTS CALL_PHONE READ_PHONE_STATE READ_CALENDAR POST_NOTIFICATIONS; do
  adb shell pm grant $PKG android.permission.$p 2>/dev/null || true
done
adb logcat -c
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null
sleep 25

mkdir -p demo
shot() {
  adb exec-out screencap -p > "demo/$1.png"
  echo "SHOT $1"; base64 -w0 "demo/$1.png"; echo; echo "END"
}
# Centre of the first on-screen element whose text matches $1 (from a UI dump).
find_xy() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  adb pull /sdcard/ui.xml ui.xml >/dev/null
  local b
  b=$(grep -o "text=\"$1[^\"]*\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" ui.xml | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -1)
  [ -z "$b" ] && return 1
  read -r x1 y1 x2 y2 <<<"$(echo "$b" | tr -c '0-9' ' ')"
  echo "$(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))"
}
type_cmd() {
  local xy
  xy=$(find_xy "Type a command") || { echo "no input box"; return; }
  adb shell input tap $xy; sleep 1
  adb shell input text "$(echo "$1" | sed 's/ /%s/g')"; sleep 1
  adb shell input keyevent 66; sleep 1
  adb shell input keyevent 4 2>/dev/null || true   # hide keyboard
  sleep 5
}
# Screen recording of the whole demo (stops at 170 s).
adb shell screenrecord --time-limit 170 --bit-rate 6000000 /sdcard/demo.mp4 &
REC=$!
sleep 2
shot home

adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb pull /sdcard/ui.xml ui.xml >/dev/null
B=$(grep -o 'text="▶  START"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' ui.xml | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -1)
echo "START button: ${B:-not found}"
if [ -n "$B" ]; then
  read -r x1 y1 x2 y2 <<<"$(echo "$B" | tr -c '0-9' ' ')"
  adb shell input tap $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))
fi
sleep 12
shot started
type_cmd "what is the time";  shot time
type_cmd "what is the date today"; shot date
type_cmd "volume up"; shot volume
type_cmd "help"; shot help
XY=$(find_xy "⚙") && { adb shell input tap $XY; sleep 4; shot settings; adb shell input swipe 540 1600 540 600 600; sleep 3; shot settings2; XY=$(find_xy "← Back") && adb shell input tap $XY; sleep 3; }
XY=$(find_xy "■  STOP") && { adb shell input tap $XY; sleep 5; shot stopped; }
kill -INT $REC 2>/dev/null; sleep 4
adb pull /sdcard/demo.mp4 demo/android-demo.mp4 >/dev/null 2>&1 && ls -la demo

echo "== Services"
adb shell dumpsys activity services $PKG | grep -E "ServiceRecord" | head -3 || true
echo "== Log"
adb logcat -d | grep -E "ReactNativeJS|AndroidRuntime|JarvisDbg|FATAL|Vosk" | tail -80 || true
if adb shell pidof $PKG >/dev/null; then echo "App still running: OK"; else echo "App is not running"; exit 1; fi
