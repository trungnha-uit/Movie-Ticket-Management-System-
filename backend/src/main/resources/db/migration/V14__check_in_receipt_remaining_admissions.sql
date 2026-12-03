SET search_path = movie_app, pg_temp;

-- Keep the allowance observed by each accepted operation immutable for replay.
-- Older audit rows have no captured figure and retain NULL.
ALTER TABLE ticket_validation_logs ADD COLUMN remaining_after integer
    CHECK (remaining_after IS NULL OR (remaining_after >= 0 AND result = 'ACCEPTED'));

CREATE FUNCTION capture_check_in_remaining() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF NEW.result = 'ACCEPTED' THEN
        SELECT remaining_admissions INTO STRICT NEW.remaining_after
        FROM ticket_admission_rights WHERE ticket_id = NEW.ticket_id;
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER capture_check_in_remaining BEFORE INSERT ON ticket_validation_logs
    FOR EACH ROW EXECUTE FUNCTION capture_check_in_remaining();

RESET search_path;
