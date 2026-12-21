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
| `/faq`, `/how-to-block-spam-calls-on-android`, `/how-to-change-default-phone-app-android` | Public answer pages (`site.ts`, same layout as /about; FAQ has FAQPage JSON-LD) |
| `/sitemap.xml`, `/llms.txt`, `/`, `/about` | The static files, with links to the pages above added on the way out (`site.ts`) |
| `/api/spam/list?since=` | 1.3: public, warn-only shared spam list (delta since an ISO time; `items` + `removed`) |
| everything else | `env.ASSETS` (the existing site) |

### Answer pages (2026-12-21)
- `site.ts`: `/faq` and two "how to" pages, plus the new links added to the static sitemap.xml, llms.txt and the home and about
  footers (no change to the static files needed). Deploy: copy `site.ts` with the rest and add the six paths to `run_worker_first` (above).
- Test: `server/test/site.test.ts` (compile with tsc, run with node): 200s, direct-answer word counts, FAQPage JSON-LD = visible Q&A, sitemap/llms/footer links.

### 1.3 additions
- App API: `PUT/GET/DELETE calllog` (batch, dedupe by phone call id, kept 90 days), `PUT/GET contacts` (whole list),
  `GET appointments`, `PUT/DELETE spam/reports` (only from users who switched sharing on). Profile takes
  `business_mode`, `faq`, `booking_on`, `booking_info`; the on-start hook passes them plus `booked_slots` to Sarvam.
  Notes read `appointment_at` / `appointment_note` (or `booked_slot`) from the agent's output variables.
- `/app` page: Calls (with Missed filter, CSV export, delete everything), Contacts (search, call, WhatsApp, VCF/CSV export), Appointments.
- Daily cron also deletes web call history older than 90 days and rebuilds `spam_list` (3+ different reporters in 30 days;
  1600-series numbers are never listed).
- Run `server/migrate-1.3.sql` once on the live D1 before deploying. Test: `server/test/spam.test.ts` (compile with tsc, run with node).

A daily cron deletes notes older than 30 days, pauses unpaid users and releases their number after 30 days.

## Deploy (PDF Office session, with the owner's OK)

1. Copy `server/src/*.ts` into `Z:\GIANTROCK\dailer-site\src\`.
2. Merge into `dailer-site/wrangler.jsonc` (keep the existing `assets` and `routes`, add `"binding": "ASSETS"` to assets):
```jsonc
"main": "src/index.ts",
"assets": { "directory": "public", "binding": "ASSETS", "html_handling": "drop-trailing-slash", "not_found_handling": "404-page",
            "run_worker_first": ["/api/*", "/app", "/app/*", "/admin", "/admin/*",
                                  "/faq", "/how-to-*", "/sitemap.xml", "/llms.txt", "/", "/about"] },  // without this, browsers get the 404 page for /app and /admin, and the static sitemap, llms.txt and footers without the new links
"d1_databases": [{ "binding": "DB", "database_name": "dailer-assistant", "database_id": "<from step 3>" }],
"triggers": { "crons": ["* * * * *"] },  // ONE trigger (Workers Free: 5 crons per account): every minute places scheduled calls; the 21:30 UTC tick also runs the daily job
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

## Payments (Google Play), added 2026-12-05

1. Database, once: `wrangler d1 execute dailer-assistant --file=migrate-payments.sql --remote`, then `--file=schema.sql` again (adds `purchases`).
2. Play Console → Users and permissions → invite the service account's email (the `client_email` in the FCM key, or a separate
   Play key saved as secret `PLAY_SERVICE_ACCOUNT`). Account permissions: **View financial data** and **Manage orders and subscriptions**.
3. Deploy. `/admin` → Health shows whether the Play key is set. Open sales in `/admin` only after a test purchase works.

How it works: the app sends `{productId, purchaseToken}` to `POST /api/assistant/purchase`; we ask Google. 200 = verified (the app then
acknowledges or consumes it); 402 = not paid; 409 = token used by another account; 503 = Google not reachable (nothing acknowledged,
so Play refunds after 3 days). Packs add `bonus_minutes`; each new month resets used minutes and keeps unused pack minutes. The daily cron
re-checks every subscription (renewals, cancellations, refunds).
