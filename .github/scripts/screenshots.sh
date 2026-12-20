#!/bin/bash
set -x
P=com.jarvis.drive
adb install -r app/build/outputs/apk/full/debug/app-full-debug.apk
adb shell am start -n $P/.MainActivity
sleep 8
adb exec-out screencap -p > shot1.png

# Turn off the on-screen keyboard so typed keys go straight to the app.
for i in $(adb shell ime list -s); do adb shell ime disable "$i"; done
# Type a few commands into the message box (tap it once; it keeps focus after sending).
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
B=$(adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep "$P:id/input" | grep -o 'bounds="[^"]*"' | head -1)
read X1 Y1 X2 Y2 < <(echo "$B" | grep -o '[0-9]\+' | tr '\n' ' ')
adb shell input tap $(( (X1 + X2) / 2 )) $(( (Y1 + Y2) / 2 ))
sleep 2
for cmd in "what%sis%sthe%stime" "what%sis%sthe%sdate" "next%ssong" "when%sis%sthe%snext%sturn" "call%sMom"; do
  adb shell input text "$cmd"
  sleep 2
  adb shell input keyevent 66
  sleep 2
done
sleep 3
adb exec-out screencap -p > shot2.png

# Driving mode on.
for p in RECORD_AUDIO READ_CONTACTS CALL_PHONE READ_PHONE_STATE POST_NOTIFICATIONS; do
  adb shell pm grant $P android.permission.$p
done
adb shell am start -n $P/.MainActivity -a com.jarvis.drive.START_DRIVING
sleep 15
adb exec-out screencap -p > shot3.png
# Status screen (tap the version number).
adb shell uiautomator dump /sdcard/ui2.xml >/dev/null
B=$(adb shell cat /sdcard/ui2.xml | tr '>' '\n' | grep "$P:id/versionText" | grep -o 'bounds="[^"]*"' | head -1)
read X1 Y1 X2 Y2 < <(echo "$B" | grep -o '[0-9]\+' | tr '\n' ' ')
adb shell input tap $(( (X1 + X2) / 2 )) $(( (Y1 + Y2) / 2 ))
sleep 2
adb exec-out screencap -p > shot5.png
adb shell input keyevent 4
sleep 1
echo "=== Jarvis debug log"; adb logcat -d -s JarvisDbg:I | tail -40

# Dark mode.
adb shell cmd uimode night yes
sleep 6
adb exec-out screencap -p > shot4.png
