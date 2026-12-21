// Git Dailer assistant server: Cloudflare Worker on dailer.giantrock.org.
//   /api/assistant/*        the Android app (Bearer Firebase ID token)
//   /api/assistant/sarvam/* Sarvam calls us: post-call webhook (HMAC) and the on-start hook (shared secret)
//   /api/admin/*            admin panel API (Firebase token of an admin in the grants table)
//   /app, /admin            the web pages (web.ts)
//   /faq, /how-to-…         public answer pages (site.ts); sitemap.xml, llms.txt, / and /about get their links added
//   anything else           the static site (env.ASSETS)
// Secrets (wrangler secret put): SARVAM_API_KEY, SARVAM_WEBHOOK_SECRET, HOOK_SECRET, FCM_SERVICE_ACCOUNT,
//   PLAY_SERVICE_ACCOUNT (optional: falls back to FCM_SERVICE_ACCOUNT; that account needs Play Console access).

import { bearer, safeEqual, verifyFirebaseToken, verifySarvamSignature, type FirebaseUser } from "./auth";
import { pushNote } from "./fcm";
import { checkPack, checkSubscription, newPeriod, PACKS, SUBSCRIPTION } from "./play";
import { createDeployment, placeOutbound, setDeploymentStatus, switchVoice, type SarvamEnv } from "./sarvam";
import { adminPage, appPage } from "./web";
import { PATCHED, sitePage } from "./site";
import { buildCrowd, cleanReason, CROWD_DAYS, type Report } from "./spam";

export interface Env extends SarvamEnv {
  DB: D1Database;
  ASSETS: Fetcher;
  FIREBASE_PROJECT_ID: string;
  FIREBASE_WEB_CONFIG: string; // public web config JSON for the /app and /admin pages
  SARVAM_WEBHOOK_SECRET?: string;
  HOOK_SECRET?: string; // on-start hook header X-GD-Hook, and ?k= on the outbound webhook URL
  FCM_SERVICE_ACCOUNT?: string;
  PLAY_SERVICE_ACCOUNT?: string;
  INCLUDED_MINUTES: string; // "100"
  PUBLIC_ORIGIN?: string; // 1.4: for scheduled calls placed by the cron (no request to take it from); default https://dailer.giantrock.org
}

const NOTE_DAYS = 30;
const CALLLOG_DAYS = 90; // 1.3 web call history is kept 90 days
const RELEASE_AFTER_DAYS = 30;

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
const nothing = (status: number) => new Response(null, { status });
const today = () => new Date().toISOString().slice(0, 10);
const E164 = /^\+[1-9]\d{7,14}$/;
const norm = (n: unknown): string | null => {
  const s = String(n ?? "").replace(/[^\d+]/g, "");
  if (E164.test(s)) return s;
  if (/^\d{10}$/.test(s)) return "+91" + s; // Indian numbers without country code (Sarvam's user_information.phone_number)
  if (/^0\d{10}$/.test(s)) return "+91" + s.slice(1);
  return null;
};
const str = (v: unknown, max: number) => String(v ?? "").trim().slice(0, max);

interface UserRow {
  uid: string; email: string | null; number: string | null; deployment_id: string | null; voice: string;
  profile_json: string; settings_json: string; vip_json: string; spam_json: string; fcm_token: string | null;
  minutes_used: number; status: string; paid_until: string | null; bonus_minutes?: number | null;
}
interface Grant { email: string; is_admin: number; pro_until: string | null; assistant_until: string | null; note: string | null }

async function getUser(env: Env, uid: string): Promise<UserRow | null> {
  return env.DB.prepare("SELECT * FROM users WHERE uid = ?").bind(uid).first<UserRow>();
}

async function ensureUser(env: Env, u: FirebaseUser): Promise<UserRow> {
  await env.DB.prepare("INSERT INTO users (uid, email) VALUES (?, ?) ON CONFLICT(uid) DO UPDATE SET email = excluded.email")
    .bind(u.uid, u.email).run();
  return (await getUser(env, u.uid))!;
}

async function grantFor(env: Env, email: string | null): Promise<Grant | null> {
  return email ? env.DB.prepare("SELECT * FROM grants WHERE email = ?").bind(email).first<Grant>() : null;
}

/** Remembers when something last happened (health page). Never throws. */
async function touch(env: Env, key: string) {
  try {
    await env.DB.prepare("INSERT INTO config (key, value) VALUES (?, datetime('now')) ON CONFLICT(key) DO UPDATE SET value = excluded.value").bind(key).run();
  } catch { /* health info only */ }
}

async function audit(env: Env, admin: string | null, action: string, target: string | null, detail?: unknown) {
  try {
    await env.DB.prepare("INSERT INTO audit (admin, action, target, detail) VALUES (?, ?, ?, ?)")
      .bind(admin ?? "?", action, target, detail === undefined ? null : JSON.stringify(detail).slice(0, 500)).run();
  } catch { /* audit table missing before migration */ }
}

async function configValue(env: Env, key: string): Promise<string | null> {
  return (await env.DB.prepare("SELECT value FROM config WHERE key = ?").bind(key).first<{ value: string }>())?.value ?? null;
}

/** Minutes a paying user may use this month: the included ones plus any packs bought. */
const allowance = (env: Env, u: UserRow) => Number(env.INCLUDED_MINUTES || "100") + (u.bonus_minutes ?? 0);

/** active | paused_unpaid | paused_no_minutes | released | none (never subscribed). Grants win. */
function effectiveStatus(env: Env, u: UserRow, g: Grant | null): string {
  if (g?.assistant_until && g.assistant_until >= today()) return "active";
  if (u.status === "active" && u.paid_until && u.paid_until < today()) return "paused_unpaid";
  if (u.status === "active" && u.minutes_used >= allowance(env, u)) return "paused_no_minutes";
  return u.status;
}

async function authed(req: Request, env: Env): Promise<FirebaseUser | null> {
  return verifyFirebaseToken(bearer(req), env.FIREBASE_PROJECT_ID);
}

// ---------------------------------------------------------------- app API

async function appApi(req: Request, env: Env, path: string): Promise<Response> {
  const fu = await authed(req, env);
  if (!fu) return nothing(401);
  const u = await ensureUser(env, fu);
  const g = await grantFor(env, fu.email);
  const status = effectiveStatus(env, u, g);
  const body = req.method === "GET" ? null : await req.json().catch(() => null) as Record<string, any> | null;

  switch (`${req.method} ${path}`) {
    case "GET config": {
      const unlimited = !!(g?.assistant_until && g.assistant_until >= today());
      return json({
        number: u.number, status,
        minutes_left: unlimited ? 9999 : Math.max(0, allowance(env, u) - u.minutes_used),
        // For the app's minutes card: credited = included this month + packs bought; used includes inbound and outbound calls.
        minutes_unlimited: unlimited,
        minutes_included: Number(env.INCLUDED_MINUTES || "100"),
        minutes_bonus: u.bonus_minutes ?? 0,
        minutes_total: allowance(env, u),
        minutes_used: u.minutes_used,
        renews_at: g?.assistant_until ?? u.paid_until,
        sales_open: (await configValue(env, "sales_open")) === "true",
        pro_until: g?.pro_until ?? null,
        is_admin: !!g?.is_admin,
      });
    }
    case "PUT profile": {
      if (!body) return nothing(400);
      const prev = JSON.parse(u.profile_json || "{}");
      const p = {
        ...prev,
        owner_name: str(body.owner_name, 30), business_name: str(body.business_name, 60), owner_note: str(body.owner_note, 120),
        availability: str(body.availability, 20) || "unavailable", back_on: str(body.back_on, 40), shareable_info: str(body.shareable_info, 300),
        callback_hours: str(body.callback_hours ?? prev.callback_hours, 60), ask_fields: str(body.ask_fields ?? prev.ask_fields ?? "name,reason,callback_time,urgent", 80),
        my_number: norm(body.my_number) ?? prev.my_number ?? null,
        // 1.3 business mode: FAQ answers and booking ("call-and-book") for the assistant.
        business_mode: body.business_mode === undefined ? !!prev.business_mode : !!body.business_mode,
        faq: str(body.faq ?? prev.faq, 1500), booking_info: str(body.booking_info ?? prev.booking_info, 300),
        booking_on: body.booking_on === undefined ? !!prev.booking_on : !!body.booking_on,
      };
      const voice = body.voice === "male" ? "male" : "female";
      let deployment = u.deployment_id;
      if (voice !== u.voice && u.number && status === "active") {
        deployment = (await switchVoice(env, u.number, u.deployment_id, voice, u.uid)) ?? u.deployment_id;
      }
      await env.DB.prepare("UPDATE users SET profile_json = ?, voice = ?, deployment_id = ?, updated_at = datetime('now') WHERE uid = ?")
        .bind(JSON.stringify(p), voice, deployment, u.uid).run();
      return nothing(204);
    }
    case "PUT settings": {
      if (!body) return nothing(400);
      const s = {
        waiting: !!body.waiting, first_time: !!body.first_time, unknown: !!body.unknown, assistant_number: !!body.assistant_number,
        transfer_urgent: body.transfer_urgent !== false, transfer_vip: body.transfer_vip !== false,
      };
      await env.DB.prepare("UPDATE users SET settings_json = ?, updated_at = datetime('now') WHERE uid = ?").bind(JSON.stringify(s), u.uid).run();
      return nothing(204);
    }
    case "PUT lists": { // VIP (always put through) and spam (refused politely), E.164 numbers from the app
      if (!body) return nothing(400);
      const clean = (a: unknown) => [...new Set((Array.isArray(a) ? a : []).map(norm).filter(Boolean) as string[])].slice(0, 500);
      await env.DB.prepare("UPDATE users SET vip_json = ?, spam_json = ?, updated_at = datetime('now') WHERE uid = ?")
        .bind(JSON.stringify(clean(body.vip)), JSON.stringify(clean(body.spam)), u.uid).run();
      return nothing(204);
    }
    case "POST fcm-token": {
      const t = str(body?.token, 4096);
      if (!t) return nothing(400);
      await env.DB.prepare("UPDATE users SET fcm_token = ? WHERE uid = ?").bind(t, u.uid).run();
      return nothing(204);
    }
    case "GET numbers": {
      if (status !== "active") return nothing(403);
      if (u.number) return json({ numbers: [u.number] });
      const rows = await env.DB.prepare("SELECT number FROM numbers WHERE user_uid IS NULL AND released_at IS NULL ORDER BY added_at LIMIT 5").all<{ number: string }>();
      return rows.results.length ? json({ numbers: rows.results.map((r) => r.number) }) : nothing(404);
    }
    case "POST number": {
      if (status !== "active") return nothing(403);
      const n = norm(body?.number);
      if (!n) return nothing(400);
      if (u.number === n) return nothing(200);
      if (u.number) return nothing(409); // one number per user, for life
      const claim = await env.DB.prepare("UPDATE numbers SET user_uid = ? WHERE number = ? AND user_uid IS NULL").bind(u.uid, n).run();
      if (!claim.meta.changes) return nothing(409);
      const dep = await createDeployment(env, n, u.voice, u.uid);
      if (!dep) { // give the number back if Sarvam refused
        await env.DB.prepare("UPDATE numbers SET user_uid = NULL WHERE number = ?").bind(n).run();
        return nothing(503);
      }
      await env.DB.prepare("UPDATE users SET number = ?, deployment_id = ?, updated_at = datetime('now') WHERE uid = ?").bind(n, dep, u.uid).run();
      return nothing(200);
    }
    case "GET messages": {
      if (!u.number && status === "none") return nothing(404);
      const since = new URL(req.url).searchParams.get("since");
      const rows = await env.DB.prepare(
        `SELECT * FROM notes WHERE user_uid = ? ${since ? "AND created_at > ?" : ""} ORDER BY created_at DESC LIMIT 200`,
      ).bind(...(since ? [u.uid, since] : [u.uid])).all<any>();
      return json({ messages: rows.results.map(noteToApp) });
    }
    case "DELETE messages": {
      const id = str(body?.id, 200);
      await env.DB.prepare("DELETE FROM notes WHERE id = ? AND user_uid = ?").bind(id, u.uid).run();
      return nothing(204);
    }
    // ---- 1.3 web call history and contacts (opt-in on the phone, off by default)
    case "PUT calllog": { // batch upsert, dedupe by the phone's call id; older than 90 days is dropped
      const calls = Array.isArray(body?.calls) ? body!.calls.slice(0, 500) : null;
      if (!calls) return nothing(400);
      const from = Date.now() - CALLLOG_DAYS * 86_400_000;
      const TYPES = new Set(["incoming", "outgoing", "missed", "rejected", "blocked", "voicemail", "other"]);
      const stmts = calls.filter((c: any) => Number(c?.at) > from && str(c?.id, 64)).map((c: any) => env.DB.prepare(
        `INSERT INTO calllog (user_uid, id, number, name, at, duration_s, type) VALUES (?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(user_uid, id) DO UPDATE SET number = excluded.number, name = excluded.name, at = excluded.at, duration_s = excluded.duration_s, type = excluded.type`,
      ).bind(u.uid, str(c.id, 64), str(c.number, 32), str(c.name, 80) || null, Math.floor(Number(c.at)), Math.max(0, Math.floor(Number(c.duration_s) || 0)),
        TYPES.has(String(c.type)) ? String(c.type) : "other"));
      if (stmts.length) await env.DB.batch(stmts);
      return nothing(204);
    }
    case "GET calllog": {
      const q = new URL(req.url).searchParams;
      const missed = q.get("missed") === "1";
      const rows = await env.DB.prepare(`SELECT id, number, name, at, duration_s, type FROM calllog WHERE user_uid = ? ${missed ? "AND type IN ('missed','rejected')" : ""}
        ORDER BY at DESC LIMIT ?`).bind(u.uid, Math.min(Number(q.get("limit")) || 500, 2000)).all();
      return json({ calls: rows.results });
    }
    case "PUT contacts": { // the whole list each time (small); replaces what was there
      const list = Array.isArray(body?.contacts) ? body!.contacts.slice(0, 5000) : null;
      if (!list) return nothing(400);
      const stmts = [env.DB.prepare("DELETE FROM web_contacts WHERE user_uid = ?").bind(u.uid)];
      for (const c of list) {
        const numbers = (Array.isArray(c?.numbers) ? c.numbers : []).map((n: unknown) => str(n, 32)).filter(Boolean).slice(0, 10);
        if (!str(c?.id, 64) || !numbers.length) continue;
        stmts.push(env.DB.prepare("INSERT OR REPLACE INTO web_contacts (user_uid, id, name, numbers_json) VALUES (?, ?, ?, ?)")
          .bind(u.uid, str(c.id, 64), str(c.name, 80), JSON.stringify(numbers)));
      }
      for (let i = 0; i < stmts.length; i += 100) await env.DB.batch(stmts.slice(i, i + 100));
      return nothing(204);
    }
    case "GET contacts": {
      const rows = await env.DB.prepare("SELECT id, name, numbers_json FROM web_contacts WHERE user_uid = ? ORDER BY name COLLATE NOCASE").bind(u.uid).all<any>();
      return json({ contacts: rows.results.map((r) => ({ id: r.id, name: r.name, numbers: JSON.parse(r.numbers_json || "[]") })) });
    }
    case "DELETE calllog": { // "delete everything" from the web page or when the user turns copying off
      await env.DB.batch([
        env.DB.prepare("DELETE FROM calllog WHERE user_uid = ?").bind(u.uid),
        env.DB.prepare("DELETE FROM web_contacts WHERE user_uid = ?").bind(u.uid),
      ]);
      return nothing(204);
    }
    // ---- 1.3 business mode: appointments the assistant booked (from its notes)
    case "GET appointments": {
      const rows = await env.DB.prepare("SELECT * FROM notes WHERE user_uid = ? ORDER BY created_at DESC LIMIT 200").bind(u.uid).all<any>();
      return json({ appointments: rows.results.map(noteToApp).filter((n) => n.appointment_at) });
    }
    // ---- 1.3 shared spam list: reports from users who switched "Share my spam reports" on (off by default)
    case "PUT spam/reports": {
      const reports = Array.isArray(body?.reports) ? body!.reports.slice(0, 200) : null;
      if (!reports) return nothing(400);
      const stmts = reports.map((r: any) => ({ n: norm(r?.number), reason: cleanReason(r?.reason) })).filter((r: any) => r.n).map((r: any) =>
        env.DB.prepare(`INSERT INTO spam_reports (user_uid, number, reason, at) VALUES (?, ?, ?, datetime('now'))
          ON CONFLICT(user_uid, number) DO UPDATE SET reason = excluded.reason, at = excluded.at`).bind(u.uid, r.n, r.reason));
      if (stmts.length) await env.DB.batch(stmts);
      return nothing(204);
    }
    case "DELETE spam/reports": { // the user turned sharing off: their reports go
      await env.DB.prepare("DELETE FROM spam_reports WHERE user_uid = ?").bind(u.uid).run();
      return nothing(204);
    }
    case "POST call": {
      // Same status codes as before; the body now names the reason so the app can say it.
      const r = await startCall(env, u, status, new URL(req.url).origin, body);
      return r.ok ? nothing(202) : r.error ? json({ error: r.error }, r.code) : nothing(r.code);
    }
    // 1.4 scheduled calls made by the server (from the web page /app; the phone also lists them).
    case "GET scheduled": {
      const rows = await env.DB.prepare(`SELECT s.*, n.vars_json FROM scheduled_calls s LEFT JOIN notes n ON n.id = s.note_id
        WHERE s.user_uid = ? AND (s.status IN ('scheduled', 'placed') OR s.updated_at > ?) ORDER BY s.due_at LIMIT 500`)
        .bind(u.uid, Date.now() - SCHEDULED_KEEP_DAYS * 86_400_000).all<any>();
      return json({ items: rows.results.map(scheduledToApp) });
    }
    case "POST scheduled": {
      const items = Array.isArray(body?.items) ? body!.items.slice(0, 25) : [];
      if (!items.length) return json({ error: "empty" }, 400);
      const now = Date.now();
      const rows: any[] = [];
      for (let i = 0; i < items.length; i++) {
        const v = checkScheduled(items[i], now);
        if ("error" in v) return json({ error: v.error, index: i }, 400);
        rows.push(v);
      }
      const ids = rows.map(() => crypto.randomUUID());
      await env.DB.batch(rows.map((r, i) => env.DB.prepare(`INSERT INTO scheduled_calls (id, user_uid, to_number, contact_name, purpose, message,
          reply_needed, language, due_at, status, attempts, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'scheduled', 0, ?, ?)`)
        .bind(ids[i], u.uid, r.to, r.contact_name, r.purpose, r.message, r.reply_needed ? 1 : 0, r.language, r.due_at, now, now)));
      return json({ ids }, 201);
    }
    case "POST purchase": {
      const productId = str(body?.productId, 60), token = str(body?.purchaseToken, 2000);
      if (!productId || !token) return nothing(400);
      return verifyPurchase(env, u, productId, token);
    }
  }
  if (path.startsWith("scheduled/")) return scheduledItem(env, u, req.method, decodeURIComponent(path.slice("scheduled/".length)), body);
  return nothing(404);
}

// ---------------------------------------------------------------- 1.4: calls the assistant makes (now, or at a set time)

const SCHEDULED_KEEP_DAYS = 60;
const SCHEDULED_GAP_MS = 3 * 60_000; // the assistant makes one call at a time per user
const SCHEDULED_RETRY_MS = 5 * 60_000;
const SCHEDULED_MAX_ATTEMPTS = 3;
const PURPOSES = ["deliver_message", "ask_question", "confirm_appointment", "reschedule", "running_late", "custom"];

const istHour = (ms = Date.now()) => Number(new Date(ms).toLocaleString("en-GB", { timeZone: "Asia/Kolkata", hour: "2-digit", hour12: false }));
const outboundHook = (env: Env, origin: string, uid: string) =>
  `${origin}/api/assistant/sarvam/outbound?k=${encodeURIComponent(env.HOOK_SECRET ?? "")}&u=${encodeURIComponent(uid)}`;

/** Places one assistant call for [u] (the "Ask my assistant to call" rules). [code]/[error] say why not. */
async function startCall(env: Env, u: UserRow, status: string, origin: string, body: Record<string, any> | null):
    Promise<{ ok: true } | { ok: false; code: number; error?: string }> {
  if (status !== "active") return { ok: false, code: 404, error: status === "paused_no_minutes" ? "paused_no_minutes" : "not_active" };
  if (!u.number) return { ok: false, code: 404, error: "no_number" }; // active, but no assistant number linked to the account
  const to = norm(body?.to);
  if (!to) return { ok: false, code: 400, error: "invalid_number" };
  if (JSON.parse(u.spam_json).includes(to)) return { ok: false, code: 400, error: "spam_number" };
  const hour = istHour();
  if (hour < 9 || hour >= 21) return { ok: false, code: 425, error: "outside_hours" }; // personal calls only 9 am–9 pm
  const p = JSON.parse(u.profile_json || "{}");
  const started = await placeOutbound(env, u.number, to, u.voice, {
    owner_name: p.owner_name || "", contact_name: str(body?.contact_name, 60), purpose: str(body?.purpose, 30) || "deliver_message",
    message: str(body?.message, 500), reply_needed: body?.reply_needed ? "true" : "false", language: body?.language === "en" ? "en" : "hi",
  }, outboundHook(env, origin, u.uid));
  return started ? { ok: true } : { ok: false, code: 503 };
}

/** A scheduled call from the web page, checked: a full number, a message, a time in the next 90 days between 9 am and 9 pm India time. */
function checkScheduled(x: any, now: number) {
  const to = norm(x?.to);
  if (!to) return { error: "invalid_number" };
  const message = str(x?.message, 500);
  if (!message) return { error: "no_message" };
  const due = Number(x?.due_at);
  if (!Number.isFinite(due) || due < now - 60_000 || due > now + 90 * 86_400_000) return { error: "bad_time" };
  const h = istHour(due);
  if (h < 9 || h >= 21) return { error: "outside_hours" };
  const purpose = PURPOSES.includes(x?.purpose) ? x.purpose : "deliver_message";
  return { to, message, due_at: Math.max(due, now), purpose, contact_name: str(x?.contact_name, 60) || null,
    reply_needed: !!x?.reply_needed, language: x?.language === "en" ? "en" : "hi" };
}

function scheduledToApp(r: any) {
  const v = JSON.parse(r.vars_json || "{}");
  return {
    id: r.id, to: r.to_number, contact_name: r.contact_name, purpose: r.purpose, message: r.message, reply_needed: !!r.reply_needed,
    language: r.language, due_at: r.due_at, status: r.status, failure: r.failure, attempts: r.attempts, placed_at: r.placed_at,
    note_id: r.note_id, reply: v.reply || v.answer_to_purpose || null, summary: v.summary || v.call_summary || null,
    reached: v.reached ? v.reached === "person" : null, source: "web",
  };
}

/** PUT = edit / reschedule (back to "scheduled"); DELETE = cancel an upcoming call, or remove a finished one from the list. */
async function scheduledItem(env: Env, u: UserRow, method: string, id: string, body: Record<string, any> | null): Promise<Response> {
  const row = await env.DB.prepare("SELECT * FROM scheduled_calls WHERE id = ? AND user_uid = ?").bind(id, u.uid).first<any>();
  if (!row) return nothing(404);
  const now = Date.now();
  if (method === "DELETE") {
    if (row.status === "scheduled") await env.DB.prepare("UPDATE scheduled_calls SET status = 'cancelled', updated_at = ? WHERE id = ?").bind(now, id).run();
    else if (row.status !== "placed") await env.DB.prepare("DELETE FROM scheduled_calls WHERE id = ?").bind(id).run();
    return nothing(204);
  }
  if (method === "PUT") {
    if (row.status === "placed") return json({ error: "in_progress" }, 409);
    const v = checkScheduled({ to: row.to_number, contact_name: row.contact_name, purpose: row.purpose, message: row.message,
      reply_needed: !!row.reply_needed, language: row.language, due_at: row.due_at, ...(body ?? {}) }, now);
    if ("error" in v) return json({ error: v.error }, 400);
    await env.DB.prepare(`UPDATE scheduled_calls SET to_number = ?, contact_name = ?, purpose = ?, message = ?, reply_needed = ?, language = ?,
        due_at = ?, status = 'scheduled', failure = NULL, attempts = 0, placed_at = NULL, note_id = NULL, updated_at = ? WHERE id = ?`)
      .bind(v.to, v.contact_name, v.purpose, v.message, v.reply_needed ? 1 : 0, v.language, v.due_at, now, id).run();
    return nothing(204);
  }
  return nothing(405);
}

/** Every minute (cron "* * * * *"): places due scheduled calls, one per user per run and 3 minutes apart. */
async function runScheduledCalls(env: Env) {
  const now = Date.now();
  const due = await env.DB.prepare("SELECT * FROM scheduled_calls WHERE status = 'scheduled' AND due_at <= ? ORDER BY due_at LIMIT 50").bind(now).all<any>();
  const seen = new Set<string>();
  for (const job of due.results) {
    if (seen.has(job.user_uid)) continue;
    seen.add(job.user_uid);
    try {
      const last = await env.DB.prepare("SELECT MAX(placed_at) AS t FROM scheduled_calls WHERE user_uid = ?").bind(job.user_uid).first<{ t: number | null }>();
      if (last?.t && now - last.t < SCHEDULED_GAP_MS) continue;
      const u = await getUser(env, job.user_uid);
      if (!u) { await failScheduled(env, job.id, "not_active"); continue; }
      const status = effectiveStatus(env, u, await grantFor(env, u.email));
      const r = await startCall(env, u, status, env.PUBLIC_ORIGIN || "https://dailer.giantrock.org", {
        to: job.to_number, contact_name: job.contact_name, purpose: job.purpose, message: job.message,
        reply_needed: !!job.reply_needed, language: job.language,
      });
      if (r.ok) {
        await env.DB.prepare("UPDATE scheduled_calls SET status = 'placed', placed_at = ?, attempts = attempts + 1, failure = NULL, updated_at = ? WHERE id = ?")
          .bind(Date.now(), Date.now(), job.id).run();
      } else if (r.code === 503 && job.attempts + 1 < SCHEDULED_MAX_ATTEMPTS) {
        await env.DB.prepare("UPDATE scheduled_calls SET due_at = ?, attempts = attempts + 1, failure = 'try_again', updated_at = ? WHERE id = ?")
          .bind(now + SCHEDULED_RETRY_MS, now, job.id).run();
      } else {
        await failScheduled(env, job.id, r.error ?? "try_again");
      }
    } catch (e) {
      console.error("scheduled call", e);
    }
  }
}

async function failScheduled(env: Env, id: string, reason: string) {
  await env.DB.prepare("UPDATE scheduled_calls SET status = 'failed', failure = ?, attempts = attempts + 1, updated_at = ? WHERE id = ?")
    .bind(reason, Date.now(), id).run();
}

/** An outbound note: the scheduled call it answers (same number, placed in the last 6 hours, oldest first) gets it. */
async function linkScheduled(env: Env, uid: string, caller: string, noteId: string, vars: any) {
  const status = vars?.reached && vars.reached !== "person" ? "no_answer" : "done";
  await env.DB.prepare(`UPDATE scheduled_calls SET status = ?, note_id = ?, updated_at = ? WHERE id = (
      SELECT id FROM scheduled_calls WHERE user_uid = ? AND to_number = ? AND status = 'placed' AND placed_at > ? ORDER BY placed_at LIMIT 1)`)
    .bind(status, noteId, Date.now(), uid, caller, Date.now() - 6 * 3_600_000).run();
}


/**
 * Sarvam sends UTC ("2026-12-05T16:11:00Z"); people read India time. Returns "2026-12-05T21:41:00+05:30", so the app
 * (which shows the first 16 characters with T → space) and the web both display 21:41. SQLite's created_at has no zone: it's UTC too.
 */
function toIst(utc: string | null | undefined): string | null {
  if (!utc) return null;
  const s = /[zZ]|[+-]\d\d:?\d\d$/.test(utc) ? utc : utc.replace(" ", "T") + "Z";
  const ms = Date.parse(s);
  if (Number.isNaN(ms)) return utc;
  return new Date(ms + 330 * 60_000).toISOString().slice(0, 19) + "+05:30";
}

function noteToApp(r: any) {
  const v = JSON.parse(r.vars_json || "{}");
  const t = JSON.parse(r.transcript_json || "[]");
  const truthy = (x: unknown) => x === true || String(x).toLowerCase() === "true";
  return {
    id: r.id, caller: r.caller, agent_number: r.agent_number, started_at: toIst(r.started_at ?? r.created_at), duration_s: r.duration_s,
    direction: r.direction, kind: r.direction === "outbound" ? "outbound" : (v.call_kind || "forwarded"),
    caller_name: v.caller_name || null, reason: v.reason || null, needs: v.needs || null, follow_up_action: v.follow_up_action || null,
    callback_time: v.agreed_callback || v.callback_time || null, callback_number: v.callback_number || null,
    urgent: truthy(v.urgent), category: v.category || null, summary: v.summary || v.call_summary || null,
    caller_language: v.caller_language || null,
    reply: v.reply || v.answer_to_purpose || null, reached: v.reached ? v.reached === "person" : null,
    appointment_at: v.appointment_at || v.booked_slot || null, appointment_note: v.appointment_note || null,
    transcript: t.map((x: any) => ({ role: x.role, text: x.en_text || x.indic_text || "" })),
  };
}

// ---------------------------------------------------------------- Sarvam → us

/** Post-call webhook (inbound deployments, signed). Stores the note, counts minutes, pushes to the phone. */
async function sarvamWebhook(req: Request, env: Env): Promise<Response> {
  const raw = await req.arrayBuffer();
  if (!(await verifySarvamSignature(raw, req.headers.get("sarvam-signature"), req.headers.get("sarvam-timestamp"), env.SARVAM_WEBHOOK_SECRET ?? ""))) {
    return nothing(401);
  }
  const p = JSON.parse(new TextDecoder().decode(raw));
  const agentNumber = norm(p.agent_phone_number);
  const owner = agentNumber ? await env.DB.prepare("SELECT * FROM users WHERE number = ?").bind(agentNumber).first<UserRow>() : null;
  await touch(env, "last_webhook_at");
  if (!owner) return nothing(200); // not one of ours (or released): accept and drop
  await storeNote(env, owner, "inbound", p);
  return nothing(200);
}

/** Outbound calls' webhook (inline URL, unsigned by Sarvam, so it carries our secret and the user id). */
async function outboundWebhook(req: Request, env: Env): Promise<Response> {
  const url = new URL(req.url);
  if (!safeEqual(url.searchParams.get("k"), env.HOOK_SECRET ?? "")) return nothing(401);
  const owner = await getUser(env, url.searchParams.get("u") ?? "");
  if (!owner) return nothing(200);
  await storeNote(env, owner, "outbound", await req.json());
  return nothing(200);
}

async function storeNote(env: Env, owner: UserRow, direction: string, p: any) {
  const vars = { ...(p.final_agent_variables ?? {}), ...(p.output_agent_variables ?? {}) };
  const id = String(p.interaction_id ?? p.attempt_id ?? crypto.randomUUID());
  const caller = norm(p.user_phone_number) ?? String(p.user_phone_number ?? "");
  const minutes = Math.ceil(Number(p.duration ?? 0) / 60);
  await env.DB.batch([
    env.DB.prepare(`INSERT OR IGNORE INTO notes (id, user_uid, direction, caller, agent_number, started_at, duration_s, vars_json, transcript_json)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`)
      .bind(id, owner.uid, direction, caller, norm(p.agent_phone_number), p.start_datetime ?? null, Number(p.duration ?? 0),
        JSON.stringify(vars), JSON.stringify(p.interaction_transcript ?? [])),
    env.DB.prepare("UPDATE users SET minutes_used = minutes_used + ? WHERE uid = ?").bind(minutes, owner.uid),
  ]);
  if (direction === "outbound") await linkScheduled(env, owner.uid, caller, id, vars).catch((e) => console.error("link scheduled", e));
  await pushNote(env.FCM_SERVICE_ACCOUNT, owner.fcm_token, {
    type: "assistant_note", id, direction, caller,
    caller_name: String(vars.caller_name ?? ""), summary: String(vars.summary ?? vars.call_summary ?? "").slice(0, 300),
    urgent: String(vars.urgent ?? "false"), callback_time: String(vars.agreed_callback ?? vars.callback_time ?? ""),
  });
}

/**
 * On-start hook: Sarvam asks for this call's variables before the agent speaks. We look up the user by the number that was
 * called and return their name, status, VIP flag etc. Unknown number → neutral defaults (the agent still works).
 */
async function onStart(req: Request, env: Env): Promise<Response> {
  if (!safeEqual(req.headers.get("x-gd-hook"), env.HOOK_SECRET ?? "")) return nothing(401);
  await touch(env, "last_onstart_at");
  const b = (await req.json().catch(() => ({}))) as any;
  const input = b.on_start_input ?? b;
  const bot = norm(input.internal_variables?.bot_phone_number ?? input.agent_phone_number);
  const callerRaw = input.user_information ? `${input.user_information.country_code ?? ""}${input.user_information.phone_number ?? ""}` : input.user_phone_number;
  const caller = norm(callerRaw?.startsWith("+") ? callerRaw : `+${callerRaw}`) ?? norm(input.user_information?.phone_number);
  const u = bot ? await env.DB.prepare("SELECT * FROM users WHERE number = ?").bind(bot).first<UserRow>() : null;
  if (!u) return json({ agent_variables: {} });
  const p = JSON.parse(u.profile_json || "{}");
  const s = JSON.parse(u.settings_json || "{}");
  const vip: string[] = JSON.parse(u.vip_json || "[]");
  const spam: string[] = JSON.parse(u.spam_json || "[]");
  const recentOut = caller ? await env.DB.prepare(
    "SELECT vars_json FROM notes WHERE user_uid = ? AND direction = 'outbound' AND caller = ? AND created_at > datetime('now', '-7 days') ORDER BY created_at DESC LIMIT 1",
  ).bind(u.uid, caller).first<{ vars_json: string }>() : null;
  return json({
    agent_variables: {
      owner_name: p.owner_name || "the person you called",
      business_name: p.business_name || "", owner_note: p.owner_note || "",
      availability: p.availability || "unavailable", back_on: p.back_on || "", shareable_info: p.shareable_info || "",
      callback_hours: p.callback_hours || "", ask_fields: p.ask_fields || "name,reason,callback_time,urgent",
      call_kind: recentOut ? "callback" : "forwarded",
      last_outbound_purpose: recentOut ? (JSON.parse(recentOut.vars_json).message ?? "") : "",
      caller_vip: caller && vip.includes(caller) ? "true" : "false",
      caller_spam: caller && spam.includes(caller) ? "true" : "false",
      transfer_urgent: s.transfer_urgent === false ? "false" : "true",
      transfer_vip: s.transfer_vip === false ? "false" : "true",
      owner_phone: p.my_number || "",
      // 1.3 business mode (the PC adds these names to the Sarvam prompt)
      business_mode: p.business_mode ? "true" : "false",
      faq: p.business_mode ? (p.faq || "") : "",
      booking_on: p.business_mode && p.booking_on ? "true" : "false",
      booking_info: p.business_mode && p.booking_on ? (p.booking_info || "") : "",
      booked_slots: p.business_mode && p.booking_on ? await bookedSlots(env, u.uid) : "",
    },
  });
}

/** Upcoming appointments the assistant already booked, so it doesn't double-book ("2026-12-09 15:00; …"). */
async function bookedSlots(env: Env, uid: string): Promise<string> {
  const rows = await env.DB.prepare("SELECT vars_json FROM notes WHERE user_uid = ? AND created_at > datetime('now', '-30 days')").bind(uid).all<{ vars_json: string }>();
  const now = new Date().toISOString().slice(0, 16);
  return rows.results.map((r) => { try { return String(JSON.parse(r.vars_json).appointment_at || ""); } catch { return ""; } })
    .filter((a) => a && a >= now).sort().slice(0, 30).join("; ");
}

// ---------------------------------------------------------------- 1.3 shared spam list (public, warn-only)

/** GET /api/spam/list?since=ISO → numbers added or changed since then, and numbers taken off. No sign-in needed. */
async function spamList(req: Request, env: Env): Promise<Response> {
  const since = new URL(req.url).searchParams.get("since");
  const ok = since && !Number.isNaN(Date.parse(since));
  const rows = await env.DB.prepare(`SELECT number, score, reason, source, count, updated_at AS at, removed FROM spam_list
    ${ok ? "WHERE updated_at > ?" : "WHERE removed = 0"} ORDER BY updated_at LIMIT 20000`).bind(...(ok ? [since] : [])).all<any>();
  return new Response(JSON.stringify({
    now: new Date().toISOString(),
    items: rows.results.filter((r) => !r.removed).map(({ removed, ...r }) => r),
    removed: rows.results.filter((r) => r.removed).map((r) => r.number),
  }), { headers: { "content-type": "application/json; charset=utf-8", "cache-control": "public, max-age=3600" } });
}

/** Daily: rebuild the crowd list. Numbers that fall below the bar are marked removed, so phones drop them. */
async function rebuildSpamList(env: Env) {
  const reports = (await env.DB.prepare(`SELECT user_uid, number, reason, at FROM spam_reports WHERE at > datetime('now', '-${CROWD_DAYS} days')`)
    .all<Report>()).results;
  const now = new Date();
  const fresh = buildCrowd(reports, now);
  const keep = new Set(fresh.map((r) => r.number));
  const stamp = now.toISOString();
  const current = (await env.DB.prepare("SELECT number, score, reason, count FROM spam_list WHERE removed = 0 AND source = 'crowd'").all<any>()).results;
  const byNumber = new Map(current.map((r) => [r.number, r]));
  const stmts: D1PreparedStatement[] = [];
  for (const r of fresh) {
    const old = byNumber.get(r.number);
    if (old && old.score === r.score && old.reason === r.reason && old.count === r.count) continue;
    stmts.push(env.DB.prepare(`INSERT INTO spam_list (number, score, reason, source, count, updated_at, removed) VALUES (?, ?, ?, 'crowd', ?, ?, 0)
      ON CONFLICT(number) DO UPDATE SET score = excluded.score, reason = excluded.reason, source = excluded.source, count = excluded.count, updated_at = excluded.updated_at, removed = 0`)
      .bind(r.number, r.score, r.reason, r.count, stamp));
  }
  for (const r of current) if (!keep.has(r.number)) stmts.push(env.DB.prepare("UPDATE spam_list SET removed = 1, updated_at = ? WHERE number = ?").bind(stamp, r.number));
  for (let i = 0; i < stmts.length; i += 100) await env.DB.batch(stmts.slice(i, i + 100));
  await env.DB.prepare(`DELETE FROM spam_list WHERE removed = 1 AND updated_at < ?`).bind(new Date(Date.now() - 90 * 86_400_000).toISOString()).run();
  await touch(env, "last_spam_list_at");
}

// ---------------------------------------------------------------- admin API

async function adminApi(req: Request, env: Env, path: string): Promise<Response> {
  const fu = await authed(req, env);
  if (!fu) return nothing(401);
  const g = await grantFor(env, fu.email);
  if (!g?.is_admin) return nothing(403);
  const body = req.method === "GET" ? null : await req.json().catch(() => null) as Record<string, any> | null;

  switch (`${req.method} ${path}`) {
    case "GET overview": {
      const [users, active, numbers, free, notes7] = await Promise.all([
        env.DB.prepare("SELECT COUNT(*) c FROM users").first<{ c: number }>(),
        env.DB.prepare("SELECT COUNT(*) c FROM users WHERE number IS NOT NULL").first<{ c: number }>(),
        env.DB.prepare("SELECT COUNT(*) c FROM numbers WHERE released_at IS NULL").first<{ c: number }>(),
        env.DB.prepare("SELECT COUNT(*) c FROM numbers WHERE user_uid IS NULL AND released_at IS NULL").first<{ c: number }>(),
        env.DB.prepare("SELECT COUNT(*) c FROM notes WHERE created_at > datetime('now','-7 days')").first<{ c: number }>(),
      ]);
      return json({ users: users?.c, with_number: active?.c, numbers: numbers?.c, free_numbers: free?.c, calls_7d: notes7?.c,
        sales_open: (await configValue(env, "sales_open")) === "true" });
    }
    case "GET users": {
      const r = await env.DB.prepare(`SELECT u.uid, u.email, u.number, u.voice, u.status, u.paid_until, u.minutes_used, u.updated_at,
        json_extract(u.profile_json,'$.owner_name') name, g.assistant_until, g.pro_until, g.is_admin
        FROM users u LEFT JOIN grants g ON g.email = u.email ORDER BY u.updated_at DESC LIMIT 500`).all();
      return json({ users: r.results });
    }
    case "GET grants": return json({ grants: (await env.DB.prepare("SELECT * FROM grants ORDER BY email").all()).results });
    case "PUT grant": {
      const email = str(body?.email, 200).toLowerCase();
      if (!email.includes("@")) return nothing(400);
      await env.DB.prepare(`INSERT INTO grants (email, is_admin, pro_until, assistant_until, note) VALUES (?, ?, ?, ?, ?)
        ON CONFLICT(email) DO UPDATE SET is_admin = excluded.is_admin, pro_until = excluded.pro_until, assistant_until = excluded.assistant_until, note = excluded.note`)
        .bind(email, body?.is_admin ? 1 : 0, str(body?.pro_until, 10) || null, str(body?.assistant_until, 10) || null, str(body?.note, 200)).run();
      await audit(env, fu.email, "grant", email, { pro_until: body?.pro_until, assistant_until: body?.assistant_until, is_admin: !!body?.is_admin });
      return nothing(204);
    }
    case "DELETE grant": {
      const email = str(body?.email, 200).toLowerCase();
      if (email === fu.email) return nothing(400); // can't remove your own admin access
      await env.DB.prepare("DELETE FROM grants WHERE email = ?").bind(email).run();
      await audit(env, fu.email, "grant_remove", email);
      return nothing(204);
    }
    case "GET numbers": return json({ numbers: (await env.DB.prepare(
      "SELECT n.number, n.user_uid, n.added_at, n.released_at, u.email FROM numbers n LEFT JOIN users u ON u.uid = n.user_uid ORDER BY n.added_at").all()).results });
    case "POST number": { // a number the owner bought in the Sarvam "Git Dailer" workspace
      const n = norm(body?.number);
      if (!n) return nothing(400);
      await env.DB.prepare("INSERT OR IGNORE INTO numbers (number) VALUES (?)").bind(n).run();
      await audit(env, fu.email, "pool_add", n);
      return nothing(204);
    }
    case "POST assign": { // give a pool number (or an already-deployed one, e.g. the owner's) to a user by email
      const n = norm(body?.number);
      const email = str(body?.email, 200).toLowerCase();
      const user = await env.DB.prepare("SELECT * FROM users WHERE email = ?").bind(email).first<UserRow>();
      if (!n || !user) return nothing(400);
      await env.DB.prepare("INSERT OR IGNORE INTO numbers (number) VALUES (?)").bind(n).run();
      await env.DB.prepare("UPDATE numbers SET user_uid = ?, released_at = NULL WHERE number = ?").bind(user.uid, n).run();
      const existing = str(body?.deployment_id, 100) || null;
      const dep = existing ?? await createDeployment(env, n, user.voice, user.uid);
      await env.DB.prepare("UPDATE users SET number = ?, deployment_id = ? WHERE uid = ?").bind(n, dep, user.uid).run();
      await audit(env, fu.email, "assign", email, { number: n, deployment_id: dep });
      return json({ deployment_id: dep });
    }
    case "GET stats": { // per-day calls and minutes, last N days (default 30)
      const days = Math.min(90, Math.max(7, Number(new URL(req.url).searchParams.get("days") ?? "30")));
      const r = await env.DB.prepare(`SELECT substr(created_at,1,10) d, COUNT(*) calls, SUM(CAST((duration_s + 59) / 60 AS INTEGER)) minutes,
          SUM(CASE WHEN direction='outbound' THEN 1 ELSE 0 END) outbound,
          SUM(CASE WHEN json_extract(vars_json,'$.urgent') IN (1,'true','True') THEN 1 ELSE 0 END) urgent
        FROM notes WHERE created_at > datetime('now', ?) GROUP BY d ORDER BY d`).bind(`-${days} days`).all();
      return json({ days, series: r.results });
    }
    case "GET user": {
      const uid = new URL(req.url).searchParams.get("uid") ?? "";
      const u = await getUser(env, uid);
      if (!u) return nothing(404);
      const g = await grantFor(env, u.email);
      const recent = await env.DB.prepare(`SELECT id, direction, caller, started_at, duration_s, created_at,
          json_extract(vars_json,'$.category') category, json_extract(vars_json,'$.urgent') urgent
        FROM notes WHERE user_uid = ? ORDER BY created_at DESC LIMIT 20`).bind(uid).all();
      const counts = await env.DB.prepare(`SELECT COUNT(*) total, SUM(CASE WHEN created_at > datetime('now','-30 days') THEN 1 ELSE 0 END) last30
        FROM notes WHERE user_uid = ?`).bind(uid).first();
      const p = JSON.parse(u.profile_json || "{}");
      return json({
        uid: u.uid, email: u.email, number: u.number, deployment_id: u.deployment_id, voice: u.voice,
        status: effectiveStatus(env, u, g), raw_status: u.status, paid_until: u.paid_until, minutes_used: u.minutes_used,
        grant: g, has_push: !!u.fcm_token,
        profile: { owner_name: p.owner_name, business_name: p.business_name, availability: p.availability, back_on: p.back_on, has_my_number: !!p.my_number },
        settings: JSON.parse(u.settings_json || "{}"),
        vip_count: JSON.parse(u.vip_json || "[]").length, spam_count: JSON.parse(u.spam_json || "[]").length,
        calls: counts, recent: recent.results, // caller + time only: call content stays private
      });
    }
    case "POST user/voice": {
      const u = await getUser(env, str(body?.uid, 128));
      const voice = body?.voice === "male" ? "male" : "female";
      if (!u) return nothing(404);
      let dep = u.deployment_id;
      if (u.number && voice !== u.voice) dep = await switchVoice(env, u.number, u.deployment_id, voice, u.uid);
      if (u.number && !dep) return nothing(503);
      await env.DB.prepare("UPDATE users SET voice = ?, deployment_id = ?, updated_at = datetime('now') WHERE uid = ?").bind(voice, dep, u.uid).run();
      await audit(env, fu.email, "voice", u.email, { voice });
      return json({ deployment_id: dep });
    }
    case "POST user/pause": {
      const u = await getUser(env, str(body?.uid, 128));
      if (!u?.deployment_id) return nothing(404);
      const ok = await setDeploymentStatus(env, u.deployment_id, body?.paused ? "pause" : "resume");
      if (!ok) return nothing(503);
      await env.DB.prepare("UPDATE users SET status = ?, updated_at = datetime('now') WHERE uid = ?").bind(body?.paused ? "paused_admin" : "active", u.uid).run();
      await audit(env, fu.email, body?.paused ? "pause" : "resume", u.email);
      return nothing(204);
    }
    case "POST user/minutes": { // reset or set used minutes (support / goodwill)
      const u = await getUser(env, str(body?.uid, 128));
      if (!u) return nothing(404);
      const m = Math.max(0, Math.floor(Number(body?.minutes_used ?? 0)));
      await env.DB.prepare("UPDATE users SET minutes_used = ? WHERE uid = ?").bind(m, u.uid).run();
      await audit(env, fu.email, "minutes", u.email, { minutes_used: m });
      return nothing(204);
    }
    case "POST release": { // take a number back from a user into the pool
      const n = norm(body?.number);
      if (!n) return nothing(400);
      const u = await env.DB.prepare("SELECT * FROM users WHERE number = ?").bind(n).first<UserRow>();
      if (u?.deployment_id) await setDeploymentStatus(env, u.deployment_id, "pause");
      await env.DB.batch([
        env.DB.prepare("UPDATE numbers SET user_uid = NULL WHERE number = ?").bind(n),
        env.DB.prepare("UPDATE users SET number = NULL, deployment_id = NULL WHERE number = ?").bind(n),
      ]);
      await audit(env, fu.email, "release", n, { from: u?.email ?? null, paused_deployment: u?.deployment_id ?? null });
      return nothing(204);
    }
    case "DELETE number": { // remove a FREE number from the pool (e.g. cancelled in Sarvam)
      const n = norm(body?.number);
      const r = await env.DB.prepare("DELETE FROM numbers WHERE number = ? AND user_uid IS NULL").bind(n).run();
      if (!r.meta.changes) return nothing(409);
      await audit(env, fu.email, "pool_remove", n);
      return nothing(204);
    }
    case "GET health": {
      const keys = ["last_webhook_at", "last_onstart_at", "sales_open"];
      const rows = await env.DB.prepare(`SELECT key, value FROM config WHERE key IN (${keys.map(() => "?").join(",")})`).bind(...keys).all<{ key: string; value: string }>();
      const cfg = Object.fromEntries(rows.results.map((r) => [r.key, r.value]));
      const last = await env.DB.prepare("SELECT MAX(created_at) at FROM notes").first<{ at: string | null }>();
      return json({
        secrets: { SARVAM_API_KEY: !!env.SARVAM_API_KEY, SARVAM_WEBHOOK_SECRET: !!env.SARVAM_WEBHOOK_SECRET, HOOK_SECRET: !!env.HOOK_SECRET, FCM_SERVICE_ACCOUNT: !!env.FCM_SERVICE_ACCOUNT, PLAY_SERVICE_ACCOUNT: !!env.PLAY_SERVICE_ACCOUNT },
        vars: { SARVAM_WEBHOOK_ID: !!env.SARVAM_WEBHOOK_ID, FIREBASE_WEB_CONFIG: !!env.FIREBASE_WEB_CONFIG },
        agents: { inbound_female: `${env.AGENT_INBOUND_FEMALE} v${env.AGENT_VERSION_INBOUND_FEMALE}`, inbound_male: `${env.AGENT_INBOUND_MALE} v${env.AGENT_VERSION_INBOUND_MALE}`,
          outbound_female: `${env.AGENT_OUTBOUND_FEMALE} v${env.AGENT_VERSION_OUTBOUND_FEMALE}`, outbound_male: `${env.AGENT_OUTBOUND_MALE} v${env.AGENT_VERSION_OUTBOUND_MALE}` },
        last_webhook_at: cfg.last_webhook_at ?? null, last_onstart_at: cfg.last_onstart_at ?? null, last_note_at: last?.at ?? null,
        sales_open: cfg.sales_open === "true",
      });
    }
    case "GET audit": {
      const r = await env.DB.prepare("SELECT * FROM audit ORDER BY id DESC LIMIT 200").all();
      return json({ audit: r.results });
    }
    case "GET export": { // users as CSV (no call content)
      const r = await env.DB.prepare(`SELECT u.email, u.number, u.voice, u.status, u.paid_until, u.minutes_used, u.created_at,
          json_extract(u.profile_json,'$.owner_name') name, g.assistant_until, g.pro_until
        FROM users u LEFT JOIN grants g ON g.email = u.email ORDER BY u.created_at`).all<Record<string, unknown>>();
      const cols = ["email", "name", "number", "voice", "status", "paid_until", "assistant_until", "pro_until", "minutes_used", "created_at"];
      const cell = (v: unknown) => { const s = String(v ?? ""); return /[",\n]/.test(s) || /^[=+\-@]/.test(s) ? `"${s.replace(/"/g, '""').replace(/^([=+\-@])/, "'$1")}"` : s; };
      const csv = [cols.join(","), ...r.results.map((x) => cols.map((c) => cell(x[c])).join(","))].join("\n");
      await audit(env, fu.email, "export_users", null, { rows: r.results.length });
      return new Response(csv, { headers: { "content-type": "text/csv; charset=utf-8", "content-disposition": `attachment; filename="git-dailer-users-${today()}.csv"`, "cache-control": "no-store" } });
    }
    case "PUT config": {
      const key = str(body?.key, 40);
      if (key !== "sales_open") return nothing(400);
      await env.DB.prepare("INSERT INTO config (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value")
        .bind(key, body?.value ? "true" : "false").run();
      await audit(env, fu.email, "config", key, { value: !!body?.value });
      return nothing(204);
    }
  }
  return nothing(404);
}

// ---------------------------------------------------------------- Google Play purchases

const playKey = (env: Env) => env.PLAY_SERVICE_ACCOUNT || env.FCM_SERVICE_ACCOUNT;

/** Applies a verified subscription to the user: new month resets minutes, a paused line resumes. */
async function applySubscription(env: Env, u: UserRow, paidUntil: string) {
  const fresh = !u.paid_until || paidUntil > u.paid_until;
  const m = fresh ? newPeriod(u.minutes_used, u.bonus_minutes ?? 0, Number(env.INCLUDED_MINUTES || "100"))
    : { minutesUsed: u.minutes_used, bonus: u.bonus_minutes ?? 0 };
  if (u.status === "paused_unpaid" && u.deployment_id) await setDeploymentStatus(env, u.deployment_id, "resume");
  await env.DB.prepare("UPDATE users SET status = 'active', paid_until = ?, minutes_used = ?, bonus_minutes = ?, updated_at = datetime('now') WHERE uid = ?")
    .bind(paidUntil, m.minutesUsed, m.bonus, u.uid).run();
}

async function verifyPurchase(env: Env, u: UserRow, productId: string, token: string): Promise<Response> {
  // A token belongs to one user forever: no replaying someone else's purchase.
  const seen = await env.DB.prepare("SELECT user_uid, product_id FROM purchases WHERE token = ?").bind(token).first<{ user_uid: string; product_id: string }>();
  if (seen && seen.user_uid !== u.uid) return nothing(409);

  if (productId === SUBSCRIPTION) {
    const s = await checkSubscription(playKey(env), token);
    if (!s) return nothing(503); // Google unreachable or no Play access: the app retries, nothing acknowledged
    if (!s.valid || !s.paidUntil) return nothing(402);
    await env.DB.prepare(`INSERT INTO purchases (token, user_uid, product_id, state, paid_until) VALUES (?, ?, ?, ?, ?)
      ON CONFLICT(token) DO UPDATE SET state = excluded.state, paid_until = excluded.paid_until, checked_at = datetime('now')`)
      .bind(token, u.uid, productId, s.state, s.paidUntil).run();
    await applySubscription(env, u, s.paidUntil);
    await audit(env, u.email, "purchase", productId, { paid_until: s.paidUntil });
    return nothing(200);
  }

  if (productId in PACKS) {
    if (seen) return nothing(200); // already credited; the app may consume it now
    const p = await checkPack(playKey(env), productId, token);
    if (!p) return nothing(503);
    if (!p.valid) return nothing(402);
    // The insert is the guard: two parallel requests with one token credit the minutes once.
    const ins = await env.DB.prepare("INSERT OR IGNORE INTO purchases (token, user_uid, product_id, state, order_id) VALUES (?, ?, ?, 'credited', ?)")
      .bind(token, u.uid, productId, p.orderId).run();
    if (ins.meta.changes) {
      await env.DB.prepare("UPDATE users SET bonus_minutes = COALESCE(bonus_minutes, 0) + ?, updated_at = datetime('now') WHERE uid = ?").bind(PACKS[productId], u.uid).run();
      await audit(env, u.email, "purchase", productId, { minutes: PACKS[productId] });
    }
    return nothing(200);
  }
  return nothing(400);
}

/** Daily: ask Google about every subscription we know, so renewals, cancellations and refunds reach the server. */
async function recheckSubscriptions(env: Env) {
  if (!playKey(env)) return;
  const subs = await env.DB.prepare(`SELECT p.token, p.paid_until AS token_until, u.* FROM purchases p JOIN users u ON u.uid = p.user_uid
    WHERE p.product_id = ? AND p.paid_until >= date('now', '-${RELEASE_AFTER_DAYS} days')`).bind(SUBSCRIPTION).all<UserRow & { token: string; token_until: string | null }>();
  for (const row of subs.results) {
    try {
      const s = await checkSubscription(playKey(env), row.token);
      if (!s) continue; // Google unreachable: try again tomorrow, change nothing
      await env.DB.prepare("UPDATE purchases SET state = ?, paid_until = ?, checked_at = datetime('now') WHERE token = ?").bind(s.state, s.paidUntil, row.token).run();
      if (s.valid && s.paidUntil) await applySubscription(env, row, s.paidUntil);
      // Refunded or revoked early: only when this token is the one that set the date (an old, replaced token never shortens it).
      else if (s.paidUntil && row.paid_until && row.token_until === row.paid_until && s.paidUntil < row.paid_until)
        await env.DB.prepare("UPDATE users SET paid_until = ? WHERE uid = ?").bind(s.paidUntil, row.uid).run();
    } catch (e) {
      console.error("recheck", e);
    }
  }
}

// ---------------------------------------------------------------- daily cleanup (cron)

async function daily(env: Env) {
  await recheckSubscriptions(env).catch((e) => console.error("recheck", e));
  await env.DB.prepare(`DELETE FROM notes WHERE created_at < datetime('now', '-${NOTE_DAYS} days')`).run();
  // 1.3: web call history is kept 90 days; the shared spam list is rebuilt.
  await env.DB.prepare("DELETE FROM calllog WHERE at < ?").bind(Date.now() - CALLLOG_DAYS * 86_400_000).run().catch((e) => console.error("calllog", e));
  await rebuildSpamList(env).catch((e) => console.error("spam list", e));
  // Pause unpaid users right away; release their number after 30 days unpaid (grants never expire this way).
  const lapsed = await env.DB.prepare(`SELECT u.* FROM users u LEFT JOIN grants g ON g.email = u.email
    WHERE u.number IS NOT NULL AND (g.assistant_until IS NULL OR g.assistant_until < date('now'))
    AND (u.paid_until IS NULL OR u.paid_until < date('now'))`).all<UserRow>();
  for (const u of lapsed.results) {
    const days = u.paid_until ? (Date.now() - Date.parse(u.paid_until)) / 86400000 : RELEASE_AFTER_DAYS + 1;
    if (days > RELEASE_AFTER_DAYS) {
      if (u.deployment_id) await setDeploymentStatus(env, u.deployment_id, "pause");
      await env.DB.batch([
        env.DB.prepare("UPDATE numbers SET user_uid = NULL WHERE number = ?").bind(u.number),
        env.DB.prepare("UPDATE users SET number = NULL, deployment_id = NULL, status = 'released' WHERE uid = ?").bind(u.uid),
      ]);
    } else if (u.status !== "paused_unpaid" && u.deployment_id) {
      await setDeploymentStatus(env, u.deployment_id, "pause");
      await env.DB.prepare("UPDATE users SET status = 'paused_unpaid' WHERE uid = ?").bind(u.uid).run();
    }
  }
}

// Serves a static file with site.ts's additions (new links). Anything but a plain 200 passes through as is.
async function patched(req: Request, env: Env, patch: (s: string) => string): Promise<Response> {
  const r = await env.ASSETS.fetch(req);
  if (r.status !== 200) return r;
  const h = new Headers(r.headers);
  h.delete("content-length"); h.delete("etag"); // the body changes, so the asset's ETag no longer fits
  return new Response(patch(await r.text()), { status: 200, headers: h });
}

// ---------------------------------------------------------------- router

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    const url = new URL(req.url);
    const p = url.pathname;
    try {
      if (p === "/api/assistant/sarvam/webhook" && req.method === "POST") return await sarvamWebhook(req, env);
      if (p === "/api/assistant/sarvam/outbound" && req.method === "POST") return await outboundWebhook(req, env);
      if (p === "/api/assistant/sarvam/on-start" && req.method === "POST") return await onStart(req, env);
      if (p === "/api/spam/list" && req.method === "GET") return await spamList(req, env);
      if (p.startsWith("/api/assistant/")) return await appApi(req, env, p.slice("/api/assistant/".length));
      if (p.startsWith("/api/admin/")) return await adminApi(req, env, p.slice("/api/admin/".length));
      if (p === "/app" || p === "/app/") return appPage(env.FIREBASE_WEB_CONFIG);
      if (p === "/admin" || p === "/admin/") return adminPage(env.FIREBASE_WEB_CONFIG);
      if (req.method === "GET" || req.method === "HEAD") {
        const page = sitePage(p);
        if (page) return req.method === "HEAD" ? new Response(null, page) : page;
        const patch = PATCHED[p];
        if (patch && req.method === "GET") return await patched(req, env, patch);
      }
    } catch (e) {
      console.error("assistant", p, e);
      return nothing(500);
    }
    return env.ASSETS.fetch(req);
  },
  async scheduled(ctl: ScheduledController, env: Env) {
    // 1.4: the every-minute trigger only places scheduled calls; any other trigger is the daily cleanup, as before.
    // One trigger only (Workers Free allows 5 crons per account): it runs every minute.
    // Each minute it places due scheduled calls; at 21:30 UTC (03:00 IST) it also runs the daily job, as the old daily cron did.
    await runScheduledCalls(env).catch((e) => console.error("scheduled calls", e));
    const t = new Date(ctl.scheduledTime);
    if (!(t.getUTCHours() === 21 && t.getUTCMinutes() === 30)) return;
    await daily(env);
    await env.DB.prepare("DELETE FROM scheduled_calls WHERE status IN ('done', 'no_answer', 'failed', 'cancelled') AND updated_at < ?")
      .bind(Date.now() - SCHEDULED_KEEP_DAYS * 86_400_000).run().catch((e) => console.error("scheduled cleanup", e));
  },
} satisfies ExportedHandler<Env>;
