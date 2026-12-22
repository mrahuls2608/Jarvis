#!/usr/bin/env bash
# Installs the React Native Jarvis on the emulator, opens it, taps START, and prints
# screenshots (base64 between SHOT/END lines) plus app errors from the log.
set -u
PKG=com.jarvis.app
adb install -r Jarvis-App.apk || exit 1
for p in RECORD_AUDIO READ_CONTACTS CALL_PHONE READ_PHONE_STATE READ_CALENDAR POST_NOTIFICATIONS; do
  adb shell pm grant $PKG android.permission.$p 2>/dev/null || true
done
adb shell wm size 1080x2280
adb shell wm density 440
adb shell settings put secure show_ime_with_hard_keyboard 0 2>/dev/null || true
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
# Centre of the text box (it has no text while empty, so find it by class).
input_xy() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  adb pull /sdcard/ui.xml ui.xml >/dev/null
  local b
  b=$(grep -o 'class="android.widget.EditText"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' ui.xml | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -1)
  [ -z "$b" ] && return 1
  read -r x1 y1 x2 y2 <<<"$(echo "$b" | tr -c '0-9' ' ')"
  echo "$(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))"
}
type_cmd() {
  local xy
  xy=$(input_xy) || { echo "no input box"; return; }
  adb shell input tap $xy; sleep 1
  adb shell input text "$(echo "$1" | sed 's/ /%s/g')"; sleep 1
  adb shell input keyevent 66
  sleep 6
}
# Centre of the first element whose accessibility label (content-desc) is exactly $1.
find_desc() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  adb pull /sdcard/ui.xml ui.xml >/dev/null
  local b
  b=$(grep -o "content-desc=\"$1\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" ui.xml | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -1)
  [ -z "$b" ] && return 1
  read -r x1 y1 x2 y2 <<<"$(echo "$b" | tr -c '0-9' ' ')"
  echo "$(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))"
}
# Screen recording of the whole demo (stops at 170 s).
adb shell screenrecord --time-limit 120 --size 720x1520 --bit-rate 1500000 /sdcard/demo.mp4 &
REC=$!
sleep 2
shot home

shot welcome
adb shell input swipe 540 1800 540 500 300; sleep 1
XY=$(find_desc "Continue without an account") || XY=$(find_xy "Continue without an account")
echo "Skip button: ${XY:-not found}"
[ -n "$XY" ] && { adb shell input tap $XY; sleep 3; }
shot home2
XY=$(find_desc "Start driving mode") || XY=$(find_xy "START")
echo "START button: ${XY:-not found}"
[ -n "$XY" ] && adb shell input tap $XY
sleep 12
shot started
type_cmd "what is the time";  shot time
type_cmd "what is the date today"; shot date
type_cmd "volume up"; shot volume
type_cmd "help"; shot help
type_cmd "take me to phoenix mall"; sleep 2; adb shell am start -n com.jarvis.app/.MainActivity >/dev/null 2>&1; sleep 3; shot map
XY=$(find_desc "Settings") && { adb shell input tap $XY; sleep 4; shot settings; adb shell input swipe 540 1600 540 600 600; sleep 3; shot settings2; XY=$(find_desc "Back") && adb shell input tap $XY; sleep 3; }
XY=$(find_desc "Stop driving mode") && { adb shell input tap $XY; sleep 5; shot stopped; }
kill -INT $REC 2>/dev/null; sleep 4
adb pull /sdcard/demo.mp4 demo/android-demo.mp4 >/dev/null 2>&1 && ls -la demo
if [ -s demo/android-demo.mp4 ]; then echo "VIDEO"; base64 -w 100 demo/android-demo.mp4; echo "ENDVIDEO"; fi

echo "== Services"
adb shell dumpsys activity services $PKG | grep -E "ServiceRecord" | head -3 || true
echo "== Log"
adb logcat -d | grep -E "ReactNativeJS|AndroidRuntime|JarvisDbg|FATAL|Vosk" | tail -80 || true
if adb shell pidof $PKG >/dev/null; then echo "App still running: OK"; else echo "App is not running"; exit 1; fi
