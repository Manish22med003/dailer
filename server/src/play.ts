// Google Play purchase checks (Play Developer API). The app never decides what was paid: it sends the purchase token,
// we ask Google, and only a 200 from us lets the app acknowledge (subscription) or consume (minute pack).
// Unacknowledged purchases are refunded by Google after 3 days, so a failed check never costs the customer money.

import { googleAccessToken, type ServiceAccount } from "./fcm";

export const PACKAGE = "com.gitdailer.phone";
export const SUBSCRIPTION = "ai_assistant_monthly";
export const PACKS: Record<string, number> = { minutes_30: 30, minutes_60: 60, minutes_120: 120 };
const SCOPE = "https://www.googleapis.com/auth/androidpublisher";
const BASE = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PACKAGE}/purchases`;

export interface SubscriptionCheck { valid: boolean; paidUntil: string | null; state: string }
export interface PackCheck { valid: boolean; orderId: string | null }

async function get(saJson: string | undefined, url: string): Promise<any | null> {
  if (!saJson) return null;
  let sa: ServiceAccount;
  try { sa = JSON.parse(saJson); } catch { return null; }
  const r = await fetch(url, { headers: { authorization: `Bearer ${await googleAccessToken(sa, SCOPE)}` } });
  if (!r.ok) {
    console.error("play", r.status, (await r.text()).slice(0, 300));
    return null;
  }
  return r.json();
}

/**
 * Subscription state from Play. Active, grace period and cancelled-but-not-yet-expired all count as paid until the
 * expiry time; on hold, paused and expired do not.
 */
export async function checkSubscription(saJson: string | undefined, token: string): Promise<SubscriptionCheck | null> {
  const s = await get(saJson, `${BASE}/subscriptionsv2/tokens/${encodeURIComponent(token)}`);
  if (!s) return null;
  const line = (s.lineItems ?? []).find((l: any) => l.productId === SUBSCRIPTION);
  if (!line) return { valid: false, paidUntil: null, state: "wrong_product" };
  const state = String(s.subscriptionState ?? "");
  const expiry = line.expiryTime ? String(line.expiryTime) : null;
  const paying = ["SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD", "SUBSCRIPTION_STATE_CANCELED"].includes(state);
  const notExpired = !!expiry && Date.parse(expiry) > Date.now();
  return { valid: paying && notExpired, paidUntil: expiry ? expiry.slice(0, 10) : null, state };
}

/** One-time minute pack: valid only when Play says purchased (0) and not yet consumed (0). */
export async function checkPack(saJson: string | undefined, productId: string, token: string): Promise<PackCheck | null> {
  if (!(productId in PACKS)) return { valid: false, orderId: null };
  const p = await get(saJson, `${BASE}/products/${encodeURIComponent(productId)}/tokens/${encodeURIComponent(token)}`);
  if (!p) return null;
  return { valid: p.purchaseState === 0 && p.consumptionState === 0, orderId: p.orderId ?? null };
}

/**
 * Minutes when a new subscription month starts: included minutes reset, unused pack minutes carry over
 * (included minutes are used first). Pure, so it is easy to check.
 */
export function newPeriod(minutesUsed: number, bonus: number, included: number): { minutesUsed: number; bonus: number } {
  return { minutesUsed: 0, bonus: Math.max(0, bonus - Math.max(0, minutesUsed - included)) };
}
