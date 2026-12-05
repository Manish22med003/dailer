# Git Dailer Call Assistant (Sarvam AI): plan

Status: **plan only, not approved to build.** It starts after 1.1.0 (versionCode 5) is live and stable on Play.
The owner has a Sarvam account (2026-12-05). The owner's rule applies: don't touch working features, and add no new bugs.

## What it does

A call that you **don't answer**, that comes in **while you're busy**, or that **can't reach you** is forwarded
by your mobile operator to a Sarvam AI voice agent. The agent says it's your assistant, takes a message in the
caller's language and asks when to call back. Seconds later, Git Dailer shows:
"**Asha Rao called:** wants the revised quote; call back after 5 pm."

## How it works

```
Caller → your SIM (busy / no answer / unreachable)
       → operator call forwarding (**67* / **61* / **62*)
       → your Sarvam number (rented, ₹59/30 days)
       → Sarvam Voice Agent (Hindi, English + 10 Indian languages)
       → call ends → Sarvam POSTs a webhook (HMAC-signed)
       → GIANT ROCK Worker (dailer.giantrock.org) verifies it and finds whose number it is
       → FCM push → Git Dailer shows "AI took a message"
```

What Sarvam sends after each call (from its docs): `user_phone_number` (caller), `agent_phone_number` (your
Sarvam number), `duration`, `start_datetime`/`end_datetime`, `interaction_transcript`
(`role`, `en_text`, `indic_text`), `output_agent_variables` (fields the agent collected, which we define:
`caller_name`, `reason`, `callback_time`, `urgent`). There's **no summary field**; the agent's variables are
the summary. The webhook is signed with `Sarvam-Signature` (HMAC-SHA256 of `timestamp.body`) and
`Sarvam-Timestamp` when a stored `webhook_id` is used.

## Phases

| Phase | What | Who | Code? |
|---|---|---|---|
| **P0 owner pilot** (1–2 days) | Rent 1 Sarvam number. Build the agent in Sarvam's dashboard: greeting "Hi, this is Priya's assistant. She can't take your call right now. I'm an AI and this call is recorded for the message. May I take a message?"; variables `caller_name`, `reason`, `callback_time`, `urgent`. Set forwarding on the owner's phone by hand: `**61*<number>*11*20#` (no answer after 20 s), `**67*<number>#` (busy), `**62*<number>#` (unreachable). Make test calls. Read results in the Sarvam dashboard. | Owner (KYC, wallet) + this PC session (agent script) | None |
| **P1 Worker** | `POST /sarvam/webhook` in the `dailer-site` Worker: verify the HMAC and a timestamp under 5 minutes, map `agent_phone_number` → the Git Dailer user, store the message (D1/KV, deleted after 30 days), and send FCM to that user's phone. | Cloud session; owner deploys | Server only |
| **P2 app** (new release) | Settings → **Call assistant**: on/off per SIM, which sets or clears forwarding with the operator codes (`##61#`, `##67#`, `##62#` to clear; **never `##002#`**, which wipes all of the user's forwarding). Register the FCM token. Missed calls get "AI took a message" with caller, reason, callback time and transcript. Separate module; no changes to the calling/in-call code. | Cloud session | App |
| **P3 for all users** (later, owner decides) | One Sarvam number per user (₹59/month each) and Pro add-on pricing. Needs the operator and KYC questions answered first. | Owner decision | — |

## Costs (Sarvam's own pricing page, 2026-12-05; ex-GST)

| Item | Price |
|---|---|
| Agent minutes | ₹3.50/min pay-as-you-go (₹3.25 Pro with a ₹9,999/month minimum), billed per 60 s, rounded up |
| Sarvam telephony | ₹0.20 per 30 s pulse |
| Number rental | ₹59 per number per 30 days |
| **About** | **₹3.90 per answered minute + GST (≈ ₹4.60)**. 100 forwarded calls of ~1 min ≈ ₹460 + ₹59 number per month |
| Operator | Forwarded calls may be charged by Airtel/Jio on your plan. **Check with your operator** (not verified) |

## Must check during P0 (unknown from the docs)

1. **Caller ID through forwarding:** does `user_phone_number` show the original caller, or your own number?
   Sarvam doesn't document a "forwarded-from" header. If it shows your number, messages can't name the caller.
   That's the deciding test.
2. Operator charges for forwarding on your plan, and whether Jio/Airtel VoLTE accept the `**61*…*11*20#` code.
3. The language per call (Sarvam doesn't say how to choose it per caller; start with Hindi+English).
4. How long Sarvam keeps transcripts or recordings (not documented; ask Sarvam support).

## Privacy and Play (before P2 ships)

- Callers' voices go to Sarvam (hosted in India, per Sarvam). The agent must say up front that it's an AI and
  that the call is recorded for the message.
- The privacy page gets a "Call assistant" section. Data safety: audio and messages from callers are
  **shared with a service provider (Sarvam)** for app functionality. The feature is optional, off by default.
- FCM is used only for this feature (the same exception the owner approved for 1.1 web calling).
- The webhook secret and the FCM server key live only in Worker secrets, never in the app or git.

## Status (2026-12-05)

- A test agent was built in the **GCC ERA** Sarvam workspace by mistake: the MCP login is the business workspace.
  Agent `Git-Dailer--93338b77-5e96`, deployment `Git-Dailer--6ad20110-7450` on +918064272006, now **PAUSED**.
- **Owner rule:** personal (Git Dailer) must be **completely separate** from GCC ERA: a separate Sarvam
  account/workspace, wallet, KYC and number. Never touch GCC ERA agents, deployments or numbers.
- Next: the owner creates a personal Sarvam workspace, rents a personal number and connects MCP with the personal
  login. Then the agent is rebuilt there (same greeting, prompt and variables), and the paused GCC ERA copy is
  deleted with the owner's OK. Forwarding codes are set only after that.
## Customer business decisions (owner, 2026-12-05)

- **Customers** go in the existing **GCC ERA Sarvam workspace**, as new Git Dailer resources only; GCC ERA's own
  agents, deployments and numbers are never touched. The owner's **personal** assistant stays separate (a personal workspace).
- **One number per customer** and **one shared agent**; the server passes owner_name per call ("This is Rahul's assistant").
- **Price:** one plan, **AI Assistant ₹999/month** = number + 100 minutes/month + Pro included (no ₹299/year Pro while active).
  Extra minutes are prepaid packs at **₹10/min** (30/60/120 minutes). Google Play Billing in the app.
- **Non-payment:** service **paused immediately**, resumed as soon as payment succeeds; the number is kept 30 days, then released.
- Our cost per active customer ≈ ₹59 number + 100 min × ≈₹4.60 = **≈₹519/month**, against ₹999 minus Play's 15% and GST.
## Per-user number, name and voice (owner rule, 2026-12-05)

- Each user keeps **one number for life** (while subscribed). Changing name, gender or status never changes it.
- **Name, business, note, status, back-on, may-share** go in at the start of each call: the on-start hook reads the user's latest
  profile (from `PUT /api/assistant/profile`) and fills the agent variables. A change applies from the next call.
- **Gender → voice:** male user → inbound male agent `Git-Dailer--ae1baec1-f8b9` (Kabir); female user → inbound female agent
  `Git-Dailer--e62cee15-8dc0` (Kavya). Outbound: male `Git-Dailer--bbb58d32-5ce2`, female `Git-Dailer--ddfbea85-906a`.
  Sarvam binds one agent per number through an inbound deployment, and a deployment's agent can't be changed. So when the profile's
  `voice` changes, the server **deletes that number's deployment and creates a new one on the same number with the other
  agent**, then verifies it's active. The number stays an active endpoint in the workspace throughout; only a few seconds without an answer.
- **One deployment per user number** (named `gd-<userId>`) so switching one user never touches another.
- **Number pool:** spare numbers sit unassigned in the Git Dailer workspace (first spare: +917965862158). On subscribe, the server
  picks one, creates the deployment with the user's gender agent, and stores number↔user. Alert the owner when there are fewer than 2 spares.
  Sarvam has no documented API to buy numbers; the owner buys them in the dashboard.
## Server endpoints the app now calls (1.1.x guided setup) and admin grants (owner, 2026-12-05)

- `GET /api/assistant/numbers` → `{"numbers":["+917965862158", …]}`: free numbers from the pool that this user may pick (3–5 shown).
  404/503/empty → the app falls back to a typed number field.
- `POST /api/assistant/number` `{"number":"+91…"}` → 200 = reserved for this user (atomic; 409 if just taken). The server then
  creates that number's deployment with the user's gender agent.
- **Admin / complimentary access:** the Firebase account **pdfofficebygiantrock@gmail.com** is an **admin** with **Pro + AI Assistant active until
  2030-12-31**, no payment (a `grants` table: email, pro_until, assistant_until, note). `GET /api/assistant/config` returns `status:"active"`,
  `sales_open` irrelevant, and unlimited or high `minutes_left` for grants. Grants are set only from the server side, never from the app.