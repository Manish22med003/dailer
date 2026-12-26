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
