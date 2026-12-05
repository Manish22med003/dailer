// Firebase ID token verification for Cloudflare Workers (RS256 with Google's public keys).
// The app and the web page send "Authorization: Bearer <Firebase ID token>".

export interface FirebaseUser { uid: string; email: string | null; name: string | null }

const JWKS_URL = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
let jwksCache: { keys: Record<string, CryptoKey>; until: number } | null = null;

function b64urlToBytes(s: string): Uint8Array {
  s = s.replace(/-/g, "+").replace(/_/g, "/");
  while (s.length % 4) s += "=";
  const bin = atob(s);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function decodePart<T>(part: string): T {
  return JSON.parse(new TextDecoder().decode(b64urlToBytes(part))) as T;
}

async function keys(): Promise<Record<string, CryptoKey>> {
  if (jwksCache && jwksCache.until > Date.now()) return jwksCache.keys;
  const res = await fetch(JWKS_URL);
  if (!res.ok) throw new Error("jwks " + res.status);
  const maxAge = Number(/max-age=(\d+)/.exec(res.headers.get("cache-control") ?? "")?.[1] ?? "3600");
  const body = (await res.json()) as { keys: (JsonWebKey & { kid: string })[] };
  const out: Record<string, CryptoKey> = {};
  for (const k of body.keys) {
    out[k.kid] = await crypto.subtle.importKey("jwk", k, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["verify"]);
  }
  jwksCache = { keys: out, until: Date.now() + Math.min(maxAge, 6 * 3600) * 1000 };
  return out;
}

/** Returns the user, or null when the token is missing, expired, forged or for another project. */
export async function verifyFirebaseToken(token: string | null, projectId: string): Promise<FirebaseUser | null> {
  if (!token) return null;
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  try {
    const header = decodePart<{ alg: string; kid: string }>(parts[0]);
    const p = decodePart<{ aud: string; iss: string; sub: string; exp: number; iat: number; email?: string; name?: string }>(parts[1]);
    if (header.alg !== "RS256") return null;
    const now = Math.floor(Date.now() / 1000);
    if (p.aud !== projectId || p.iss !== `https://securetoken.google.com/${projectId}`) return null;
    if (!p.sub || p.exp < now || p.iat > now + 300) return null;
    const key = (await keys())[header.kid];
    if (!key) return null;
    const ok = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, b64urlToBytes(parts[2]),
      new TextEncoder().encode(parts[0] + "." + parts[1]));
    return ok ? { uid: p.sub, email: p.email?.toLowerCase() ?? null, name: p.name ?? null } : null;
  } catch {
    return null;
  }
}

export function bearer(req: Request): string | null {
  const h = req.headers.get("authorization") ?? "";
  return h.toLowerCase().startsWith("bearer ") ? h.slice(7).trim() : null;
}

/** Constant-time HMAC-SHA256 check of Sarvam's "Sarvam-Signature: sha256=<hex>" over "<timestamp>.<raw body>". */
export async function verifySarvamSignature(raw: ArrayBuffer, sigHeader: string | null, tsHeader: string | null, secret: string): Promise<boolean> {
  if (!sigHeader || !tsHeader || !secret) return false;
  const ts = Number(tsHeader);
  if (!Number.isFinite(ts) || Math.abs(Date.now() / 1000 - ts) > 300) return false;
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const prefix = new TextEncoder().encode(`${tsHeader}.`);
  const msg = new Uint8Array(prefix.length + raw.byteLength);
  msg.set(prefix, 0);
  msg.set(new Uint8Array(raw), prefix.length);
  const mac = new Uint8Array(await crypto.subtle.sign("HMAC", key, msg));
  const expected = "sha256=" + [...mac].map((b) => b.toString(16).padStart(2, "0")).join("");
  if (expected.length !== sigHeader.length) return false;
  let diff = 0;
  for (let i = 0; i < expected.length; i++) diff |= expected.charCodeAt(i) ^ sigHeader.charCodeAt(i);
  return diff === 0;
}

/** Constant-time compare for the on-start hook's shared secret header. */
export function safeEqual(a: string | null, b: string): boolean {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}
