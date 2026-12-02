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

back() { adb shell input keyevent KEYCODE_BACK; sleep 1.5; }
scroll() { adb shell input swipe 540 1700 540 900 350; sleep 1; }

restart() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity ${1:+--es open "$1"}; sleep 8; }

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
adb exec-out uiautomator dump /dev/tty > /tmp/ui.xml
tap "喝了一杯" || tap "+"
sleep 1; tap "喝了一杯" || true
shot 04-water-after 3

# 4. Mood (scroll down to the evening items).
scroll
tap "心情" && shot 05-mood-sheet 3
back
shot 06-today-after-checkins 2

# 5. Bell on a check-in: change its reminder.
restart
tap "提醒" 2 || true
shot 07-bell-sheet 3
back

# 6. Add a to-do from Today.
scroll; scroll
tap "今天还没有安排" || tap "添加"
shot 08-add-sheet 3
back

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
restart settings/display
tap "标准"

adb logcat -d -t 600 > shots/flow/logcat.txt
