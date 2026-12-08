// Sarvam Voice Agents REST calls the server needs. Auth: X-API-Key (Worker secret SARVAM_API_KEY).
// Paths from docs.sarvam.ai/voice-agents/api (2026-12-05).

export interface SarvamEnv {
  SARVAM_API_KEY?: string;
  SARVAM_ORG_ID: string;
  SARVAM_WORKSPACE_ID: string;
  SARVAM_CONNECTION_ID: string;
  AGENT_INBOUND_FEMALE: string;
  AGENT_INBOUND_MALE: string;
  AGENT_OUTBOUND_FEMALE: string;
  AGENT_OUTBOUND_MALE: string;
  AGENT_VERSION_INBOUND_FEMALE: string;
  AGENT_VERSION_INBOUND_MALE: string;
  AGENT_VERSION_OUTBOUND_FEMALE: string;
  AGENT_VERSION_OUTBOUND_MALE: string;
  SARVAM_WEBHOOK_ID?: string; // stored webhook config (signed deliveries)
}

const base = (svc: string) => `https://apps.sarvam.ai/api/${svc}/v1`;
const ws = (e: SarvamEnv) => `orgs/${e.SARVAM_ORG_ID}/workspaces/${e.SARVAM_WORKSPACE_ID}`;

async function call(e: SarvamEnv, svc: string, method: string, path: string, body?: unknown): Promise<{ ok: boolean; status: number; json: any; text: string }> {
  if (!e.SARVAM_API_KEY) return { ok: false, status: 0, json: null, text: "no SARVAM_API_KEY" };
  // A pasted secret can carry a trailing newline or spaces; send it trimmed.
  const key = e.SARVAM_API_KEY.trim();
  const res = await fetch(`${base(svc)}/${ws(e)}/${path}`, {
    method,
    headers: { "X-API-Key": key, "content-type": "application/json", "accept": "application/json", "user-agent": "GitDailer-Server/1.0" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text().catch(() => "");
  let json: any = null;
  try { json = text ? JSON.parse(text) : null; } catch { /* not JSON */ }
  if (!res.ok) {
    // Diagnostics only: never the key itself, only whether trimming changed it, and which layer answered.
    console.log("sarvam http", method, svc, res.status, "keyTrimmed:", key.length !== e.SARVAM_API_KEY.length, "keyLen:", key.length,
      "server:", res.headers.get("server"), "ctype:", res.headers.get("content-type"), "cf-ray:", res.headers.get("cf-ray"),
      "x-request-id:", res.headers.get("x-request-id"));
  }
  return { ok: res.ok, status: res.status, json, text };
}

export function inboundAgent(e: SarvamEnv, voice: string): { appId: string; version: number } {
  return voice === "male"
    ? { appId: e.AGENT_INBOUND_MALE, version: Number(e.AGENT_VERSION_INBOUND_MALE) }
    : { appId: e.AGENT_INBOUND_FEMALE, version: Number(e.AGENT_VERSION_INBOUND_FEMALE) };
}

export function outboundAgent(e: SarvamEnv, voice: string): { appId: string; version: number } {
  return voice === "male"
    ? { appId: e.AGENT_OUTBOUND_MALE, version: Number(e.AGENT_VERSION_OUTBOUND_MALE) }
    : { appId: e.AGENT_OUTBOUND_FEMALE, version: Number(e.AGENT_VERSION_OUTBOUND_FEMALE) };
}

/** Creates the inbound deployment that answers [number] with the user's gender agent. Returns its id. */
export async function createDeployment(e: SarvamEnv, number: string, voice: string, uid: string): Promise<string | null> {
  const a = inboundAgent(e, voice);
  const r = await call(e, "app-authoring", "POST", "deployments", {
    name: `gd-${uid}`.slice(0, 50).replace(/[^\w\- ]/g, "-"),
    description: "Git Dailer assistant for one user",
    app_id: a.appId,
    app_version: a.version,
    connection_configs: [{ connection_id: e.SARVAM_CONNECTION_ID, phone_numbers: [number] }],
    ...(e.SARVAM_WEBHOOK_ID ? { webhook_config: { webhook_id: e.SARVAM_WEBHOOK_ID } } : {}),
  });
  return r.ok ? (r.json?.deployment_id ?? null) : null;
}

export async function deleteDeployment(e: SarvamEnv, deploymentId: string): Promise<boolean> {
  return (await call(e, "app-authoring", "DELETE", `deployments/${deploymentId}`)).ok;
}

export async function setDeploymentStatus(e: SarvamEnv, deploymentId: string, action: "pause" | "resume"): Promise<boolean> {
  return (await call(e, "app-authoring", "PUT", `deployments/${deploymentId}/status`, { action })).ok;
}

/**
 * Gender changed: Sarvam can't change a deployment's agent, so delete the number's deployment and create a new one
 * on the SAME number with the other agent. Returns the new deployment id (null = failed; the old one is gone only on success).
 */
export async function switchVoice(e: SarvamEnv, number: string, oldDeploymentId: string | null, voice: string, uid: string): Promise<string | null> {
  if (oldDeploymentId && !(await deleteDeployment(e, oldDeploymentId))) return null;
  return createDeployment(e, number, voice, uid);
}

/** "Ask my assistant to call": one call, from the user's own assistant number, to the one number they picked. */
export async function placeOutbound(e: SarvamEnv, fromNumber: string, to: string, voice: string, vars: Record<string, string>, webhookUrl: string): Promise<string | null> {
  const a = outboundAgent(e, voice);
  // Send only variables the outbound agents define; "language" is not one (it goes in app_overrides below).
  const agentVars: Record<string, string> = { ...vars };
  delete agentVars.language;
  const r = await call(e, "outbounds", "POST", "outbounds", {
    app_config: {
      app_id: a.appId,
      app_version: a.version,
      connection_config: { connection_id: e.SARVAM_CONNECTION_ID, agent_phone_number: fromNumber },
      agent_variables: agentVars,
      app_overrides: { initial_language_name: vars.language === "en" ? "English" : "Hindi" },
    },
    user_config: { user_phone_number: to },
    webhook_config: { url: webhookUrl, metadata: { kind: "outbound" } },
  });
  // Log-only: Sarvam's refusal reason (phone numbers masked), so a failed call can be diagnosed with `wrangler tail`.
  if (!r.ok) console.log("sarvam outbound refused", r.status, `${base("outbounds")}/orgs/…/outbounds`, "vars:", Object.keys(agentVars).join(","),
    "body:", (r.text || "(empty)").slice(0, 500).replace(/\+?\d{10,}/g, "<num>"));
  return r.ok ? (r.json?.attempt_id ?? "started") : null;
}
