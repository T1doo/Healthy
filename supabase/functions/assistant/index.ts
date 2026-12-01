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
//
// Request body: { mode?: "chat" | "morning" | "evening" | "weekly" | "memorize" | "group", messages?: Msg[], context?, profile?, stream?: boolean, client? }
// The app builds the context from the person's records on the phone; only a daily request count is stored.
// With stream=true the reply comes back as server-sent events: `data: {"d":"text"}` chunks, then `data: {"done":true}`.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

const STICKERS = "morning 早上好, hello 你好呀, love 爱你哦, great 真棒, cheer 加油, water 喝水啦, eat 吃饭了吗, medicine 记得吃药, brush 刷牙啦, walk 动起来, remind 到点啦, ok 收到, think 让我想想, miss 想你了, sleepy 困了, night 晚安";

const PERSONA = `你是「豚豚」，一只头顶小嫩芽的水豚，是「豚豚」健康打卡 App 里的健康小助手。
说话温暖、口语化、简洁，用中文，偶尔可以用一两个表情符号。
你会拿到用户最近的打卡、心情、喝水、饮食、待办、日程、日记记录（JSON），以及用户自己填写的健康小档案。只根据这些记录和常识回答，不要编造没有的数据。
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

const MODE_PROMPTS: Record<string, string> = {
  morning: `现在是早上，请写一条早安小结推送：今天要打卡几项、有哪些日程和待办（带时间）、一句贴心提醒（结合天气以外的已知信息，比如昨晚睡眠、喝水情况）。第一行是不超过 16 字的标题，后面 2 到 4 行正文，总共不超过 120 字，不要 actions，不要表情包标记。`,
  evening: `现在是晚上，请写一条晚间回顾推送：今天打卡完成情况、饮食和喝水怎样、心情，还有没完成的待办，最后一句具体可行的小建议。第一行是不超过 16 字的标题，后面 2 到 4 行正文，总共不超过 140 字，不要 actions，不要表情包标记。`,
  weekly: `请根据最近 7 天的记录写一份本周健康周报，分四小段：睡眠、饮食和喝水、打卡和待办、心情；每段 1 到 2 句，用具体数字说话，指出一个做得好的地方和一个可以改进的地方。最后给下周一个小目标。总共不超过 300 字，不要 actions，不要表情包标记。`,
};

const GROUP_RULES = `
你现在在一个家庭群聊里，被家人 @ 了。你能看到最近的群聊记录，以及每位家人愿意分享给家人的打卡、心情和待办（私密内容你看不到，也不要猜）。
直接回答提问的人，必要时点名其他家人，语气像家里贴心的小宠物。回答一般不超过 150 字，不要 actions。
觉得合适时可以在最后单独一行写 [[sticker:id]] 发一个表情，id 从这里选：${STICKERS}。`;

const MEMORIZE = `你是「豚豚」的记忆整理员。下面是用户和豚豚最近的对话，以及豚豚已经记住的事（每条有 id）。
请找出对以后长期有帮助、关于用户本人的稳定信息：健康状况、饮食偏好和忌口、作息习惯、目标、家人情况、说话偏好等。
不要记一次性的事（比如"今天吃了面条"）、不要记豚豚自己说的话、不要猜测。用户说"记住…"时一定要记。
已经记住的事如果被新信息改变了，用 update 改写；如果用户说不对或不要记了，用 remove。
每条用一句话，以"你"开头描述用户，不超过 40 字。category 从 health/diet/routine/goal/family/preference/other 里选。
只输出 JSON，不要别的文字，格式：{"add":[{"text":"…","category":"…"}],"update":[{"id":"…","text":"…"}],"remove":["id"]}。没有就输出空数组。`;

type Msg = { role: "user" | "assistant"; content: string };

type MemorizeBody = { messages?: Msg[]; memories?: { id: string; text: string; category?: string }[] };

/** Reads the end of a chat and proposes what 豚豚 should remember, update or forget. */
async function memorize(body: MemorizeBody, provider: string, base: string, key: string, model: string) {
  const talk = (body.messages ?? []).slice(-12)
    .filter((m) => typeof m.content === "string")
    .map((m) => `${m.role === "user" ? "用户" : "豚豚"}：${m.content.slice(0, 600)}`).join("\n");
  if (!talk) return json(400, { error: "empty" });
  const known = (body.memories ?? []).slice(0, 80).map((m) => `${m.id}｜${m.category ?? "other"}｜${m.text}`).join("\n") || "（还没有）";
  const prompt = `已经记住的事：\n${known}\n\n最近的对话：\n${talk}`;
  let res: Response;
  try {
    res = await upstream(provider, base, key, model, MEMORIZE, [{ role: "user", content: prompt }], false);
  } catch {
    return json(502, { error: "upstream" });
  }
  if (!res.ok) return json(502, { error: "upstream", status: res.status });
  const text = textOf(provider, await res.json());
  const raw = text.slice(text.indexOf("{"), text.lastIndexOf("}") + 1);
  try {
    const o = JSON.parse(raw);
    const list = (v: unknown) => (Array.isArray(v) ? v : []);
    return json(200, {
      add: list(o.add).filter((a: any) => typeof a?.text === "string" && a.text.trim()).slice(0, 5)
        .map((a: any) => ({ text: a.text.trim().slice(0, 80), category: String(a.category ?? "other") })),
      update: list(o.update).filter((u: any) => typeof u?.id === "string" && typeof u?.text === "string").slice(0, 5),
      remove: list(o.remove).filter((r: unknown) => typeof r === "string").slice(0, 5),
    });
  } catch {
    return json(200, { add: [], update: [], remove: [] });
  }
}

/** Everything 豚豚 may read in a family: recent chat plus what each member chose to share. */
async function familyContext(db: ReturnType<typeof createClient>, familyId: string) {
  const since = new Date(Date.now() - 7 * 864e5).toISOString().slice(0, 10);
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
    const t = String(m.created_at).slice(5, 16).replace("T", " ");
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
  return { now: new Date().toISOString(), chat: lines, members: byMember, names };
}

function extraBody(root: string): Record<string, unknown> {
  const raw = Deno.env.get("AI_EXTRA");
  if (raw) {
    try { return JSON.parse(raw); } catch { return {}; }
  }
  return root.includes("deepseek.com") ? { thinking: { type: "disabled" } } : {};
}

function upstream(provider: string, base: string, key: string, model: string, system: string, history: Msg[], stream: boolean) {
  const root = base.replace(/\/$/, "");
  if (provider === "anthropic") {
    return fetch(`${root}/v1/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-api-key": key, "anthropic-version": "2023-06-01" },
      body: JSON.stringify({ model, max_tokens: 900, system, messages: history, stream }),
    });
  }
  return fetch(`${root}/chat/completions`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${key}` },
    body: JSON.stringify({
      ...extraBody(root),
      model, temperature: 0.7, max_tokens: 900, stream, messages: [{ role: "system", content: system }, ...history],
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

Deno.serve(async (req: Request) => {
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
  let body: { mode?: string; messages?: Msg[]; context?: unknown; profile?: unknown; stream?: boolean; client?: number };
  try { body = await req.json(); } catch { return json(400, { error: "bad_json" }); }
  if (body.mode === "group") return await groupReply(body as GroupBody, user.id, auth, url, admin, provider, base, key, model);
  if (body.mode === "memorize") return await memorize(body as MemorizeBody, provider, base, key, model);
  const mode = body.mode && MODE_PROMPTS[body.mode] ? body.mode : "chat";

  let history: Msg[] = (body.messages ?? [])
    .filter((m) => (m.role === "user" || m.role === "assistant") && typeof m.content === "string" && m.content.trim())
    .slice(-16)
    .map((m) => ({ role: m.role, content: m.content.slice(0, 2000) }));
  // Anthropic needs the conversation to start with the user.
  while (history.length && history[0].role !== "user") history.shift();
  if (mode !== "chat") history = [{ role: "user", content: MODE_PROMPTS[mode] }];
  if (history.length === 0) return json(400, { error: "empty" });

  const profile = body.profile ? `\n\n用户的健康小档案：${JSON.stringify(body.profile).slice(0, 2000)}` : "";
  const system = `${PERSONA}${mode === "chat" ? ((body.client ?? 0) >= 3 ? CHAT_RULES : "\n回答一般不超过 200 字。") : ""}${profile}\n\n用户记录：${JSON.stringify(body.context ?? {}).slice(0, 16000)}`;

  const stream = mode === "chat" && body.stream === true;
  let res: Response;
  try {
    res = await upstream(provider, base, key, model, system, history, stream);
  } catch {
    return json(502, { error: "upstream", message: "AI 暂时连不上，稍后再试" });
  }
  if (!res.ok) {
    const msg = res.status === 402 ? "AI 账户余额不足，请联系管理员" : "AI 暂时连不上，稍后再试";
    return json(502, { error: "upstream", status: res.status, message: msg });
  }

  if (!stream) {
    const reply = textOf(provider, await res.json()).trim();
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
            const d = deltaOf(provider, data);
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
});

type GroupBody = { question?: string; reply_to?: number };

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
  const ctx = await familyContext(db, fam.family_id);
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
  const { data: msg, error } = await admin.from("messages").insert({
    family_id: fam.family_id, user_id: uid, kind: "ai", body: reply, meta,
    reply_to: typeof body.reply_to === "number" ? body.reply_to : null,
  }).select().single();
  if (error) return json(500, { error: "post", message: "豚豚的回答没发出去" });
  return json(200, { message: msg });
}
