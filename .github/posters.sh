#!/usr/bin/env bash
# The share page with a real poster export, run last so a stuck emulator can't cost the other shots.
set -x
PKG=com.familyhealth.app
mkdir -p shots/posters
# release-smoke.sh leaves the release build installed; the demo routes are in the debug build.
timeout 120 adb install -r -g app/build/outputs/apk/debug/app-debug.apk || { adb uninstall $PKG; timeout 120 adb install -g app/build/outputs/apk/debug/app-debug.apk; }
for k in day streak week; do
  timeout 30 adb shell am force-stop $PKG
  timeout 10 adb logcat -c
  timeout 60 adb shell am start -W -n $PKG/.MainActivity --es open "posterdemo/$k"
  sleep 10
  timeout 30 adb exec-out screencap -p > "shots/40-posterdemo-$k.png"
  timeout 30 adb logcat -d -t 300 > "shots/posters/logcat-$k.txt"
  timeout 30 adb pull "/sdcard/Android/data/$PKG/files/poster-$k.png" "shots/posters/$k.png" || true
done
