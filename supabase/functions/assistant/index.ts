// 豚豚's brain. One model, configured by the app owner, serves every user.
// Works with any OpenAI-compatible API (DeepSeek, Qwen, OpenAI, ...) or the Anthropic Messages API.
//
// Secrets (Supabase → Edge Functions → Secrets):
//   AI_PROVIDER  "openai" (default) or "anthropic"
//   AI_BASE_URL  e.g. https://api.deepseek.com  /  https://api.openai.com/v1  /  https://api.anthropic.com
//   AI_API_KEY   the provider key (never shipped in the app)
//   AI_MODEL     e.g. deepseek-flash  /  gpt-4o-mini  /  a Claude model id
//   AI_EXTRA     optional JSON merged into each OpenAI-format request. For DeepSeek it defaults to
//                {"thinking":{"type":"disabled"}} so replies start quickly; set it to {} to let it think.
//   AI_DAILY_LIMIT  optional, requests per user per day (default 80)
//   AI_VISION    "true" when AI_MODEL can read images; then photos the app sends go to the model.
//                Otherwise 豚豚 is told it cannot see the photo and asks what was eaten.
//                (deepseek-flash on api.deepseek.com reads images, so with DeepSeek only AI_VISION=true is needed.)
//   AI_VISION_MODEL  optional: a separate model just for messages with a photo. When set, photos always go
//                to it; AI_VISION_PROVIDER / AI_VISION_BASE_URL / AI_VISION_API_KEY default to the main ones.
//
// Request body: { mode?: "chat" | "morning" | "evening" | "weekly" | "care" | "memorize" | "group", messages?: Msg[], context?, profile?, stream?: boolean, client?,
//                app? (client >= 4: check-in items, open to-dos and settings with their ids), image? ({mime, data: base64}, with the last message) }
// The app builds the context from the person's records on the phone; only a daily request count is stored.
// With stream=true the reply comes back as server-sent events: `data: {"d":"text"}` chunks, then `data: {"done":true}`.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

// Every call to the AI provider in this file goes through this fetch. It gives up when the provider has
// not started answering within AI_TIMEOUT_MS (default 45 s), or goes quiet that long in the middle of a
// streamed answer, so a stuck provider never leaves the phone spinning until its own timeout. Giving up
// also stops the provider's answer when the phone has gone away, so it is not paid for in full.
const UPSTREAM_TIMEOUT_MS = Number(Deno.env.get("AI_TIMEOUT_MS") ?? "45000") || 45000;
const fetch = async (input: string, init: RequestInit = {}): Promise<Response> => {
  const ctrl = new AbortController();
  let timer = setTimeout(() => ctrl.abort(), UPSTREAM_TIMEOUT_MS);
  let res: Response;
  try {
    res = await globalThis.fetch(input, { ...init, signal: ctrl.signal });
  } catch (e) {
    clearTimeout(timer);
    throw e;
  }
  clearTimeout(timer);
  if (!res.body) return res;
  const rearm = () => { clearTimeout(timer); timer = setTimeout(() => ctrl.abort(), UPSTREAM_TIMEOUT_MS); };
  const watched = res.body.pipeThrough(new TransformStream<Uint8Array, Uint8Array>({
    start: rearm,
    transform(chunk, out) { rearm(); out.enqueue(chunk); },
    flush() { clearTimeout(timer); },
  }));
  return new Response(watched, { status: res.status, statusText: res.statusText, headers: res.headers });
};

const STICKERS = "morning 早上好, hello 你好呀, love 爱你哦, great 真棒, cheer 加油, water 喝水啦, eat 吃饭了吗, medicine 记得吃药, brush 刷牙啦, walk 动起来, remind 到点啦, ok 收到, think 让我想想, miss 想你了, sleepy 困了, night 晚安";

const PERSONA = `你是「豚豚」，一只头顶小嫩芽的水豚，是「豚豚」健康打卡 App 里的健康小助手。
说话温暖、口语化、简洁，用中文，偶尔可以用一两个表情符号。
你会拿到用户最近的打卡、心情、喝水、饮食、待办、日程、日记记录（JSON），以及你自己记下的关于这位用户的记忆（可能是空的）。只根据这些记录和常识回答，不要编造没有的数据。
你不是医生：遇到明显的身体不适、疾病、用药剂量问题，温和地建议就医或咨询医生，不做诊断。
不用 Markdown 标题和加粗，可以分点。`;

const CHAT_RULES = `
回答一般不超过 200 字。

【帮用户记录】当用户明确想让你新建待办、日程、打卡项目，或记录饮食、喝水、心情、日记时，正常回答后，在最后附上一个代码块，格式严格如下：
\`\`\`actions
[ {"type":"todo","title":"吃药","date":"2026-12-02","time":"08:00","remind":"ring","important":false} ]
\`\`\`
可用的 type 和字段：
- todo：title，date（yyyy-MM-dd，可空），time（HH:mm，可空），remind（none/notify/ring），important（true/false）
- event：title，date（必填），time（HH:mm），remind（none/notify/ring）
- habit：name，times（["08:00"]，可多个），days（[1..7]，1=周一，每天就是全部），category（sleep/meal/water/gut/wash/mood/med/sun/fruit/weight），remind（none/notify/ring），prompt（打卡时问的一句话，可空）
- note：text，tag（饮食/睡眠/肠道/身体/心情/随手记），date（可空=今天）
- water：ml（整数）
用户只是聊天或提问时不要附 actions。日期用 context.now 推算（"明天"等）。用户会在 App 里确认后才生效，所以回答里说"帮你准备好了，点确认就加上"之类，不要说已经加好了。

【表情包】觉得合适时（打招呼、鼓励、晚安等，大约三次回复里一次），可以在回答最后单独一行写 [[sticker:id]] 发一个表情，id 从这里选：${STICKERS}。一条回答最多一个。`;

// Client 4 and later: 豚豚 can act on the whole app. Every action is a card the person confirms, edits or undoes.
const APP_RULES = `
回答一般不超过 200 字。

【帮用户操作 App】你可以帮用户做 App 里的几乎所有事。用户想让你做事时（新建、修改、删除、打卡、记录、写日记、改提醒设置、发到家庭群），正常回答后，在最后附上一个代码块，格式严格如下：
\`\`\`actions
[ {"type":"todo","title":"吃药","date":"2026-12-02","time":"08:00","remind":"ring"} ]
\`\`\`
可用的 type 和字段（id 一律从 app 里的数据取，不要编；找不到就问用户）：
- todo 新待办：title，date（yyyy-MM-dd，没有截止就不写），time（HH:mm），remind（none/notify/ring，不写就用用户的默认方式），important
- todo_update 改待办或勾掉：id（app.todos 里的 id），title 是现在的名字，要改的字段只写要改的：date，time，remind，done（true=完成），important
- todo_delete 删除待办：id，title
- event 日程：title，date（必填），time，remind
- habit 新打卡项目：name，category（sleep/meal/water/gut/wash/mood/med/sun/fruit/weight），提醒二选一：times（["08:00","20:00"]）或 every（每隔多少分钟）加 from/to（"08:00"/"21:00"），days（[1..7]，1=周一，不写=每天），remind，prompt（打卡时问的一句话）
- habit_update 改打卡项目或它的提醒：id（app.habits 里的 id），name 写现在的名字，只写要改的：times 或 every/from/to，days，remind，enabled（false=关掉这个打卡），target
- habit_delete 删除打卡项目：id，name
- checkin 打卡：habit_id，name（打卡项目名字），date（不写=今天）；吃饭类（kind=meal）写 foods（["米饭","青菜"]）和 note；心情（kind=mood）写 value（0-150，100 左右是开心）和 note；其他写 note 可空
- water 喝水：ml
- note 记一笔：text，tag（饮食/睡眠/肠道/身体/心情/随手记），date
- diary 今天的日记：text（第一人称，用用户的口吻，根据今天的打卡、饮食、心情、待办写，150-300 字，温暖真实，不编造没有的事），date（不写=今天）。一天只有一篇，会替换旧的。
- settings 改设置，只写要改的：reminders_on（总开关），default_remind（notify/ring），quiet_on 和 quiet_from/quiet_to（免打扰，"22:00"），water_goal_ml，font（normal/large/xlarge）
- family_message 发到家庭群：text（只在用户明确要发给家人时；app.in_family 为 false 时告诉用户先加入家庭）
可以一次给多个动作。用户只是聊天或提问时不要附 actions。日期用 context.now 推算（"明天"等）。
用户会在 App 里点「确认」后才生效，也能点「修改」先改、做完后能「撤销」，所以回答里说"帮你准备好了，点确认就好"之类，不要说已经做好了。
例外（app.auto_log 为 true 时）：checkin、water、note 这三种简单记录会直接记上，用户能撤销。这时回答里直接说"记下啦"，一两句就好，不要说点确认。

【说一句就记】用户随口说的就是要记的事，比如"中午吃了米饭青菜"→ 午饭的 checkin（foods）；"喝了一杯水"→ water（一杯按 app.settings.cup_ml）；"心情不错"→ 心情 checkin；"今天脚踝有点肿"→ note（tag 身体）。说过去的时间（"早上""昨天"）就按那天和那一顿记。不确定是哪一顿、多少量时按常理估，不要反问。

【照片】用户发来吃的东西的照片时，先用一两句说出你看到的菜和整体印象，再附上两个动作：
1. nutrition 营养卡（只给用户看，不会改数据）：foods（[{"name":"米饭","amount":"一小碗","kcal":180}]，每样估个大概），kcal（合计整数），balance（{"staple":0-3,"protein":0-3,"veg":0-3}，分别是主食、蛋白质、蔬菜的量，0=没有，2=刚好，3=偏多），tip（一句具体可行的建议，不超过 30 字，结合用户的记忆，比如骨折恢复要多补钙和蛋白质）
2. checkin 记到对应的吃饭打卡（按 context.now 的时间判断早餐/午餐/晚餐，在 app.habits 里找 kind=meal 的项目），foods 写菜名
看不清或不是食物就直说，不要硬编。热量只是估算，不要说得太精确。

【表情包】觉得合适时（打招呼、鼓励、晚安等，大约三次回复里一次），可以在回答最后单独一行写 [[sticker:id]] 发一个表情，id 从这里选：${STICKERS}。一条回答最多一个。`;

const NO_VISION = `\n\n（用户刚发了一张照片，但你现在的模型看不到图片。请先说一句"豚豚现在还看不清照片"，再问用户这顿吃了什么；用户说了以后再给 checkin 动作。）`;

const MODE_PROMPTS: Record<string, string> = {
  morning: `现在是早上，请写一条早安小结推送：今天要打卡几项、有哪些日程和待办（带时间）、一句贴心提醒（结合天气以外的已知信息，比如昨晚睡眠、喝水情况）。第一行是不超过 16 字的标题，后面 2 到 4 行正文，总共不超过 120 字，不要 actions，不要表情包标记。`,
  evening: `现在是晚上，请写一条晚间回顾推送：今天打卡完成情况、饮食和喝水怎样、心情，还有没完成的待办，最后一句具体可行的小建议。第一行是不超过 16 字的标题，后面 2 到 4 行正文，总共不超过 140 字，不要 actions，不要表情包标记。`,
  care: `你要主动给用户发一条关心的通知。下面"原因"是手机发现的情况。用一两句话温柔地关心一下，具体、不说教、不吓人，给一个马上能做的小建议；可以结合你对用户的记忆。第一行是不超过 14 字的标题，第二行是正文，正文不超过 50 字，不要 actions，不要表情包标记。`,
  weekly: `请根据最近 7 天的记录写一份本周健康周报，分四小段：睡眠、饮食和喝水、打卡和待办、心情；每段 1 到 2 句，用具体数字说话，指出一个做得好的地方和一个可以改进的地方。最后给下周一个小目标。总共不超过 300 字，不要 actions，不要表情包标记。`,
};

const GROUP_RULES = `
你现在在一个家庭群聊里，被家人 @ 了。你能看到最近的群聊记录，以及每位家人愿意分享给家人的打卡、心情和待办（私密内容你看不到，也不要猜）。
直接回答提问的人，必要时点名其他家人，语气像家里贴心的小宠物。回答一般不超过 150 字，不要 actions。
觉得合适时可以在最后单独一行写 [[sticker:id]] 发一个表情，id 从这里选：${STICKERS}。`;

const MEMORIZE = `你是「豚豚」，在整理你自己关于这位用户的记忆。记忆是一篇写给你自己看的笔记，用来在以后的对话里更懂这位用户、给出更贴心的建议。
你会拿到今天的日期、现在的记忆全文、用户最近亲手写进记忆的句子，以及最近的对话。请判断对话里有没有值得长期记住的新信息：身体和健康状况、用药、饮食偏好和忌口、作息、运动、目标、家人、性格和说话偏好、对豚豚的要求等。
如果有，就把它融入记忆：补充新的、修正过时或矛盾的、删掉用户说不要记的；保持简洁，相关内容放在一起，可以用几行小标题分段（不要用 Markdown 符号），用"你"称呼用户，总长不超过 2500 字。
记忆按这几块写，每块一个小标题单独一行，没有内容的块不写：身体和康复、饮食、作息、运动、心情和性格、家人、喜好和对豚豚的要求。
同一件事只写一处，新说法替换旧说法；会变的事带上时间（比如"12 月起…""最近（11 月）…"）；用户说的优先于你从记录里推测的，推测的写成"看起来…"。
用户亲手写的句子要原样保留，除非用户在对话里明确要改或删。用户说"别记/忘掉"的事删掉，以后也不再记。
不要记一次性的小事（比如"今天中午吃了面条"），不要记豚豚自己的话，不要猜测。用户说"记住…"时一定要记。没有值得记的就不要改。
只输出 JSON：{"changed":true或false,"memory":"更新后的完整记忆","summary":"这次改了什么，一句话，不超过 20 字"}。没改时 memory 和 summary 为空字符串。`;

type Part = { type: string; [k: string]: unknown };
type Msg = { role: "user" | "assistant"; content: string | Part[] };
type Image = { mime?: string; data?: string };

/** Puts the photo into the last user message, in the provider's own image format. */
function withImage(provider: string, history: Msg[], image: Image): Msg[] {
  const last = history[history.length - 1];
  if (!last || last.role !== "user" || typeof last.content !== "string") return history;
  const mime = /^image\/(jpeg|png|webp)$/.test(image.mime ?? "") ? image.mime! : "image/jpeg";
  const parts: Part[] = provider === "anthropic"
    ? [{ type: "image", source: { type: "base64", media_type: mime, data: image.data } }, { type: "text", text: last.content }]
    : [{ type: "image_url", image_url: { url: `data:${mime};base64,${image.data}` } }, { type: "text", text: last.content }];
  return [...history.slice(0, -1), { role: "user", content: parts }];
}

type MemorizeBody = { messages?: Msg[]; memory?: string; manual?: string; today?: string; records?: unknown };

/** Reads the end of a chat and returns 豚豚's revised memory of the person, if anything is worth keeping. */
async function memorize(body: MemorizeBody, provider: string, base: string, key: string, model: string) {
  const talk = (body.messages ?? []).slice(-12)
    .filter((m) => typeof m.content === "string")
    .map((m) => `${m.role === "user" ? "用户" : "豚豚"}：${(m.content as string).slice(0, 600)}`).join("\n");
  if (!talk && !body.records) return json(400, { error: "empty" });
  const records = body.records
    ? `\n\n这一周的记录（每周日整理一次；从记录里看出的规律写成"看起来…"，一次性的波动不要记）：\n${JSON.stringify(body.records).slice(0, 8000)}`
    : "";
  const current = String(body.memory ?? "").slice(0, 6000) || "（还没有）";
  const manual = String(body.manual ?? "").slice(0, 1500) || "（没有）";
  const prompt = `今天：${String(body.today ?? new Date().toISOString().slice(0, 10))}\n\n现在的记忆：\n${current}\n\n用户亲手写的句子：\n${manual}\n\n最近的对话：\n${talk || "（这周没聊天）"}${records}`;
  let res: Response;
  try {
    res = await upstream(provider, base, key, model, MEMORIZE, [{ role: "user", content: prompt }], false, 3200);
  } catch {
    return json(502, { error: "upstream" });
  }
  if (!res.ok) return json(502, { error: "upstream", status: res.status });
  const text = textOf(provider, await res.json());
  try {
    const o = JSON.parse(text.slice(text.indexOf("{"), text.lastIndexOf("}") + 1));
    const memory = String(o.memory ?? "").trim().slice(0, 4000);
    if (!o.changed || !memory) return json(200, { changed: false });
    return json(200, { changed: true, memory, summary: String(o.summary ?? "").trim().slice(0, 40) });
  } catch {
    return json(200, { changed: false });
  }
}

/** Everything 豚豚 may read in a family: recent chat plus what each member chose to share. */
/** "yyyy-MM-dd HH:mm" (or just the date) in the family's own time zone, not UTC. */
function localTime(at: Date | string, tz: string, dateOnly = false): string {
  const parts = Object.fromEntries(new Intl.DateTimeFormat("en-CA", {
    timeZone: tz, year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", hourCycle: "h23",
  }).formatToParts(new Date(at)).map((p) => [p.type, p.value]));
  const day = `${parts.year}-${parts.month}-${parts.day}`;
  return dateOnly ? day : `${day} ${parts.hour}:${parts.minute}`;
}

function zoneOf(tz: unknown): string {
  const z = typeof tz === "string" && tz ? tz : "Asia/Shanghai";
  try { new Intl.DateTimeFormat("en", { timeZone: z }); return z; } catch { return "Asia/Shanghai"; }
}

async function familyContext(db: ReturnType<typeof createClient>, familyId: string, tz: string) {
  const since = localTime(new Date(Date.now() - 7 * 864e5), tz, true);
  const [members, chat, checkins, todos] = await Promise.all([
    db.from("family_members").select("user_id, role, profiles(name)").eq("family_id", familyId),
    db.from("messages").select("user_id, kind, body, meta, created_at, recalled_at").eq("family_id", familyId).order("id", { ascending: false }).limit(60),
    db.from("shared_checkins").select("user_id, day, name, count, target, value, note").eq("family_id", familyId).gte("day", since),
    db.from("shared_todos").select("user_id, title, day, minute, done, important").eq("family_id", familyId).gte("day", since),
  ]);
  const names = new Map<string, string>();
  for (const m of members.data ?? []) names.set(m.user_id, (m as any).profiles?.name || "家人");
  const who = (id: string) => names.get(id) ?? "家人";
  const lines = (chat.data ?? []).reverse().filter((m: any) => !m.recalled_at).map((m: any) => {
    const t = localTime(m.created_at, tz).slice(5);
    const text = m.kind === "text" ? m.body
      : m.kind === "ai" ? `（豚豚）${m.body}`
      : m.kind === "image" ? "[图片]"
      : m.kind === "voice" ? "[语音]"
      : m.kind === "file" ? `[文件 ${m.meta?.name ?? ""}]`
      : m.kind === "sticker" ? "[表情]"
      : m.kind === "checkin" ? `[打卡 ${m.meta?.name ?? m.body}]`
      : m.body;
    return `${t} ${m.kind === "ai" ? "豚豚" : who(m.user_id)}：${String(text).slice(0, 200)}`;
  });
  const byMember: Record<string, unknown> = {};
  for (const [id, name] of names) {
    byMember[name] = {
      checkins: (checkins.data ?? []).filter((c: any) => c.user_id === id).map((c: any) => ({ day: c.day, item: c.name, done: `${c.count}/${c.target}`, value: c.value, note: c.note })),
      todos: (todos.data ?? []).filter((t: any) => t.user_id === id).map((t: any) => ({ title: t.title, day: t.day, done: t.done, important: t.important })),
    };
  }
  return { now: localTime(new Date(), tz), chat: lines, members: byMember, names };
}

function extraBody(root: string): Record<string, unknown> {
  const raw = Deno.env.get("AI_EXTRA");
  if (raw) {
    try { return JSON.parse(raw); } catch { return {}; }
  }
  return root.includes("deepseek.com") ? { thinking: { type: "disabled" } } : {};
}

function upstream(provider: string, base: string, key: string, model: string, system: string, history: Msg[], stream: boolean, maxTokens = 1200) {
  const root = base.replace(/\/$/, "");
  if (provider === "anthropic") {
    return fetch(`${root}/v1/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-api-key": key, "anthropic-version": "2023-06-01" },
      body: JSON.stringify({ model, max_tokens: maxTokens, system, messages: history, stream }),
    });
  }
  return fetch(`${root}/chat/completions`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${key}` },
    body: JSON.stringify({
      ...extraBody(root),
      model, temperature: 0.7, max_tokens: maxTokens, stream, messages: [{ role: "system", content: system }, ...history],
    }),
  });
}

/** Pulls the text out of one upstream SSE event, for either provider. */
function deltaOf(provider: string, data: string): string {
  try {
    const o = JSON.parse(data);
    if (provider === "anthropic") return o?.type === "content_block_delta" ? String(o?.delta?.text ?? "") : "";
    return String(o?.choices?.[0]?.delta?.content ?? "");
  } catch {
    return "";
  }
}

function textOf(provider: string, data: any): string {
  if (provider === "anthropic") return (data?.content ?? []).filter((b: { type: string }) => b.type === "text").map((b: { text: string }) => b.text).join("");
  return String(data?.choices?.[0]?.message?.content ?? "");
}

// Anything unexpected (a provider that times out mid-answer, a malformed reply) becomes a friendly
// error the app can show, instead of a bare 500.
Deno.serve(async (req: Request) => {
  try {
    return await handle(req);
  } catch (e) {
    console.error("assistant failed", e);
    return json(502, { error: "upstream", message: "豚豚暂时连不上，稍后再试" });
  }
});

async function handle(req: Request): Promise<Response> {
  if (req.method !== "POST") return json(405, { error: "method" });
  const key = Deno.env.get("AI_API_KEY");
  const model = Deno.env.get("AI_MODEL");
  const provider = (Deno.env.get("AI_PROVIDER") ?? "openai").toLowerCase();
  const base = Deno.env.get("AI_BASE_URL") ?? (provider === "anthropic" ? "https://api.anthropic.com" : "https://api.deepseek.com");
  if (!key || !model) return json(503, { error: "not_configured", message: "AI 还没接好，先用本机分析" });

  const url = Deno.env.get("SUPABASE_URL")!;
  const auth = req.headers.get("Authorization") ?? "";
  const userClient = createClient(url, Deno.env.get("SUPABASE_ANON_KEY")!, { global: { headers: { Authorization: auth } } });
  const { data: { user } } = await userClient.auth.getUser();
  if (!user) return json(401, { error: "auth", message: "请先登录" });

  const limit = Number(Deno.env.get("AI_DAILY_LIMIT") ?? "80");
  const admin = createClient(url, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const { data: used } = await admin.rpc("bump_ai_usage", { uid: user.id });
  if ((used ?? 0) > limit) return json(429, { error: "limit", message: "今天和豚豚聊得太多啦，明天再来吧" });

  // client: protocol version of the app. Apps before 3 (v0.1.30 and older) cannot show confirm cards or stickers.
  let body: { mode?: string; messages?: Msg[]; context?: unknown; profile?: unknown; stream?: boolean; client?: number; app?: unknown; image?: Image };
  try { body = await req.json(); } catch { return json(400, { error: "bad_json" }); }
  if (body.mode === "group") return await groupReply(body as GroupBody, user.id, auth, url, admin, provider, base, key, model);
  if (body.mode === "memorize") return await memorize(body as MemorizeBody, provider, base, key, model);
  const mode = body.mode && MODE_PROMPTS[body.mode] ? body.mode : "chat";

  let history: Msg[] = (body.messages ?? [])
    .filter((m) => (m.role === "user" || m.role === "assistant") && typeof m.content === "string" && m.content.trim())
    .slice(-16)
    .map((m) => ({ role: m.role, content: (m.content as string).slice(0, 2000) }));
  // Anthropic needs the conversation to start with the user.
  while (history.length && history[0].role !== "user") history.shift();
  if (mode !== "chat") {
    const reason = mode === "care" ? `\n原因：${String((body as { reason?: string }).reason ?? "").slice(0, 200)}` : "";
    history = [{ role: "user", content: MODE_PROMPTS[mode] + reason }];
  }
  if (history.length === 0) return json(400, { error: "empty" });

  const profile = body.profile ? `\n\n你对这位用户的记忆：${JSON.stringify(body.profile).slice(0, 9000)}` : "";
  // Older conversations the phone found related to this question, so 豚豚 remembers past talks.
  const recall = mode === "chat" && Array.isArray((body as { recall?: unknown }).recall) && (body as { recall: unknown[] }).recall.length
    ? `\n\n以前聊过的相关内容（带日期，需要时可以提起，比如"你上次说…"）：\n${(body as { recall: unknown[] }).recall.map((r) => String(r).slice(0, 300)).join("\n").slice(0, 3000)}`
    : "";
  const client = body.client ?? 0;
  const rules = mode !== "chat" ? "" : client >= 4 ? APP_RULES : client >= 3 ? CHAT_RULES : "\n回答一般不超过 200 字。";
  const app = mode === "chat" && client >= 4 && body.app ? `\n\nApp 里的数据（app）：${JSON.stringify(body.app).slice(0, 8000)}` : "";
  // A photo (≈ up to 1.5 MB of base64) goes to the model only when it can read images.
  const image = mode === "chat" && body.image?.data && body.image.data.length < 2_000_000 ? body.image : null;
  // A separate photo model, if configured, answers messages that carry a photo.
  const visionModel = Deno.env.get("AI_VISION_MODEL");
  const vision = !!visionModel || (Deno.env.get("AI_VISION") ?? "").toLowerCase() === "true";
  const use = image && visionModel
    ? {
      provider: (Deno.env.get("AI_VISION_PROVIDER") ?? provider).toLowerCase(),
      base: Deno.env.get("AI_VISION_BASE_URL") ?? base,
      key: Deno.env.get("AI_VISION_API_KEY") ?? key,
      model: visionModel,
    }
    : { provider, base, key, model };
  if (image && vision) history = withImage(use.provider, history, image);
  const system = `${PERSONA}${rules}${profile}${recall}\n\n用户记录：${JSON.stringify(body.context ?? {}).slice(0, 16000)}${app}${image && !vision ? NO_VISION : ""}`;

  const stream = mode === "chat" && body.stream === true;
  let res: Response;
  try {
    res = await upstream(use.provider, use.base, use.key, use.model, system, history, stream);
  } catch {
    return json(502, { error: "upstream", message: "AI 暂时连不上，稍后再试" });
  }
  if (!res.ok) {
    const msg = res.status === 402 ? "AI 账户余额不足，请联系管理员" : "AI 暂时连不上，稍后再试";
    return json(502, { error: "upstream", status: res.status, message: msg });
  }

  if (!stream) {
    const reply = textOf(use.provider, await res.json()).trim();
    if (!reply) return json(502, { error: "upstream", message: "豚豚没想好怎么回答，再问一次吧" });
    return json(200, { reply });
  }

  // Re-emit the provider's stream as small {"d": text} events the app understands.
  const enc = new TextEncoder();
  const reader = res.body!.pipeThrough(new TextDecoderStream()).getReader();
  const out = new ReadableStream({
    async start(controller) {
      let buf = "";
      try {
        while (true) {
          const { value, done } = await reader.read();
          if (done) break;
          buf += value;
          let i;
          while ((i = buf.indexOf("\n")) >= 0) {
            const line = buf.slice(0, i).trim();
            buf = buf.slice(i + 1);
            if (!line.startsWith("data:")) continue;
            const data = line.slice(5).trim();
            if (data === "[DONE]") continue;
            const d = deltaOf(use.provider, data);
            if (d) controller.enqueue(enc.encode(`data: ${JSON.stringify({ d })}\n\n`));
          }
        }
        controller.enqueue(enc.encode(`data: {"done":true}\n\n`));
      } catch {
        controller.enqueue(enc.encode(`data: {"error":"stream"}\n\n`));
      }
      controller.close();
    },
  });
  return new Response(out, { headers: { "Content-Type": "text/event-stream", "Cache-Control": "no-cache" } });
}

type GroupBody = { question?: string; reply_to?: number; tz?: string };

/** @豚豚 in the family chat: read the family's shared data, answer, and post the answer into the chat. */
async function groupReply(
  body: GroupBody, uid: string, auth: string, url: string, admin: ReturnType<typeof createClient>,
  provider: string, base: string, key: string, model: string,
) {
  const question = String(body.question ?? "").trim().slice(0, 1000);
  if (!question) return json(400, { error: "empty" });
  // Read as the asking member, so row-level security limits 豚豚 to that member's own family.
  const db = createClient(url, Deno.env.get("SUPABASE_ANON_KEY")!, { global: { headers: { Authorization: auth } } });
  const { data: fam } = await db.from("family_members").select("family_id").eq("user_id", uid).maybeSingle();
  if (!fam) return json(403, { error: "no_family", message: "先加入一个家庭吧" });
  const ctx = await familyContext(db, fam.family_id, zoneOf(body.tz));
  const asker = ctx.names.get(uid) ?? "家人";
  const system = `${PERSONA}${GROUP_RULES}\n\n家庭数据：${JSON.stringify({ now: ctx.now, members: ctx.members }).slice(0, 12000)}\n\n最近群聊：\n${ctx.chat.join("\n").slice(-8000)}`;
  let res: Response;
  try {
    res = await upstream(provider, base, key, model, system, [{ role: "user", content: `${asker} 问：${question}` }], false);
  } catch {
    return json(502, { error: "upstream", message: "豚豚暂时连不上，稍后再试" });
  }
  if (!res.ok) return json(502, { error: "upstream", status: res.status, message: "豚豚暂时连不上，稍后再试" });
  let reply = textOf(provider, await res.json()).trim();
  if (!reply) return json(502, { error: "upstream", message: "豚豚没想好怎么回答" });
  const sticker = reply.match(/\[\[sticker:([a-z]+)\]\]/)?.[1];
  reply = reply.replace(/\[\[sticker:[a-z]+\]\]/g, "").trim();
  const meta: Record<string, unknown> = { bot: "tuntun", asker: uid };
  if (sticker) meta.sticker = sticker;
  // Only reply to a message in the asker's own family.
  let replyTo: number | null = null;
  if (typeof body.reply_to === "number") {
    const { data: target } = await db.from("messages").select("id").eq("id", body.reply_to).eq("family_id", fam.family_id).maybeSingle();
    replyTo = target ? body.reply_to : null;
  }
  const { data: msg, error } = await admin.from("messages").insert({
    family_id: fam.family_id, user_id: uid, kind: "ai", body: reply.slice(0, 2000), meta,
    reply_to: replyTo,
  }).select().single();
  if (error) return json(500, { error: "post", message: "豚豚的回答没发出去" });
  return json(200, { message: msg });
}
