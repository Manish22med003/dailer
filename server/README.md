# Git Dailer assistant server

One Cloudflare Worker on `dailer.giantrock.org` that also keeps serving the static site:

| Path | What |
|---|---|
| `/api/assistant/*` | The Android app (Firebase ID token): config, profile, settings, VIP/spam lists, FCM token, numbers, notes, ask-to-call |
| `/api/assistant/sarvam/webhook` | Sarvam post-call webhook (HMAC `Sarvam-Signature`) → stores the note, pushes it to the phone |
| `/api/assistant/sarvam/outbound` | Webhook for outbound calls (`?k=` secret) |
| `/api/assistant/sarvam/on-start` | Sarvam on-start hook (`X-GD-Hook` secret) → the user's name, status, VIP flag… for this call |
| `/api/admin/*` + `/admin` | Admin panel (admins in the `grants` table) |
| `/app` | Your assistant notes in the browser |
| everything else | `env.ASSETS` (the existing site) |

A daily cron deletes notes older than 30 days, pauses unpaid users and releases their number after 30 days.

## Deploy (PDF Office session, with the owner's OK)

1. Copy `server/src/*.ts` into `Z:\GIANTROCK\dailer-site\src\`.
2. Merge into `dailer-site/wrangler.jsonc` (keep the existing `assets` and `routes`, add `"binding": "ASSETS"` to assets):
```jsonc
"main": "src/index.ts",
"assets": { "directory": "public", "binding": "ASSETS", "html_handling": "drop-trailing-slash", "not_found_handling": "404-page",
            "run_worker_first": ["/api/*", "/app", "/app/*", "/admin", "/admin/*"] },  // without this, browsers get the 404 page for /app and /admin
"d1_databases": [{ "binding": "DB", "database_name": "dailer-assistant", "database_id": "<from step 3>" }],
"triggers": { "crons": ["30 21 * * *"] },
"vars": {
  "FIREBASE_PROJECT_ID": "pdf-office-giantrock",
  "FIREBASE_WEB_CONFIG": "<the project's public web config JSON: apiKey, authDomain, projectId, appId>",
  "INCLUDED_MINUTES": "100",
  "SARVAM_ORG_ID": "019fae95-2ed3-7421-8a47-170795e3cdcb",
  "SARVAM_WORKSPACE_ID": "01a24662-1f30-720b-8372-e2498c41008b",
  "SARVAM_CONNECTION_ID": "e3f631e9-e6-99681fa1-80d0",
  "AGENT_INBOUND_FEMALE": "Git-Dailer--e62cee15-8dc0",  "AGENT_VERSION_INBOUND_FEMALE": "8",
  "AGENT_INBOUND_MALE": "Git-Dailer--ae1baec1-f8b9",    "AGENT_VERSION_INBOUND_MALE": "5",
  "AGENT_OUTBOUND_FEMALE": "Git-Dailer--ddfbea85-906a", "AGENT_VERSION_OUTBOUND_FEMALE": "4",
  "AGENT_OUTBOUND_MALE": "Git-Dailer--bbb58d32-5ce2",   "AGENT_VERSION_OUTBOUND_MALE": "2",
  "SARVAM_WEBHOOK_ID": "<from step 5>"
}
```
   Agent versions as of 2026-12-05 21:02 (the PC session updates them if the agents change).
3. `wrangler d1 create dailer-assistant`, put the id in the config, then `wrangler d1 execute dailer-assistant --remote --file=server/schema.sql`.
4. Secrets: **the owner types them**, never in chat or git:
   - `wrangler secret put SARVAM_API_KEY`: Sarvam dashboard (Git Dailer workspace) → Settings → API Key.
   - `wrangler secret put HOOK_SECRET`: any long random string (e.g. from a password manager).
   - `wrangler secret put SARVAM_WEBHOOK_SECRET`: from step 5.
   - `wrangler secret put FCM_SERVICE_ACCOUNT`: Firebase console → Project settings → Service accounts → Generate new private key → paste the whole JSON. Delete the downloaded file afterwards; keep a copy only in `Z:\GIANTROCK\_private-keys-backup`.
5. Create the signed webhook config (once), with the owner's API key typed in the terminal:
   `POST https://apps.sarvam.ai/api/scheduling/v1/orgs/<org>/workspaces/<ws>/webhooks` with
   `{"name":"git-dailer-notes","url":"https://dailer.giantrock.org/api/assistant/sarvam/webhook"}` and header `X-API-Key`.
   The response has `webhook_id` (→ var) and `signing_secret` (→ secret, shown once).
6. `wrangler deploy`. Check: `/` still shows the site; `/app` and `/admin` show the sign-in; `GET /api/assistant/config` without a token → 401.
7. Then the PC session attaches the webhook and on-start hook to the agents and the deployments, and assigns the owner's number
   (`+917965862152`, existing deployment `Git-Dailer--3d5b5f7d-74b5`) to the owner in `/admin`.

## Not wired yet
- `POST /api/assistant/purchase` returns 503: Google Play purchase verification needs a Play Developer API service account. Sales stay
  closed (`sales_open = false`) until that's done; admins and grants work now.
