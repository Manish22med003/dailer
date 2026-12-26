-- Git Dailer assistant server (Cloudflare D1). Run once: wrangler d1 execute dailer-assistant --file=schema.sql --remote

CREATE TABLE IF NOT EXISTS users (
  uid            TEXT PRIMARY KEY,          -- Firebase user id
  email          TEXT,
  number         TEXT UNIQUE,               -- the user's assistant number (E.164), null until chosen
  deployment_id  TEXT,                      -- Sarvam inbound deployment answering that number
  voice          TEXT NOT NULL DEFAULT 'female',
  profile_json   TEXT NOT NULL DEFAULT '{}',-- owner_name, business_name, owner_note, availability, back_on, shareable_info, callback_hours, ask_fields, my_number
  settings_json  TEXT NOT NULL DEFAULT '{}',-- routing switches, transfer_urgent, transfer_vip
  vip_json       TEXT NOT NULL DEFAULT '[]',-- E.164 numbers always put through
  spam_json      TEXT NOT NULL DEFAULT '[]',-- E.164 numbers the user marked spam
  fcm_token      TEXT,
  minutes_used   INTEGER NOT NULL DEFAULT 0,
  status         TEXT NOT NULL DEFAULT 'none', -- none | trial | active | paused_unpaid | paused_no_minutes | released
  paid_until     TEXT,                      -- ISO date
  created_at     TEXT NOT NULL DEFAULT (datetime('now')),
  updated_at     TEXT NOT NULL DEFAULT (datetime('now'))
);

-- Spare numbers bought in the Sarvam "Git Dailer" workspace. user_uid null = free.
CREATE TABLE IF NOT EXISTS numbers (
  number     TEXT PRIMARY KEY,
  user_uid   TEXT,
  added_at   TEXT NOT NULL DEFAULT (datetime('now')),
  released_at TEXT
);

-- Notes the assistant took (inbound and outbound). Deleted after 30 days by the cron trigger.
CREATE TABLE IF NOT EXISTS notes (
  id          TEXT PRIMARY KEY,             -- Sarvam interaction_id
  user_uid    TEXT NOT NULL,
  direction   TEXT NOT NULL,                -- inbound | outbound
  caller      TEXT NOT NULL,
  agent_number TEXT,
  started_at  TEXT,
  duration_s  REAL NOT NULL DEFAULT 0,
  vars_json   TEXT NOT NULL DEFAULT '{}',   -- output agent variables
  transcript_json TEXT NOT NULL DEFAULT '[]',
  created_at  TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX IF NOT EXISTS notes_user ON notes(user_uid, created_at DESC);

-- Complimentary access set by an admin (never from the app).
CREATE TABLE IF NOT EXISTS grants (
  email            TEXT PRIMARY KEY,
  is_admin         INTEGER NOT NULL DEFAULT 0,
  pro_until        TEXT,
  assistant_until  TEXT,
  note             TEXT
);

-- Admin v2: who did what, when (never call content).
CREATE TABLE IF NOT EXISTS audit (
  id       INTEGER PRIMARY KEY AUTOINCREMENT,
  at       TEXT NOT NULL DEFAULT (datetime('now')),
  admin    TEXT NOT NULL,
  action   TEXT NOT NULL,
  target   TEXT,
  detail   TEXT
);
CREATE INDEX IF NOT EXISTS audit_at ON audit(at DESC);

-- Server switches the admin can change (e.g. sales_open = 'true').
CREATE TABLE IF NOT EXISTS config (
  key   TEXT PRIMARY KEY,
  value TEXT NOT NULL
);
INSERT OR IGNORE INTO config (key, value) VALUES ('sales_open', 'false');

-- Owner decision 2026-12-05: admin with Pro + AI Assistant until 2030.
INSERT OR IGNORE INTO grants (email, is_admin, pro_until, assistant_until, note)
VALUES ('pdfofficebygiantrock@gmail.com', 1, '2030-12-31', '2030-12-31', 'Owner admin, complimentary');

-- First spare number (bought 2026-12-05).
INSERT OR IGNORE INTO numbers (number) VALUES ('+917965862158');

-- Google Play purchases (one row per purchase token; a token can never be used by a second user).
CREATE TABLE IF NOT EXISTS purchases (
  token       TEXT PRIMARY KEY,
  user_uid    TEXT NOT NULL,
  product_id  TEXT NOT NULL,              -- ai_assistant_monthly | minutes_30 | minutes_60 | minutes_120
  state       TEXT,                       -- Play subscriptionState, or 'credited' for a minute pack
  paid_until  TEXT,                       -- subscriptions: expiry date from Play
  order_id    TEXT,
  created_at  TEXT NOT NULL DEFAULT (datetime('now')),
  checked_at  TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX IF NOT EXISTS purchases_user ON purchases(user_uid);
-- Web call history (opt-in on the phone; kept 90 days, deletable from /app).
CREATE TABLE IF NOT EXISTS calllog (
  user_uid    TEXT NOT NULL,
  id          TEXT NOT NULL,              -- the phone's call id (dedupe)
  number      TEXT NOT NULL,
  name        TEXT,
  at          INTEGER NOT NULL,           -- epoch ms
  duration_s  INTEGER NOT NULL DEFAULT 0,
  type        TEXT NOT NULL,              -- incoming | outgoing | missed | rejected | blocked | voicemail | other
  PRIMARY KEY (user_uid, id)
);
CREATE INDEX IF NOT EXISTS calllog_user_at ON calllog(user_uid, at DESC);

-- Web contacts (opt-in; replaced as a whole on each sync).
CREATE TABLE IF NOT EXISTS web_contacts (
  user_uid      TEXT NOT NULL,
  id            TEXT NOT NULL,
  name          TEXT NOT NULL DEFAULT '',
  numbers_json  TEXT NOT NULL DEFAULT '[]',
  PRIMARY KEY (user_uid, id)
);

-- Shared spam list: reports from users who turned "Share my spam reports" on (off by default).
CREATE TABLE IF NOT EXISTS spam_reports (
  user_uid  TEXT NOT NULL,
  number    TEXT NOT NULL,                -- E.164
  reason    TEXT NOT NULL,
  at        TEXT NOT NULL DEFAULT (datetime('now')),
  PRIMARY KEY (user_uid, number)
);
CREATE INDEX IF NOT EXISTS spam_reports_at ON spam_reports(at);

-- The list phones download (GET /api/spam/list?since=), rebuilt by the daily cron. Warn-only.
CREATE TABLE IF NOT EXISTS spam_list (
  number      TEXT PRIMARY KEY,
  score       REAL NOT NULL,              -- 0..1
  reason      TEXT NOT NULL,
  source      TEXT NOT NULL,              -- crowd
  count       INTEGER NOT NULL,           -- distinct reporters in 30 days
  updated_at  TEXT NOT NULL,              -- ISO; the delta cursor
  removed     INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS spam_list_updated ON spam_list(updated_at);

CREATE TABLE IF NOT EXISTS scheduled_calls (
  id TEXT PRIMARY KEY,
  user_uid TEXT NOT NULL,
  to_number TEXT NOT NULL,
  contact_name TEXT,           -- the name the assistant says for the person
  purpose TEXT NOT NULL DEFAULT 'deliver_message',
  message TEXT NOT NULL,
  reply_needed INTEGER NOT NULL DEFAULT 0,
  language TEXT NOT NULL DEFAULT 'hi',
  due_at INTEGER NOT NULL,     -- ms since epoch
  status TEXT NOT NULL,        -- scheduled | placed | done | no_answer | failed | cancelled
  failure TEXT,
  attempts INTEGER NOT NULL DEFAULT 0,
  placed_at INTEGER,
  note_id TEXT,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS scheduled_due ON scheduled_calls (status, due_at);
CREATE INDEX IF NOT EXISTS scheduled_user ON scheduled_calls (user_uid, due_at);

-- 1.7 "Diagnostics to improve services": anonymous crash reports (POST /api/diag). No user id. Kept 90 days.
CREATE TABLE IF NOT EXISTS diagnostics (
  id      INTEGER PRIMARY KEY AUTOINCREMENT,
  at      TEXT NOT NULL DEFAULT (datetime('now')),
  app     TEXT NOT NULL,
  android INTEGER NOT NULL,
  device  TEXT NOT NULL,
  report  TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS diagnostics_at ON diagnostics(at);
