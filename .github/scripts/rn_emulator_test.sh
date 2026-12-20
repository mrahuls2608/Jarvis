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

shot() {
  adb exec-out screencap -p > "$1.png"
  echo "SHOT $1"; base64 -w0 "$1.png"; echo; echo "END"
}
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

echo "== Services"
adb shell dumpsys activity services $PKG | grep -E "ServiceRecord" | head -3 || true
echo "== Log"
adb logcat -d | grep -E "ReactNativeJS|AndroidRuntime|JarvisDbg|FATAL|Vosk" | tail -80 || true
if adb shell pidof $PKG >/dev/null; then echo "App still running: OK"; else echo "App is not running"; exit 1; fi
