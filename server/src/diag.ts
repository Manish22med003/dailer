// "Diagnostics to improve services": anonymous crash reports from the app (POST /api/diag).
// No account and no token: the body is {"app","android","device","lines":[...]}; the phone already removed
// phone numbers and names. Everything is cut to size here again; nothing else is stored.

export interface DiagRow { app: string; android: number; device: string; report: string }

export const DIAG_MAX_BYTES = 40_000;
export const DIAG_KEEP_DAYS = 90;
const DIGITS = /\+?\d[\d ()\-.]{3,}\d/g;

/** The row to store, or null when the body is not a report. */
export function parseDiag(body: unknown): DiagRow | null {
  if (!body || typeof body !== "object") return null;
  const b = body as Record<string, unknown>;
  if (typeof b.app !== "string" || !Array.isArray(b.lines) || b.lines.length === 0) return null;
  const lines = b.lines.filter((l): l is string => typeof l === "string").slice(-60).map((l) => l.slice(0, 400).replace(DIGITS, "#"));
  if (lines.length === 0) return null;
  return {
    app: b.app.slice(0, 20),
    android: typeof b.android === "number" && Number.isFinite(b.android) ? Math.trunc(b.android) : 0,
    device: typeof b.device === "string" ? b.device.slice(0, 60) : "",
    report: lines.join("\n"),
  };
}
