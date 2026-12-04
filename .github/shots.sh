#!/usr/bin/env bash
# Installs the debug APK and screenshots each main screen. Used by the Screenshots workflow.
set -x
mkdir -p shots
PKG=com.familyhealth.app
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
adb shell wm size 1080x2400
adb shell wm density 440

shot() { sleep "${2:-5}"; adb exec-out screencap -p > "shots/$1.png"; }

# First launch opens the welcome letter.
adb shell am start -W -n $PKG/.MainActivity
shot 01-guide-1 7
adb shell input swipe 900 1200 150 1200 250
shot 02-guide-2 3
adb shell input swipe 900 1200 150 1200 250
shot 03-guide-3 3

i=10
for r in today calendar notes family settings settings/reminders settings/tuntun settings/display settings/account perms menu assistant water stats habits chatdemo tuntundemo memorydemo; do
  adb shell am force-stop $PKG
  if [ "$r" = today ]; then adb shell am start -W -n $PKG/.MainActivity
  else adb shell am start -W -n $PKG/.MainActivity --es open "$r"; fi
  shot "$i-${r//\//-}" 10
  i=$((i+1))
done

# Share posters with sample records, the full-size poster files, and what family sees after scanning.
for r in posterfull/day posterfull/streak posterfull/week viewdemo/day viewdemo/week viewdemo/streak viewdemo/none posterdemo/day posterdemo/streak posterdemo/week; do
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/.MainActivity --es open "$r"
  shot "$i-${r//\//-}" 10
  i=$((i+1))
done
mkdir -p shots/posters
for k in day streak week; do adb pull "/sdcard/Android/data/$PKG/files/poster-$k.png" "shots/posters/$k.png" || true; done

# Scroll the Today page and tap 豚豚 on it.
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity
sleep 9
adb shell input swipe 540 1800 540 700 400
shot 30-today-scrolled 4
adb logcat -d -t 400 > shots/logcat.txt
