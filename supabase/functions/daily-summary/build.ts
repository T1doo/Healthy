// Pure helpers for the daily summary: turn one family's shared rows into the card the app draws
// and the facts 豚豚 writes about. No I/O here, so it can be tested on its own.

/** A row of shared_checkins: one person's progress on one item for one day. */
export interface SharedRow {
  user_id: string;
  habit_id: string;
  name: string;
  count: number;
  target: number;
  note: string;
  detail: string;
  value: number | null;
}

/** A family-visible check-in from sync_checkins (data holds itemId, value, note, createdAt). */
export interface CheckRow {
  user_id: string;
  day: string;
  data: { itemId?: string; value?: number; note?: string | null; createdAt?: number };
}

export interface Member { id: string; name: string }

/** One pill on the card. state: ok (done), todo (not yet), info (just a fact). */
export interface Chip { text: string; state: "ok" | "todo" | "info"; kind: string }

export interface MemberCard { uid: string; name: string; done: number; total: number; chips: Chip[] }

export interface Card { day: string; members: MemberCard[] }

const MEALS = new Set(["breakfast", "lunch", "dinner"]);

export function moodLabel(v: number): string {
  if (v > 100) return "超级开心";
  if (v >= 80) return "开心";
  if (v >= 60) return "不错";
  if (v >= 40) return "平静";
  if (v >= 20) return "有点低落";
  return "很低落";
}

/** "7:05" for a time in ms, in the given zone. */
export function clock(ms: number, tz: string): string {
  const p = Object.fromEntries(new Intl.DateTimeFormat("en-GB", { timeZone: tz, hour: "2-digit", minute: "2-digit", hourCycle: "h23" })
    .formatToParts(new Date(ms)).map((x) => [x.type, x.value]));
  return `${Number(p.hour)}:${p.minute}`;
}

function litres(ml: number): string {
  const l = ml / 1000;
  return (Math.round(l * 10) / 10).toString();
}

/**
 * Builds the card. [rows] are today's shared rows already limited to family-visible items;
 * [checks] are today's and yesterday's family-visible check-ins (for wake and sleep times).
 */
export function buildCard(day: string, yesterday: string, members: Member[], rows: SharedRow[], checks: CheckRow[], tz: string): Card {
  return {
    day,
    members: members.map((m) => {
      const mine = rows.filter((r) => r.user_id === m.id);
      const chips: Chip[] = [];
      let done = 0;
      let total = 0;
      const timeOf = (d: string, item: string, last = false) => {
        const list = checks.filter((c) => c.user_id === m.id && c.day === d && c.data?.itemId === item && c.data?.createdAt)
          .map((c) => c.data.createdAt!).sort((a, b) => a - b);
        return list.length ? (last ? list[list.length - 1] : list[0]) : null;
      };

      // Last night's bedtime first: tonight's has not happened yet at 21:00.
      const slept = timeOf(yesterday, "sleep", true);
      if (slept != null) chips.push({ text: `昨晚 ${clock(slept, tz)} 睡`, state: "info", kind: "sleep" });

      const wake = mine.find((r) => r.habit_id === "wake");
      if (wake) {
        total++;
        const at = timeOf(day, "wake");
        if (wake.count >= wake.target) done++;
        chips.push(wake.count >= wake.target
          ? { text: at != null ? `${clock(at, tz)} 起床` : "已起床", state: "ok", kind: "wake" }
          : { text: "起床没打卡", state: "todo", kind: "wake" });
      }

      const meals = mine.filter((r) => r.detail === "meal" || MEALS.has(r.habit_id));
      if (meals.length) {
        const ate = meals.filter((r) => r.count >= r.target).length;
        total += meals.length;
        done += ate;
        chips.push({ text: meals.length === 3 ? `三餐 ${ate}/3` : `吃饭 ${ate}/${meals.length}`, state: ate === meals.length ? "ok" : "todo", kind: "meal" });
      }

      const water = mine.find((r) => r.detail === "water");
      if (water && water.target > 0) {
        total++;
        const ok = water.count >= water.target;
        if (ok) done++;
        chips.push({ text: `喝水 ${litres(water.count)}/${litres(water.target)}L`, state: ok ? "ok" : "todo", kind: "water" });
      }

      const mood = mine.find((r) => r.detail === "mood");
      if (mood) {
        total++;
        if (mood.count >= mood.target) done++;
        if (mood.value != null && mood.value >= 0) chips.push({ text: moodLabel(mood.value), state: "info", kind: "mood" });
      }

      // Everything else (exercise, rehab, medicine, washing, ...). Tonight's bedtime is left out.
      for (const r of mine) {
        if (r === wake || r === water || r === mood || meals.includes(r) || r.habit_id === "sleep") continue;
        total++;
        const ok = r.count >= r.target;
        if (ok) done++;
        chips.push({ text: r.target > 1 ? `${r.name} ${Math.min(r.count, r.target)}/${r.target}` : r.name, state: ok ? "ok" : "todo", kind: "other" });
      }
      return { uid: m.id, name: m.name, done, total, chips };
    }),
  };
}

/** True when nobody shared anything today, so there is nothing worth posting. */
export function isEmpty(card: Card): boolean {
  return card.members.every((m) => m.total === 0 && m.chips.length === 0);
}

/** The facts 豚豚 gets, per person: the card plus meal and other notes. */
export function facts(card: Card, rows: SharedRow[]): string {
  return card.members.map((m) => {
    if (!m.total && !m.chips.length) return `${m.name}：今天没有分享打卡`;
    const notes = rows.filter((r) => r.user_id === m.uid && r.note).map((r) => `${r.name}：${r.note.slice(0, 60)}`);
    const pills = m.chips.map((c) => `${c.text}${c.state === "ok" ? "✓" : c.state === "todo" ? "（没完成）" : ""}`);
    return `${m.name}：完成 ${m.done}/${m.total}；${pills.join("，")}${notes.length ? `；备注：${notes.join("；")}` : ""}`;
  }).join("\n");
}

export const SUMMARY_PROMPT = `你是「豚豚」，一只头顶小嫩芽的水豚，是家庭健康打卡 App 的小助手。现在是晚上 9 点，你要在家庭群里发今天的「每日小结」。
下面是每位家人今天分享给家人的打卡（只有这些，不要编造别的）。请写 3 到 5 句话：
- 按人说，先夸做得好的地方，具体到事情（比如康复训练做完了、水喝够了）；
- 对没完成的温和提醒一句明天怎么做，不责备，不说教；
- 没有分享打卡的家人，轻轻带一句关心就好，不要说他"没打卡"；
- 有人在养伤或康复时，多一点鼓励；
- 最后一句跟大家道晚安。
口语化、温暖、简短，像家里的小宠物在说话，可以用一两个表情符号。不要用标题、列表或 Markdown，直接输出要发的话。你不是医生，不做诊断。`;
