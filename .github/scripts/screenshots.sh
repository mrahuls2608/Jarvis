#!/bin/bash
set -x
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.jarvis.drive/.MainActivity
sleep 8
adb exec-out screencap -p > shot1.png

# Find the message box and type commands into it.
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
B=$(adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep 'com.jarvis.drive:id/input' | grep -o 'bounds="[^"]*"' | head -1)
read X1 Y1 X2 Y2 < <(echo "$B" | grep -o '[0-9]\+' | tr '\n' ' ')
X=$(( (X1 + X2) / 2 )); Y=$(( (Y1 + Y2) / 2 ))
for cmd in "what%sis%sthe%stime" "what%sis%sthe%sdate" "next%ssong" "when%sis%sthe%snext%sturn"; do
  adb shell input tap $X $Y
  sleep 1
  adb shell input text "$cmd"
  adb shell input keyevent 66
  sleep 2
done
adb shell input keyevent 4   # hide keyboard
sleep 3
adb exec-out screencap -p > shot2.png
