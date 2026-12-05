-- Run ONCE on the live database (payments, 2026-12-05):
--   wrangler d1 execute dailer-assistant --file=migrate-payments.sql --remote
-- Then run schema.sql again (it only adds what is missing): it creates the purchases table.
ALTER TABLE users ADD COLUMN bonus_minutes INTEGER NOT NULL DEFAULT 0;
