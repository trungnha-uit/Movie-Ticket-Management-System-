-- Upgrade a real V1+V2 database. Do not execute the old context-only export.
-- Application principals must come from authenticated backend contracts, never browser fields.
BEGIN;
SET LOCAL search_path = movie_app, extensions, public;

DO $$
BEGIN
    IF to_regprocedure('movie_app.guard_booking_changes()') IS NULL OR NOT EXISTS(
      SELECT 1 FROM pg_constraint WHERE conrelid='movie_app.showtime_seats'::regclass
      AND conname='showtime_seats_booking_selection' AND cardinality(conkey)=3) OR NOT EXISTS(
      SELECT 1 FROM pg_constraint WHERE conrelid='movie_app.users'::regclass AND contype='c'
        AND pg_get_constraintdef(oid) LIKE '%SUSPENSE%') THEN
      RAISE EXCEPTION 'V3 requires the complete installed V1+V2 schema, not the context-only export; inspect drift first';
    END IF;
END $$;

-- Some installed databases additionally maintain updated_at. A configuration
-- backfill is not a new purchase/screening edit; preserve those historic stamps.
-- Only the timestamp hook is paused, never an FK or business consistency guard.
CREATE TEMP TABLE srs_timestamp_hooks ON COMMIT DROP AS
SELECT tgrelid::regclass AS table_id,tgenabled FROM pg_trigger
WHERE tgname='touch_updated_at' AND NOT tgisinternal
  AND tgrelid IN ('movie_app.bookings'::regclass,'movie_app.showtimes'::regclass);
DO $$ DECLARE hook record;
BEGIN
    FOR hook IN SELECT * FROM srs_timestamp_hooks WHERE tgenabled<>'D' LOOP
        EXECUTE format('ALTER TABLE %s DISABLE TRIGGER touch_updated_at',hook.table_id);
    END LOOP;
END $$;

-- Numeric CHECK rejects fractions before conversion to the documented int32 technical domain.
CREATE DOMAIN positive_setting AS numeric
    CHECK (VALUE >= 1 AND VALUE <= 2147483647 AND VALUE = trunc(VALUE));
CREATE TABLE system_setting_versions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    max_seats positive_setting NOT NULL,
    m_seat_holds positive_setting NOT NULL,
    m_movie_gap positive_setting NOT NULL,
    m_refund positive_setting NOT NULL,
    source text NOT NULL CHECK (source IN ('INITIAL_OWNER_POLICY','ADMIN_UPDATE')),
    changed_by uuid REFERENCES users(id),
    effective_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK ((source = 'ADMIN_UPDATE') = (changed_by IS NOT NULL))
);
INSERT INTO system_setting_versions(max_seats,m_seat_holds,m_movie_gap,m_refund,source)
VALUES (10,10,15,180,'INITIAL_OWNER_POLICY');
CREATE TABLE current_system_settings (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    version_id bigint NOT NULL REFERENCES system_setting_versions(id)
);
INSERT INTO current_system_settings SELECT true,id FROM system_setting_versions WHERE source='INITIAL_OWNER_POLICY';
CREATE TRIGGER setting_versions_history BEFORE UPDATE OR DELETE ON system_setting_versions
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION require_actor(p_actor uuid,p_role text) RETURNS void LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    PERFORM 1 FROM users WHERE id=p_actor AND role=p_role AND status='ACTIVE' FOR SHARE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Active % actor required',p_role; END IF;
END $$;

CREATE FUNCTION change_system_settings(p_admin uuid,p_expected_version bigint,
    p_max numeric,p_hold numeric,p_gap numeric,p_refund numeric) RETURNS bigint LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE current_version bigint; new_version bigint;
BEGIN
    PERFORM require_actor(p_admin,'ADMIN');
    SELECT version_id INTO current_version FROM current_system_settings WHERE singleton FOR UPDATE;
    IF current_version IS DISTINCT FROM p_expected_version THEN RAISE EXCEPTION 'Settings version conflict'; END IF;
    INSERT INTO system_setting_versions(max_seats,m_seat_holds,m_movie_gap,m_refund,source,changed_by)
    VALUES(p_max,p_hold,p_gap,p_refund,'ADMIN_UPDATE',p_admin) RETURNING id INTO new_version;
    UPDATE current_system_settings SET version_id=new_version WHERE singleton;
    RETURN new_version;
END $$;

ALTER TABLE cinemas ADD COLUMN opened_on date;
-- Unknown historic opening dates remain NULL; report validation must require actual evidence.
CREATE TABLE staff_cinema_assignments (
    staff_id uuid PRIMARY KEY REFERENCES users(id),
    cinema_id uuid NOT NULL REFERENCES cinemas(id),
    assigned_by uuid NOT NULL REFERENCES users(id),
    assigned_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE staff_cinema_assignment_audit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    staff_id uuid NOT NULL REFERENCES users(id),
    old_cinema_id uuid REFERENCES cinemas(id),
    new_cinema_id uuid REFERENCES cinemas(id),
    actor_id uuid NOT NULL REFERENCES users(id),
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE FUNCTION guard_staff_assignment() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Reassign explicitly; preserve assignment history'; END IF;
    PERFORM require_actor(NEW.assigned_by,'ADMIN');
    IF NOT EXISTS(SELECT 1 FROM users WHERE id=NEW.staff_id AND role='CINEMA_STAFF') THEN
        RAISE EXCEPTION 'Only Cinema Staff may receive a Cinema assignment';
    END IF;
    IF TG_OP='UPDATE' AND NEW.staff_id<>OLD.staff_id THEN RAISE EXCEPTION 'Staff identity is immutable'; END IF;
    NEW.assigned_at:=clock_timestamp();
    INSERT INTO staff_cinema_assignment_audit(staff_id,old_cinema_id,new_cinema_id,actor_id)
    VALUES(NEW.staff_id,CASE WHEN TG_OP='UPDATE' THEN OLD.cinema_id END,NEW.cinema_id,NEW.assigned_by);
    RETURN NEW;
END $$;
CREATE TRIGGER guard_staff_assignment BEFORE INSERT OR UPDATE OR DELETE ON staff_cinema_assignments
FOR EACH ROW EXECUTE FUNCTION guard_staff_assignment();
CREATE TRIGGER assignment_audit_history BEFORE UPDATE OR DELETE ON staff_cinema_assignment_audit
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

ALTER TABLE showtimes ADD COLUMN settings_version_id bigint REFERENCES system_setting_versions(id),
    ADD COLUMN captured_movie_gap positive_setting,
    ADD COLUMN settings_provenance text;
UPDATE showtimes SET settings_version_id=(SELECT id FROM system_setting_versions WHERE source='INITIAL_OWNER_POLICY'),
    captured_movie_gap=15,settings_provenance='LEGACY_15_MINUTES';
ALTER TABLE showtimes ALTER COLUMN settings_version_id SET NOT NULL,
    ALTER COLUMN captured_movie_gap SET NOT NULL, ALTER COLUMN settings_provenance SET NOT NULL;
ALTER TABLE bookings ALTER COLUMN customer_id DROP NOT NULL,
    ADD COLUMN channel text NOT NULL DEFAULT 'ONLINE' CHECK(channel IN ('ONLINE','COUNTER')),
    ADD COLUMN buyer_name text, ADD COLUMN buyer_contact text,
    ADD COLUMN created_by_staff_id uuid REFERENCES users(id),
    ADD COLUMN counter_payment_method text CHECK(counter_payment_method IN ('CASH','BANK_TRANSFER')),
    ADD COLUMN creation_request_id uuid UNIQUE,
    ADD COLUMN settings_version_id bigint REFERENCES system_setting_versions(id),
    ADD COLUMN captured_max_seats positive_setting,
    ADD COLUMN captured_hold_minutes positive_setting,
    ADD COLUMN captured_refund_minutes positive_setting,
    ADD COLUMN settings_provenance text;
UPDATE bookings SET settings_version_id=(SELECT id FROM system_setting_versions WHERE source='INITIAL_OWNER_POLICY'),
    captured_max_seats=10,captured_hold_minutes=10,
    captured_refund_minutes=180,settings_provenance='LEGACY_10_10_REFUND_TRANSITION_180';
-- Flush V1's queued consistency triggers before changing the populated table's constraints.
SET CONSTRAINTS ALL IMMEDIATE;
SET CONSTRAINTS ALL DEFERRED;
ALTER TABLE bookings ALTER COLUMN settings_version_id SET NOT NULL,
    ALTER COLUMN captured_max_seats SET NOT NULL, ALTER COLUMN captured_hold_minutes SET NOT NULL,
    ALTER COLUMN captured_refund_minutes SET NOT NULL, ALTER COLUMN settings_provenance SET NOT NULL;
-- Remove only the obsolete V1 fixed-value CHECKs. Keep all identity/FK/price checks.
DO $$ DECLARE c record;
BEGIN
    FOR c IN SELECT conrelid::regclass AS tab,conname FROM pg_constraint
    WHERE contype='c' AND (
      (conrelid='movie_app.showtimes'::regclass AND pg_get_constraintdef(oid) LIKE '%buffer_ends_at%') OR
      (conrelid='movie_app.bookings'::regclass AND (pg_get_constraintdef(oid) LIKE '%hold_expires_at%'
          OR pg_get_constraintdef(oid) LIKE '%seat_count%')) OR
      (conrelid IN ('movie_app.tickets'::regclass,'movie_app.ticket_validation_logs'::regclass)
          AND pg_get_constraintdef(oid) LIKE '%admitted_count%' AND pg_get_constraintdef(oid) LIKE '%10%')
    ) LOOP EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I',c.tab,c.conname); END LOOP;
END $$;
ALTER TABLE showtimes ADD CHECK(ends_at>starts_at AND
    buffer_ends_at=ends_at+make_interval(mins=>captured_movie_gap::integer));
ALTER TABLE bookings ADD CHECK(seat_count>=1 AND seat_count<=captured_max_seats),
    ADD CHECK(hold_expires_at=hold_started_at+make_interval(mins=>captured_hold_minutes::integer)),
    ADD CHECK((channel='ONLINE' AND customer_id IS NOT NULL AND created_by_staff_id IS NULL
        AND counter_payment_method IS NULL) OR
      (channel='COUNTER' AND customer_id IS NULL AND created_by_staff_id IS NOT NULL
        AND buyer_name IS NOT NULL AND btrim(buyer_name)<>'' AND counter_payment_method IS NOT NULL));
ALTER TABLE tickets ADD CHECK(admitted_count>=0);
ALTER TABLE ticket_validation_logs ADD CHECK(admitted_count>=0);

CREATE OR REPLACE FUNCTION prepare_showtime() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE film movies%ROWTYPE; room halls%ROWTYPE; cfg system_setting_versions%ROWTYPE;
BEGIN
    IF TG_OP IN ('UPDATE','DELETE') THEN
        IF EXISTS(SELECT 1 FROM bookings b WHERE b.showtime_id=OLD.id AND
          (b.status='CONFIRMED' OR (b.status='HELD' AND b.hold_expires_at>clock_timestamp()) OR
           EXISTS(SELECT 1 FROM payment_attempts p WHERE p.booking_id=b.id AND p.status IN ('CREATED','PENDING','UNKNOWN')))) THEN
            IF TG_OP='DELETE' OR NEW IS DISTINCT FROM OLD THEN RAISE EXCEPTION 'Showtime has confirmed/held/unresolved purchases'; END IF;
        END IF;
        IF TG_OP='DELETE' THEN RETURN OLD; END IF;
        IF (NEW.settings_version_id,NEW.captured_movie_gap,NEW.settings_provenance)
           IS DISTINCT FROM (OLD.settings_version_id,OLD.captured_movie_gap,OLD.settings_provenance) THEN
           RAISE EXCEPTION 'Showtime captured configuration is immutable'; END IF;
    ELSE
        PERFORM 1 FROM current_system_settings WHERE singleton FOR SHARE;
        SELECT v.* INTO STRICT cfg FROM system_setting_versions v JOIN current_system_settings c ON c.version_id=v.id;
        NEW.settings_version_id:=cfg.id; NEW.captured_movie_gap:=cfg.m_movie_gap; NEW.settings_provenance:='CAPTURED';
    END IF;
    SELECT * INTO STRICT film FROM movies WHERE id=NEW.movie_id FOR UPDATE;
    IF NEW.status<>'REMOVED' AND film.status='ARCHIVED' AND
      (TG_OP='INSERT' OR NEW.movie_id IS DISTINCT FROM OLD.movie_id OR OLD.status='REMOVED') THEN
      RAISE EXCEPTION 'Archived Movie cannot receive new Showtimes'; END IF;
    SELECT * INTO STRICT room FROM halls WHERE id=NEW.hall_id FOR UPDATE;
    PERFORM 1 FROM seat_layouts WHERE id=room.seat_layout_id FOR UPDATE;
    IF TG_OP='INSERT' OR NEW.movie_id IS DISTINCT FROM OLD.movie_id OR NEW.starts_at IS DISTINCT FROM OLD.starts_at THEN
        NEW.ends_at:=NEW.starts_at+make_interval(mins=>film.duration_minutes);
    END IF;
    NEW.buffer_ends_at:=NEW.ends_at+make_interval(mins=>NEW.captured_movie_gap::integer);
    IF NOT EXISTS(SELECT 1 FROM seats WHERE hall_id=NEW.hall_id) OR
      (SELECT count(*) FROM seats WHERE hall_id=NEW.hall_id)<>
      (SELECT count(*) FROM seat_layout_positions WHERE seat_layout_id=room.seat_layout_id) THEN
      RAISE EXCEPTION 'Hall needs its complete predefined layout'; END IF;
    UPDATE halls SET layout_locked_at=coalesce(layout_locked_at,clock_timestamp()) WHERE id=room.id;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION guard_booking_changes() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE cfg system_setting_versions%ROWTYPE; st showtimes%ROWTYPE; venue cinemas%ROWTYPE;
BEGIN
    IF TG_OP='UPDATE' THEN
        IF (NEW.customer_id,NEW.showtime_id,NEW.seat_count,NEW.total_amount,NEW.currency,NEW.hold_started_at,
            NEW.hold_expires_at,NEW.channel,NEW.buyer_name,NEW.buyer_contact,NEW.created_by_staff_id,
            NEW.counter_payment_method,NEW.creation_request_id,NEW.settings_version_id,NEW.captured_max_seats,
            NEW.captured_hold_minutes,NEW.captured_refund_minutes,NEW.settings_provenance)
        IS DISTINCT FROM
           (OLD.customer_id,OLD.showtime_id,OLD.seat_count,OLD.total_amount,OLD.currency,OLD.hold_started_at,
            OLD.hold_expires_at,OLD.channel,OLD.buyer_name,OLD.buyer_contact,OLD.created_by_staff_id,
            OLD.counter_payment_method,OLD.creation_request_id,OLD.settings_version_id,OLD.captured_max_seats,
            OLD.captured_hold_minutes,OLD.captured_refund_minutes,OLD.settings_provenance) THEN
            RAISE EXCEPTION 'Original purchase and configuration snapshots are immutable'; END IF;
        IF OLD.status='CONFIRMED' AND NEW.status<>'CONFIRMED' THEN
            RAISE EXCEPTION 'Keep confirmed purchase history; refunds are separate records'; END IF;
        RETURN NEW;
    END IF;
    PERFORM 1 FROM current_system_settings WHERE singleton FOR SHARE;
    SELECT v.* INTO STRICT cfg FROM system_setting_versions v JOIN current_system_settings c ON c.version_id=v.id;
    NEW.settings_version_id:=cfg.id; NEW.captured_max_seats:=cfg.max_seats;
    NEW.captured_hold_minutes:=cfg.m_seat_holds; NEW.captured_refund_minutes:=cfg.m_refund;
    NEW.settings_provenance:='CAPTURED'; NEW.hold_started_at:=clock_timestamp();
    NEW.hold_expires_at:=NEW.hold_started_at+make_interval(mins=>cfg.m_seat_holds::integer);
    SELECT * INTO STRICT st FROM showtimes WHERE id=NEW.showtime_id FOR UPDATE;
    IF st.status<>'PUBLISHED' THEN RAISE EXCEPTION 'Published Showtime required'; END IF;
    IF NEW.currency<>'VND' THEN RAISE EXCEPTION 'Original ticket prices must be VND'; END IF;
    IF NEW.channel='ONLINE' THEN
        PERFORM require_actor(NEW.customer_id,'CUSTOMER');
        IF NOT EXISTS(SELECT 1 FROM users WHERE id=NEW.customer_id AND email_verified_at IS NOT NULL) OR
           st.starts_at<=clock_timestamp() THEN RAISE EXCEPTION 'Online purchase requires verified Customer and future Showtime'; END IF;
    ELSE
        PERFORM require_actor(NEW.created_by_staff_id,'CINEMA_STAFF');
        SELECT c.* INTO STRICT venue FROM cinemas c JOIN halls h ON h.cinema_id=c.id WHERE h.id=st.hall_id;
        IF NOT EXISTS(SELECT 1 FROM staff_cinema_assignments WHERE staff_id=NEW.created_by_staff_id AND cinema_id=venue.id) THEN
            RAISE EXCEPTION 'Staff is not assigned to this Cinema'; END IF;
        IF clock_timestamp()<st.starts_at-make_interval(mins=>venue.check_in_opens_before_minutes) OR
           clock_timestamp()>st.starts_at+make_interval(mins=>venue.check_in_closes_after_minutes) THEN
            RAISE EXCEPTION 'Counter creation is outside Cinema check-in window'; END IF;
    END IF;
    RETURN NEW;
END $$;

CREATE TABLE cash_receipts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), booking_id uuid NOT NULL UNIQUE REFERENCES bookings(id),
    staff_id uuid NOT NULL REFERENCES users(id), request_id uuid NOT NULL UNIQUE,
    amount numeric(14,2) NOT NULL CHECK(amount>0), currency text NOT NULL CHECK(currency='VND'),
    environment text NOT NULL CHECK(environment IN ('LIVE','TEST')),
    collected_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE FUNCTION guard_cash_receipt() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE; venue_id uuid;
BEGIN
    PERFORM require_actor(NEW.staff_id,'CINEMA_STAFF');
    SELECT * INTO STRICT b FROM bookings WHERE id=NEW.booking_id FOR UPDATE;
    SELECT h.cinema_id INTO venue_id FROM halls h JOIN showtimes s ON s.hall_id=h.id WHERE s.id=b.showtime_id;
    IF b.channel<>'COUNTER' OR b.counter_payment_method<>'CASH' OR b.status<>'HELD'
       OR b.hold_expires_at<=clock_timestamp() OR NEW.amount<>b.total_amount OR NEW.currency<>b.currency OR
       EXISTS(SELECT 1 FROM payment_attempts WHERE booking_id=b.id) OR
       NOT EXISTS(SELECT 1 FROM staff_cinema_assignments WHERE staff_id=NEW.staff_id AND cinema_id=venue_id) THEN
        RAISE EXCEPTION 'Cash receipt requires assigned Staff, cash counter hold and exact price'; END IF;
    NEW.collected_at:=clock_timestamp(); RETURN NEW;
END $$;
CREATE TRIGGER guard_cash_receipt BEFORE INSERT ON cash_receipts FOR EACH ROW EXECUTE FUNCTION guard_cash_receipt();
CREATE TRIGGER cash_receipt_history BEFORE UPDATE OR DELETE ON cash_receipts FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION guard_counter_attempt() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM bookings WHERE id=NEW.booking_id AND channel='COUNTER' AND counter_payment_method='CASH') OR
       EXISTS(SELECT 1 FROM cash_receipts WHERE booking_id=NEW.booking_id) THEN
        RAISE EXCEPTION 'Cash purchases use receipts, not electronic/fake payment attempts'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_counter_attempt BEFORE INSERT ON payment_attempts FOR EACH ROW EXECUTE FUNCTION guard_counter_attempt();

ALTER TABLE password_reset_tokens ADD COLUMN revoked_at timestamptz;
UPDATE password_reset_tokens r SET revoked_at=clock_timestamp() FROM users u
WHERE u.id=r.user_id AND u.role<>'CUSTOMER' AND r.consumed_at IS NULL;
CREATE FUNCTION guard_customer_reset() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF TG_OP='UPDATE' AND ((NEW.user_id,NEW.verified_email_snapshot,NEW.token_hash,NEW.expires_at,NEW.created_at)
      IS DISTINCT FROM (OLD.user_id,OLD.verified_email_snapshot,OLD.token_hash,OLD.expires_at,OLD.created_at) OR
      (OLD.consumed_at IS NOT NULL AND NEW.consumed_at IS DISTINCT FROM OLD.consumed_at) OR
      (OLD.revoked_at IS NOT NULL AND NEW.revoked_at IS DISTINCT FROM OLD.revoked_at)) THEN
      RAISE EXCEPTION 'Reset identity, expiry and consumed/revoked evidence are immutable'; END IF;
    IF TG_OP='INSERT' OR (NEW.consumed_at IS NOT NULL AND OLD.consumed_at IS NULL) THEN
        IF NEW.revoked_at IS NOT NULL OR NOT EXISTS(SELECT 1 FROM users WHERE id=NEW.user_id AND role='CUSTOMER'
          AND status='ACTIVE' AND email_verified_at IS NOT NULL AND email=NEW.verified_email_snapshot) OR
          NEW.expires_at>NEW.created_at+interval '30 minutes' OR NEW.expires_at<=clock_timestamp() THEN
          RAISE EXCEPTION 'Reset requires active Customer, current verified email and unexpired 30-minute token'; END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER customer_reset_only BEFORE INSERT OR UPDATE ON password_reset_tokens
FOR EACH ROW EXECUTE FUNCTION guard_customer_reset();

CREATE FUNCTION guard_profile_role() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF (NEW.full_name,NEW.phone) IS DISTINCT FROM (OLD.full_name,OLD.phone) AND
       (OLD.role<>'CUSTOMER' OR NEW.role<>'CUSTOMER' OR OLD.status<>'ACTIVE') THEN
       RAISE EXCEPTION 'Self-service profile editing is Customer-only'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER customer_profile_only BEFORE UPDATE ON users FOR EACH ROW EXECUTE FUNCTION guard_profile_role();

-- All new tables/functions remain backend-only; no client RLS policy or SECURITY DEFINER.
DO $$ DECLARE t text; r text;
BEGIN
    FOREACH t IN ARRAY ARRAY['system_setting_versions','current_system_settings','staff_cinema_assignments',
        'staff_cinema_assignment_audit','cash_receipts'] LOOP
        EXECUTE format('ALTER TABLE movie_app.%I ENABLE ROW LEVEL SECURITY',t);
    END LOOP;
    REVOKE ALL ON ALL TABLES IN SCHEMA movie_app FROM PUBLIC;
    REVOKE ALL ON ALL FUNCTIONS IN SCHEMA movie_app FROM PUBLIC;
    FOREACH r IN ARRAY ARRAY['anon','authenticated','service_role'] LOOP
        IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname=r) THEN
            EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA movie_app FROM %I',r);
            EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA movie_app FROM %I',r);
        END IF;
    END LOOP;
END $$;
DO $$ DECLARE hook record;
BEGIN
    FOR hook IN SELECT * FROM srs_timestamp_hooks WHERE tgenabled<>'D' LOOP
        EXECUTE format('ALTER TABLE %s ENABLE %s TRIGGER touch_updated_at',hook.table_id,
          CASE hook.tgenabled WHEN 'A' THEN 'ALWAYS' WHEN 'R' THEN 'REPLICA' ELSE '' END);
    END LOOP;
END $$;
COMMIT;
