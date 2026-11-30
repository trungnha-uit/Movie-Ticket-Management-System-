-- Subsequent migration only. Never replay V1-V11 on an installed database.
BEGIN;
SET LOCAL search_path=movie_app,pg_temp;
ALTER TABLE payment_attempts ADD COLUMN dispatch_started_at timestamptz,
    ADD COLUMN checkout jsonb;
CREATE FUNCTION guard_attempt_dispatch() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF TG_OP='UPDATE' AND (
        (OLD.provider_order_reference IS NOT NULL AND NEW.provider_order_reference IS DISTINCT FROM OLD.provider_order_reference) OR
        (OLD.provider_reference IS NOT NULL AND NEW.provider_reference IS DISTINCT FROM OLD.provider_reference) OR
        (OLD.checkout IS NOT NULL AND NEW.checkout IS DISTINCT FROM OLD.checkout) OR
        (OLD.dispatch_started_at IS NOT NULL AND NEW.dispatch_started_at IS DISTINCT FROM OLD.dispatch_started_at)) THEN
        RAISE EXCEPTION 'Attempt references and durable dispatch identity are immutable';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_attempt_dispatch BEFORE UPDATE ON payment_attempts
FOR EACH ROW EXECUTE FUNCTION guard_attempt_dispatch();
REVOKE ALL ON FUNCTION guard_attempt_dispatch() FROM PUBLIC;
COMMIT;
