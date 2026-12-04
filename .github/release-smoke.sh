#!/usr/bin/env bash
# Installs the release APK (shrunk by R8) over the debug one and opens every main page,
# so a class that R8 stripped by mistake shows up here as a crash instead of on a phone.
set -x
PKG=com.familyhealth.app
mkdir -p shots/release
adb uninstall $PKG
adb install -g app/build/outputs/apk/release/app-release.apk
adb logcat -c
for r in today calendar notes family settings settings/reminders habits water stats assistant; do
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/.MainActivity --es open "$r"
  sleep 6
  adb exec-out screencap -p > "shots/release/${r//\//-}.png"
done
adb logcat -d > shots/release/logcat.txt
if grep -q "FATAL EXCEPTION" shots/release/logcat.txt; then
  echo "RELEASE CRASH" > shots/release/CRASHED
  grep -A30 "FATAL EXCEPTION" shots/release/logcat.txt | head -80
fi
