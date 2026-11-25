-- G2 durable Customer email-change retry results. Apply once after V6.
BEGIN;
CREATE TABLE movie_app.email_change_operations (
    user_id uuid NOT NULL REFERENCES movie_app.users(id),
    operation_key uuid NOT NULL,
    operation text NOT NULL CHECK (operation IN ('REQUEST', 'CONFIRM', 'RESEND')),
    payload_hash text NOT NULL CHECK (btrim(payload_hash) <> ''),
    result jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (user_id, operation_key)
);
ALTER TABLE movie_app.email_change_operations ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON movie_app.email_change_operations FROM PUBLIC;
-- No browser grants/policies: only the configured trusted backend database role.
COMMIT;
