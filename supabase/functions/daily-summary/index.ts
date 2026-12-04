// 每日小结: at 21:00 China time 豚豚 posts a summary of everyone's day into each family chat.
// Woken by pg_cron every 5 minutes from 21:00 to 21:55 (migration 20261204100000_daily_summary.sql).
// Each run claims families that have no summary for today yet and works through them until it
// runs short of time; whatever is left is picked up by the next run.
//
// Privacy: only rows the members chose to share with the family are read. shared_checkins rows
// whose item is private in sync_habits are dropped too, in case an older app version sent them.
//
// The message is an ordinary 豚豚 message (kind "ai"): body is 豚豚's words, so older app versions
// show it as text, and meta.summary holds the card that newer versions draw above it.
//
// Uses the same AI secrets as `assistant`: AI_PROVIDER, AI_BASE_URL, AI_API_KEY, AI_MODEL, AI_EXTRA.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient, type SupabaseClient } from "jsr:@supabase/supabase-js@2";
import { buildCard, type CheckRow, facts, isEmpty, type Member, type SharedRow, SUMMARY_PROMPT } from "./build.ts";

const TZ = "Asia/Shanghai";
const HOUR = 21;
const BUDGET_MS = 110_000;
const PARALLEL = 6;

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

function localParts(at: Date) {
  const p = Object.fromEntries(new Intl.DateTimeFormat("en-CA", {
    timeZone: TZ, year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", hourCycle: "h23",
  }).formatToParts(at).map((x) => [x.type, x.value]));
  return { day: `${p.year}-${p.month}-${p.day}`, hour: Number(p.hour) };
}

// deno-lint-ignore no-explicit-any
type Db = SupabaseClient<any, "public", any>;

async function write(text: string): Promise<string | null> {
  const key = Deno.env.get("AI_API_KEY");
  const model = Deno.env.get("AI_MODEL");
  if (!key || !model) return null;
  const provider = (Deno.env.get("AI_PROVIDER") ?? "openai").toLowerCase();
  const root = (Deno.env.get("AI_BASE_URL") ?? (provider === "anthropic" ? "https://api.anthropic.com" : "https://api.deepseek.com")).replace(/\/$/, "");
  const messages = [{ role: "user", content: text }];
  let res: Response;
  if (provider === "anthropic") {
    res = await fetch(`${root}/v1/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-api-key": key, "anthropic-version": "2023-06-01" },
      body: JSON.stringify({ model, max_tokens: 500, system: SUMMARY_PROMPT, messages }),
    });
  } else {
    let extra: Record<string, unknown> = root.includes("deepseek.com") ? { thinking: { type: "disabled" } } : {};
    const raw = Deno.env.get("AI_EXTRA");
    if (raw) { try { extra = JSON.parse(raw); } catch { extra = {}; } }
    res = await fetch(`${root}/chat/completions`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${key}` },
      body: JSON.stringify({ ...extra, model, temperature: 0.8, max_tokens: 500, messages: [{ role: "system", content: SUMMARY_PROMPT }, ...messages] }),
    });
  }
  if (!res.ok) throw new Error(`ai ${res.status}`);
  const data = await res.json();
  const out = provider === "anthropic"
    ? (data?.content ?? []).filter((b: { type: string }) => b.type === "text").map((b: { text: string }) => b.text).join("")
    : String(data?.choices?.[0]?.message?.content ?? "");
  return out.trim() || null;
}

/** Fallback words when the model is not configured or fails, so the card still goes out. */
function plainWords(card: ReturnType<typeof buildCard>): string {
  const best = [...card.members].filter((m) => m.total > 0).sort((a, b) => b.done / b.total - a.done / a.total)[0];
  return best
    ? `今天大家都辛苦啦～${best.name}完成得最好，${best.done}/${best.total} 都做到了 👍 早点休息，晚安 🌙`
    : "今天辛苦啦，早点休息，晚安 🌙";
}

export async function summarize(db: Db, familyId: string, day: string, yesterday: string): Promise<{ status: string; message_id?: number }> {
  const [fam, mem] = await Promise.all([
    db.from("families").select("id, created_by, daily_summary").eq("id", familyId).maybeSingle(),
    db.from("family_members").select("user_id, role, joined_at, profiles(name)").eq("family_id", familyId).order("joined_at"),
  ]);
  if (!fam.data?.daily_summary || !(mem.data ?? []).length) return { status: "empty" };
  const members: Member[] = (mem.data ?? []).map((m: any) => ({ id: m.user_id, name: m.profiles?.name || "家人" }));
  const ids = members.map((m) => m.id);

  const [shared, habits, checks] = await Promise.all([
    db.from("shared_checkins").select("user_id, habit_id, name, count, target, note, detail, value").eq("family_id", familyId).eq("day", day),
    db.from("sync_habits").select("user_id, id, visibility").in("user_id", ids).eq("deleted", false),
    db.from("sync_checkins").select("user_id, day, data").in("user_id", ids).in("day", [day, yesterday]).eq("visibility", "family").eq("deleted", false),
  ]);
  if (shared.error || habits.error || checks.error) throw new Error("read");
  const isPrivate = new Set((habits.data ?? []).filter((h: any) => h.visibility !== "family").map((h: any) => `${h.user_id}/${h.id}`));
  const rows = ((shared.data ?? []) as SharedRow[]).filter((r) => ids.includes(r.user_id) && !isPrivate.has(`${r.user_id}/${r.habit_id}`));
  const card = buildCard(day, yesterday, members, rows, (checks.data ?? []) as CheckRow[], TZ);
  if (isEmpty(card)) return { status: "empty" };

  let words: string | null = null;
  try {
    words = await write(`今天是 ${day}。\n${facts(card, rows)}`);
  } catch {
    words = null;
  }
  // The poster is the family's owner (or its longest member); the app shows it as 豚豚, not as a reply.
  const owner = (mem.data ?? []).find((m: any) => m.role === "owner")?.user_id ?? ids[0];
  const { data: msg, error } = await db.from("messages").insert({
    family_id: familyId, user_id: owner, kind: "ai",
    body: (words ?? plainWords(card)).slice(0, 1200),
    meta: { bot: "tuntun", summary: card },
  }).select("id").single();
  if (error) throw new Error("post");
  return { status: "posted", message_id: msg.id };
}

export async function handle(req: Request): Promise<Response> {
  if (req.method !== "POST") return json(405, { error: "method" });
  const started = Date.now();
  const now = localParts(new Date());
  if (now.hour < HOUR) return json(200, { skipped: "too_early" });
  const day = now.day;
  const yesterday = localParts(new Date(Date.parse(`${day}T12:00:00+08:00`) - 864e5)).day;

  const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const counts = { posted: 0, empty: 0, failed: 0 };
  while (Date.now() - started < BUDGET_MS) {
    const { data: claimed, error } = await db.rpc("claim_daily_summaries", { for_day: day, max_rows: PARALLEL * 4 });
    if (error) return json(500, { error: "claim", ...counts });
    const families = ((claimed ?? []) as unknown[]).map((x: any) => typeof x === "string" ? x : x.claim_daily_summaries);
    if (!families.length) break;
    for (let i = 0; i < families.length; i += PARALLEL) {
      await Promise.all(families.slice(i, i + PARALLEL).map(async (id: string) => {
        let result: { status: string; message_id?: number };
        try {
          result = await summarize(db, id, day, yesterday);
        } catch {
          result = { status: "failed" };
        }
        counts[result.status as keyof typeof counts]++;
        await db.from("daily_summaries").update({ status: result.status, message_id: result.message_id ?? null }).eq("family_id", id).eq("day", day);
      }));
      // Claims older than 10 minutes are reclaimed, so stop well before that.
      if (Date.now() - started > BUDGET_MS) break;
    }
  }
  return json(200, { day, ...counts });
}

Deno.serve(handle);
