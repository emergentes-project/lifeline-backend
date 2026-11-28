-- One installation can follow several guest consultations. Apply before deployment.
BEGIN;
ALTER TABLE notification_tokens ADD COLUMN IF NOT EXISTS scope varchar(80);
UPDATE notification_tokens SET scope = CASE WHEN user_id IS NOT NULL
    THEN 'citizen:' || user_id::text ELSE 'guest:' || consultation_id::text END WHERE scope IS NULL;
ALTER TABLE notification_tokens ALTER COLUMN scope SET NOT NULL;
DO $$
DECLARE constraint_row record;
BEGIN
    FOR constraint_row IN
        SELECT c.conname FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attname = 'token'
        WHERE c.conrelid = 'notification_tokens'::regclass AND c.contype = 'u'
          AND c.conkey = ARRAY[a.attnum]::smallint[]
    LOOP
        EXECUTE format('ALTER TABLE notification_tokens DROP CONSTRAINT %I', constraint_row.conname);
    END LOOP;
END $$;
CREATE UNIQUE INDEX IF NOT EXISTS notification_tokens_token_scope_uk ON notification_tokens(token, scope);
CREATE UNIQUE INDEX IF NOT EXISTS notification_tokens_citizen_token_uk ON notification_tokens(token) WHERE user_id IS NOT NULL;
COMMIT;
