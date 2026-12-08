-- 1.3 (run once on the live D1: wrangler d1 execute dailer-assistant --remote --file server/migrate-1.3.sql)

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
