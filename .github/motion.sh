#!/usr/bin/env bash
# Records the app's motion as short videos (turned into GIFs by the workflow):
# tab switches, a check-in, opening a page and swiping back, and 豚豚's chat.
# Runs after shots.sh; the app is installed and past the welcome letter.
set -x
PKG=com.familyhealth.app
mkdir -p shots/motion

# Taps the centre of the first on-screen element whose text or description contains $1.
tap() {
  adb exec-out uiautomator dump /dev/tty 2>/dev/null > /tmp/ui.xml
  local xy
  xy=$(python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n); d = re.search(r'content-desc="([^"]*)"', n)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if b and want in ((t.group(1) if t else '') + '|' + (d.group(1) if d else '')):
        x1, y1, x2, y2 = map(int, b.groups()); print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
)
  [ -z "$xy" ] && { echo "tap: '$1' not found"; return 1; }
  adb shell input tap $xy
}

restart() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity ${1:+--es open "$1"}; sleep 7; }

rec() { adb shell rm -f /sdcard/m.mp4; adb shell screenrecord --size 540x1200 --bit-rate 6000000 /sdcard/m.mp4 & REC=$!; sleep 1; }
cut() { sleep 0.8; adb shell pkill -2 screenrecord; wait $REC; sleep 1; adb pull /sdcard/m.mp4 "shots/motion/$1.mp4"; }

# Gesture navigation, so "back" is a swipe from the screen edge that pages can follow.
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural || true
adb shell settings put global enable_back_animation 1 || true
sleep 3

# 1. Tabs: today → calendar → notes → family → today.
restart
rec
tap "日历"; sleep 1.2
tap "笔记"; sleep 1.2
tap "家庭"; sleep 1.2
tap "今天"; sleep 1.4
cut 1-tabs

# 2. Check-ins: tick 洗漱, then two cups of water.
restart
rec
tap "打卡：洗漱"; sleep 1.6
tap "喝了一杯"; sleep 1.6
tap "已完成：洗漱"; sleep 1.2
tap "打卡：洗漱"; sleep 1.6
cut 2-checkin

# 3. Open the check-in list, then drag back from the left edge step by step, like a slow finger:
# first a peek that is let go of halfway (the page springs back), then all the way.
drag() {  # drag from x=2 to $1, then back to $2, then lift
  adb shell input motionevent DOWN 2 1300
  for x in $(seq 40 40 "$1"); do adb shell input motionevent MOVE "$x" 1300; done
  if [ "$2" -lt "$1" ]; then for x in $(seq "$1" -60 "$2"); do adb shell input motionevent MOVE "$x" 1300; done; fi
  adb shell input motionevent UP "$2" 1300
}
restart
rec
tap "管理"; sleep 1.6
drag 420 20; sleep 1.4
drag 760 760; sleep 1.6
cut 3-swipe-back

# 4. 豚豚 grows out of its button, then closes back into it.
restart
rec
tap "豚豚"; sleep 2.2
adb shell input keyevent KEYCODE_BACK; sleep 1.6
cut 4-tuntun

# 5. Calendar: pick a few days; the day card slides the way you moved.
restart calendar
rec
adb exec-out uiautomator dump /dev/tty 2>/dev/null > /tmp/ui.xml
for d in 3 10 6 20; do
  python3 - "$d" > /tmp/xy <<'PY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if t and b and t.group(1) == want:
        x1, y1, x2, y2 = map(int, b.groups()); print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
  [ -s /tmp/xy ] && adb shell input tap $(cat /tmp/xy); sleep 1.3
done
cut 5-calendar

# 6. Cheering 妈妈's check-in: 点赞, 加油, then a sticker.
restart cheersheetdemo
rec
tap "点赞"; sleep 1.4
tap "加油"; sleep 1.4
tap "抱抱"; sleep 1.6
cut 6-cheer

# 7. Reorder check-ins: long-press a row on 今天, drag it down two places, let go; then in 管理.
center() {  # prints the centre of the first element whose text is exactly $1
  adb exec-out uiautomator dump /dev/tty 2>/dev/null > /tmp/ui.xml
  python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if t and b and t.group(1) == want:
        x1, y1, x2, y2 = map(int, b.groups()); print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
}
longdrag() {  # long-press at ($1,$2), then slide to y=$3 and let go
  adb shell input motionevent DOWN "$1" "$2"; sleep 0.9
  local step=24; [ "$3" -lt "$2" ] && step=-24
  for y in $(seq "$2" "$step" "$3"); do adb shell input motionevent MOVE "$1" "$y"; done
  sleep 0.3; adb shell input motionevent UP "$1" "$3"
}
restart
adb shell input swipe 540 1700 540 900 400; sleep 1.5
rec
read X Y < <(center "起床"); read X2 Y2 < <(center "早饭")
if [ -n "$Y" ] && [ -n "$Y2" ]; then longdrag 500 "$Y" $((Y + (Y2 - Y) * 2 + 20)); fi
sleep 1.6
read X Y < <(center "心情")
[ -n "$Y" ] && longdrag 500 "$Y" $((Y - 330))
sleep 1.6
cut 7-reorder-today
restart habits
rec
read X Y < <(center "洗漱"); [ -n "$Y" ] && longdrag 500 "$Y" $((Y + 420))
sleep 1.6
cut 8-reorder-manage

ls -la shots/motion
