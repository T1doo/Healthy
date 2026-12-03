#!/usr/bin/env bash
# Walks through the app the way a person would (tap by visible text) and screenshots each step.
# Runs after shots.sh in the Screenshots workflow; the app is already installed and past the welcome letter.
set -x
PKG=com.familyhealth.app
mkdir -p shots/flow

shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/flow/$1.png"; }

# Taps the centre of the first on-screen element whose text or description contains $1.
# $2 picks the n-th match (default 1). Returns 1 when nothing matched.
tap() {
  adb exec-out uiautomator dump /dev/tty 2>/dev/null > /tmp/ui.xml
  local xy
  xy=$(python3 - "$1" "${2:-1}" <<'PY'
import re, sys
want, nth = sys.argv[1], int(sys.argv[2])
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
hits = []
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n); d = re.search(r'content-desc="([^"]*)"', n)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if not b: continue
    if want in ((t.group(1) if t else '') + '|' + (d.group(1) if d else '')):
        x1, y1, x2, y2 = map(int, b.groups())
        hits.append(((x1 + x2) // 2, (y1 + y2) // 2))
if len(hits) >= nth: print(*hits[nth - 1])
PY
)
  [ -z "$xy" ] && { echo "tap: '$1' not found"; return 1; }
  adb shell input tap $xy
}

# Like tap, but the text must match exactly (for numbers on the clock face).
tapx() {
  adb exec-out uiautomator dump /dev/tty 2>/dev/null > /tmp/ui.xml
  local xy
  xy=$(python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if t and b and t.group(1) == want:
        x1, y1, x2, y2 = map(int, b.groups()); print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
)
  [ -z "$xy" ] && { echo "tapx: '$1' not found"; return 1; }
  adb shell input tap $xy
}

# Drags a finger round the clock face in an arc, from angle $1 to $2 (degrees clockwise from 12).
arc() {
  adb exec-out uiautomator dump /dev/tty 2>/dev/null > /tmp/ui.xml
  python3 - "$1" "$2" > /tmp/arc.sh <<'PY'
import re, sys, math
a0, a1 = float(sys.argv[1]), float(sys.argv[2])
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    if '时间表盘' in n:
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        cx, cy, r = (x1 + x2) / 2, (y1 + y2) / 2, (x2 - x1) * 0.36
        pts = [(cx + r * math.sin(math.radians(a0 + (a1 - a0) * i / 24)), cy - r * math.cos(math.radians(a0 + (a1 - a0) * i / 24))) for i in range(25)]
        print(f"adb shell input motionevent DOWN {pts[0][0]:.0f} {pts[0][1]:.0f}")
        for x, y in pts[1:]: print(f"adb shell input motionevent MOVE {x:.0f} {y:.0f}")
        print(f"adb shell input motionevent UP {pts[-1][0]:.0f} {pts[-1][1]:.0f}")
        break
PY
  bash /tmp/arc.sh
}

back() { adb shell input keyevent KEYCODE_BACK; sleep 1.5; }
scroll() { adb shell input swipe 540 1700 540 900 350; sleep 1; }

restart() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity ${1:+--es open "$1"}; sleep 8; }

# 0. Fresh start: no preset reminder times. Set one for 起床 with the clock, recording a video of it.
restart
shot 00-today-fresh 2
tap "起床的提醒" && shot 30-bell-sheet 3
adb shell screenrecord --time-limit 20 --bit-rate 6000000 /sdcard/clock.mp4 &
REC=$!
sleep 1
tap "不提醒" && sleep 1.5 && shot 31-clock-hour 0
arc 30 200; sleep 0.6
arc 200 210; sleep 1.2
shot 32-clock-minute 0
arc 0 180; sleep 0.8
tapx "30"; sleep 1
shot 33-clock-minute-30 0
tapx "上午"; sleep 0.8
tap "就这个时间"; sleep 1.5
shot 34-bell-after 0
wait $REC
adb pull /sdcard/clock.mp4 shots/flow/clock.mp4
tap "保存"; sleep 2
shot 35-today-with-reminder 1

# 1. Morning: check in "起床" — its sheet asks how the night was.
restart
tap "起床" && shot 01-wake-sheet 3
tap "睡得" ; shot 02-wake-answer
back

# 2. Breakfast: the meal sheet.
tap "早饭" && shot 03-meal-sheet 3
back

# 3. Water: two cups from Today.
restart
tap "喝了一杯"; sleep 1; tap "喝了一杯"
shot 04-water-after 3

# 4. Mood (scroll down to the evening items).
scroll
tap "心情" && shot 05-mood-sheet 3
back
shot 06-today-after-checkins 2

# 6. Add a to-do from Today.
restart
scroll; scroll
tap "今天还没有安排" || tap "添加"
shot 08-add-sheet 3

# 6b. Calendar day detail shows water like Today does.
restart calendar
shot 07-calendar-day 2
scroll; shot 07b-calendar-day-scrolled 2

# 7. Notes tab, then the diary tab.
restart notes
tap "日记" && shot 09-diary 3

# 8. Calendar: tap tomorrow, then the mood tab.
restart calendar
tap "心情" && shot 10-calendar-mood 3
tap "待办" && shot 11-calendar-todo 3

# 9. 豚豚 without an account.
restart assistant
tap "今天怎么样" && shot 12-tuntun-ask-offline 6

# 10. Family: login page.
restart family
tap "登录" && shot 13-login 3

# 11. Habit editor: new check-in item.
restart habits
tap "新建" && shot 14-habit-new 3
scroll; shot 15-habit-new-scrolled 2

# 12. Reminder settings page, scrolled to the bottom.
restart settings/reminders
scroll; scroll; scroll; shot 16-reminders-bottom 2

# 13. Biggest font, as an older person would set it.
restart settings/display
tap "特大" && sleep 1
restart
shot 20-xl-today 2
scroll; shot 21-xl-today-scrolled 2
restart notes;    shot 22-xl-notes 2
restart calendar; shot 23-xl-calendar 2
restart settings; shot 24-xl-settings 2
restart family;   shot 25-xl-family 2
restart assistant; shot 26-xl-tuntun 2
restart menu;     shot 27-xl-menu 2
restart habits;   shot 28-xl-habits 2
restart water;    shot 29-xl-water 2
restart
tap "起床的提醒" && sleep 2 && tap "再加一个" && sleep 2 && shot 36-xl-clock 0
back; back
restart settings/display
tap "标准"

adb logcat -d -t 600 > shots/flow/logcat.txt
