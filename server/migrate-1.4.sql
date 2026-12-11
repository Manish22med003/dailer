-- 1.4: calls the assistant makes at a set time (scheduled on the web page /app). Run once on the live D1 before deploying.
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
