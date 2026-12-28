#!/bin/sh
# Opens the example app on the running emulator, taps through it and saves pictures.
set -x
name=${1:-android}
mkdir -p screens
adb shell settings put global hide_error_dialogs 1 # the emulator is slow, and its own warnings cover the app
adb shell settings put global window_animation_scale 0
sleep 20
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
timeout 60 adb shell am start -W -n com.panelark.demo/.MainActivity
sleep 12
tap() { # finds a text on the screen and taps its middle
  timeout 40 adb shell uiautomator dump /sdcard/ui.xml; timeout 20 adb shell cat /sdcard/ui.xml > ui.xml
  xy=$(python3 -c "import re,sys;t=open('ui.xml').read();m=re.search(r'text=\"%s\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"'%sys.argv[1],t);print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2)" "$1"); adb shell input tap $xy; sleep 4
}
if [ "$name" = android17 ]; then timeout 30 adb exec-out screencap -p > screens/$name-0.png; tap "Allow"; sleep 8; fi
timeout 30 adb exec-out screencap -p > screens/$name-1.png
tap "Shop plants"; timeout 30 adb exec-out screencap -p > screens/$name-2.png
tap "Desert cactus" || tap "Monstera"; timeout 30 adb exec-out screencap -p > screens/$name-3.png
adb shell cmd uimode night yes; sleep 4; timeout 30 adb exec-out screencap -p > screens/$name-4.png
adb shell input keyevent 4; sleep 2; timeout 30 adb exec-out screencap -p > screens/$name-5.png
adb logcat -d | grep -E "Panelark:|AndroidRuntime|FATAL" > screens/$name-log.txt || true
