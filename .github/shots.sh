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
for r in today calendar notes family settings settings/reminders settings/tuntun settings/display settings/account perms menu assistant water stats habits chatdemo tuntundemo memorydemo cheerdemo cheersheetdemo; do
  adb shell am force-stop $PKG
  if [ "$r" = today ]; then adb shell am start -W -n $PKG/.MainActivity
  else adb shell am start -W -n $PKG/.MainActivity --es open "$r"; fi
  shot "$i-${r//\//-}" 10
  i=$((i+1))
done

# Share posters with sample records, the full-size poster files, and what family sees after scanning.
for r in posterfull/day posterfull/streak posterfull/week viewdemo/day viewdemo/week viewdemo/streak viewdemo/none; do
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/.MainActivity --es open "$r"
  shot "$i-${r//\//-}" 10
  i=$((i+1))
done

# Scroll the Today page and tap 豚豚 on it.
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity
sleep 9
adb shell input swipe 540 1800 540 700 400
shot 30-today-scrolled 4
# 豚豚 AI: 说一句就记 on 今天, the photo's nutrition card, and a 主动关心 notification.
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity --es open saydemo
shot 40-say-on-today 9
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity --es open tuntundemo
sleep 9
adb shell input swipe 540 600 540 1500 400
sleep 1
adb shell input swipe 540 600 540 1300 400
shot 41-tuntun-nutrition 3
adb shell input swipe 540 600 540 1200 400
shot 42-tuntun-earlier 3
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity --es open caredemo
sleep 8
adb shell cmd statusbar expand-notifications
shot 43-care-notification 3
adb shell cmd statusbar collapse
shot 44-care-in-chat 2
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity --es open memorydemo
sleep 9
adb shell input swipe 540 1900 540 600 400
shot 45-memory-habits 3

# @豚豚 only by the tag: the hint after typing "@", and the green tag in the input.
for r in mentiondemo/1 mentiondemo/2; do
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/.MainActivity --es open "$r"
  shot "50-${r//\//-}" 10
done

# Family messages with the screen off: the one-time banner, the setup sheet and card, and the notifications.
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity --es open pushsheetdemo
shot 46-push-sheet 10
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity --es open pushcarddemo
shot 47-push-card 10
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity --es open pushdemo
shot 48-push-banner 10
adb shell cmd statusbar expand-notifications
shot 49-push-notifications 3
adb shell cmd statusbar collapse
# Leave the app, force deep sleep, and record whether the service, its wake lock and the watchdog alarm are still there.
adb shell input keyevent KEYCODE_HOME
sleep 3
adb shell dumpsys battery unplug
adb shell dumpsys deviceidle force-idle
sleep 20
{
  echo "== service =="; adb shell dumpsys activity services $PKG/.push.FamilyLinkService | grep -E "ServiceRecord|isForeground|foregroundServiceType|startRequested" 
  echo "== process =="; adb shell pidof $PKG
  echo "== wake lock =="; adb shell dumpsys power | grep -i "tuntun:family-link"
  echo "== watchdog alarm =="; adb shell dumpsys alarm | grep -A2 "FamilyLinkWatchdog\|$PKG" | head -20
  echo "== crashes =="; adb logcat -d -b crash | tail -40
} > shots/push-check.txt 2>&1
adb shell dumpsys deviceidle unforce
adb shell dumpsys battery reset

# 豚豚's 21:00 每日小结 card on its own.
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity --es open summarydemo
shot 31-summary-card 10
adb logcat -d -t 400 > shots/logcat.txt
