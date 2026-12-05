// Firebase Cloud Messaging HTTP v1 from a Worker, using a service-account key stored as a Worker secret.
// Used ONLY for assistant notes (owner decision 2026-12-05).

export interface ServiceAccount { client_email: string; private_key: string; project_id: string }
const tokenCache = new Map<string, { token: string; until: number }>();

function b64url(bytes: Uint8Array | string): string {
  const s = typeof bytes === "string" ? btoa(unescape(encodeURIComponent(bytes))) : btoa(String.fromCharCode(...bytes));
  return s.replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function pemToPkcs8(pem: string): ArrayBuffer {
  const b64 = pem.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out.buffer;
}

/** OAuth access token for a Google API scope, from a service-account key. Cached per scope. */
export async function googleAccessToken(sa: ServiceAccount, scope = "https://www.googleapis.com/auth/firebase.messaging"): Promise<string> {
  const hit = tokenCache.get(scope);
  if (hit && hit.until > Date.now()) return hit.token;
  const now = Math.floor(Date.now() / 1000);
  const header = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = b64url(JSON.stringify({
    iss: sa.client_email, scope,
    aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600,
  }));
  const key = await crypto.subtle.importKey("pkcs8", pemToPkcs8(sa.private_key), { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(`${header}.${claim}`)));
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: `grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=${header}.${claim}.${b64url(sig)}`,
  });
  if (!res.ok) throw new Error("oauth " + res.status);
  const body = (await res.json()) as { access_token: string; expires_in: number };
  tokenCache.set(scope, { token: body.access_token, until: Date.now() + (body.expires_in - 120) * 1000 });
  return body.access_token;
}

/**
 * Sends a data message (the app builds the notification itself, so the text follows the phone's language).
 * Returns false when there is no key, no token, or FCM refused. Never throws.
 */
export async function pushNote(serviceAccountJson: string | undefined, fcmToken: string | null, data: Record<string, string>): Promise<boolean> {
  if (!serviceAccountJson || !fcmToken) return false;
  try {
    const sa = JSON.parse(serviceAccountJson) as ServiceAccount;
    const res = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
      method: "POST",
      headers: { authorization: `Bearer ${await googleAccessToken(sa)}`, "content-type": "application/json" },
      body: JSON.stringify({ message: { token: fcmToken, data, android: { priority: "high" } } }),
    });
    return res.ok;
  } catch {
    return false;
  }
}
