-- Additive migration. Apply before deploying the outbox recovery API when ddl-auto=none.
BEGIN;
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS last_failure varchar(120);
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS recovery_count integer NOT NULL DEFAULT 0;
ALTER TABLE outbox_events ADD COLUMN IF NOT EXISTS last_recovered_at timestamp;
CREATE INDEX IF NOT EXISTS outbox_events_status_updated_idx ON outbox_events (status, updated_at);
ALTER TABLE consultation_submissions ADD COLUMN IF NOT EXISTS request_fingerprint varchar(64);
COMMIT;
