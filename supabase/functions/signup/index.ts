// Phone + password sign-up without SMS.
// The phone number becomes a private sign-in email (p<phone>@phone.familyhealth.app),
// created already confirmed so the app can sign in straight away.
// Kept in the repo as a copy of the deployed function (version 5), so the backend can be rebuilt.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return json(405, { error: "method" });
  let body: { phone?: string; password?: string; name?: string };
  try { body = await req.json(); } catch { return json(400, { error: "bad_json", message: "请求格式不对" }); }

  const phone = String(body.phone ?? "").replace(/\D/g, "");
  const password = String(body.password ?? "");
  const name = String(body.name ?? "").trim().slice(0, 20);
  if (!/^1\d{10}$/.test(phone)) return json(400, { error: "phone", message: "请输入 11 位手机号" });
  if (password.length < 6 || password.length > 64) return json(400, { error: "password", message: "密码至少 6 位" });
  if (!name) return json(400, { error: "name", message: "请填写称呼" });

  const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data, error } = await admin.auth.admin.createUser({
    email: `p${phone}@phone.familyhealth.app`,
    password,
    email_confirm: true,
    user_metadata: { name, phone },
  });
  if (error) {
    const taken = /already|registered|exists/i.test(error.message);
    return json(taken ? 409 : 400, {
      error: taken ? "taken" : "failed",
      message: taken ? "这个手机号已经注册过了，直接登录吧" : "注册失败，请稍后再试",
    });
  }
  return json(200, { id: data.user?.id });
});
