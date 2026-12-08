// 1.3 shared spam list. Pure helpers (tested); the SQL lives in index.ts.
//   Crowd: a number reported by 3 or more different users within 30 days joins the list.
//   Series rules (140 = telemarketing, 1600 = registered banks/services) are applied on the phone, not listed here;
//   1600-series numbers are never put on the list.
//   The list only ever makes the phone warn. It never blocks.

export const CROWD_MIN_USERS = 3;
export const CROWD_DAYS = 30;

export interface Report { user_uid: string; number: string; reason: string; at: string }
export interface ListRow { number: string; score: number; reason: string; source: string; count: number; at: string }

/** Indian 1600-series (registered banking/insurance/government service lines): never listed. */
export const isServiceSeries = (e164: string) => /^\+911600\d+$/.test(e164) || /^\+91160\d/.test(e164);

const REASONS = new Set(["spam_marked", "spam_series", "scam_pattern", "assistant_flagged", "user_blocked",
  "fake_kyc", "account_block", "refund_bait", "electricity_cut", "job_offer", "fake_customer_care", "otp_request", "brand_impersonation", "lookalike_link"]);
export const cleanReason = (r: unknown) => (REASONS.has(String(r)) ? String(r) : "spam_marked");

/** 0.5 at 3 reporters, +0.1 each, capped at 1.0. */
export const score = (users: number) => Math.min(1, Math.round((0.5 + 0.1 * Math.max(0, users - CROWD_MIN_USERS)) * 100) / 100);

/** The crowd list from the last 30 days of reports: most common reason wins. */
export function buildCrowd(reports: Report[], now: Date): ListRow[] {
  const from = now.getTime() - CROWD_DAYS * 86_400_000;
  const by = new Map<string, Report[]>();
  for (const r of reports) {
    const t = Date.parse(r.at.includes("T") || r.at.endsWith("Z") ? r.at : r.at.replace(" ", "T") + "Z");
    if (Number.isNaN(t) || t < from || isServiceSeries(r.number)) continue;
    (by.get(r.number) ?? by.set(r.number, []).get(r.number)!).push(r);
  }
  const out: ListRow[] = [];
  for (const [number, rs] of by) {
    const users = new Set(rs.map((r) => r.user_uid)).size;
    if (users < CROWD_MIN_USERS) continue;
    const counts = new Map<string, number>();
    rs.forEach((r) => counts.set(r.reason, (counts.get(r.reason) ?? 0) + 1));
    const reason = [...counts.entries()].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))[0][0];
    out.push({ number, score: score(users), reason, source: "crowd", count: users, at: now.toISOString() });
  }
  return out.sort((a, b) => a.number.localeCompare(b.number));
}
