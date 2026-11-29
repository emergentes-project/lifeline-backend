CREATE TABLE IF NOT EXISTS notification_deliveries (
    id uuid PRIMARY KEY, case_id uuid NOT NULL, status varchar(20) NOT NULL,
    attempts integer NOT NULL, next_attempt_at timestamp(6) NOT NULL,
    sent_at timestamp(6), created_at timestamp(6) NOT NULL,
    CONSTRAINT notification_deliveries_case_status_uk UNIQUE (case_id, status)
);
CREATE INDEX IF NOT EXISTS notification_deliveries_due_idx
    ON notification_deliveries (next_attempt_at) WHERE sent_at IS NULL;
CREATE TABLE IF NOT EXISTS notification_tokens (
    id uuid PRIMARY KEY, token varchar(255) NOT NULL UNIQUE, user_id uuid,
    consultation_id uuid, updated_at timestamp(6) NOT NULL,
    CONSTRAINT notification_tokens_owner_ck
        CHECK (user_id IS NOT NULL OR consultation_id IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS notification_tokens_user_id_idx ON notification_tokens(user_id);
CREATE INDEX IF NOT EXISTS notification_tokens_consultation_id_idx ON notification_tokens(consultation_id);
ALTER TABLE notification_deliveries ENABLE ROW LEVEL SECURITY;
ALTER TABLE notification_tokens ENABLE ROW LEVEL SECURITY;
