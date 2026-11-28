-- G4 QD27: serialize every mutation path with Booking/Payment writes.
-- Preserve V1-V9 and all original application rows, timestamps and prices.
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='120s';
SET LOCAL search_path=movie_app,pg_temp;
LOCK TABLE showtimes,bookings,payment_attempts IN SHARE ROW EXCLUSIVE MODE;

CREATE FUNCTION showtime_lock_key(p_id uuid) RETURNS bigint LANGUAGE sql IMMUTABLE STRICT
SET search_path=pg_catalog AS $$ SELECT hashtextextended('movie_app.showtime:'||p_id::text,0) $$;

CREATE TABLE showtime_revisions (
    showtime_id uuid NOT NULL REFERENCES showtimes(id) ON DELETE CASCADE,
    version bigint NOT NULL CHECK(version>0),
    definition jsonb NOT NULL CHECK(jsonb_typeof(definition)='object'),
    provenance text NOT NULL CHECK(provenance IN ('G4_BASELINE','CAPTURED')),
    recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY(showtime_id,version)
);
INSERT INTO showtime_revisions(showtime_id,version,definition,provenance)
SELECT id,version,to_jsonb(s),'G4_BASELINE' FROM showtimes s;
ALTER TABLE showtime_revisions ENABLE ROW LEVEL SECURITY;

CREATE TABLE booking_screening_revisions (
    booking_id uuid PRIMARY KEY,
    showtime_id uuid NOT NULL,
    version bigint NOT NULL,
    provenance text NOT NULL CHECK(provenance IN ('G4_BASELINE','CAPTURED')),
    recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    FOREIGN KEY(booking_id,showtime_id) REFERENCES bookings(id,showtime_id),
    FOREIGN KEY(showtime_id,version) REFERENCES showtime_revisions(showtime_id,version)
);
INSERT INTO booking_screening_revisions(booking_id,showtime_id,version,provenance)
SELECT b.id,b.showtime_id,s.version,'G4_BASELINE' FROM bookings b JOIN showtimes s ON s.id=b.showtime_id;
ALTER TABLE booking_screening_revisions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON showtime_revisions,booking_screening_revisions FROM PUBLIC;

CREATE FUNCTION record_showtime_revision() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF TG_OP='INSERT' OR NEW.version<>OLD.version THEN
        INSERT INTO showtime_revisions(showtime_id,version,definition,provenance)
        VALUES(NEW.id,NEW.version,to_jsonb(NEW),'CAPTURED');
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER record_showtime_revision AFTER INSERT OR UPDATE ON showtimes
FOR EACH ROW EXECUTE FUNCTION record_showtime_revision();

CREATE FUNCTION protect_showtime_revision() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    -- An unused screening can still be physically removed by trusted SQL.
    -- A Booking FK prevents removal of any referenced purchase history.
    IF TG_OP='DELETE' AND NOT EXISTS(SELECT 1 FROM showtimes WHERE id=OLD.showtime_id) THEN RETURN OLD; END IF;
    RAISE EXCEPTION 'Screening revisions are immutable purchase evidence';
END $$;
CREATE TRIGGER protect_showtime_revision BEFORE UPDATE OR DELETE ON showtime_revisions
FOR EACH ROW EXECUTE FUNCTION protect_showtime_revision();
CREATE TRIGGER protect_booking_screening_revision BEFORE UPDATE OR DELETE ON booking_screening_revisions
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION guard_showtime_purchase_mutation() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF TG_OP='UPDATE' AND NEW IS NOT DISTINCT FROM OLD THEN RETURN NEW; END IF;
    IF current_setting('transaction_isolation')<>'read committed' THEN
        RAISE EXCEPTION 'Schedule mutation requires a READ COMMITTED transaction' USING ERRCODE='40001';
    END IF;
    -- API acquires this gate before row locks. A direct SQL writer which already
    -- owns the row must fail/retry rather than wait on a purchase needing that row.
    IF NOT pg_try_advisory_xact_lock(showtime_lock_key(OLD.id)) THEN
        RAISE EXCEPTION 'Showtime is busy with a purchase; retry the transaction' USING ERRCODE='40001';
    END IF;
    IF EXISTS(SELECT 1 FROM bookings b WHERE b.showtime_id=OLD.id AND
        (b.status='CONFIRMED' OR (b.status='HELD' AND b.hold_expires_at>clock_timestamp()))) OR
       EXISTS(SELECT 1 FROM showtime_seats WHERE showtime_id=OLD.id AND state='HELD' AND hold_expires_at>clock_timestamp()) OR
       EXISTS(SELECT 1 FROM payment_attempts p JOIN bookings b ON b.id=p.booking_id
         WHERE b.showtime_id=OLD.id AND p.status IN ('CREATED','PENDING','UNKNOWN')) THEN
        RAISE EXCEPTION 'Showtime has confirmed/held/unresolved purchases';
    END IF;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    IF NEW.status<>'REMOVED' AND EXISTS(SELECT 1 FROM movies WHERE id=NEW.movie_id AND status='ARCHIVED') AND
       (NEW.movie_id,NEW.hall_id,NEW.starts_at,NEW.status) IS DISTINCT FROM (OLD.movie_id,OLD.hall_id,OLD.starts_at,OLD.status) THEN
        RAISE EXCEPTION 'Archived Movie cannot receive or reactivate a Showtime';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER a_guard_showtime_purchase_mutation BEFORE UPDATE OR DELETE ON showtimes
FOR EACH ROW EXECUTE FUNCTION guard_showtime_purchase_mutation();

CREATE FUNCTION guard_booking_screening_gate() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
DECLARE current_screening showtimes%ROWTYPE; agreed bigint;
BEGIN
    IF TG_OP='UPDATE' AND NEW.showtime_id<>OLD.showtime_id THEN RAISE EXCEPTION 'Original Booking Showtime is immutable'; END IF;
    IF TG_OP='INSERT' THEN PERFORM 1 FROM current_system_settings WHERE singleton FOR SHARE; END IF;
    PERFORM pg_advisory_xact_lock_shared(showtime_lock_key(NEW.showtime_id));
    IF TG_OP='UPDATE' AND NEW.status IN ('CONFIRMED','HELD') AND NEW.status<>OLD.status THEN
        SELECT * INTO STRICT current_screening FROM showtimes WHERE id=NEW.showtime_id FOR KEY SHARE;
        SELECT version INTO STRICT agreed FROM booking_screening_revisions WHERE booking_id=OLD.id;
        IF current_screening.status<>'PUBLISHED' OR current_screening.version<>agreed THEN
            RAISE EXCEPTION 'Purchase cannot fulfill a changed or removed captured screening';
        END IF;
        IF NEW.status='HELD' AND NEW.hold_expires_at<=clock_timestamp() THEN RAISE EXCEPTION 'Original hold has expired'; END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER a_guard_booking_screening_gate BEFORE INSERT OR UPDATE ON bookings
FOR EACH ROW EXECUTE FUNCTION guard_booking_screening_gate();

CREATE FUNCTION capture_booking_screening_revision() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    INSERT INTO booking_screening_revisions(booking_id,showtime_id,version,provenance)
    SELECT NEW.id,NEW.showtime_id,s.version,'CAPTURED' FROM showtimes s WHERE s.id=NEW.showtime_id;
    IF NOT FOUND THEN RAISE EXCEPTION 'Booking needs a captured screening revision'; END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER capture_booking_screening_revision AFTER INSERT ON bookings
FOR EACH ROW EXECUTE FUNCTION capture_booking_screening_revision();

CREATE FUNCTION guard_payment_screening_gate() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
DECLARE purchase bookings%ROWTYPE; current_screening showtimes%ROWTYPE; agreed bigint; starting boolean;
BEGIN
    SELECT * INTO STRICT purchase FROM bookings WHERE id=NEW.booking_id;
    PERFORM pg_advisory_xact_lock_shared(showtime_lock_key(purchase.showtime_id));
    starting:=TG_OP='INSERT';
    IF TG_OP='UPDATE' THEN
        starting:=(OLD.status NOT IN ('CREATED','PENDING','UNKNOWN') AND NEW.status IN ('CREATED','PENDING','UNKNOWN'))
            OR (NEW.is_active AND NOT OLD.is_active);
    END IF;
    IF starting THEN
        SELECT * INTO STRICT purchase FROM bookings WHERE id=NEW.booking_id;
        SELECT * INTO STRICT current_screening FROM showtimes WHERE id=purchase.showtime_id FOR KEY SHARE;
        SELECT version INTO STRICT agreed FROM booking_screening_revisions WHERE booking_id=purchase.id;
        IF purchase.status<>'HELD' OR purchase.hold_expires_at<=clock_timestamp() OR
           current_screening.status<>'PUBLISHED' OR current_screening.version<>agreed THEN
            RAISE EXCEPTION 'Payment start requires the original live hold and captured screening';
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER a_guard_payment_screening_gate BEFORE INSERT OR UPDATE ON payment_attempts
FOR EACH ROW EXECUTE FUNCTION guard_payment_screening_gate();

REVOKE ALL ON FUNCTION showtime_lock_key(uuid),record_showtime_revision(),protect_showtime_revision(),
 guard_showtime_purchase_mutation(),guard_booking_screening_gate(),capture_booking_screening_revision(),guard_payment_screening_gate() FROM PUBLIC;
COMMIT;
