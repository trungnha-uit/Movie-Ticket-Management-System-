-- Generated target schema from V1..V20; NOT an observation of the live database.
-- Run ONLY on a new empty application database. Existing V1+V2: apply V3, V4, V5, V6, V7, V8, V9, V10, V11, V12, V13, V14, V15, V16, V17 in order.
-- Existing installed V3-V5 bundle: rehearse and apply V6 then V7 then V8 then V9 then V10 then V11 then V12 then V13 then V14 then V15 then V16 then V17; preserve existing snapshots.
-- V18 through V20 follow V17 for existing databases; rehearse the upgrade before applying it.
-- Original context-only export is preserved in current_db.before-alignment.sql.
-- Source of truth: backend/src/main/resources/db/migration/*.sql.
-- Regenerate: node tests/test-data/build-database-schema.mjs
-- Backend authentication/CSRF/provider verification and external backup/archive workers remain required.

-- ===== V1__movie_ticket_schema.sql =====
-- Supabase SQL Editor / PostgreSQL migration. Run once on an empty application schema.
-- Spring Boot owns authentication; browser clients have no direct database access.
BEGIN;

CREATE SCHEMA IF NOT EXISTS extensions;
CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA extensions;
CREATE SCHEMA movie_app;
SET LOCAL search_path = movie_app, extensions, public;

CREATE TABLE users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email text NOT NULL CHECK (email = lower(btrim(email)) AND position('@' in email) > 1),
    password_hash text,
    full_name text NOT NULL CHECK (btrim(full_name) <> ''),
    phone text,
    role text NOT NULL DEFAULT 'CUSTOMER' CHECK (role IN ('CUSTOMER', 'ADMIN', 'CINEMA_STAFF')),
    status text NOT NULL DEFAULT 'PENDING_VERIFICATION' CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'DISABLED')),
    email_verified_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (email),
    CHECK (status <> 'ACTIVE' OR role <> 'CUSTOMER' OR email_verified_at IS NOT NULL),
    CHECK (password_hash IS NULL OR btrim(password_hash) <> '')
);

CREATE TABLE user_identities (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(id),
    provider text NOT NULL CHECK (provider IN ('GOOGLE', 'APPLE')),
    provider_subject text NOT NULL CHECK (btrim(provider_subject) <> ''),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (provider, provider_subject),
    UNIQUE (user_id, provider)
);

CREATE TABLE email_verifications (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(id),
    target_email text NOT NULL CHECK (target_email = lower(btrim(target_email)) AND position('@' in target_email) > 1),
    purpose text NOT NULL CHECK (purpose IN ('REGISTRATION', 'EMAIL_CHANGE')),
    token_hash text NOT NULL CHECK (btrim(token_hash) <> ''),
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    superseded_at timestamptz,
    failed_attempts integer NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    CHECK (expires_at > created_at)
);
CREATE UNIQUE INDEX email_verifications_one_open ON email_verifications(user_id, purpose)
    WHERE consumed_at IS NULL AND superseded_at IS NULL;

CREATE TABLE password_reset_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(id),
    verified_email_snapshot text NOT NULL,
    token_hash text NOT NULL UNIQUE CHECK (btrim(token_hash) <> ''),
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    CHECK (expires_at > created_at)
);

CREATE TABLE movies (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    slug text NOT NULL UNIQUE CHECK (btrim(slug) <> ''),
    title text NOT NULL CHECK (btrim(title) <> ''),
    description text NOT NULL,
    duration_minutes integer NOT NULL CHECK (duration_minutes > 0),
    age_rating text NOT NULL,
    poster_url text NOT NULL,
    release_date date,
    status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE genres (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name text NOT NULL UNIQUE CHECK (btrim(name) <> ''),
    slug text NOT NULL UNIQUE CHECK (btrim(slug) <> '')
);
CREATE TABLE movie_genres (
    movie_id uuid NOT NULL REFERENCES movies(id),
    genre_id uuid NOT NULL REFERENCES genres(id),
    PRIMARY KEY (movie_id, genre_id)
);

CREATE TABLE locations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name text NOT NULL CHECK (btrim(name) <> ''),
    code text NOT NULL UNIQUE CHECK (btrim(code) <> '')
);
CREATE TABLE cinemas (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    location_id uuid NOT NULL REFERENCES locations(id),
    name text NOT NULL CHECK (btrim(name) <> ''),
    address text NOT NULL,
    check_in_opens_before_minutes integer NOT NULL CHECK (check_in_opens_before_minutes >= 0),
    check_in_closes_after_minutes integer NOT NULL CHECK (check_in_closes_after_minutes >= 0),
    UNIQUE (location_id, name)
);
CREATE TABLE seat_layouts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name text NOT NULL UNIQUE CHECK (btrim(name) <> ''),
    description text
);
CREATE TABLE seat_layout_positions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    seat_layout_id uuid NOT NULL REFERENCES seat_layouts(id),
    seat_code text NOT NULL CHECK (btrim(seat_code) <> ''),
    row_label text NOT NULL,
    column_number integer NOT NULL CHECK (column_number > 0),
    position_x numeric(10,2) NOT NULL CHECK (position_x >= 0),
    position_y numeric(10,2) NOT NULL CHECK (position_y >= 0),
    UNIQUE (seat_layout_id, seat_code),
    UNIQUE (seat_layout_id, row_label, column_number),
    UNIQUE (id, seat_layout_id, seat_code)
);
CREATE TABLE halls (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    cinema_id uuid NOT NULL REFERENCES cinemas(id),
    seat_layout_id uuid NOT NULL REFERENCES seat_layouts(id),
    name text NOT NULL CHECK (btrim(name) <> ''),
    layout_locked_at timestamptz,
    UNIQUE (cinema_id, name),
    UNIQUE (id, seat_layout_id)
);
CREATE TABLE seats (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    hall_id uuid NOT NULL,
    seat_layout_id uuid NOT NULL,
    seat_layout_position_id uuid NOT NULL,
    seat_code text NOT NULL,
    FOREIGN KEY (hall_id, seat_layout_id) REFERENCES halls(id, seat_layout_id),
    FOREIGN KEY (seat_layout_position_id, seat_layout_id, seat_code)
        REFERENCES seat_layout_positions(id, seat_layout_id, seat_code),
    UNIQUE (hall_id, seat_code),
    UNIQUE (hall_id, seat_layout_position_id),
    UNIQUE (id, hall_id)
);

CREATE TABLE showtimes (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    movie_id uuid NOT NULL REFERENCES movies(id),
    hall_id uuid NOT NULL REFERENCES halls(id),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    buffer_ends_at timestamptz NOT NULL,
    base_price numeric(14,2) NOT NULL CHECK (base_price > 0),
    currency text NOT NULL DEFAULT 'VND' CHECK (currency ~ '^[A-Z]{3}$'),
    status text NOT NULL DEFAULT 'PUBLISHED' CHECK (status IN ('DRAFT', 'PUBLISHED', 'REMOVED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (id, hall_id),
    CHECK (ends_at > starts_at AND buffer_ends_at = ends_at + interval '15 minutes'),
    CONSTRAINT showtimes_no_overlap EXCLUDE USING gist (
        hall_id WITH =, tstzrange(starts_at, buffer_ends_at, '[)') WITH &&
    ) WHERE (status <> 'REMOVED')
);

CREATE TABLE bookings (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id uuid NOT NULL REFERENCES users(id),
    showtime_id uuid NOT NULL REFERENCES showtimes(id),
    status text NOT NULL DEFAULT 'HELD' CHECK (status IN ('HELD', 'EXPIRED', 'CANCELLED', 'CONFIRMED', 'REVERSAL_PENDING', 'REVERSED')),
    seat_count integer NOT NULL CHECK (seat_count BETWEEN 1 AND 10),
    hold_started_at timestamptz NOT NULL,
    hold_expires_at timestamptz NOT NULL,
    total_amount numeric(14,2) NOT NULL CHECK (total_amount > 0),
    currency text NOT NULL DEFAULT 'VND' CHECK (currency ~ '^[A-Z]{3}$'),
    confirmed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (id, showtime_id),
    CHECK (hold_expires_at = hold_started_at + interval '10 minutes'),
    CHECK ((status = 'CONFIRMED') = (confirmed_at IS NOT NULL))
);
CREATE TABLE showtime_seats (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    showtime_id uuid NOT NULL,
    hall_id uuid NOT NULL,
    seat_id uuid NOT NULL,
    state text NOT NULL DEFAULT 'AVAILABLE' CHECK (state IN ('AVAILABLE', 'HELD', 'BOOKED')),
    booking_id uuid,
    hold_expires_at timestamptz,
    FOREIGN KEY (showtime_id, hall_id) REFERENCES showtimes(id, hall_id),
    FOREIGN KEY (seat_id, hall_id) REFERENCES seats(id, hall_id),
    FOREIGN KEY (booking_id, showtime_id) REFERENCES bookings(id, showtime_id),
    UNIQUE (showtime_id, seat_id),
    CHECK (
        (state = 'AVAILABLE' AND booking_id IS NULL AND hold_expires_at IS NULL) OR
        (state = 'HELD' AND booking_id IS NOT NULL AND hold_expires_at IS NOT NULL) OR
        (state = 'BOOKED' AND booking_id IS NOT NULL AND hold_expires_at IS NULL)
    )
);
CREATE TABLE booking_seats (
    booking_id uuid NOT NULL,
    showtime_id uuid NOT NULL,
    seat_id uuid NOT NULL,
    unit_price numeric(14,2) NOT NULL CHECK (unit_price > 0),
    PRIMARY KEY (booking_id, seat_id),
    UNIQUE (booking_id, showtime_id, seat_id),
    FOREIGN KEY (booking_id, showtime_id) REFERENCES bookings(id, showtime_id),
    FOREIGN KEY (showtime_id, seat_id) REFERENCES showtime_seats(showtime_id, seat_id)
);
ALTER TABLE showtime_seats ADD CONSTRAINT showtime_seats_booking_selection
    FOREIGN KEY (booking_id, showtime_id, seat_id)
    REFERENCES booking_seats(booking_id, showtime_id, seat_id) DEFERRABLE INITIALLY DEFERRED;

CREATE TABLE payment_attempts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_id uuid NOT NULL REFERENCES bookings(id),
    provider text NOT NULL CHECK (provider IN ('SEPAY', 'PAYPAL', 'FAKE')),
    provider_environment text NOT NULL CHECK (provider_environment IN ('TEST', 'SANDBOX', 'LIVE')),
    payment_method text NOT NULL CHECK (payment_method IN ('BANK_TRANSFER', 'CARD', 'FAKE')),
    provider_order_reference text,
    provider_reference text,
    idempotency_key uuid NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    amount numeric(14,2) NOT NULL CHECK (amount > 0),
    currency text NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    provider_amount numeric(14,2) NOT NULL CHECK (provider_amount > 0),
    provider_currency text NOT NULL CHECK (provider_currency IN ('VND', 'USD')),
    exchange_rate numeric(24,12) NOT NULL CHECK (exchange_rate > 0),
    exchange_rate_source text,
    exchange_rate_quoted_at timestamptz,
    status text NOT NULL DEFAULT 'CREATED' CHECK (status IN ('CREATED', 'PENDING', 'UNKNOWN', 'SUCCESS', 'FAILED', 'CANCELLED')),
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (provider, provider_environment, provider_order_reference),
    UNIQUE (provider, provider_environment, provider_reference),
    CHECK (provider_amount = round(amount * exchange_rate, 2)),
    CHECK ((provider_currency = currency AND exchange_rate = 1) OR
        (provider_currency <> currency AND exchange_rate_source IS NOT NULL
         AND btrim(exchange_rate_source) <> '' AND exchange_rate_quoted_at IS NOT NULL)),
    CHECK ((provider = 'SEPAY' AND payment_method = 'BANK_TRANSFER' AND provider_environment IN ('TEST','LIVE') AND currency = 'VND' AND provider_currency = 'VND') OR
        (provider = 'PAYPAL' AND payment_method = 'CARD' AND provider_environment = 'SANDBOX' AND currency = 'VND' AND provider_currency = 'USD') OR
        (provider = 'FAKE' AND payment_method = 'FAKE' AND provider_environment = 'TEST' AND provider_currency = currency)),
    CHECK (NOT is_active OR status IN ('CREATED', 'PENDING', 'UNKNOWN'))
);
CREATE UNIQUE INDEX payment_attempts_one_active ON payment_attempts(booking_id) WHERE is_active;
CREATE TABLE payment_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_attempt_id uuid NOT NULL REFERENCES payment_attempts(id),
    provider_event_id text,
    event_type text NOT NULL CHECK (event_type IN ('CALLBACK', 'STATUS_QUERY', 'RECONCILIATION')),
    reported_status text NOT NULL CHECK (reported_status IN ('SUCCESS', 'FAILED', 'CANCELLED', 'UNKNOWN', 'PENDING')),
    verification_status text NOT NULL CHECK (verification_status IN ('VERIFIED', 'REJECTED')),
    reported_reference text,
    reported_amount numeric(14,2),
    reported_currency text,
    verification_reason text,
    received_at timestamptz NOT NULL DEFAULT now(),
    processed_at timestamptz,
    UNIQUE (payment_attempt_id, provider_event_id)
);
CREATE TABLE payment_reversals (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_attempt_id uuid NOT NULL REFERENCES payment_attempts(id),
    operation_type text NOT NULL CHECK (operation_type IN ('REFUND', 'CANCEL')),
    reason text NOT NULL CHECK (btrim(reason) <> ''),
    amount numeric(14,2) NOT NULL CHECK (amount > 0),
    currency text NOT NULL CHECK (currency IN ('VND', 'USD')),
    status text NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED', 'PENDING', 'SUCCESS', 'FAILED', 'UNKNOWN')),
    provider_reference text,
    idempotency_key uuid NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    retry_count integer NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
    last_error text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (payment_attempt_id, operation_type)
);

CREATE TABLE tickets (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_id uuid NOT NULL UNIQUE REFERENCES bookings(id),
    qr_token_hash text NOT NULL UNIQUE CHECK (btrim(qr_token_hash) <> ''),
    qr_token_ciphertext bytea NOT NULL CHECK (octet_length(qr_token_ciphertext) > 0),
    qr_key_version text NOT NULL CHECK (btrim(qr_key_version) <> ''),
    customer_name_snapshot text NOT NULL,
    ticket_details_snapshot jsonb NOT NULL CHECK (
        jsonb_typeof(ticket_details_snapshot) = 'object' AND
        ticket_details_snapshot ?& ARRAY['movie', 'cinema', 'showtime', 'seats', 'booking_id', 'price', 'currency']
    ),
    admitted_count integer NOT NULL DEFAULT 0 CHECK (admitted_count BETWEEN 0 AND 10),
    issued_at timestamptz NOT NULL DEFAULT now(),
    used_at timestamptz,
    used_by uuid REFERENCES users(id),
    CHECK ((used_at IS NULL) = (used_by IS NULL))
);
CREATE TABLE ticket_validation_logs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id uuid REFERENCES tickets(id),
    staff_id uuid NOT NULL REFERENCES users(id),
    expected_showtime_id uuid NOT NULL REFERENCES showtimes(id),
    request_id uuid NOT NULL UNIQUE,
    qr_token_hash text NOT NULL,
    requested_count integer,
    admitted_count integer NOT NULL DEFAULT 0 CHECK (admitted_count BETWEEN 0 AND 10),
    result text NOT NULL CHECK (result IN ('ACCEPTED', 'INVALID_QR', 'FULLY_USED', 'WRONG_SHOWTIME', 'INVALID_COUNT', 'EXCEEDS_REMAINING', 'INVALID_SHOWTIME', 'CHECK_IN_TOO_EARLY', 'CHECK_IN_TOO_LATE')),
    scanned_at timestamptz NOT NULL DEFAULT now(),
    CHECK ((result = 'ACCEPTED' AND ticket_id IS NOT NULL AND requested_count IS NOT NULL AND requested_count > 0 AND admitted_count = requested_count)
        OR (result <> 'ACCEPTED' AND admitted_count = 0))
);

CREATE FUNCTION assert_login_identity() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE user_key uuid;
BEGIN
    IF TG_TABLE_NAME = 'user_identities' THEN
        IF TG_OP = 'UPDATE' AND (NEW.user_id, NEW.provider, NEW.provider_subject)
           IS DISTINCT FROM (OLD.user_id, OLD.provider, OLD.provider_subject) THEN
            RAISE EXCEPTION 'Provider identity cannot be moved or silently replaced';
        END IF;
    END IF;
    IF TG_TABLE_NAME = 'users' THEN user_key := NEW.id;
    ELSIF TG_OP = 'DELETE' THEN user_key := OLD.user_id;
    ELSE user_key := NEW.user_id; END IF;
    IF EXISTS (SELECT 1 FROM users u WHERE u.id = user_key AND u.status = 'ACTIVE'
        AND u.password_hash IS NULL AND NOT EXISTS (SELECT 1 FROM user_identities i WHERE i.user_id = u.id)) THEN
        RAISE EXCEPTION 'Active account requires a password hash or linked provider identity';
    END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER users_login_identity AFTER INSERT OR UPDATE ON users DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_login_identity();
CREATE CONSTRAINT TRIGGER providers_login_identity AFTER INSERT OR UPDATE OR DELETE ON user_identities DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_login_identity();

-- Common timestamps; business timeouts are processed by the backend worker.
CREATE FUNCTION touch_updated_at() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN NEW.updated_at := now(); RETURN NEW; END;
$$;
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['users','movies','showtimes','bookings','payment_attempts','payment_reversals'] LOOP
        EXECUTE format('CREATE TRIGGER touch_updated_at BEFORE UPDATE ON movie_app.%I FOR EACH ROW EXECUTE FUNCTION movie_app.touch_updated_at()', t);
    END LOOP;
END;
$$;

CREATE FUNCTION guard_hall_layout() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF OLD.layout_locked_at IS NOT NULL AND
       (TG_OP = 'DELETE' OR NEW.seat_layout_id IS DISTINCT FROM OLD.seat_layout_id OR
        NEW.cinema_id IS DISTINCT FROM OLD.cinema_id OR NEW.layout_locked_at IS DISTINCT FROM OLD.layout_locked_at) THEN
        RAISE EXCEPTION 'Hall layout and cinema are immutable after first Showtime';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER guard_hall_layout BEFORE UPDATE OR DELETE ON halls
    FOR EACH ROW EXECUTE FUNCTION guard_hall_layout();

CREATE FUNCTION guard_layout_positions() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE layout_id uuid;
BEGIN
    IF TG_OP <> 'INSERT' THEN layout_id := OLD.seat_layout_id; ELSE layout_id := NEW.seat_layout_id; END IF;
    PERFORM 1 FROM seat_layouts WHERE id = layout_id FOR UPDATE;
    IF EXISTS (SELECT 1 FROM halls WHERE seat_layout_id = layout_id AND layout_locked_at IS NOT NULL) THEN
        RAISE EXCEPTION 'Seat Layout positions are immutable after use by a Showtime';
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.seat_layout_id <> OLD.seat_layout_id THEN
        RAISE EXCEPTION 'Create a new position rather than move it between Seat Layouts';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER guard_layout_positions BEFORE INSERT OR UPDATE OR DELETE ON seat_layout_positions
    FOR EACH ROW EXECUTE FUNCTION guard_layout_positions();

CREATE FUNCTION guard_physical_seats() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE hall_key uuid;
BEGIN
    IF TG_OP = 'INSERT' THEN hall_key := NEW.hall_id; ELSE hall_key := OLD.hall_id; END IF;
    PERFORM 1 FROM halls WHERE id = hall_key FOR UPDATE;
    IF EXISTS (SELECT 1 FROM halls WHERE id = hall_key AND layout_locked_at IS NOT NULL) THEN
        RAISE EXCEPTION 'Physical seats are immutable after first Showtime';
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.hall_id <> OLD.hall_id THEN
        RAISE EXCEPTION 'Create a new seat rather than move it between Halls';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER guard_physical_seats BEFORE INSERT OR UPDATE OR DELETE ON seats
    FOR EACH ROW EXECUTE FUNCTION guard_physical_seats();

CREATE FUNCTION prepare_showtime() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE film movies%ROWTYPE; room halls%ROWTYPE;
BEGIN
    IF TG_OP = 'DELETE' OR (TG_OP = 'UPDATE' AND NEW.status = 'REMOVED') THEN
        IF EXISTS (SELECT 1 FROM bookings WHERE showtime_id = OLD.id AND status = 'CONFIRMED') THEN
            RAISE EXCEPTION 'Cannot remove a Showtime with confirmed Bookings';
        END IF;
        IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    END IF;
    SELECT * INTO STRICT film FROM movies WHERE id = NEW.movie_id FOR UPDATE;
    IF NEW.status <> 'REMOVED' AND film.status = 'ARCHIVED' AND
       (TG_OP = 'INSERT' OR NEW.movie_id IS DISTINCT FROM OLD.movie_id OR OLD.status = 'REMOVED') THEN
        RAISE EXCEPTION 'Archived Movie cannot receive a new Showtime';
    END IF;
    SELECT * INTO STRICT room FROM halls WHERE id = NEW.hall_id FOR UPDATE;
    PERFORM 1 FROM seat_layouts WHERE id = room.seat_layout_id FOR UPDATE;
    IF TG_OP = 'INSERT' OR NEW.movie_id IS DISTINCT FROM OLD.movie_id OR NEW.starts_at IS DISTINCT FROM OLD.starts_at THEN
        NEW.ends_at := NEW.starts_at + make_interval(mins => film.duration_minutes);
    END IF;
    NEW.buffer_ends_at := NEW.ends_at + interval '15 minutes';
    IF TG_OP = 'UPDATE' AND (NEW.movie_id, NEW.hall_id, NEW.starts_at, NEW.ends_at, NEW.base_price, NEW.currency)
       IS DISTINCT FROM (OLD.movie_id, OLD.hall_id, OLD.starts_at, OLD.ends_at, OLD.base_price, OLD.currency)
       AND EXISTS (SELECT 1 FROM bookings WHERE showtime_id = OLD.id AND status IN ('HELD','CONFIRMED')) THEN
        RAISE EXCEPTION 'Showtime changes must preserve active holds and confirmed Bookings';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM seats WHERE hall_id = NEW.hall_id) OR
       (SELECT count(*) FROM seats WHERE hall_id = NEW.hall_id) <>
       (SELECT count(*) FROM seat_layout_positions WHERE seat_layout_id = room.seat_layout_id) THEN
        RAISE EXCEPTION 'Hall must contain every seat from its assigned layout';
    END IF;
    UPDATE halls SET layout_locked_at = coalesce(layout_locked_at, now()) WHERE id = NEW.hall_id;
    RETURN NEW;
END;
$$;
CREATE TRIGGER prepare_showtime BEFORE INSERT OR UPDATE OR DELETE ON showtimes
    FOR EACH ROW EXECUTE FUNCTION prepare_showtime();

CREATE FUNCTION guard_movie_changes() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF NEW.status = 'ARCHIVED' AND EXISTS (
        SELECT 1 FROM showtimes WHERE movie_id = NEW.id AND starts_at > now() AND status <> 'REMOVED'
    ) THEN RAISE EXCEPTION 'Cannot archive a Movie with future Showtimes'; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER guard_movie_changes BEFORE UPDATE ON movies FOR EACH ROW EXECUTE FUNCTION guard_movie_changes();
CREATE FUNCTION refresh_future_duration() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF NEW.duration_minutes <> OLD.duration_minutes THEN
        UPDATE showtimes SET ends_at = starts_at + make_interval(mins => NEW.duration_minutes)
        WHERE movie_id = NEW.id AND starts_at > now() AND status <> 'REMOVED';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER refresh_future_duration AFTER UPDATE ON movies FOR EACH ROW EXECUTE FUNCTION refresh_future_duration();

CREATE FUNCTION guard_booking_changes() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND (NEW.customer_id, NEW.showtime_id, NEW.seat_count, NEW.total_amount, NEW.currency, NEW.hold_started_at, NEW.hold_expires_at)
       IS DISTINCT FROM (OLD.customer_id, OLD.showtime_id, OLD.seat_count, OLD.total_amount, OLD.currency, OLD.hold_started_at, OLD.hold_expires_at) THEN
        RAISE EXCEPTION 'Booking identity, selected-seat count, price and original hold are immutable';
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.status = 'CONFIRMED' AND NEW.status <> 'CONFIRMED' THEN
        RAISE EXCEPTION 'Confirmed Booking cannot be cancelled';
    END IF;
    IF TG_OP = 'INSERT' THEN
        PERFORM 1 FROM users WHERE id = NEW.customer_id AND role = 'CUSTOMER' AND status = 'ACTIVE' AND email_verified_at IS NOT NULL FOR SHARE;
        IF NOT FOUND THEN RAISE EXCEPTION 'Booking requires an active verified Customer'; END IF;
    END IF;
    PERFORM 1 FROM showtimes WHERE id = NEW.showtime_id FOR UPDATE;
    IF TG_OP = 'INSERT' AND NOT EXISTS (
        SELECT 1 FROM showtimes WHERE id = NEW.showtime_id AND status = 'PUBLISHED' AND starts_at > now()
    ) THEN RAISE EXCEPTION 'Booking requires a published future Showtime'; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER guard_booking_changes BEFORE INSERT OR UPDATE ON bookings FOR EACH ROW EXECUTE FUNCTION guard_booking_changes();

CREATE FUNCTION validate_seat_price() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE; s showtimes%ROWTYPE;
BEGIN
    SELECT * INTO STRICT b FROM bookings WHERE id = NEW.booking_id FOR UPDATE;
    SELECT * INTO STRICT s FROM showtimes WHERE id = b.showtime_id FOR UPDATE;
    IF b.status <> 'HELD' OR NEW.unit_price <> s.base_price OR b.currency <> s.currency THEN
        RAISE EXCEPTION 'Seat selection requires an active hold and the Showtime base price/currency';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER validate_seat_price BEFORE INSERT ON booking_seats FOR EACH ROW EXECUTE FUNCTION validate_seat_price();

CREATE FUNCTION forbid_history_change() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN RAISE EXCEPTION 'Historical selections and check-in logs are immutable'; END;
$$;
CREATE TRIGGER booking_seats_history BEFORE UPDATE OR DELETE ON booking_seats FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE TRIGGER validation_logs_history BEFORE UPDATE OR DELETE ON ticket_validation_logs FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE TRIGGER ticket_history BEFORE DELETE ON tickets FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE TRIGGER seat_inventory_history BEFORE DELETE ON showtime_seats FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION guard_payment_values() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE;
BEGIN
    SELECT * INTO STRICT b FROM bookings WHERE id = NEW.booking_id FOR UPDATE;
    IF NEW.amount <> b.total_amount OR NEW.currency <> b.currency THEN
        RAISE EXCEPTION 'Payment amount and currency must match Booking';
    END IF;
    IF TG_OP = 'UPDATE' AND (NEW.booking_id, NEW.provider, NEW.provider_environment, NEW.payment_method,
        NEW.idempotency_key, NEW.amount, NEW.currency, NEW.provider_amount, NEW.provider_currency,
        NEW.exchange_rate, NEW.exchange_rate_source, NEW.exchange_rate_quoted_at)
       IS DISTINCT FROM (OLD.booking_id, OLD.provider, OLD.provider_environment, OLD.payment_method,
        OLD.idempotency_key, OLD.amount, OLD.currency, OLD.provider_amount, OLD.provider_currency,
        OLD.exchange_rate, OLD.exchange_rate_source, OLD.exchange_rate_quoted_at) THEN
        RAISE EXCEPTION 'Payment attempt identity and expected values are immutable';
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.status = 'SUCCESS' AND NEW.status <> 'SUCCESS' THEN
        RAISE EXCEPTION 'Captured payment remains SUCCESS; track reversal separately';
    END IF;
    IF (TG_OP = 'INSERT' OR (NEW.is_active AND NOT OLD.is_active)) AND (b.status <> 'HELD' OR b.hold_expires_at <= now()) THEN
        RAISE EXCEPTION 'Create or retry payment only within the original active hold';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER guard_payment_values BEFORE INSERT OR UPDATE ON payment_attempts FOR EACH ROW EXECUTE FUNCTION guard_payment_values();

CREATE FUNCTION guard_reversal_values() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE p payment_attempts%ROWTYPE;
BEGIN
    SELECT * INTO STRICT p FROM payment_attempts WHERE id = NEW.payment_attempt_id FOR UPDATE;
    IF NEW.amount > p.provider_amount OR NEW.currency <> p.provider_currency OR (NEW.operation_type = 'REFUND' AND p.status <> 'SUCCESS') THEN
        RAISE EXCEPTION 'Refund requires captured payment and cannot exceed original amount';
    END IF;
    IF TG_OP = 'UPDATE' AND (NEW.payment_attempt_id, NEW.operation_type, NEW.amount, NEW.currency, NEW.idempotency_key)
       IS DISTINCT FROM (OLD.payment_attempt_id, OLD.operation_type, OLD.amount, OLD.currency, OLD.idempotency_key) THEN
        RAISE EXCEPTION 'Retry a reversal using its original identity and idempotency key';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER guard_reversal_values BEFORE INSERT OR UPDATE ON payment_reversals FOR EACH ROW EXECUTE FUNCTION guard_reversal_values();

-- Deferred checks allow Booking, seat state, verified payment and Ticket to commit together.
CREATE FUNCTION assert_booking_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE booking_key uuid; b bookings%ROWTYPE; actual_count integer; actual_total numeric; owned_count integer;
BEGIN
    IF TG_TABLE_NAME = 'bookings' THEN booking_key := NEW.id;
    ELSIF TG_TABLE_NAME = 'payment_events' THEN SELECT booking_id INTO booking_key FROM payment_attempts WHERE id = NEW.payment_attempt_id;
    ELSE booking_key := NEW.booking_id; END IF;
    SELECT * INTO b FROM bookings WHERE id = booking_key FOR UPDATE;
    IF NOT FOUND THEN RETURN NULL; END IF;
    SELECT count(*), coalesce(sum(unit_price), 0) INTO actual_count, actual_total FROM booking_seats WHERE booking_id = b.id;
    IF actual_count <> b.seat_count OR actual_total <> b.total_amount THEN
        RAISE EXCEPTION 'Booking must have 1-10 selected seats and matching price total';
    END IF;
    IF b.status = 'HELD' THEN
        SELECT count(*) INTO owned_count FROM showtime_seats WHERE booking_id = b.id AND state = 'HELD' AND hold_expires_at = b.hold_expires_at;
        IF owned_count <> b.seat_count THEN RAISE EXCEPTION 'Active Booking must own all selected seats under its original hold'; END IF;
    ELSIF b.status = 'CONFIRMED' THEN
        SELECT count(*) INTO owned_count FROM showtime_seats WHERE booking_id = b.id AND state = 'BOOKED';
        IF owned_count <> b.seat_count OR NOT EXISTS (SELECT 1 FROM tickets WHERE booking_id = b.id) OR NOT EXISTS (
            SELECT 1 FROM payment_attempts p JOIN payment_events e ON e.payment_attempt_id = p.id
            WHERE p.booking_id = b.id AND p.status = 'SUCCESS' AND e.reported_status = 'SUCCESS'
              AND e.verification_status = 'VERIFIED' AND p.amount = b.total_amount AND p.currency = b.currency
              AND e.reported_amount = p.provider_amount AND e.reported_currency = p.provider_currency AND e.reported_reference = p.provider_reference
        ) THEN RAISE EXCEPTION 'Confirmation requires booked seats, verified successful payment and one Ticket'; END IF;
    ELSIF EXISTS (SELECT 1 FROM showtime_seats WHERE booking_id = b.id) THEN
        RAISE EXCEPTION 'Ended unconfirmed Booking must release its seats';
    END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER bookings_consistent AFTER INSERT OR UPDATE ON bookings DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_booking_consistency();
CREATE CONSTRAINT TRIGGER booking_seats_consistent AFTER INSERT ON booking_seats DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_booking_consistency();
CREATE CONSTRAINT TRIGGER payment_booking_consistent AFTER INSERT OR UPDATE ON payment_attempts DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_booking_consistency();
CREATE CONSTRAINT TRIGGER event_booking_consistent AFTER INSERT OR UPDATE ON payment_events DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_booking_consistency();
CREATE CONSTRAINT TRIGGER ticket_booking_consistent AFTER INSERT OR UPDATE ON tickets DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_booking_consistency();
CREATE TRIGGER payment_events_history BEFORE DELETE ON payment_events FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION assert_seat_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE s showtime_seats%ROWTYPE; b bookings%ROWTYPE;
BEGIN
    SELECT * INTO s FROM showtime_seats WHERE id = NEW.id;
    IF s.booking_id IS NOT NULL THEN
        SELECT * INTO STRICT b FROM bookings WHERE id = s.booking_id;
        IF (s.state = 'HELD' AND (b.status <> 'HELD' OR s.hold_expires_at <> b.hold_expires_at)) OR
           (s.state = 'BOOKED' AND b.status <> 'CONFIRMED') THEN
            RAISE EXCEPTION 'Seat ownership must match Booking state and original hold';
        END IF;
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.state = 'BOOKED' AND (NEW.state <> 'BOOKED' OR NEW.booking_id IS DISTINCT FROM OLD.booking_id) THEN
        RAISE EXCEPTION 'Booked seats cannot be released or transferred';
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.booking_id IS DISTINCT FROM NEW.booking_id AND OLD.booking_id IS NOT NULL AND
       EXISTS (SELECT 1 FROM bookings WHERE id = OLD.booking_id AND status = 'HELD') THEN
        RAISE EXCEPTION 'Release or transfer requires ending the previous hold in the same transaction';
    END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER seats_consistent AFTER INSERT OR UPDATE ON showtime_seats DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_seat_consistency();

CREATE FUNCTION guard_ticket() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE;
BEGIN
    SELECT * INTO STRICT b FROM bookings WHERE id = NEW.booking_id FOR UPDATE;
    IF b.status <> 'CONFIRMED' OR NEW.admitted_count > b.seat_count THEN RAISE EXCEPTION 'Ticket requires confirmed Booking and valid admission count'; END IF;
    IF TG_OP = 'INSERT' AND NEW.admitted_count <> 0 THEN RAISE EXCEPTION 'New Ticket starts with zero admissions'; END IF;
    IF TG_OP = 'UPDATE' AND (NEW.booking_id, NEW.qr_token_hash, NEW.customer_name_snapshot, NEW.ticket_details_snapshot, NEW.issued_at)
       IS DISTINCT FROM (OLD.booking_id, OLD.qr_token_hash, OLD.customer_name_snapshot, OLD.ticket_details_snapshot, OLD.issued_at) THEN
        RAISE EXCEPTION 'Issued Ticket identity and purchase snapshot are immutable';
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.admitted_count < OLD.admitted_count THEN RAISE EXCEPTION 'Admissions cannot be decreased'; END IF;
    IF (NEW.admitted_count = b.seat_count) <> (NEW.used_at IS NOT NULL) THEN RAISE EXCEPTION 'Ticket is used only when all admissions are consumed'; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER guard_ticket BEFORE INSERT OR UPDATE ON tickets FOR EACH ROW EXECUTE FUNCTION guard_ticket();

CREATE FUNCTION validate_check_in_log() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM users WHERE id = NEW.staff_id AND role = 'CINEMA_STAFF' AND status = 'ACTIVE') THEN
        RAISE EXCEPTION 'Check-in audit requires active Cinema Staff';
    END IF;
    IF NEW.result = 'ACCEPTED' AND NOT EXISTS (
        SELECT 1 FROM tickets t JOIN bookings b ON b.id = t.booking_id
        WHERE t.id = NEW.ticket_id AND t.qr_token_hash = NEW.qr_token_hash
          AND b.status = 'CONFIRMED' AND b.showtime_id = NEW.expected_showtime_id
    ) THEN RAISE EXCEPTION 'Accepted check-in must match Ticket and confirmed Showtime'; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER validate_check_in_log BEFORE INSERT ON ticket_validation_logs FOR EACH ROW EXECUTE FUNCTION validate_check_in_log();

CREATE FUNCTION assert_admission_audit() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE ticket_key uuid; admitted integer; logged integer;
BEGIN
    IF TG_TABLE_NAME = 'tickets' THEN ticket_key := NEW.id; ELSE ticket_key := NEW.ticket_id; END IF;
    IF ticket_key IS NULL THEN RETURN NULL; END IF;
    SELECT admitted_count INTO admitted FROM tickets WHERE id = ticket_key;
    SELECT coalesce(sum(admitted_count), 0) INTO logged FROM ticket_validation_logs WHERE ticket_id = ticket_key AND result = 'ACCEPTED';
    IF admitted <> logged THEN RAISE EXCEPTION 'Ticket admission count must equal accepted check-in audit total'; END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER ticket_admission_audit AFTER INSERT OR UPDATE ON tickets DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_admission_audit();
CREATE CONSTRAINT TRIGGER log_admission_audit AFTER INSERT ON ticket_validation_logs DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_admission_audit();

-- Called only by authenticated Spring Boot staff workflow after hashing the presented QR.
-- A scan previews a Ticket; only explicit admission confirmation calls this function.
CREATE FUNCTION check_in_ticket(p_request_id uuid, p_qr_hash text, p_staff_id uuid,
    p_showtime_id uuid, p_count integer) RETURNS ticket_validation_logs LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE previous ticket_validation_logs%ROWTYPE; t tickets%ROWTYPE; b bookings%ROWTYPE;
    result_row ticket_validation_logs%ROWTYPE; outcome text; remaining integer;
    screening showtimes%ROWTYPE; venue cinemas%ROWTYPE; check_time timestamptz;
BEGIN
    IF p_request_id IS NULL OR p_qr_hash IS NULL THEN RAISE EXCEPTION 'Request ID and QR hash are required'; END IF;
    PERFORM 1 FROM users WHERE id = p_staff_id AND role = 'CINEMA_STAFF' AND status = 'ACTIVE';
    IF NOT FOUND THEN RAISE EXCEPTION 'Active Cinema Staff is required'; END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended(p_request_id::text, 0));
    SELECT * INTO previous FROM ticket_validation_logs WHERE request_id = p_request_id;
    IF FOUND THEN
        IF (previous.qr_token_hash, previous.staff_id, previous.expected_showtime_id, previous.requested_count)
           IS DISTINCT FROM (p_qr_hash, p_staff_id, p_showtime_id, p_count) THEN
            RAISE EXCEPTION 'Request ID cannot be reused with different data';
        END IF;
        RETURN previous;
    END IF;
    SELECT * INTO t FROM tickets WHERE qr_token_hash = p_qr_hash FOR UPDATE;
    IF NOT FOUND THEN outcome := 'INVALID_QR';
    ELSE
        SELECT * INTO STRICT b FROM bookings WHERE id = t.booking_id;
        SELECT * INTO STRICT screening FROM showtimes WHERE id = b.showtime_id FOR SHARE;
        SELECT c.* INTO STRICT venue FROM cinemas c JOIN halls h ON h.cinema_id = c.id
            WHERE h.id = screening.hall_id FOR SHARE OF c;
        check_time := clock_timestamp();
        remaining := b.seat_count - t.admitted_count;
        IF b.showtime_id <> p_showtime_id THEN outcome := 'WRONG_SHOWTIME';
        ELSIF NOT EXISTS (SELECT 1 FROM showtimes WHERE id = p_showtime_id AND status = 'PUBLISHED') THEN outcome := 'INVALID_SHOWTIME';
        ELSIF remaining = 0 THEN outcome := 'FULLY_USED';
        ELSIF check_time < screening.starts_at - make_interval(mins => venue.check_in_opens_before_minutes) THEN outcome := 'CHECK_IN_TOO_EARLY';
        ELSIF check_time > screening.starts_at + make_interval(mins => venue.check_in_closes_after_minutes) THEN outcome := 'CHECK_IN_TOO_LATE';
        ELSIF p_count IS NULL OR p_count <= 0 THEN outcome := 'INVALID_COUNT';
        ELSIF p_count > remaining THEN outcome := 'EXCEEDS_REMAINING';
        ELSE
            outcome := 'ACCEPTED';
            UPDATE tickets SET admitted_count = admitted_count + p_count,
                used_at = CASE WHEN p_count = remaining THEN check_time ELSE NULL END,
                used_by = CASE WHEN p_count = remaining THEN p_staff_id ELSE NULL END
            WHERE id = t.id;
        END IF;
    END IF;
    INSERT INTO ticket_validation_logs(ticket_id, staff_id, expected_showtime_id, request_id,
        qr_token_hash, requested_count, admitted_count, result, scanned_at)
    VALUES (t.id, p_staff_id, p_showtime_id, p_request_id, p_qr_hash, p_count,
        CASE WHEN outcome = 'ACCEPTED' THEN p_count ELSE 0 END, outcome, coalesce(check_time, clock_timestamp()))
    RETURNING * INTO result_row;
    RETURN result_row;
END;
$$;

CREATE INDEX cinemas_location ON cinemas(location_id);
CREATE INDEX halls_layout ON halls(seat_layout_id);
CREATE INDEX showtimes_movie_start ON showtimes(movie_id, starts_at) WHERE status <> 'REMOVED';
CREATE INDEX bookings_customer_history ON bookings(customer_id, created_at DESC);
CREATE INDEX bookings_showtime ON bookings(showtime_id);
CREATE INDEX bookings_expiry ON bookings(hold_expires_at) WHERE status = 'HELD';
CREATE INDEX showtime_seats_owner ON showtime_seats(booking_id) WHERE booking_id IS NOT NULL;
CREATE INDEX showtime_seats_expiry ON showtime_seats(hold_expires_at) WHERE state = 'HELD';
CREATE INDEX payment_attempts_booking ON payment_attempts(booking_id, created_at DESC);
CREATE INDEX payment_events_attempt ON payment_events(payment_attempt_id, received_at);
CREATE INDEX validation_logs_ticket ON ticket_validation_logs(ticket_id, scanned_at);
CREATE INDEX reset_tokens_user ON password_reset_tokens(user_id);

-- Non-exposed schema, no Supabase browser grants or RPC access.
-- Backend connects through JDBC using the migration owner or a separately provisioned
-- trusted database role with table privileges + backend_only policies (see README).
REVOKE ALL ON SCHEMA movie_app FROM PUBLIC;
REVOKE ALL ON ALL TABLES IN SCHEMA movie_app FROM PUBLIC;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA movie_app FROM PUBLIC;
DO $$
DECLARE role_name text; table_name text;
BEGIN
    FOREACH role_name IN ARRAY ARRAY['anon','authenticated','service_role'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = role_name) THEN
            EXECUTE format('REVOKE ALL ON SCHEMA movie_app FROM %I', role_name);
            EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA movie_app FROM %I', role_name);
            EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA movie_app FROM %I', role_name);
        END IF;
    END LOOP;
    FOR table_name IN SELECT tablename FROM pg_tables WHERE schemaname = 'movie_app' LOOP
        EXECUTE format('ALTER TABLE movie_app.%I ENABLE ROW LEVEL SECURITY', table_name);
    END LOOP;
END;
$$;
ALTER DEFAULT PRIVILEGES IN SCHEMA movie_app REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;

COMMIT;

-- ===== V2__account_suspense_status.sql =====
-- Apply after V1, before deploying the Admin user status update.
-- Existing accounts and verification rules are preserved.
BEGIN;
ALTER TABLE movie_app.users DROP CONSTRAINT users_status_check;
ALTER TABLE movie_app.users ADD CONSTRAINT users_status_check
    CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'DISABLED', 'SUSPENSE'));
COMMIT;

-- ===== V3__versioned_settings_and_counter_sales.sql =====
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

-- ===== V4__refunds_and_admission_rights.sql =====
BEGIN;
SET LOCAL search_path = movie_app, extensions, public;

CREATE TABLE refund_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), booking_id uuid NOT NULL REFERENCES bookings(id),
    customer_id uuid NOT NULL REFERENCES users(id), request_id uuid NOT NULL UNIQUE,
    reason text NOT NULL CHECK(btrim(reason)<>''), amount numeric(14,2) NOT NULL CHECK(amount>0),
    currency text NOT NULL CHECK(currency='VND'),
    status text NOT NULL DEFAULT 'PENDING_REVIEW' CHECK(status IN
      ('PENDING_REVIEW','APPROVED','PROCESSING','UNCERTAIN','COMPLETED','REJECTED','CLOSED_FAILED')),
    requested_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    decided_by uuid REFERENCES users(id), decided_at timestamptz, decision_reason text,
    safe_closure_evidence jsonb, closure_reason text,
    completed_at timestamptz,
    UNIQUE(id,booking_id),
    CHECK((decided_by IS NULL)=(decided_at IS NULL)),
    CHECK((status='COMPLETED')=(completed_at IS NOT NULL))
);
CREATE TABLE refund_request_seats (
    refund_request_id uuid NOT NULL, booking_id uuid NOT NULL, seat_id uuid NOT NULL,
    unit_price numeric(14,2) NOT NULL CHECK(unit_price>0),
    rights_state text NOT NULL DEFAULT 'BLOCKED' CHECK(rights_state IN ('BLOCKED','REFUNDED','RESTORED')),
    PRIMARY KEY(refund_request_id,seat_id),
    FOREIGN KEY(refund_request_id,booking_id) REFERENCES refund_requests(id,booking_id),
    FOREIGN KEY(booking_id,seat_id) REFERENCES booking_seats(booking_id,seat_id)
);
CREATE UNIQUE INDEX refund_seat_one_claim ON refund_request_seats(booking_id,seat_id)
WHERE rights_state IN ('BLOCKED','REFUNDED');
CREATE TABLE refund_decision_audit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    refund_request_id uuid NOT NULL REFERENCES refund_requests(id),
    old_status text, new_status text NOT NULL, actor_id uuid REFERENCES users(id),
    actor_kind text NOT NULL CHECK(actor_kind IN ('CUSTOMER','ADMIN','SYSTEM')),
    reason text, evidence jsonb, occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER refund_audit_history BEFORE UPDATE OR DELETE ON refund_decision_audit
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

ALTER TABLE payment_events ADD COLUMN provider_occurred_at timestamptz;
ALTER TABLE payment_reversals ADD COLUMN refund_request_id uuid UNIQUE REFERENCES refund_requests(id),
    ADD COLUMN verified_at timestamptz, ADD COLUMN provider_occurred_at timestamptz,
    ADD COLUMN verification_evidence jsonb CHECK(verification_evidence IS NULL OR jsonb_typeof(verification_evidence)='object');
DO $$ DECLARE c record;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='movie_app.payment_reversals'::regclass
      AND contype='u' AND pg_get_constraintdef(oid)='UNIQUE (payment_attempt_id, operation_type)'
    LOOP EXECUTE format('ALTER TABLE payment_reversals DROP CONSTRAINT %I',c.conname); END LOOP;
END $$;
CREATE UNIQUE INDEX one_system_reversal_per_operation ON payment_reversals(payment_attempt_id,operation_type)
WHERE refund_request_id IS NULL;
CREATE TABLE payment_reversal_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), reversal_id uuid NOT NULL REFERENCES payment_reversals(id),
    observed_status text NOT NULL, recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    operation_snapshot jsonb NOT NULL CHECK(jsonb_typeof(operation_snapshot)='object')
);
CREATE FUNCTION audit_reversal_result() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF TG_OP='INSERT' OR NEW IS DISTINCT FROM OLD THEN
      INSERT INTO payment_reversal_events(reversal_id,observed_status,operation_snapshot) VALUES(NEW.id,NEW.status,to_jsonb(NEW));
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER audit_reversal_result AFTER INSERT OR UPDATE ON payment_reversals FOR EACH ROW EXECUTE FUNCTION audit_reversal_result();
CREATE TRIGGER reversal_event_history BEFORE UPDATE OR DELETE ON payment_reversal_events FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE VIEW ticket_admission_rights AS
SELECT t.id AS ticket_id,b.id AS booking_id,b.seat_count AS purchased_count,t.admitted_count,
    coalesce(r.refunded,0)::integer AS refunded_count,coalesce(r.blocked,0)::integer AS blocked_count,
    (b.seat_count-t.admitted_count-coalesce(r.refunded,0)-coalesce(r.blocked,0))::integer AS remaining_admissions,
    CASE WHEN coalesce(r.refunded,0)=b.seat_count THEN 'REFUNDED'
      WHEN b.seat_count-t.admitted_count-coalesce(r.refunded,0)-coalesce(r.blocked,0)=0 AND coalesce(r.blocked,0)>0 THEN 'AWAITING_REFUND'
      WHEN b.seat_count-t.admitted_count-coalesce(r.refunded,0)=0 THEN 'USED'
      WHEN t.admitted_count>0 THEN 'PARTIALLY_USED' ELSE 'VALID' END AS rights_status
FROM tickets t JOIN bookings b ON b.id=t.booking_id
LEFT JOIN LATERAL (SELECT count(*) FILTER(WHERE rights_state='REFUNDED') AS refunded,
    count(*) FILTER(WHERE rights_state='BLOCKED') AS blocked FROM refund_request_seats WHERE booking_id=b.id) r ON true;

CREATE FUNCTION guard_refund_request() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE; entry_count integer; screening_start timestamptz;
BEGIN
    SELECT * INTO STRICT b FROM bookings WHERE id=NEW.booking_id FOR UPDATE;
    IF TG_OP='INSERT' THEN
        PERFORM require_actor(NEW.customer_id,'CUSTOMER');
        SELECT admitted_count INTO STRICT entry_count FROM tickets WHERE booking_id=b.id FOR UPDATE;
        SELECT starts_at INTO STRICT screening_start FROM showtimes WHERE id=b.showtime_id;
        IF b.channel<>'ONLINE' OR b.customer_id<>NEW.customer_id OR b.status<>'CONFIRMED' OR entry_count<>0 OR
          clock_timestamp()>=screening_start-make_interval(mins=>b.captured_refund_minutes::integer) OR
          NOT EXISTS(SELECT 1 FROM payment_attempts p JOIN payment_events e ON e.payment_attempt_id=p.id
            WHERE p.booking_id=b.id AND p.status='SUCCESS' AND e.reported_status='SUCCESS'
            AND e.verification_status='VERIFIED' AND e.reported_amount=p.provider_amount
            AND e.reported_currency=p.provider_currency AND e.reported_reference=p.provider_reference) THEN
            RAISE EXCEPTION 'Refund requires owned captured online purchase, zero admissions and strict pre-cutoff creation'; END IF;
        IF NEW.status<>'PENDING_REVIEW' OR NEW.decided_by IS NOT NULL OR NEW.completed_at IS NOT NULL THEN
            RAISE EXCEPTION 'New Customer requests begin pending review'; END IF;
        NEW.requested_at:=clock_timestamp();
    ELSE
        IF NEW.status=OLD.status AND NEW IS DISTINCT FROM OLD THEN
            RAISE EXCEPTION 'Refund decisions/evidence change only through an audited state transition'; END IF;
        IF (NEW.booking_id,NEW.customer_id,NEW.request_id,NEW.reason,NEW.amount,NEW.currency,NEW.requested_at)
          IS DISTINCT FROM (OLD.booking_id,OLD.customer_id,OLD.request_id,OLD.reason,OLD.amount,OLD.currency,OLD.requested_at) THEN
          RAISE EXCEPTION 'Refund request identity, seat price budget and creation evidence are immutable'; END IF;
        IF OLD.status IN ('COMPLETED','REJECTED','CLOSED_FAILED') AND NEW IS DISTINCT FROM OLD THEN
          RAISE EXCEPTION 'Final refund decision is immutable'; END IF;
        IF NEW.status IS DISTINCT FROM OLD.status THEN
            IF OLD.status='PENDING_REVIEW' AND NEW.status IN ('APPROVED','REJECTED') THEN
                PERFORM require_actor(NEW.decided_by,'ADMIN');
                IF NEW.decision_reason IS NULL OR btrim(NEW.decision_reason)='' THEN RAISE EXCEPTION 'Decision reason required'; END IF;
                NEW.decided_at:=clock_timestamp();
            ELSIF OLD.status IN ('APPROVED','PROCESSING','UNCERTAIN') AND NEW.status IN ('PROCESSING','UNCERTAIN','COMPLETED','CLOSED_FAILED') THEN
                IF NEW.decided_by IS DISTINCT FROM OLD.decided_by OR NEW.decided_at IS DISTINCT FROM OLD.decided_at
                  OR NEW.decision_reason IS DISTINCT FROM OLD.decision_reason THEN RAISE EXCEPTION 'Preserve approval evidence'; END IF;
            ELSE RAISE EXCEPTION 'Invalid refund transition'; END IF;
            IF NEW.status='COMPLETED' THEN
                IF NOT EXISTS(SELECT 1 FROM payment_reversals v WHERE v.refund_request_id=NEW.id
                  AND v.status='SUCCESS' AND v.verified_at IS NOT NULL AND v.provider_reference IS NOT NULL
                  AND v.provider_occurred_at IS NOT NULL AND v.verification_evidence IS NOT NULL) THEN
                  RAISE EXCEPTION 'Completion requires approved verified provider refund evidence'; END IF;
                NEW.completed_at:=clock_timestamp();
            END IF;
            IF NEW.status='CLOSED_FAILED' AND
              (NEW.closure_reason IS NULL OR btrim(NEW.closure_reason)='' OR NEW.safe_closure_evidence IS NULL
               OR NEW.safe_closure_evidence->>'no_operation_can_succeed' IS DISTINCT FROM 'true'
               OR NEW.safe_closure_evidence->>'no_money_returned' IS DISTINCT FROM 'true') THEN
                RAISE EXCEPTION 'Safe closure requires authoritative no-refund/no-outstanding-operation evidence'; END IF;
            IF NEW.status IN ('REJECTED','CLOSED_FAILED') AND EXISTS(SELECT 1 FROM payment_reversals
              WHERE refund_request_id=NEW.id AND status IN ('REQUESTED','PENDING','UNKNOWN','SUCCESS')) THEN
                RAISE EXCEPTION 'Outstanding or successful operation cannot be closed unsuccessfully'; END IF;
            IF NEW.status='CLOSED_FAILED' AND EXISTS(SELECT 1 FROM payment_reversals
              WHERE refund_request_id=NEW.id AND (status<>'FAILED' OR verified_at IS NULL OR
                verification_evidence->>'no_money_returned' IS DISTINCT FROM 'true' OR
                verification_evidence->>'no_operation_can_succeed' IS DISTINCT FROM 'true')) THEN
                RAISE EXCEPTION 'Safe closure requires verified final failure evidence for the dispatched operation'; END IF;
        END IF;
    END IF;
    IF NEW.amount+coalesce((SELECT sum(amount) FROM refund_requests WHERE booking_id=b.id AND id<>NEW.id
        AND status NOT IN ('REJECTED','CLOSED_FAILED')),0)>b.total_amount THEN
        RAISE EXCEPTION 'Refund completed and reserved budget exceeds original captured purchase'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_refund_request BEFORE INSERT OR UPDATE ON refund_requests
FOR EACH ROW EXECUTE FUNCTION guard_refund_request();
CREATE TRIGGER refund_request_history BEFORE DELETE ON refund_requests FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION guard_refund_seat() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE req refund_requests%ROWTYPE; price numeric; expected_state text;
BEGIN
    SELECT * INTO STRICT req FROM refund_requests WHERE id=NEW.refund_request_id;
    PERFORM 1 FROM bookings WHERE id=req.booking_id FOR UPDATE;
    SELECT unit_price INTO STRICT price FROM booking_seats WHERE booking_id=req.booking_id AND seat_id=NEW.seat_id;
    expected_state:=CASE WHEN req.status='COMPLETED' THEN 'REFUNDED'
      WHEN req.status IN ('REJECTED','CLOSED_FAILED') THEN 'RESTORED' ELSE 'BLOCKED' END;
    IF NEW.booking_id<>req.booking_id OR NEW.unit_price<>price OR NEW.rights_state<>expected_state OR
       (TG_OP='INSERT' AND req.status<>'PENDING_REVIEW') THEN RAISE EXCEPTION 'Refund seat must match purchase and current request state'; END IF;
    IF TG_OP='UPDATE' AND (NEW.refund_request_id,NEW.booking_id,NEW.seat_id,NEW.unit_price)
      IS DISTINCT FROM (OLD.refund_request_id,OLD.booking_id,OLD.seat_id,OLD.unit_price) THEN
      RAISE EXCEPTION 'Refund seat selection and historic price are immutable'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_refund_seat BEFORE INSERT OR UPDATE ON refund_request_seats FOR EACH ROW EXECUTE FUNCTION guard_refund_seat();
CREATE TRIGGER refund_seat_history BEFORE DELETE ON refund_request_seats FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE OR REPLACE FUNCTION guard_reversal_values() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE p payment_attempts%ROWTYPE; req refund_requests%ROWTYPE; reserved numeric;
BEGIN
    SELECT a.* INTO STRICT p FROM payment_attempts a WHERE a.id=NEW.payment_attempt_id;
    PERFORM 1 FROM bookings WHERE id=p.booking_id FOR UPDATE;
    PERFORM 1 FROM payment_attempts WHERE id=p.id FOR UPDATE;
    IF NEW.amount>p.provider_amount OR NEW.currency<>p.provider_currency OR
      (NEW.operation_type='REFUND' AND p.status<>'SUCCESS') THEN RAISE EXCEPTION 'Reversal exceeds captured provider funds'; END IF;
    IF NEW.refund_request_id IS NOT NULL THEN
        SELECT * INTO STRICT req FROM refund_requests WHERE id=NEW.refund_request_id;
        IF req.booking_id<>p.booking_id OR req.status NOT IN ('APPROVED','PROCESSING','UNCERTAIN','COMPLETED') OR
           NEW.operation_type<>'REFUND' OR NEW.amount<>round(req.amount*p.exchange_rate,2) THEN
            RAISE EXCEPTION 'Customer reversal requires matching approved request and original quote'; END IF;
    END IF;
    SELECT coalesce(sum(amount),0) INTO reserved FROM payment_reversals WHERE payment_attempt_id=p.id AND id<>NEW.id
      AND operation_type='REFUND' AND (status<>'FAILED' OR verified_at IS NULL
        OR verification_evidence->>'no_money_returned' IS DISTINCT FROM 'true'
        OR verification_evidence->>'no_operation_can_succeed' IS DISTINCT FROM 'true');
    IF NEW.operation_type='REFUND' AND NEW.amount+reserved>p.provider_amount THEN RAISE EXCEPTION 'Provider refund budget exhausted'; END IF;
    IF TG_OP='UPDATE' THEN
        IF (NEW.payment_attempt_id,NEW.refund_request_id,NEW.operation_type,NEW.amount,NEW.currency,NEW.idempotency_key)
          IS DISTINCT FROM (OLD.payment_attempt_id,OLD.refund_request_id,OLD.operation_type,OLD.amount,OLD.currency,OLD.idempotency_key) THEN
          RAISE EXCEPTION 'Reconcile the same reversal identity and amount'; END IF;
        IF OLD.status='SUCCESS' AND OLD.verified_at IS NOT NULL AND NEW IS DISTINCT FROM OLD THEN
            RAISE EXCEPTION 'Completed reversal evidence is immutable'; END IF;
        IF OLD.status='SUCCESS' AND NEW.status<>'SUCCESS' THEN RAISE EXCEPTION 'Preserve recorded reversal outcome'; END IF;
    END IF;
    IF NEW.status='SUCCESS' AND (NEW.verified_at IS NULL OR NEW.provider_occurred_at IS NULL OR
      NEW.provider_reference IS NULL OR NEW.verification_evidence IS NULL) THEN
      RAISE EXCEPTION 'Successful reversal requires verified provider evidence, reference and occurrence time'; END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION guard_ticket() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE; refunded integer; blocked integer; retained integer;
BEGIN
    SELECT * INTO STRICT b FROM bookings WHERE id=NEW.booking_id FOR UPDATE;
    SELECT count(*) FILTER(WHERE rights_state='REFUNDED'),count(*) FILTER(WHERE rights_state='BLOCKED')
      INTO refunded,blocked FROM refund_request_seats WHERE booking_id=b.id;
    retained:=b.seat_count-refunded;
    IF b.status<>'CONFIRMED' OR NEW.admitted_count+refunded+blocked>b.seat_count THEN
      RAISE EXCEPTION 'Invalid confirmed Ticket admission rights'; END IF;
    IF TG_OP='INSERT' AND NEW.admitted_count<>0 THEN RAISE EXCEPTION 'New Ticket starts with zero real admissions'; END IF;
    IF TG_OP='UPDATE' AND ((NEW.booking_id,NEW.qr_token_hash,NEW.customer_name_snapshot,NEW.ticket_details_snapshot,NEW.issued_at)
      IS DISTINCT FROM (OLD.booking_id,OLD.qr_token_hash,OLD.customer_name_snapshot,OLD.ticket_details_snapshot,OLD.issued_at)
      OR NEW.admitted_count<OLD.admitted_count) THEN RAISE EXCEPTION 'Preserve original purchase and actual admission history'; END IF;
    IF (NEW.used_at IS NOT NULL) IS DISTINCT FROM (retained>0 AND NEW.admitted_count=retained) THEN
      RAISE EXCEPTION 'USED requires actual consumption of all retained rights, not pending blocks/full refund'; END IF;
    RETURN NEW;
END $$;

CREATE FUNCTION apply_refund_transition() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE target_state text; remaining_retained integer; latest_staff uuid;
BEGIN
    IF TG_OP='INSERT' OR NEW.status IS DISTINCT FROM OLD.status THEN
        INSERT INTO refund_decision_audit(refund_request_id,old_status,new_status,actor_id,actor_kind,reason,evidence)
        VALUES(NEW.id,CASE WHEN TG_OP='UPDATE' THEN OLD.status END,NEW.status,
          CASE WHEN TG_OP='INSERT' THEN NEW.customer_id WHEN NEW.status IN ('APPROVED','REJECTED') THEN NEW.decided_by END,
          CASE WHEN TG_OP='INSERT' THEN 'CUSTOMER' WHEN NEW.status IN ('APPROVED','REJECTED') THEN 'ADMIN' ELSE 'SYSTEM' END,
          coalesce(NEW.closure_reason,NEW.decision_reason,NEW.reason),NEW.safe_closure_evidence);
    END IF;
    IF TG_OP='UPDATE' AND NEW.status IS DISTINCT FROM OLD.status AND NEW.status IN ('COMPLETED','REJECTED','CLOSED_FAILED') THEN
        target_state:=CASE WHEN NEW.status='COMPLETED' THEN 'REFUNDED' ELSE 'RESTORED' END;
        UPDATE refund_request_seats SET rights_state=target_state WHERE refund_request_id=NEW.id;
        IF NEW.status='COMPLETED' THEN
            UPDATE showtime_seats s SET state='AVAILABLE',booking_id=NULL,hold_expires_at=NULL
            WHERE s.booking_id=NEW.booking_id AND s.state='BOOKED' AND EXISTS(
              SELECT 1 FROM refund_request_seats r WHERE r.refund_request_id=NEW.id AND r.seat_id=s.seat_id);
        END IF;
        SELECT b.seat_count-count(r.seat_id) INTO remaining_retained FROM bookings b
          LEFT JOIN refund_request_seats r ON r.booking_id=b.id AND r.rights_state='REFUNDED'
          WHERE b.id=NEW.booking_id GROUP BY b.seat_count;
        SELECT staff_id INTO latest_staff FROM ticket_validation_logs WHERE ticket_id=(SELECT id FROM tickets WHERE booking_id=NEW.booking_id)
          AND result='ACCEPTED' ORDER BY scanned_at DESC LIMIT 1;
        UPDATE tickets SET used_at=CASE WHEN remaining_retained>0 AND admitted_count=remaining_retained THEN coalesce(used_at,clock_timestamp()) END,
          used_by=CASE WHEN remaining_retained>0 AND admitted_count=remaining_retained THEN coalesce(used_by,latest_staff) END
        WHERE booking_id=NEW.booking_id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER apply_refund_transition AFTER INSERT OR UPDATE ON refund_requests
FOR EACH ROW EXECUTE FUNCTION apply_refund_transition();

CREATE FUNCTION assert_refund_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE req refund_requests%ROWTYPE; n integer; total numeric;
BEGIN
    IF TG_TABLE_NAME='refund_requests' THEN req:=NEW;
    ELSE SELECT * INTO STRICT req FROM refund_requests WHERE id=NEW.refund_request_id; END IF;
    -- Fetch final transaction state, not an earlier queued trigger's NEW image.
    SELECT * INTO STRICT req FROM refund_requests WHERE id=req.id;
    SELECT count(*),sum(unit_price) INTO n,total FROM refund_request_seats WHERE refund_request_id=req.id;
    IF n<1 OR req.amount IS DISTINCT FROM total OR EXISTS(SELECT 1 FROM refund_request_seats WHERE refund_request_id=req.id
      AND rights_state<>CASE WHEN req.status='COMPLETED' THEN 'REFUNDED'
        WHEN req.status IN ('REJECTED','CLOSED_FAILED') THEN 'RESTORED' ELSE 'BLOCKED' END) THEN
      RAISE EXCEPTION 'Refund must contain selected historic-price seats with consistent rights'; END IF;
    IF EXISTS(SELECT 1 FROM ticket_admission_rights WHERE booking_id=req.booking_id AND remaining_admissions<0) THEN
      RAISE EXCEPTION 'Refund and check-in cannot exceed original rights'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER refund_consistent AFTER INSERT OR UPDATE ON refund_requests
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_refund_consistency();
CREATE CONSTRAINT TRIGGER refund_seats_consistent AFTER INSERT OR UPDATE ON refund_request_seats
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_refund_consistency();

CREATE FUNCTION request_customer_refund(p_customer uuid,p_booking uuid,p_request uuid,p_seats uuid[],p_reason text)
RETURNS uuid LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE result uuid; total numeric; prior refund_requests%ROWTYPE; actual integer;
BEGIN
    PERFORM require_actor(p_customer,'CUSTOMER');
    PERFORM pg_advisory_xact_lock(hashtextextended(p_request::text,0));
    PERFORM 1 FROM bookings WHERE id=p_booking FOR UPDATE;
    SELECT * INTO prior FROM refund_requests WHERE request_id=p_request;
    IF FOUND THEN
        IF prior.booking_id<>p_booking OR prior.customer_id<>p_customer OR prior.reason IS DISTINCT FROM p_reason OR
          (SELECT array_agg(seat_id ORDER BY seat_id) FROM refund_request_seats WHERE refund_request_id=prior.id)
          IS DISTINCT FROM (SELECT array_agg(x ORDER BY x) FROM unnest(p_seats) x) THEN
          RAISE EXCEPTION 'Refund request key reused with different payload'; END IF;
        RETURN prior.id;
    END IF;
    SELECT count(*),sum(unit_price) INTO actual,total FROM booking_seats WHERE booking_id=p_booking AND seat_id=ANY(p_seats);
    IF actual=0 OR actual IS DISTINCT FROM cardinality(p_seats) THEN RAISE EXCEPTION 'Select distinct purchased seats'; END IF;
    INSERT INTO refund_requests(booking_id,customer_id,request_id,reason,amount,currency)
    VALUES(p_booking,p_customer,p_request,p_reason,total,'VND') RETURNING id INTO result;
    INSERT INTO refund_request_seats(refund_request_id,booking_id,seat_id,unit_price)
    SELECT result,booking_id,seat_id,unit_price FROM booking_seats WHERE booking_id=p_booking AND seat_id=ANY(p_seats);
    RETURN result;
END $$;

CREATE OR REPLACE FUNCTION assert_booking_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE key uuid; b bookings%ROWTYPE; n integer; total numeric; owned integer; refunded integer;
BEGIN
    IF TG_TABLE_NAME='bookings' THEN key:=NEW.id;
    ELSIF TG_TABLE_NAME='payment_events' THEN SELECT booking_id INTO key FROM payment_attempts WHERE id=NEW.payment_attempt_id;
    ELSE key:=NEW.booking_id; END IF;
    SELECT * INTO b FROM bookings WHERE id=key FOR UPDATE;
    IF NOT FOUND THEN RETURN NULL; END IF;
    SELECT count(*),coalesce(sum(unit_price),0) INTO n,total FROM booking_seats WHERE booking_id=b.id;
    IF n<>b.seat_count OR total<>b.total_amount THEN RAISE EXCEPTION 'Original selected seat count/total must match purchase'; END IF;
    IF b.status='HELD' THEN
        SELECT count(*) INTO owned FROM showtime_seats WHERE booking_id=b.id AND state='HELD' AND hold_expires_at=b.hold_expires_at;
        IF owned<>b.seat_count THEN RAISE EXCEPTION 'Hold must own all selected seats'; END IF;
    ELSIF b.status='CONFIRMED' THEN
        SELECT count(*) INTO refunded FROM refund_request_seats WHERE booking_id=b.id AND rights_state='REFUNDED';
        SELECT count(*) INTO owned FROM showtime_seats WHERE booking_id=b.id AND state='BOOKED';
        IF owned<>b.seat_count-refunded OR NOT EXISTS(SELECT 1 FROM tickets WHERE booking_id=b.id) OR NOT (
          EXISTS(SELECT 1 FROM cash_receipts WHERE booking_id=b.id AND amount=b.total_amount AND currency=b.currency) OR
          EXISTS(SELECT 1 FROM payment_attempts p JOIN payment_events e ON e.payment_attempt_id=p.id WHERE p.booking_id=b.id
            AND p.status='SUCCESS' AND e.reported_status='SUCCESS' AND e.verification_status='VERIFIED'
            AND p.amount=b.total_amount AND p.currency=b.currency AND e.reported_amount=p.provider_amount
            AND e.reported_currency=p.provider_currency AND e.reported_reference=p.provider_reference)) THEN
            RAISE EXCEPTION 'Confirmation needs retained seats, cash/verified payment and one Ticket'; END IF;
    ELSIF EXISTS(SELECT 1 FROM showtime_seats WHERE booking_id=b.id) THEN RAISE EXCEPTION 'Ended unconfirmed hold must release seats'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER refund_booking_consistent AFTER INSERT OR UPDATE ON refund_requests
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_booking_consistency();
CREATE CONSTRAINT TRIGGER cash_booking_consistent AFTER INSERT ON cash_receipts
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_booking_consistency();

CREATE OR REPLACE FUNCTION assert_seat_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE s showtime_seats%ROWTYPE; b bookings%ROWTYPE;
BEGIN
    SELECT * INTO s FROM showtime_seats WHERE id=NEW.id;
    IF s.booking_id IS NOT NULL THEN
        SELECT * INTO STRICT b FROM bookings WHERE id=s.booking_id;
        IF (s.state='HELD' AND (b.status<>'HELD' OR s.hold_expires_at<>b.hold_expires_at)) OR
           (s.state='BOOKED' AND b.status<>'CONFIRMED') THEN RAISE EXCEPTION 'Seat owner/state mismatch'; END IF;
        IF EXISTS(SELECT 1 FROM refund_request_seats WHERE booking_id=b.id AND seat_id=s.seat_id AND rights_state='REFUNDED') THEN
          RAISE EXCEPTION 'Refunded original purchase cannot retain the seat'; END IF;
    END IF;
    IF TG_OP='UPDATE' AND OLD.state='BOOKED' AND (NEW.state<>'BOOKED' OR NEW.booking_id IS DISTINCT FROM OLD.booking_id)
       AND NOT EXISTS(SELECT 1 FROM refund_request_seats r JOIN refund_requests q ON q.id=r.refund_request_id
        WHERE r.booking_id=OLD.booking_id AND r.seat_id=OLD.seat_id AND r.rights_state='REFUNDED' AND q.status='COMPLETED') THEN
        RAISE EXCEPTION 'Booked seat release requires verified completed refund'; END IF;
    IF TG_OP='UPDATE' AND OLD.booking_id IS DISTINCT FROM NEW.booking_id AND OLD.booking_id IS NOT NULL AND
       EXISTS(SELECT 1 FROM bookings WHERE id=OLD.booking_id AND status='HELD') THEN
        RAISE EXCEPTION 'Cannot take another active hold'; END IF;
    RETURN NULL;
END $$;

ALTER TABLE ticket_validation_logs DROP CONSTRAINT ticket_validation_logs_result_check;
ALTER TABLE ticket_validation_logs ADD CHECK(result IN ('ACCEPTED','INVALID_QR','FULLY_USED','WRONG_SHOWTIME',
    'INVALID_COUNT','EXCEEDS_REMAINING','INVALID_SHOWTIME','CHECK_IN_TOO_EARLY','CHECK_IN_TOO_LATE','AWAITING_REFUND','REFUNDED'));
CREATE OR REPLACE FUNCTION check_in_ticket(p_request_id uuid,p_qr_hash text,p_staff_id uuid,p_showtime_id uuid,p_count integer)
RETURNS ticket_validation_logs LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE previous ticket_validation_logs%ROWTYPE; t tickets%ROWTYPE; b bookings%ROWTYPE;
    result_row ticket_validation_logs%ROWTYPE; rights ticket_admission_rights%ROWTYPE;
    outcome text; screening showtimes%ROWTYPE; venue cinemas%ROWTYPE; checked_at timestamptz;
BEGIN
    IF p_request_id IS NULL OR p_qr_hash IS NULL THEN RAISE EXCEPTION 'Request ID and QR hash required'; END IF;
    PERFORM require_actor(p_staff_id,'CINEMA_STAFF');
    PERFORM pg_advisory_xact_lock(hashtextextended(p_request_id::text,0));
    SELECT * INTO previous FROM ticket_validation_logs WHERE request_id=p_request_id;
    IF FOUND THEN
        IF (previous.qr_token_hash,previous.staff_id,previous.expected_showtime_id,previous.requested_count)
          IS DISTINCT FROM (p_qr_hash,p_staff_id,p_showtime_id,p_count) THEN RAISE EXCEPTION 'Check-in key payload conflict'; END IF;
        RETURN previous;
    END IF;
    SELECT * INTO t FROM tickets WHERE qr_token_hash=p_qr_hash;
    IF NOT FOUND THEN outcome:='INVALID_QR';
    ELSE
        -- Same Booking-before-Ticket lock order as refund creation/resolution.
        SELECT * INTO STRICT b FROM bookings WHERE id=t.booking_id FOR UPDATE;
        SELECT * INTO STRICT t FROM tickets WHERE id=t.id FOR UPDATE;
        SELECT * INTO STRICT screening FROM showtimes WHERE id=b.showtime_id FOR SHARE;
        SELECT c.* INTO STRICT venue FROM cinemas c JOIN halls h ON h.cinema_id=c.id WHERE h.id=screening.hall_id FOR SHARE OF c;
        SELECT * INTO STRICT rights FROM ticket_admission_rights WHERE ticket_id=t.id;
        checked_at:=clock_timestamp();
        IF b.showtime_id<>p_showtime_id THEN outcome:='WRONG_SHOWTIME';
        ELSIF screening.status<>'PUBLISHED' THEN outcome:='INVALID_SHOWTIME';
        ELSIF rights.rights_status='REFUNDED' THEN outcome:='REFUNDED';
        ELSIF rights.rights_status='AWAITING_REFUND' THEN outcome:='AWAITING_REFUND';
        ELSIF rights.rights_status='USED' THEN outcome:='FULLY_USED';
        ELSIF checked_at<screening.starts_at-make_interval(mins=>venue.check_in_opens_before_minutes) THEN outcome:='CHECK_IN_TOO_EARLY';
        ELSIF checked_at>screening.starts_at+make_interval(mins=>venue.check_in_closes_after_minutes) THEN outcome:='CHECK_IN_TOO_LATE';
        ELSIF p_count IS NULL OR p_count<=0 THEN outcome:='INVALID_COUNT';
        ELSIF p_count>rights.remaining_admissions THEN outcome:='EXCEEDS_REMAINING';
        ELSE
            outcome:='ACCEPTED';
            UPDATE tickets SET admitted_count=admitted_count+p_count,
              used_at=CASE WHEN admitted_count+p_count=b.seat_count-rights.refunded_count THEN checked_at END,
              used_by=CASE WHEN admitted_count+p_count=b.seat_count-rights.refunded_count THEN p_staff_id END WHERE id=t.id;
        END IF;
    END IF;
    INSERT INTO ticket_validation_logs(ticket_id,staff_id,expected_showtime_id,request_id,qr_token_hash,requested_count,admitted_count,result,scanned_at)
    VALUES(t.id,p_staff_id,p_showtime_id,p_request_id,p_qr_hash,p_count,CASE WHEN outcome='ACCEPTED' THEN p_count ELSE 0 END,
      outcome,coalesce(checked_at,clock_timestamp())) RETURNING * INTO result_row;
    RETURN result_row;
END $$;

CREATE VIEW customer_ticket_history AS
SELECT b.customer_id,t.id AS ticket_id,b.id AS booking_id,s.starts_at,t.issued_at,
    s.starts_at-make_interval(mins=>c.check_in_opens_before_minutes) AS check_in_opens_at,
    s.starts_at+make_interval(mins=>c.check_in_closes_after_minutes) AS check_in_closes_at,
    r.purchased_count,r.admitted_count,r.refunded_count,r.blocked_count,r.remaining_admissions,r.rights_status
FROM tickets t JOIN bookings b ON b.id=t.booking_id JOIN showtimes s ON s.id=b.showtime_id
JOIN halls h ON h.id=s.hall_id JOIN cinemas c ON c.id=h.cinema_id JOIN ticket_admission_rights r ON r.ticket_id=t.id
WHERE b.channel='ONLINE' AND (clock_timestamp()<=s.starts_at+make_interval(mins=>c.check_in_closes_after_minutes)
    OR clock_timestamp()<=s.starts_at+interval '720 hours');

ALTER VIEW ticket_admission_rights SET(security_invoker=true);
ALTER VIEW customer_ticket_history SET(security_invoker=true);

CREATE INDEX refund_requests_booking ON refund_requests(booking_id,status);
CREATE INDEX refund_seats_booking ON refund_request_seats(booking_id,rights_state);
DO $$ DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['refund_requests','refund_request_seats','refund_decision_audit','payment_reversal_events'] LOOP
      EXECUTE format('ALTER TABLE movie_app.%I ENABLE ROW LEVEL SECURITY',t);
    END LOOP;
END $$;
REVOKE ALL ON ALL TABLES IN SCHEMA movie_app FROM PUBLIC;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA movie_app FROM PUBLIC;
COMMIT;

-- ===== V5__reporting_and_retention_evidence.sql =====
BEGIN;
SET LOCAL search_path = movie_app, extensions, public;

-- Immutable verified source facts. Missing historic provider times are never fabricated.
CREATE TABLE financial_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), booking_id uuid NOT NULL REFERENCES bookings(id),
    cinema_id uuid NOT NULL REFERENCES cinemas(id), kind text NOT NULL CHECK(kind IN ('COLLECTION','REFUND')),
    payment_attempt_id uuid REFERENCES payment_attempts(id), payment_event_id uuid REFERENCES payment_events(id),
    reversal_id uuid UNIQUE REFERENCES payment_reversals(id), cash_receipt_id uuid UNIQUE REFERENCES cash_receipts(id),
    amount_vnd numeric(14,2) NOT NULL CHECK(amount_vnd>0),
    payment_method text NOT NULL CHECK(payment_method IN ('CASH','BANK_TRANSFER','CARD','FAKE')),
    environment text NOT NULL CHECK(environment IN ('LIVE','TEST','SANDBOX')),
    occurred_at timestamptz NOT NULL, verified_at timestamptz NOT NULL,
    recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK((kind='COLLECTION' AND reversal_id IS NULL AND
       ((cash_receipt_id IS NOT NULL AND payment_attempt_id IS NULL AND payment_event_id IS NULL) OR
        (cash_receipt_id IS NULL AND payment_attempt_id IS NOT NULL AND payment_event_id IS NOT NULL))) OR
       (kind='REFUND' AND reversal_id IS NOT NULL AND payment_attempt_id IS NOT NULL AND cash_receipt_id IS NULL))
);
CREATE UNIQUE INDEX one_collection_per_attempt ON financial_events(payment_attempt_id) WHERE kind='COLLECTION';
CREATE TRIGGER financial_event_history BEFORE UPDATE OR DELETE ON financial_events
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE TABLE external_report_inputs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), cinema_id uuid NOT NULL REFERENCES cinemas(id),
    source_key text NOT NULL CHECK(btrim(source_key)<>''), revision integer NOT NULL CHECK(revision>0),
    supersedes_id uuid UNIQUE REFERENCES external_report_inputs(id),
    component text NOT NULL CHECK(component IN ('B','D','E','G1','G2','G3','G4')),
    amount_vnd numeric(14,2) NOT NULL, occurred_on date NOT NULL,
    source_reference text NOT NULL CHECK(btrim(source_reference)<>''),
    recorded_by uuid NOT NULL REFERENCES users(id), recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(cinema_id,source_key,revision), CHECK(component='B' OR amount_vnd>=0),
    CHECK((revision=1)=(supersedes_id IS NULL))
);
CREATE TRIGGER external_input_history BEFORE UPDATE OR DELETE ON external_report_inputs
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE TABLE report_periods (
    report_kind text NOT NULL CHECK(report_kind IN ('BM22','BM23')), cinema_id uuid NOT NULL REFERENCES cinemas(id),
    month date NOT NULL CHECK(extract(day FROM month)=1), closed_at timestamptz,
    PRIMARY KEY(report_kind,cinema_id,month)
);
CREATE TABLE report_allocations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), report_kind text NOT NULL CHECK(report_kind IN ('BM22','BM23')),
    cinema_id uuid NOT NULL REFERENCES cinemas(id), financial_event_id uuid REFERENCES financial_events(id),
    external_input_id uuid REFERENCES external_report_inputs(id), component text NOT NULL,
    original_month date NOT NULL CHECK(extract(day FROM original_month)=1),
    recognition_month date NOT NULL CHECK(extract(day FROM recognition_month)=1),
    effective_on date NOT NULL, amount_vnd numeric(14,2) NOT NULL,
    adjustment_reason text, recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK(num_nonnulls(financial_event_id,external_input_id)=1),
    CHECK(recognition_month>=original_month),
    CHECK(recognition_month=original_month OR (adjustment_reason IS NOT NULL AND btrim(adjustment_reason)<>'')),
    UNIQUE(report_kind,financial_event_id), UNIQUE(report_kind,external_input_id),
    FOREIGN KEY(report_kind,cinema_id,recognition_month) REFERENCES report_periods(report_kind,cinema_id,month)
);
CREATE TRIGGER report_allocation_history BEFORE UPDATE OR DELETE ON report_allocations
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE TABLE report_snapshots (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), report_kind text NOT NULL, cinema_id uuid NOT NULL,
    month date NOT NULL, version integer NOT NULL CHECK(version>0), cutoff timestamptz NOT NULL,
    filters jsonb NOT NULL CHECK(jsonb_typeof(filters)='object'),
    results jsonb NOT NULL CHECK(jsonb_typeof(results)='object'),
    source_manifest jsonb NOT NULL CHECK(jsonb_typeof(source_manifest)='array'),
    closed_by uuid NOT NULL REFERENCES users(id), closed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(report_kind,cinema_id,month),
    FOREIGN KEY(report_kind,cinema_id,month) REFERENCES report_periods(report_kind,cinema_id,month)
);
CREATE TRIGGER report_snapshot_history BEFORE UPDATE OR DELETE ON report_snapshots
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION guard_financial_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE p payment_attempts%ROWTYPE; e payment_events%ROWTYPE; v payment_reversals%ROWTYPE;
    c cash_receipts%ROWTYPE; expected_amount numeric; source_booking uuid; source_time timestamptz;
BEGIN
    IF NEW.cash_receipt_id IS NOT NULL THEN
        SELECT * INTO STRICT c FROM cash_receipts WHERE id=NEW.cash_receipt_id;
        source_booking:=c.booking_id; expected_amount:=c.amount; source_time:=c.collected_at;
        NEW.environment:=c.environment; NEW.payment_method:='CASH';
    ELSE
        SELECT * INTO STRICT p FROM payment_attempts WHERE id=NEW.payment_attempt_id;
        source_booking:=p.booking_id; NEW.environment:=p.provider_environment; NEW.payment_method:=p.payment_method;
        IF NEW.kind='COLLECTION' THEN
            SELECT * INTO STRICT e FROM payment_events WHERE id=NEW.payment_event_id;
            IF e.payment_attempt_id<>p.id OR e.verification_status<>'VERIFIED' OR e.reported_status<>'SUCCESS'
              OR p.status<>'SUCCESS' OR p.provider_reference IS NULL OR btrim(p.provider_reference)=''
              OR e.reported_reference IS DISTINCT FROM p.provider_reference
              OR e.reported_amount IS DISTINCT FROM p.provider_amount OR e.reported_currency IS DISTINCT FROM p.provider_currency THEN
              RAISE EXCEPTION 'Collection source is not verified captured payment'; END IF;
            expected_amount:=p.amount; source_time:=e.provider_occurred_at;
        ELSE
            SELECT * INTO STRICT v FROM payment_reversals WHERE id=NEW.reversal_id;
            IF v.payment_attempt_id<>p.id OR v.operation_type<>'REFUND' OR v.status<>'SUCCESS'
              OR v.verified_at IS NULL OR v.verification_evidence IS NULL THEN RAISE EXCEPTION 'Refund source lacks verified completion'; END IF;
            source_time:=v.provider_occurred_at;
            IF v.refund_request_id IS NOT NULL THEN
                IF NOT EXISTS(SELECT 1 FROM refund_requests WHERE id=v.refund_request_id AND status='COMPLETED') THEN
                    RAISE EXCEPTION 'Customer refund source requires consistent local completion'; END IF;
                SELECT amount INTO expected_amount FROM refund_requests WHERE id=v.refund_request_id;
            ELSE expected_amount:=round(v.amount/p.exchange_rate,2); END IF;
        END IF;
    END IF;
    IF NEW.booking_id<>source_booking OR NEW.amount_vnd<>expected_amount OR source_time IS NULL
      OR NEW.occurred_at IS DISTINCT FROM source_time THEN RAISE EXCEPTION 'Preserve original VND and trusted transaction occurrence'; END IF;
    SELECT h.cinema_id INTO NEW.cinema_id FROM bookings b JOIN showtimes s ON s.id=b.showtime_id
      JOIN halls h ON h.id=s.hall_id WHERE b.id=source_booking;
    NEW.verified_at:=CASE WHEN NEW.cash_receipt_id IS NOT NULL THEN c.collected_at
      WHEN NEW.kind='REFUND' THEN v.verified_at ELSE coalesce(e.processed_at,NEW.verified_at) END;
    NEW.recorded_at:=clock_timestamp(); RETURN NEW;
END $$;
CREATE TRIGGER guard_financial_source BEFORE INSERT ON financial_events FOR EACH ROW EXECUTE FUNCTION guard_financial_source();

CREATE FUNCTION allocate_report_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE report text; source_month date; posting_month date; source_day date; value numeric;
    comp text; previous_input external_report_inputs%ROWTYPE;
BEGIN
    -- Stable lock order also used by finalization; no partial cutoff/source race.
    FOREACH report IN ARRAY ARRAY['BM22','BM23'] LOOP
        PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||report,0));
        IF TG_TABLE_NAME='financial_events' THEN
            IF NEW.environment<>'LIVE' OR NEW.payment_method='FAKE' THEN CONTINUE; END IF;
            IF report='BM22' THEN source_day:=(NEW.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
            ELSE SELECT (s.starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date INTO source_day
                FROM showtimes s JOIN bookings b ON b.showtime_id=s.id WHERE b.id=NEW.booking_id; END IF;
            value:=NEW.amount_vnd*CASE WHEN NEW.kind='REFUND' THEN -1 ELSE 1 END;
            comp:=CASE WHEN report='BM23' THEN 'A' ELSE NEW.kind END;
        ELSE
            IF report<>'BM23' THEN CONTINUE; END IF;
            source_day:=NEW.occurred_on; value:=NEW.amount_vnd; comp:=NEW.component;
            IF NEW.supersedes_id IS NOT NULL THEN
                SELECT * INTO STRICT previous_input FROM external_report_inputs WHERE id=NEW.supersedes_id;
                value:=value-previous_input.amount_vnd;
            END IF;
        END IF;
        source_month:=date_trunc('month',source_day)::date; posting_month:=source_month;
        WHILE EXISTS(SELECT 1 FROM report_periods WHERE report_kind=report AND cinema_id=NEW.cinema_id
          AND month=posting_month AND closed_at IS NOT NULL) LOOP posting_month:=(posting_month+interval '1 month')::date; END LOOP;
        INSERT INTO report_periods(report_kind,cinema_id,month) VALUES(report,NEW.cinema_id,posting_month) ON CONFLICT DO NOTHING;
        INSERT INTO report_allocations(report_kind,cinema_id,financial_event_id,external_input_id,component,
          original_month,recognition_month,effective_on,amount_vnd,adjustment_reason)
        VALUES(report,NEW.cinema_id,CASE WHEN TG_TABLE_NAME='financial_events' THEN NEW.id END,
          CASE WHEN TG_TABLE_NAME='external_report_inputs' THEN NEW.id END,comp,source_month,posting_month,
          CASE WHEN posting_month=source_month THEN source_day ELSE posting_month END,value,
          CASE WHEN posting_month<>source_month THEN 'Source period closed; adjustment in next open period' END);
    END LOOP;
    RETURN NEW;
END $$;
CREATE TRIGGER allocate_financial_source AFTER INSERT ON financial_events FOR EACH ROW EXECUTE FUNCTION allocate_report_source();
CREATE TRIGGER allocate_external_input AFTER INSERT ON external_report_inputs FOR EACH ROW EXECUTE FUNCTION allocate_report_source();

CREATE FUNCTION guard_external_input() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE prior external_report_inputs%ROWTYPE;
BEGIN
    PERFORM require_actor(NEW.recorded_by,'ADMIN');
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:BM23',0));
    IF NEW.supersedes_id IS NOT NULL THEN
        SELECT * INTO STRICT prior FROM external_report_inputs WHERE id=NEW.supersedes_id;
        IF (NEW.cinema_id,NEW.source_key,NEW.component,NEW.occurred_on,NEW.revision)
          IS DISTINCT FROM (prior.cinema_id,prior.source_key,prior.component,prior.occurred_on,prior.revision+1) THEN
          RAISE EXCEPTION 'Input revision must retain source identity/period and increment once'; END IF;
    END IF;
    NEW.recorded_at:=clock_timestamp(); RETURN NEW;
END $$;
CREATE TRIGGER guard_external_input BEFORE INSERT ON external_report_inputs FOR EACH ROW EXECUTE FUNCTION guard_external_input();

CREATE FUNCTION guard_report_allocation() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE f financial_events%ROWTYPE; i external_report_inputs%ROWTYPE; expected_amount numeric;
    expected_component text; source_day date; target_month date;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||NEW.report_kind,0));
    IF NEW.financial_event_id IS NOT NULL THEN
        SELECT * INTO STRICT f FROM financial_events WHERE id=NEW.financial_event_id;
        IF f.environment<>'LIVE' OR f.payment_method='FAKE' OR f.cinema_id<>NEW.cinema_id THEN
            RAISE EXCEPTION 'Actual allocation requires matching live source'; END IF;
        expected_amount:=f.amount_vnd*CASE WHEN f.kind='REFUND' THEN -1 ELSE 1 END;
        expected_component:=CASE WHEN NEW.report_kind='BM23' THEN 'A' ELSE f.kind END;
        IF NEW.report_kind='BM22' THEN source_day:=(f.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
        ELSE SELECT (s.starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date INTO source_day
          FROM bookings b JOIN showtimes s ON s.id=b.showtime_id WHERE b.id=f.booking_id; END IF;
    ELSE
        SELECT * INTO STRICT i FROM external_report_inputs WHERE id=NEW.external_input_id;
        IF NEW.report_kind<>'BM23' OR i.cinema_id<>NEW.cinema_id THEN RAISE EXCEPTION 'External inputs belong to BM23/source Cinema'; END IF;
        expected_amount:=i.amount_vnd-coalesce((SELECT amount_vnd FROM external_report_inputs WHERE id=i.supersedes_id),0);
        expected_component:=i.component; source_day:=i.occurred_on;
    END IF;
    target_month:=date_trunc('month',source_day)::date;
    IF NEW.original_month<>target_month OR NEW.amount_vnd<>expected_amount OR NEW.component<>expected_component THEN
        RAISE EXCEPTION 'Allocation must retain exact source basis, component and amount'; END IF;
    WHILE EXISTS(SELECT 1 FROM report_periods WHERE report_kind=NEW.report_kind AND cinema_id=NEW.cinema_id
      AND month=target_month AND closed_at IS NOT NULL) LOOP target_month:=(target_month+interval '1 month')::date; END LOOP;
    IF NEW.recognition_month<>target_month OR NEW.effective_on<>
      (CASE WHEN NEW.original_month=target_month THEN source_day ELSE target_month END) THEN
        RAISE EXCEPTION 'Late adjustment uses first day of the next open period, retaining source date separately'; END IF;
    IF EXISTS(SELECT 1 FROM report_periods WHERE report_kind=NEW.report_kind AND cinema_id=NEW.cinema_id
      AND month=NEW.recognition_month AND closed_at IS NOT NULL) THEN RAISE EXCEPTION 'Closed recognition period is immutable'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_report_allocation BEFORE INSERT ON report_allocations FOR EACH ROW EXECUTE FUNCTION guard_report_allocation();

CREATE FUNCTION guard_closed_period() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Report period history is retained'; END IF;
    IF TG_OP='INSERT' THEN
        IF NEW.closed_at IS NOT NULL THEN RAISE EXCEPTION 'New report periods start open'; END IF;
        RETURN NEW;
    END IF;
    IF (NEW.report_kind,NEW.cinema_id,NEW.month) IS DISTINCT FROM (OLD.report_kind,OLD.cinema_id,OLD.month) OR
      (OLD.closed_at IS NOT NULL AND NEW IS DISTINCT FROM OLD) THEN RAISE EXCEPTION 'Closed period cannot be rewritten/reopened'; END IF;
    IF NEW.closed_at IS NOT NULL AND NOT EXISTS(SELECT 1 FROM report_snapshots WHERE report_kind=NEW.report_kind
      AND cinema_id=NEW.cinema_id AND month=NEW.month AND closed_at=NEW.closed_at) THEN
      RAISE EXCEPTION 'Closing requires its immutable snapshot'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_closed_period BEFORE INSERT OR UPDATE OR DELETE ON report_periods FOR EACH ROW EXECUTE FUNCTION guard_closed_period();

CREATE FUNCTION close_report_month(p_admin uuid,p_cinema uuid,p_kind text,p_month date) RETURNS uuid
LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE snapshot_id uuid; cutoff_at timestamptz; totals jsonb; manifest jsonb; missing integer;
    a numeric; b numeric; d numeric; e numeric; g numeric; gross numeric; refunds numeric; orders bigint;
BEGIN
    PERFORM require_actor(p_admin,'ADMIN');
    IF p_kind NOT IN ('BM22','BM23') OR extract(day FROM p_month)<>1 OR
      p_month>=date_trunc('month',clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date THEN
      RAISE EXCEPTION 'Only an ended calendar month can close'; END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||p_kind,0));
    INSERT INTO report_periods VALUES(p_kind,p_cinema,p_month,NULL) ON CONFLICT DO NOTHING;
    IF EXISTS(SELECT 1 FROM report_periods WHERE report_kind=p_kind AND cinema_id=p_cinema AND month=p_month AND closed_at IS NOT NULL) THEN
      RAISE EXCEPTION 'Month already closed; preserve its snapshot'; END IF;
    IF EXISTS(SELECT 1 FROM bookings x JOIN showtimes s ON s.id=x.showtime_id JOIN halls h ON h.id=s.hall_id
      WHERE h.cinema_id=p_cinema AND
      ((p_kind='BM23' AND date_trunc('month',s.starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date=p_month) OR
       (p_kind='BM22' AND x.created_at<((p_month+interval '1 month')::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh')))
      AND (EXISTS(SELECT 1 FROM payment_attempts p WHERE p.booking_id=x.id AND p.status IN ('CREATED','PENDING','UNKNOWN')) OR
        EXISTS(SELECT 1 FROM refund_requests r WHERE r.booking_id=x.id AND r.status NOT IN ('COMPLETED','REJECTED','CLOSED_FAILED')) OR
        EXISTS(SELECT 1 FROM payment_reversals v JOIN payment_attempts p ON p.id=v.payment_attempt_id WHERE p.booking_id=x.id
          AND v.status IN ('REQUESTED','PENDING','UNKNOWN')) OR
        EXISTS(SELECT 1 FROM payment_attempts p WHERE p.booking_id=x.id AND p.status='SUCCESS' AND p.provider_environment='LIVE'
          AND NOT EXISTS(SELECT 1 FROM financial_events f WHERE f.payment_attempt_id=p.id AND f.kind='COLLECTION')) OR
        EXISTS(SELECT 1 FROM cash_receipts c WHERE c.booking_id=x.id AND c.environment='LIVE'
          AND NOT EXISTS(SELECT 1 FROM financial_events f WHERE f.cash_receipt_id=c.id)) OR
        EXISTS(SELECT 1 FROM payment_reversals v JOIN payment_attempts p ON p.id=v.payment_attempt_id
          WHERE p.booking_id=x.id AND p.provider_environment='LIVE' AND v.operation_type='REFUND' AND v.status='SUCCESS'
          AND NOT EXISTS(SELECT 1 FROM financial_events f WHERE f.reversal_id=v.id)))) THEN
      RAISE EXCEPTION 'Related payment/refund evidence is unresolved or missing source recognition'; END IF;
    IF p_kind='BM23' THEN
        SELECT count(*) INTO missing FROM unnest(ARRAY['B','D','E','G1','G2','G3','G4']) required(component)
        WHERE NOT EXISTS(SELECT 1 FROM external_report_inputs i WHERE i.cinema_id=p_cinema AND i.component=required.component
          AND date_trunc('month',i.occurred_on)::date=p_month);
        IF missing>0 THEN RAISE EXCEPTION 'Missing external inputs are not zero'; END IF;
    END IF;
    cutoff_at:=clock_timestamp();
    SELECT coalesce(jsonb_agg(id ORDER BY id),'[]') INTO manifest FROM report_allocations
      WHERE report_kind=p_kind AND cinema_id=p_cinema AND recognition_month=p_month;
    IF p_kind='BM22' THEN
        SELECT coalesce(sum(r.amount_vnd) FILTER(WHERE component='COLLECTION'),0),
          -coalesce(sum(r.amount_vnd) FILTER(WHERE component='REFUND'),0),
          count(DISTINCT f.booking_id) FILTER(WHERE component='COLLECTION') INTO gross,refunds,orders
        FROM report_allocations r JOIN financial_events f ON f.id=r.financial_event_id
        WHERE r.report_kind=p_kind AND r.cinema_id=p_cinema AND r.recognition_month=p_month;
        totals:=jsonb_build_object('gross',gross,'refunds',refunds,'net',gross-refunds,'paid_orders',orders,
          'average_collected_order',CASE WHEN orders=0 THEN 0 ELSE gross/orders END,'currency','VND');
    ELSE
        SELECT coalesce(sum(amount_vnd) FILTER(WHERE component='A'),0),coalesce(sum(amount_vnd) FILTER(WHERE component='B'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='D'),0),coalesce(sum(amount_vnd) FILTER(WHERE component='E'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component IN ('G1','G2','G3','G4')),0) INTO a,b,d,e,g
        FROM report_allocations WHERE report_kind=p_kind AND cinema_id=p_cinema AND recognition_month=p_month;
        totals:=jsonb_build_object('A',a,'B',b,'C',a+b,'D',d,'E',e,'F',a+b-d-e,'G',g,'I',a+b-d-e-g,'currency','VND');
    END IF;
    INSERT INTO report_snapshots(report_kind,cinema_id,month,version,cutoff,filters,results,source_manifest,closed_by,closed_at)
    VALUES(p_kind,p_cinema,p_month,1,cutoff_at,jsonb_build_object('cinema',p_cinema,'month',p_month,'timezone','Asia/Ho_Chi_Minh'),
      totals,manifest,p_admin,cutoff_at) RETURNING id INTO snapshot_id;
    UPDATE report_periods SET closed_at=cutoff_at WHERE report_kind=p_kind AND cinema_id=p_cinema AND month=p_month;
    RETURN snapshot_id;
END $$;

CREATE VIEW actual_movie_admissions AS
SELECT s.movie_id,h.cinema_id,l.id AS admission_id,l.scanned_at,l.admitted_count
FROM ticket_validation_logs l JOIN tickets t ON t.id=l.ticket_id JOIN bookings b ON b.id=t.booking_id
JOIN showtimes s ON s.id=b.showtime_id JOIN halls h ON h.id=s.hall_id
WHERE l.result='ACCEPTED' AND EXISTS(SELECT 1 FROM financial_events f WHERE f.booking_id=b.id AND f.kind='COLLECTION'
    AND f.environment='LIVE' AND f.payment_method<>'FAKE');

CREATE TABLE transaction_retention (
    booking_id uuid PRIMARY KEY REFERENCES bookings(id),
    last_business_activity_at timestamptz NOT NULL, last_intentional_access_at timestamptz NOT NULL,
    tracking_baseline_at timestamptz NOT NULL, source_version bigint NOT NULL DEFAULT 1 CHECK(source_version>0),
    provenance text NOT NULL CHECK(provenance IN ('MIGRATION_BASELINE','CAPTURED'))
);
-- Establish a baseline; never infer a year of non-access from missing old telemetry.
INSERT INTO transaction_retention SELECT id,clock_timestamp(),clock_timestamp(),clock_timestamp(),1,'MIGRATION_BASELINE' FROM bookings;
CREATE TABLE transaction_access_audit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, booking_id uuid NOT NULL REFERENCES bookings(id),
    actor_id uuid NOT NULL REFERENCES users(id), purpose text NOT NULL CHECK(purpose IN ('DETAIL','DETAIL_EXPORT')),
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER access_audit_history BEFORE UPDATE OR DELETE ON transaction_access_audit FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE FUNCTION record_intentional_access(p_actor uuid,p_booking uuid,p_purpose text) RETURNS void
LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM users u JOIN bookings b ON b.id=p_booking WHERE u.id=p_actor AND u.status='ACTIVE'
      AND (u.role='ADMIN' OR (u.role='CUSTOMER' AND b.customer_id=u.id) OR
        (u.role='CINEMA_STAFF' AND b.channel='COUNTER' AND EXISTS(SELECT 1 FROM staff_cinema_assignments a
          JOIN halls h ON h.cinema_id=a.cinema_id JOIN showtimes s ON s.hall_id=h.id
          WHERE a.staff_id=u.id AND s.id=b.showtime_id)))) THEN RAISE EXCEPTION 'Unauthorized intentional detail access'; END IF;
    UPDATE transaction_retention SET last_intentional_access_at=clock_timestamp(),source_version=source_version+1 WHERE booking_id=p_booking;
    INSERT INTO transaction_access_audit(booking_id,actor_id,purpose) VALUES(p_booking,p_actor,p_purpose);
END $$;
CREATE FUNCTION track_business_activity() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE key uuid;
BEGIN
    IF TG_OP='UPDATE' AND (to_jsonb(NEW)-'updated_at') IS NOT DISTINCT FROM (to_jsonb(OLD)-'updated_at') THEN RETURN NEW; END IF;
    IF TG_TABLE_NAME='tickets' AND TG_OP='UPDATE' THEN
        IF NEW.admitted_count=OLD.admitted_count AND NEW.used_at IS NOT DISTINCT FROM OLD.used_at THEN RETURN NEW; END IF;
    END IF;
    IF TG_TABLE_NAME='bookings' THEN key:=NEW.id;
    ELSIF TG_TABLE_NAME IN ('payment_events','payment_reversals') THEN
      SELECT booking_id INTO key FROM payment_attempts WHERE id=NEW.payment_attempt_id;
    ELSIF TG_TABLE_NAME='ticket_validation_logs' THEN
      IF NEW.result<>'ACCEPTED' THEN RETURN NEW; END IF;
      SELECT booking_id INTO key FROM tickets WHERE id=NEW.ticket_id;
    ELSE key:=NEW.booking_id; END IF;
    INSERT INTO transaction_retention VALUES(key,clock_timestamp(),clock_timestamp(),clock_timestamp(),1,'CAPTURED')
    ON CONFLICT(booking_id) DO UPDATE SET last_business_activity_at=clock_timestamp(),source_version=transaction_retention.source_version+1;
    RETURN NEW;
END $$;
DO $$ DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['bookings','booking_seats','payment_attempts','payment_events','payment_reversals',
        'cash_receipts','refund_requests','refund_request_seats','tickets','ticket_validation_logs'] LOOP
      EXECUTE format('CREATE TRIGGER retention_activity AFTER INSERT OR UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION track_business_activity()',t);
    END LOOP;
END $$;
CREATE TABLE archive_packages (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), object_uri text NOT NULL UNIQUE CHECK(btrim(object_uri)<>''),
    format_version integer NOT NULL CHECK(format_version>0), encryption_key_reference text NOT NULL CHECK(btrim(encryption_key_reference)<>''),
    sha256 text NOT NULL CHECK(sha256 ~ '^[a-f0-9]{64}$'), manifest jsonb NOT NULL CHECK(jsonb_typeof(manifest)='object'),
    copied_at timestamptz NOT NULL, integrity_verified_at timestamptz, restore_verified_at timestamptz,
    verification_evidence jsonb, created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK(restore_verified_at IS NULL OR (integrity_verified_at IS NOT NULL AND verification_evidence IS NOT NULL))
);
CREATE TABLE transaction_archive_index (
    booking_id uuid PRIMARY KEY REFERENCES bookings(id), package_id uuid NOT NULL REFERENCES archive_packages(id),
    source_version bigint NOT NULL, state text NOT NULL CHECK(state IN ('COPIED','VERIFIED','ARCHIVED')),
    indexed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE archive_retrieval_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), booking_id uuid NOT NULL REFERENCES transaction_archive_index(booking_id),
    requested_by uuid NOT NULL REFERENCES users(id), requested_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    due_at timestamptz NOT NULL DEFAULT(clock_timestamp()+interval '24 hours'),
    operator_reference text, fulfilled_at timestamptz, evidence jsonb,
    CHECK(fulfilled_at IS NULL OR (operator_reference IS NOT NULL AND evidence IS NOT NULL))
);
CREATE TABLE recovery_runs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), kind text NOT NULL CHECK(kind IN ('WEEKLY_BACKUP','MONTHLY_BACKUP','RESTORE_DRILL')),
    operator_reference text NOT NULL, object_uri text, recoverable_cutoff timestamptz NOT NULL,
    started_at timestamptz NOT NULL, finished_at timestamptz, verified_at timestamptz,
    evidence jsonb, status text NOT NULL CHECK(status IN ('STARTED','VERIFIED','FAILED')),
    CHECK(status<>'VERIFIED' OR (verified_at IS NOT NULL AND evidence IS NOT NULL AND finished_at IS NOT NULL))
);
CREATE VIEW eligible_transaction_archives AS
SELECT r.* FROM transaction_retention r JOIN bookings b ON b.id=r.booking_id JOIN showtimes s ON s.id=b.showtime_id
WHERE (clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')>(r.last_business_activity_at AT TIME ZONE 'Asia/Ho_Chi_Minh')+interval '1 year'
  AND (clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')>(r.last_intentional_access_at AT TIME ZONE 'Asia/Ho_Chi_Minh')+interval '1 year'
  AND s.starts_at<clock_timestamp() AND b.status<>'HELD'
  AND NOT EXISTS(SELECT 1 FROM halls h JOIN cinemas c ON c.id=h.cinema_id WHERE h.id=s.hall_id
    AND clock_timestamp()<=s.starts_at+make_interval(mins=>c.check_in_closes_after_minutes))
  AND NOT EXISTS(SELECT 1 FROM payment_attempts p WHERE p.booking_id=b.id AND (p.is_active OR p.status IN ('CREATED','PENDING','UNKNOWN')))
  AND NOT EXISTS(SELECT 1 FROM refund_requests q WHERE q.booking_id=b.id AND q.status NOT IN ('COMPLETED','REJECTED','CLOSED_FAILED'))
  AND NOT EXISTS(SELECT 1 FROM payment_reversals v JOIN payment_attempts p ON p.id=v.payment_attempt_id
    WHERE p.booking_id=b.id AND v.status IN ('REQUESTED','PENDING','UNKNOWN'));
CREATE FUNCTION guard_archive_index() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    PERFORM 1 FROM transaction_retention WHERE booking_id=NEW.booking_id FOR UPDATE;
    IF NOT EXISTS(SELECT 1 FROM eligible_transaction_archives WHERE booking_id=NEW.booking_id AND source_version=NEW.source_version) THEN
      RAISE EXCEPTION 'Archive eligibility/source version changed or evidence is incomplete'; END IF;
    IF NEW.state IN ('VERIFIED','ARCHIVED') AND NOT EXISTS(SELECT 1 FROM archive_packages WHERE id=NEW.package_id
      AND integrity_verified_at IS NOT NULL AND restore_verified_at IS NOT NULL AND verification_evidence IS NOT NULL) THEN
      RAISE EXCEPTION 'Archive requires complete integrity and isolated restore evidence'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_archive_index BEFORE INSERT OR UPDATE ON transaction_archive_index FOR EACH ROW EXECUTE FUNCTION guard_archive_index();
CREATE TRIGGER archive_package_history BEFORE DELETE ON archive_packages FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE TRIGGER archive_index_history BEFORE DELETE ON transaction_archive_index FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION guard_archive_package() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF (NEW.object_uri,NEW.format_version,NEW.encryption_key_reference,NEW.sha256,NEW.manifest,NEW.copied_at)
      IS DISTINCT FROM (OLD.object_uri,OLD.format_version,OLD.encryption_key_reference,OLD.sha256,OLD.manifest,OLD.copied_at)
      OR (OLD.restore_verified_at IS NOT NULL AND NEW IS DISTINCT FROM OLD) THEN
      RAISE EXCEPTION 'Archive package identity/content and completed verification are immutable'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_archive_package BEFORE UPDATE ON archive_packages FOR EACH ROW EXECUTE FUNCTION guard_archive_package();
CREATE FUNCTION guard_archive_retrieval() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF TG_OP='INSERT' THEN
        PERFORM require_actor(NEW.requested_by,'ADMIN');
        NEW.requested_at:=clock_timestamp(); NEW.due_at:=NEW.requested_at+interval '24 hours';
        IF NEW.fulfilled_at IS NOT NULL THEN RAISE EXCEPTION 'Retrieval starts as an unfulfilled Admin request'; END IF;
    ELSIF (NEW.booking_id,NEW.requested_by,NEW.requested_at,NEW.due_at)
      IS DISTINCT FROM (OLD.booking_id,OLD.requested_by,OLD.requested_at,OLD.due_at) OR
      (OLD.fulfilled_at IS NOT NULL AND NEW IS DISTINCT FROM OLD) THEN
      RAISE EXCEPTION 'Retrieval request and fulfillment evidence are immutable'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_archive_retrieval BEFORE INSERT OR UPDATE ON archive_retrieval_requests FOR EACH ROW EXECUTE FUNCTION guard_archive_retrieval();
ALTER VIEW actual_movie_admissions SET(security_invoker=true);
ALTER VIEW eligible_transaction_archives SET(security_invoker=true);

-- No purge/backup scheduler/storage credentials are implemented by SQL.
-- Shared identity/master/stub rows and historical FK protections remain intact.
DO $$ DECLARE t text; r text;
BEGIN
    FOREACH t IN ARRAY ARRAY['financial_events','external_report_inputs','report_periods','report_allocations','report_snapshots',
      'transaction_retention','transaction_access_audit','archive_packages','transaction_archive_index','archive_retrieval_requests','recovery_runs'] LOOP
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
COMMIT;

-- ===== V6__finite_settings_timestamps.sql =====
-- G1 technical representation: PostgreSQL infinity is not an API timestamp.
-- Apply after the installed V3-V5 bundle; never replay V1-V5 on that database.
-- No backfill: V3 already captured legacy 10/10/15 plus the explicitly marked
-- one-time refund transition 180. Preserve every existing snapshot and deadline.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '120s';
SET LOCAL search_path = movie_app, extensions, public;

ALTER TABLE system_setting_versions ADD CONSTRAINT settings_finite_effective_at
    CHECK (isfinite(effective_at));
ALTER TABLE bookings ADD CONSTRAINT booking_finite_hold_times
    CHECK (isfinite(hold_started_at) AND isfinite(hold_expires_at));
ALTER TABLE showtimes ADD CONSTRAINT showtime_finite_schedule_times
    CHECK (isfinite(starts_at) AND isfinite(ends_at) AND isfinite(buffer_ends_at));

-- Existing numeric-domain checks reject nonintegral/unrepresentable settings.
-- Existing trigger arithmetic raises timestamp-out-of-range and aborts the
-- complete creation transaction. Do not suppress, truncate or clamp that error.
COMMIT;

-- ===== V7__email_change_operations.sql =====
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

-- ===== V8__catalog_time_and_archived_screening_guards.sql =====
-- G3: preserve applied V1-V7 and their data; tighten the existing Catalog rules.
BEGIN;

-- Runs after prepare_showtime alphabetically. The existing preparation has
-- already acquired Movie/Hall/template locks in its established order.
-- Any failure rolls back its Hall-lock/settings side effects as well.
CREATE FUNCTION movie_app.validate_new_showtime_movie() RETURNS trigger
LANGUAGE plpgsql SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM movies WHERE id=NEW.movie_id AND status='ARCHIVED') THEN
        RAISE EXCEPTION 'Archived Movie cannot receive any new Showtime';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER validate_new_showtime_movie BEFORE INSERT ON movie_app.showtimes
FOR EACH ROW EXECUTE FUNCTION movie_app.validate_new_showtime_movie();
REVOKE ALL ON FUNCTION movie_app.validate_new_showtime_movie() FROM PUBLIC;

CREATE OR REPLACE FUNCTION movie_app.guard_movie_changes() RETURNS trigger
LANGUAGE plpgsql SET search_path=movie_app,pg_temp AS $$
DECLARE effective_now timestamptz:=clock_timestamp();
BEGIN
    IF NEW.status='ARCHIVED' AND EXISTS(
        SELECT 1 FROM showtimes WHERE movie_id=NEW.id AND starts_at>effective_now AND status<>'REMOVED'
    ) THEN RAISE EXCEPTION 'Cannot archive a Movie with future Showtimes'; END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION movie_app.refresh_future_duration() RETURNS trigger
LANGUAGE plpgsql SET search_path=movie_app,pg_temp AS $$
DECLARE effective_now timestamptz:=clock_timestamp();
BEGIN
    IF NEW.duration_minutes<>OLD.duration_minutes THEN
        UPDATE showtimes SET ends_at=starts_at+make_interval(mins=>NEW.duration_minutes)
        WHERE movie_id=NEW.id AND starts_at>effective_now AND status<>'REMOVED';
    END IF;
    RETURN NEW;
END $$;
COMMIT;

-- ===== V9__showtime_versions_and_unused_inventory.sql =====
-- G4 Scheduling CRUD support. Apply once after V8; retain all existing rows.
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='120s';

ALTER TABLE movie_app.showtimes ADD COLUMN version bigint NOT NULL DEFAULT 1 CHECK(version>0);
CREATE FUNCTION movie_app.version_showtime() RETURNS trigger
LANGUAGE plpgsql SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF NEW.version IS DISTINCT FROM OLD.version THEN RAISE EXCEPTION 'Showtime version is server controlled'; END IF;
    IF (NEW.movie_id,NEW.hall_id,NEW.starts_at,NEW.ends_at,NEW.buffer_ends_at,NEW.base_price,NEW.currency,NEW.status)
       IS DISTINCT FROM (OLD.movie_id,OLD.hall_id,OLD.starts_at,OLD.ends_at,OLD.buffer_ends_at,OLD.base_price,OLD.currency,OLD.status) THEN
        NEW.version:=OLD.version+1;
        NEW.updated_at:=clock_timestamp();
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER version_showtime BEFORE UPDATE ON movie_app.showtimes
FOR EACH ROW EXECUTE FUNCTION movie_app.version_showtime();
REVOKE ALL ON FUNCTION movie_app.version_showtime() FROM PUBLIC;

-- Only unused allocations may be rebuilt for a Hall move. Physical seats and
-- their Hall's lifetime layout lock are unaffected. A Booking's seat history
-- (including expired attempts) remains protected by this guard and the FKs.
CREATE FUNCTION movie_app.guard_unused_inventory_delete() RETURNS trigger
LANGUAGE plpgsql SET search_path=movie_app,pg_temp AS $$
BEGIN
    PERFORM 1 FROM showtimes WHERE id=OLD.showtime_id FOR UPDATE;
    IF OLD.state<>'AVAILABLE' OR EXISTS(SELECT 1 FROM bookings WHERE showtime_id=OLD.showtime_id) THEN
        RAISE EXCEPTION 'Inventory with Booking history cannot be deleted';
    END IF;
    RETURN OLD;
END $$;
DROP TRIGGER seat_inventory_history ON movie_app.showtime_seats;
CREATE TRIGGER seat_inventory_history BEFORE DELETE ON movie_app.showtime_seats
FOR EACH ROW EXECUTE FUNCTION movie_app.guard_unused_inventory_delete();
REVOKE ALL ON FUNCTION movie_app.guard_unused_inventory_delete() FROM PUBLIC;
COMMIT;

-- ===== V10__showtime_purchase_serialization.sql =====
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

-- ===== V11__screening_revision_references.sql =====
-- Preserve required Movie/Hall references of an older captured revision even
-- after the current, unpurchased schedule changes to another Movie or Hall.
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='120s';
ALTER TABLE movie_app.showtime_revisions
 ADD COLUMN movie_id uuid GENERATED ALWAYS AS ((definition->>'movie_id')::uuid) STORED NOT NULL REFERENCES movie_app.movies(id),
 ADD COLUMN hall_id uuid GENERATED ALWAYS AS ((definition->>'hall_id')::uuid) STORED NOT NULL REFERENCES movie_app.halls(id);
CREATE INDEX screening_revisions_movie ON movie_app.showtime_revisions(movie_id);
CREATE INDEX screening_revisions_hall ON movie_app.showtime_revisions(hall_id);
COMMIT;

-- ===== V12__payment_dispatch_evidence.sql =====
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

-- ===== V13__original_vnd_system_reversal.sql =====
-- A complete provider refund reverses the original collection, not a second FX conversion.
BEGIN;
SET LOCAL search_path=movie_app,pg_temp;
CREATE OR REPLACE FUNCTION guard_financial_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE p payment_attempts%ROWTYPE; e payment_events%ROWTYPE; v payment_reversals%ROWTYPE;
    c cash_receipts%ROWTYPE; expected_amount numeric; source_booking uuid; source_time timestamptz;
BEGIN
    IF NEW.cash_receipt_id IS NOT NULL THEN
        SELECT * INTO STRICT c FROM cash_receipts WHERE id=NEW.cash_receipt_id;
        source_booking:=c.booking_id; expected_amount:=c.amount; source_time:=c.collected_at;
        NEW.environment:=c.environment; NEW.payment_method:='CASH';
    ELSE
        SELECT * INTO STRICT p FROM payment_attempts WHERE id=NEW.payment_attempt_id;
        source_booking:=p.booking_id; NEW.environment:=p.provider_environment; NEW.payment_method:=p.payment_method;
        IF NEW.kind='COLLECTION' THEN
            SELECT * INTO STRICT e FROM payment_events WHERE id=NEW.payment_event_id;
            IF e.payment_attempt_id<>p.id OR e.verification_status<>'VERIFIED' OR e.reported_status<>'SUCCESS'
              OR p.status<>'SUCCESS' OR p.provider_reference IS NULL OR btrim(p.provider_reference)=''
              OR e.reported_reference IS DISTINCT FROM p.provider_reference
              OR e.reported_amount IS DISTINCT FROM p.provider_amount OR e.reported_currency IS DISTINCT FROM p.provider_currency THEN
              RAISE EXCEPTION 'Collection source is not verified captured payment'; END IF;
            expected_amount:=p.amount; source_time:=e.provider_occurred_at;
        ELSE
            SELECT * INTO STRICT v FROM payment_reversals WHERE id=NEW.reversal_id;
            IF v.payment_attempt_id<>p.id OR v.operation_type<>'REFUND' OR v.status<>'SUCCESS'
              OR v.verified_at IS NULL OR v.verification_evidence IS NULL THEN RAISE EXCEPTION 'Refund source lacks verified completion'; END IF;
            source_time:=v.provider_occurred_at;
            IF v.refund_request_id IS NOT NULL THEN
                IF NOT EXISTS(SELECT 1 FROM refund_requests WHERE id=v.refund_request_id AND status='COMPLETED') THEN
                    RAISE EXCEPTION 'Customer refund source requires consistent local completion'; END IF;
                SELECT amount INTO expected_amount FROM refund_requests WHERE id=v.refund_request_id;
            ELSIF v.amount=p.provider_amount THEN expected_amount:=p.amount;
            ELSE expected_amount:=round(v.amount/p.exchange_rate,2); END IF;
        END IF;
    END IF;
    IF NEW.booking_id<>source_booking OR NEW.amount_vnd<>expected_amount OR source_time IS NULL
      OR NEW.occurred_at IS DISTINCT FROM source_time THEN RAISE EXCEPTION 'Preserve original VND and trusted transaction occurrence'; END IF;
    SELECT h.cinema_id INTO NEW.cinema_id FROM bookings b JOIN showtimes s ON s.id=b.showtime_id
      JOIN halls h ON h.id=s.hall_id WHERE b.id=source_booking;
    NEW.verified_at:=CASE WHEN NEW.cash_receipt_id IS NOT NULL THEN c.collected_at
      WHEN NEW.kind='REFUND' THEN v.verified_at ELSE coalesce(e.processed_at,NEW.verified_at) END;
    NEW.recorded_at:=clock_timestamp(); RETURN NEW;
END $$;
COMMIT;

-- ===== V14__check_in_receipt_remaining_admissions.sql =====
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

-- ===== V15__counter_cinema_and_whole_group.sql =====
BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

ALTER TABLE bookings ADD COLUMN counter_cinema_id uuid REFERENCES cinemas(id);

-- Scope comes from the original screening, never today's assignment or Hall.
DO $$
DECLARE touch_mode "char";
BEGIN
    SELECT tgenabled INTO touch_mode FROM pg_trigger
    WHERE tgrelid='movie_app.bookings'::regclass AND tgname='touch_updated_at' AND NOT tgisinternal;
    IF touch_mode IS NOT NULL THEN
        ALTER TABLE bookings DISABLE TRIGGER touch_updated_at;
    END IF;
    UPDATE bookings b SET counter_cinema_id=h.cinema_id
    FROM booking_screening_revisions br
    JOIN showtime_revisions sr ON sr.showtime_id=br.showtime_id AND sr.version=br.version
    JOIN halls h ON h.id=sr.hall_id
    WHERE br.booking_id=b.id AND b.channel='COUNTER';
    CASE touch_mode
        WHEN 'O' THEN ALTER TABLE bookings ENABLE TRIGGER touch_updated_at;
        WHEN 'A' THEN ALTER TABLE bookings ENABLE ALWAYS TRIGGER touch_updated_at;
        WHEN 'R' THEN ALTER TABLE bookings ENABLE REPLICA TRIGGER touch_updated_at;
        ELSE NULL;
    END CASE;
END $$;
SET CONSTRAINTS ALL IMMEDIATE;
SET CONSTRAINTS ALL DEFERRED;

ALTER TABLE bookings ADD CHECK ((channel='COUNTER')=(counter_cinema_id IS NOT NULL));
CREATE INDEX counter_bookings_by_cinema ON bookings(counter_cinema_id, created_at DESC, id DESC)
    WHERE channel='COUNTER';

CREATE FUNCTION capture_counter_cinema() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF TG_OP='INSERT' AND NEW.channel='COUNTER' THEN
        SELECT h.cinema_id INTO STRICT NEW.counter_cinema_id
        FROM showtimes s JOIN halls h ON h.id=s.hall_id WHERE s.id=NEW.showtime_id;
    ELSIF TG_OP='UPDATE' AND NEW.counter_cinema_id IS DISTINCT FROM OLD.counter_cinema_id THEN
        RAISE EXCEPTION 'Original Counter Booking Cinema is immutable';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER capture_counter_cinema BEFORE INSERT OR UPDATE ON bookings
    FOR EACH ROW EXECUTE FUNCTION capture_counter_cinema();

CREATE FUNCTION require_cash_completion() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM bookings WHERE id=NEW.booking_id AND status='CONFIRMED') THEN
        RAISE EXCEPTION 'Cash receipt and completed purchase must commit together';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER cash_requires_completion AFTER INSERT ON cash_receipts
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_cash_completion();

CREATE FUNCTION guard_counter_admission() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF NEW.result='ACCEPTED' AND EXISTS(
        SELECT 1 FROM tickets t JOIN bookings b ON b.id=t.booking_id
        WHERE t.id=NEW.ticket_id AND b.channel='COUNTER' AND NEW.admitted_count<>b.seat_count
    ) THEN RAISE EXCEPTION 'Counter admission requires the whole purchased group'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_counter_admission BEFORE INSERT ON ticket_validation_logs
    FOR EACH ROW EXECUTE FUNCTION guard_counter_admission();

CREATE OR REPLACE FUNCTION guard_financial_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE p payment_attempts%ROWTYPE; e payment_events%ROWTYPE; v payment_reversals%ROWTYPE;
    c cash_receipts%ROWTYPE; expected_amount numeric; source_booking uuid; source_time timestamptz;
BEGIN
    IF NEW.cash_receipt_id IS NOT NULL THEN
        SELECT * INTO STRICT c FROM cash_receipts WHERE id=NEW.cash_receipt_id;
        source_booking:=c.booking_id; expected_amount:=c.amount; source_time:=c.collected_at;
        NEW.environment:=c.environment; NEW.payment_method:='CASH';
    ELSE
        SELECT * INTO STRICT p FROM payment_attempts WHERE id=NEW.payment_attempt_id;
        source_booking:=p.booking_id; NEW.environment:=p.provider_environment; NEW.payment_method:=p.payment_method;
        IF NEW.kind='COLLECTION' THEN
            SELECT * INTO STRICT e FROM payment_events WHERE id=NEW.payment_event_id;
            IF e.payment_attempt_id<>p.id OR e.verification_status<>'VERIFIED' OR e.reported_status<>'SUCCESS'
              OR p.status<>'SUCCESS' OR p.provider_reference IS NULL OR btrim(p.provider_reference)=''
              OR e.reported_reference IS DISTINCT FROM p.provider_reference
              OR e.reported_amount IS DISTINCT FROM p.provider_amount OR e.reported_currency IS DISTINCT FROM p.provider_currency THEN
              RAISE EXCEPTION 'Collection source is not verified captured payment'; END IF;
            expected_amount:=p.amount; source_time:=e.provider_occurred_at;
        ELSE
            SELECT * INTO STRICT v FROM payment_reversals WHERE id=NEW.reversal_id;
            IF v.payment_attempt_id<>p.id OR v.operation_type<>'REFUND' OR v.status<>'SUCCESS'
              OR v.verified_at IS NULL OR v.verification_evidence IS NULL THEN RAISE EXCEPTION 'Refund source lacks verified completion'; END IF;
            source_time:=v.provider_occurred_at;
            IF v.refund_request_id IS NOT NULL THEN
                IF NOT EXISTS(SELECT 1 FROM refund_requests WHERE id=v.refund_request_id AND status='COMPLETED') THEN
                    RAISE EXCEPTION 'Customer refund source requires consistent local completion'; END IF;
                SELECT amount INTO expected_amount FROM refund_requests WHERE id=v.refund_request_id;
            ELSIF v.amount=p.provider_amount THEN expected_amount:=p.amount;
            ELSE expected_amount:=round(v.amount/p.exchange_rate,2); END IF;
        END IF;
    END IF;
    IF NEW.booking_id<>source_booking OR NEW.amount_vnd<>expected_amount OR source_time IS NULL
      OR NEW.occurred_at IS DISTINCT FROM source_time THEN RAISE EXCEPTION 'Preserve original VND and trusted transaction occurrence'; END IF;
    SELECT coalesce(b.counter_cinema_id,h.cinema_id) INTO NEW.cinema_id FROM bookings b JOIN showtimes s ON s.id=b.showtime_id
      JOIN halls h ON h.id=s.hall_id WHERE b.id=source_booking;
    NEW.verified_at:=CASE WHEN NEW.cash_receipt_id IS NOT NULL THEN c.collected_at
      WHEN NEW.kind='REFUND' THEN v.verified_at ELSE coalesce(e.processed_at,NEW.verified_at) END;
    NEW.recorded_at:=clock_timestamp(); RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION capture_counter_cinema(), require_cash_completion(), guard_counter_admission() FROM PUBLIC;
COMMIT;

-- ===== V16__customer_refund_dispatch_and_quotes.sql =====
BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

ALTER TABLE refund_requests ADD COLUMN decision_request_id uuid UNIQUE;
ALTER TABLE payment_reversals ADD COLUMN dispatch_started_at timestamptz;

-- Allocate the original captured minor units over the original ordered seats.
-- Rounding cumulative totals makes disjoint subsets additive even after retries.
CREATE FUNCTION customer_refund_quote(p_request uuid,p_attempt uuid) RETURNS numeric
LANGUAGE sql STABLE SET search_path=movie_app,pg_temp AS $$
    WITH priced AS (
        SELECT bs.seat_id, bs.unit_price, p.provider_amount, p.amount,
            sum(bs.unit_price) OVER(ORDER BY bs.seat_id) AS cumulative
        FROM refund_requests r JOIN payment_attempts p ON p.booking_id=r.booking_id
        JOIN booking_seats bs ON bs.booking_id=r.booking_id
        WHERE r.id=p_request AND p.id=p_attempt AND p.status='SUCCESS'
    )
    SELECT sum(round(priced.cumulative*provider_amount/amount,2)
             - round((priced.cumulative-priced.unit_price)*provider_amount/amount,2))
    FROM priced JOIN refund_request_seats s ON s.seat_id=priced.seat_id AND s.refund_request_id=p_request;
$$;

CREATE FUNCTION guard_refund_dispatch_key() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF TG_OP='INSERT' AND NEW.decision_request_id IS NOT NULL THEN
        RAISE EXCEPTION 'New Customer requests have no review key';
    ELSIF TG_OP='UPDATE' AND NEW.decision_request_id IS DISTINCT FROM OLD.decision_request_id
      AND (OLD.decision_request_id IS NOT NULL OR OLD.status<>'PENDING_REVIEW' OR NEW.status NOT IN ('APPROVED','REJECTED')) THEN
        RAISE EXCEPTION 'Preserve the original review request key';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_refund_dispatch_key BEFORE INSERT OR UPDATE ON refund_requests
    FOR EACH ROW EXECUTE FUNCTION guard_refund_dispatch_key();

CREATE INDEX refund_requests_customer_history ON refund_requests(customer_id, requested_at DESC, id DESC);
CREATE INDEX refund_requests_status_history ON refund_requests(status, requested_at DESC, id DESC);

CREATE OR REPLACE FUNCTION guard_reversal_values() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE p payment_attempts%ROWTYPE; req refund_requests%ROWTYPE; reserved numeric;
BEGIN
    SELECT a.* INTO STRICT p FROM payment_attempts a WHERE a.id=NEW.payment_attempt_id;
    PERFORM 1 FROM bookings WHERE id=p.booking_id FOR UPDATE;
    PERFORM 1 FROM payment_attempts WHERE id=p.id FOR UPDATE;
    IF NEW.amount>p.provider_amount OR NEW.currency<>p.provider_currency OR
      (NEW.operation_type='REFUND' AND p.status<>'SUCCESS') THEN RAISE EXCEPTION 'Reversal exceeds captured provider funds'; END IF;
    IF NEW.refund_request_id IS NOT NULL THEN
        SELECT * INTO STRICT req FROM refund_requests WHERE id=NEW.refund_request_id;
        IF req.booking_id<>p.booking_id OR req.status NOT IN ('APPROVED','PROCESSING','UNCERTAIN','COMPLETED') OR
           NEW.operation_type<>'REFUND' OR (TG_OP='INSERT' AND NEW.amount IS DISTINCT FROM customer_refund_quote(req.id,p.id)) THEN
            RAISE EXCEPTION 'Customer reversal requires matching approved request and original quote'; END IF;
    END IF;
    SELECT coalesce(sum(amount),0) INTO reserved FROM payment_reversals WHERE payment_attempt_id=p.id AND id<>NEW.id
      AND operation_type='REFUND' AND (status<>'FAILED' OR verified_at IS NULL
        OR verification_evidence->>'no_money_returned' IS DISTINCT FROM 'true'
        OR verification_evidence->>'no_operation_can_succeed' IS DISTINCT FROM 'true');
    IF NEW.operation_type='REFUND' AND NEW.amount+reserved>p.provider_amount THEN RAISE EXCEPTION 'Provider refund budget exhausted'; END IF;
    IF TG_OP='UPDATE' THEN
        IF (NEW.payment_attempt_id,NEW.refund_request_id,NEW.operation_type,NEW.amount,NEW.currency,NEW.idempotency_key)
          IS DISTINCT FROM (OLD.payment_attempt_id,OLD.refund_request_id,OLD.operation_type,OLD.amount,OLD.currency,OLD.idempotency_key) THEN
          RAISE EXCEPTION 'Reconcile the same reversal identity and amount'; END IF;
        IF NEW.refund_request_id IS NOT NULL AND
          ((OLD.dispatch_started_at IS NOT NULL AND NEW.dispatch_started_at IS DISTINCT FROM OLD.dispatch_started_at) OR
           (OLD.provider_reference IS NOT NULL AND NEW.provider_reference IS DISTINCT FROM OLD.provider_reference)) THEN
          RAISE EXCEPTION 'Preserve the customer refund dispatch and provider reference';
        END IF;
        IF OLD.status='SUCCESS' AND OLD.verified_at IS NOT NULL AND NEW IS DISTINCT FROM OLD THEN
            RAISE EXCEPTION 'Completed reversal evidence is immutable'; END IF;
        IF OLD.status='SUCCESS' AND NEW.status<>'SUCCESS' THEN RAISE EXCEPTION 'Preserve recorded reversal outcome'; END IF;
    END IF;
    IF NEW.status='SUCCESS' AND (NEW.verified_at IS NULL OR NEW.provider_occurred_at IS NULL OR
      NEW.provider_reference IS NULL OR NEW.verification_evidence IS NULL) THEN
      RAISE EXCEPTION 'Successful reversal requires verified provider evidence, reference and occurrence time'; END IF;
    RETURN NEW;
END $$;

REVOKE ALL ON FUNCTION customer_refund_quote(uuid,uuid),guard_refund_dispatch_key() FROM PUBLIC;
COMMIT;

-- ===== V17__report_closing_and_captured_basis.sql =====
BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

CREATE VIEW report_booking_context WITH (security_invoker=true) AS
SELECT b.id, b.created_at, b.status, h.cinema_id, r.movie_id,
       ((r.definition->>'starts_at')::timestamptz AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS screening_on
FROM bookings b
JOIN booking_screening_revisions br ON br.booking_id=b.id
JOIN showtime_revisions r ON (r.showtime_id,r.version)=(br.showtime_id,br.version)
JOIN halls h ON h.id=r.hall_id;
REVOKE ALL ON report_booking_context FROM PUBLIC;

CREATE INDEX report_allocations_effective_date ON report_allocations(report_kind,effective_on,cinema_id);
CREATE INDEX external_input_occurrence ON external_report_inputs(cinema_id,occurred_on,component);

CREATE OR REPLACE FUNCTION guard_financial_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE p payment_attempts%ROWTYPE; e payment_events%ROWTYPE; v payment_reversals%ROWTYPE;
    c cash_receipts%ROWTYPE; expected_amount numeric; source_booking uuid; source_time timestamptz;
BEGIN
    IF NEW.cash_receipt_id IS NOT NULL THEN
        SELECT * INTO STRICT c FROM cash_receipts WHERE id=NEW.cash_receipt_id;
        source_booking:=c.booking_id; expected_amount:=c.amount; source_time:=c.collected_at;
        NEW.environment:=c.environment; NEW.payment_method:='CASH';
    ELSE
        SELECT * INTO STRICT p FROM payment_attempts WHERE id=NEW.payment_attempt_id;
        source_booking:=p.booking_id; NEW.environment:=p.provider_environment; NEW.payment_method:=p.payment_method;
        IF NEW.kind='COLLECTION' THEN
            SELECT * INTO STRICT e FROM payment_events WHERE id=NEW.payment_event_id;
            IF e.payment_attempt_id<>p.id OR e.verification_status<>'VERIFIED' OR e.reported_status<>'SUCCESS'
              OR p.status<>'SUCCESS' OR p.provider_reference IS NULL OR btrim(p.provider_reference)=''
              OR e.reported_reference IS DISTINCT FROM p.provider_reference
              OR e.reported_amount IS DISTINCT FROM p.provider_amount OR e.reported_currency IS DISTINCT FROM p.provider_currency THEN
              RAISE EXCEPTION 'Collection source is not verified captured payment'; END IF;
            expected_amount:=p.amount; source_time:=e.provider_occurred_at;
        ELSE
            SELECT * INTO STRICT v FROM payment_reversals WHERE id=NEW.reversal_id;
            IF v.payment_attempt_id<>p.id OR v.operation_type<>'REFUND' OR v.status<>'SUCCESS'
              OR v.verified_at IS NULL OR v.verification_evidence IS NULL THEN RAISE EXCEPTION 'Refund source lacks verified completion'; END IF;
            source_time:=v.provider_occurred_at;
            IF v.refund_request_id IS NOT NULL THEN
                IF NOT EXISTS(SELECT 1 FROM refund_requests WHERE id=v.refund_request_id AND status='COMPLETED') THEN
                    RAISE EXCEPTION 'Customer refund source requires consistent local completion'; END IF;
                SELECT amount INTO expected_amount FROM refund_requests WHERE id=v.refund_request_id;
            ELSIF v.amount=p.provider_amount THEN expected_amount:=p.amount;
            ELSE expected_amount:=round(v.amount/p.exchange_rate,2); END IF;
        END IF;
    END IF;
    IF NEW.booking_id<>source_booking OR NEW.amount_vnd<>expected_amount OR source_time IS NULL
      OR NEW.occurred_at IS DISTINCT FROM source_time THEN RAISE EXCEPTION 'Preserve original VND and trusted transaction occurrence'; END IF;
    SELECT x.cinema_id INTO STRICT NEW.cinema_id FROM report_booking_context x WHERE x.id=source_booking;
    NEW.verified_at:=CASE WHEN NEW.cash_receipt_id IS NOT NULL THEN c.collected_at
      WHEN NEW.kind='REFUND' THEN v.verified_at ELSE coalesce(e.processed_at,NEW.verified_at) END;
    NEW.recorded_at:=clock_timestamp(); RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION allocate_report_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE report text; source_month date; posting_month date; source_day date; value numeric;
    comp text; previous_input external_report_inputs%ROWTYPE;
BEGIN
    -- Stable lock order also used by finalization; no partial cutoff/source race.
    FOREACH report IN ARRAY ARRAY['BM22','BM23'] LOOP
        IF TG_TABLE_NAME='external_report_inputs' AND report='BM22' THEN CONTINUE; END IF;
        PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||report,0));
        IF TG_TABLE_NAME='financial_events' THEN
            IF NEW.environment<>'LIVE' OR NEW.payment_method='FAKE' THEN CONTINUE; END IF;
            IF report='BM22' THEN source_day:=(NEW.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
            ELSE SELECT x.screening_on INTO STRICT source_day FROM report_booking_context x WHERE x.id=NEW.booking_id; END IF;
            value:=NEW.amount_vnd*CASE WHEN NEW.kind='REFUND' THEN -1 ELSE 1 END;
            comp:=CASE WHEN report='BM23' THEN 'A' ELSE NEW.kind END;
        ELSE
            source_day:=NEW.occurred_on; value:=NEW.amount_vnd; comp:=NEW.component;
            IF NEW.supersedes_id IS NOT NULL THEN
                SELECT * INTO STRICT previous_input FROM external_report_inputs WHERE id=NEW.supersedes_id;
                value:=value-previous_input.amount_vnd;
            END IF;
        END IF;
        source_month:=date_trunc('month',source_day)::date; posting_month:=source_month;
        WHILE EXISTS(SELECT 1 FROM report_periods WHERE report_kind=report AND cinema_id=NEW.cinema_id
          AND month=posting_month AND closed_at IS NOT NULL) LOOP posting_month:=(posting_month+interval '1 month')::date; END LOOP;
        INSERT INTO report_periods(report_kind,cinema_id,month) VALUES(report,NEW.cinema_id,posting_month) ON CONFLICT DO NOTHING;
        INSERT INTO report_allocations(report_kind,cinema_id,financial_event_id,external_input_id,component,
          original_month,recognition_month,effective_on,amount_vnd,adjustment_reason)
        VALUES(report,NEW.cinema_id,CASE WHEN TG_TABLE_NAME='financial_events' THEN NEW.id END,
          CASE WHEN TG_TABLE_NAME='external_report_inputs' THEN NEW.id END,comp,source_month,posting_month,
          CASE WHEN posting_month=source_month THEN source_day ELSE posting_month END,value,
          CASE WHEN posting_month<>source_month THEN 'Source period closed; adjustment in next open period' END);
    END LOOP;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION guard_external_input() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE prior external_report_inputs%ROWTYPE;
BEGIN
    PERFORM require_actor(NEW.recorded_by,'ADMIN');
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:BM23',0));
    IF NEW.supersedes_id IS NOT NULL THEN
        SELECT * INTO STRICT prior FROM external_report_inputs WHERE id=NEW.supersedes_id;
        IF (NEW.cinema_id,NEW.source_key,NEW.component,NEW.occurred_on,NEW.revision)
          IS DISTINCT FROM (prior.cinema_id,prior.source_key,prior.component,prior.occurred_on,prior.revision+1) THEN
          RAISE EXCEPTION 'Input revision must retain source identity/period and increment once'; END IF;
    END IF;
    NEW.recorded_at:=clock_timestamp(); RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION guard_report_allocation() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE f financial_events%ROWTYPE; i external_report_inputs%ROWTYPE; expected_amount numeric;
    expected_component text; source_day date; target_month date;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||NEW.report_kind,0));
    IF NEW.financial_event_id IS NOT NULL THEN
        SELECT * INTO STRICT f FROM financial_events WHERE id=NEW.financial_event_id;
        IF f.environment<>'LIVE' OR f.payment_method='FAKE' OR f.cinema_id<>NEW.cinema_id THEN
            RAISE EXCEPTION 'Actual allocation requires matching live source'; END IF;
        expected_amount:=f.amount_vnd*CASE WHEN f.kind='REFUND' THEN -1 ELSE 1 END;
        expected_component:=CASE WHEN NEW.report_kind='BM23' THEN 'A' ELSE f.kind END;
        IF NEW.report_kind='BM22' THEN source_day:=(f.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
        ELSE SELECT x.screening_on INTO STRICT source_day FROM report_booking_context x WHERE x.id=f.booking_id; END IF;
    ELSE
        SELECT * INTO STRICT i FROM external_report_inputs WHERE id=NEW.external_input_id;
        IF NEW.report_kind<>'BM23' OR i.cinema_id<>NEW.cinema_id THEN RAISE EXCEPTION 'External inputs belong to BM23/source Cinema'; END IF;
        expected_amount:=i.amount_vnd-coalesce((SELECT amount_vnd FROM external_report_inputs WHERE id=i.supersedes_id),0);
        expected_component:=i.component; source_day:=i.occurred_on;
    END IF;
    target_month:=date_trunc('month',source_day)::date;
    IF NEW.original_month<>target_month OR NEW.amount_vnd<>expected_amount OR NEW.component<>expected_component THEN
        RAISE EXCEPTION 'Allocation must retain exact source basis, component and amount'; END IF;
    WHILE EXISTS(SELECT 1 FROM report_periods WHERE report_kind=NEW.report_kind AND cinema_id=NEW.cinema_id
      AND month=target_month AND closed_at IS NOT NULL) LOOP target_month:=(target_month+interval '1 month')::date; END LOOP;
    IF NEW.recognition_month<>target_month OR NEW.effective_on<>
      (CASE WHEN NEW.original_month=target_month THEN source_day ELSE target_month END) THEN
        RAISE EXCEPTION 'Late adjustment uses first day of the next open period, retaining source date separately'; END IF;
    IF EXISTS(SELECT 1 FROM report_periods WHERE report_kind=NEW.report_kind AND cinema_id=NEW.cinema_id
      AND month=NEW.recognition_month AND closed_at IS NOT NULL) THEN RAISE EXCEPTION 'Closed recognition period is immutable'; END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION close_report_month(p_admin uuid,p_cinema uuid,p_kind text,p_month date) RETURNS uuid
LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE snapshot_id uuid; cutoff_at timestamptz; totals jsonb; manifest jsonb; missing integer;
    a numeric; b numeric; d numeric; e numeric; g numeric; g1 numeric; g2 numeric; g3 numeric; g4 numeric; gross numeric; refunds numeric; orders bigint;
BEGIN
    PERFORM require_actor(p_admin,'ADMIN');
    IF p_kind NOT IN ('BM22','BM23') OR extract(day FROM p_month)<>1 OR
      p_month>=date_trunc('month',clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date THEN
      RAISE EXCEPTION 'Only an ended calendar month can close'; END IF;
    -- A writer already in flight is a retryable conflict. After acquisition,
    -- these locks keep unresolved operations and the recognized manifest coherent.
    LOCK TABLE bookings, payment_attempts, payment_reversals, refund_requests,
        cash_receipts, financial_events, external_report_inputs, report_allocations IN SHARE MODE NOWAIT;
    IF NOT pg_try_advisory_xact_lock(hashtextextended('reporting:'||p_kind,0)) THEN
        RAISE EXCEPTION USING ERRCODE='55P03', MESSAGE='Reporting period is busy';
    END IF;
    INSERT INTO report_periods VALUES(p_kind,p_cinema,p_month,NULL) ON CONFLICT DO NOTHING;
    IF EXISTS(SELECT 1 FROM report_periods WHERE report_kind=p_kind AND cinema_id=p_cinema AND month=p_month AND closed_at IS NOT NULL) THEN
      RAISE EXCEPTION USING ERRCODE='P1012', MESSAGE='Month already closed; preserve its snapshot'; END IF;
    IF EXISTS(
      SELECT 1 FROM report_booking_context x
      WHERE x.cinema_id=p_cinema
        AND ((p_kind='BM23' AND x.screening_on>=p_month AND x.screening_on<(p_month+interval '1 month')::date)
          OR (p_kind='BM22' AND x.created_at<((p_month+interval '1 month')::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh')))
        AND (
          EXISTS(SELECT 1 FROM payment_attempts p WHERE p.booking_id=x.id AND p.provider_environment='LIVE' AND p.provider<>'FAKE'
            AND (p.status IN ('CREATED','PENDING','UNKNOWN') OR
              (p.status='SUCCESS' AND (x.status NOT IN ('CONFIRMED','REVERSED') OR NOT EXISTS(
                SELECT 1 FROM financial_events f WHERE f.payment_attempt_id=p.id AND f.kind='COLLECTION')))))
          OR EXISTS(SELECT 1 FROM refund_requests r JOIN payment_attempts p ON p.booking_id=r.booking_id
            WHERE r.booking_id=x.id AND p.provider_environment='LIVE' AND p.provider<>'FAKE'
              AND r.status NOT IN ('COMPLETED','REJECTED','CLOSED_FAILED'))
          OR EXISTS(SELECT 1 FROM payment_reversals v JOIN payment_attempts p ON p.id=v.payment_attempt_id
            WHERE p.booking_id=x.id AND p.provider_environment='LIVE' AND p.provider<>'FAKE'
              AND (v.status IN ('REQUESTED','PENDING','UNKNOWN')
                OR (v.status='SUCCESS' AND v.operation_type='REFUND' AND NOT EXISTS(
                  SELECT 1 FROM financial_events f WHERE f.reversal_id=v.id))))
          OR EXISTS(SELECT 1 FROM cash_receipts c WHERE c.booking_id=x.id AND c.environment='LIVE'
            AND NOT EXISTS(SELECT 1 FROM financial_events f WHERE f.cash_receipt_id=c.id))
        )
    ) THEN RAISE EXCEPTION USING ERRCODE='P1010', MESSAGE='Related payment/refund evidence is unresolved or missing'; END IF;
    IF p_kind='BM23' THEN
        SELECT count(*) INTO missing FROM unnest(ARRAY['B','D','E','G1','G2','G3','G4']) required(component)
        WHERE NOT EXISTS(SELECT 1 FROM external_report_inputs i WHERE i.cinema_id=p_cinema AND i.component=required.component
          AND date_trunc('month',i.occurred_on)::date=p_month);
        IF missing>0 THEN RAISE EXCEPTION USING ERRCODE='P1011', MESSAGE='Missing external inputs are not zero'; END IF;
    END IF;
    cutoff_at:=clock_timestamp();
    SELECT coalesce(jsonb_agg(id ORDER BY id),'[]') INTO manifest FROM report_allocations
      WHERE report_kind=p_kind AND cinema_id=p_cinema AND recognition_month=p_month;
    IF p_kind='BM22' THEN
        SELECT coalesce(sum(r.amount_vnd) FILTER(WHERE component='COLLECTION'),0),
          -coalesce(sum(r.amount_vnd) FILTER(WHERE component='REFUND'),0),
          count(DISTINCT f.booking_id) FILTER(WHERE component='COLLECTION') INTO gross,refunds,orders
        FROM report_allocations r JOIN financial_events f ON f.id=r.financial_event_id
        WHERE r.report_kind=p_kind AND r.cinema_id=p_cinema AND r.recognition_month=p_month;
        totals:=jsonb_build_object('gross',gross,'refunds',refunds,'net',gross-refunds,'paid_orders',orders,
          'average_collected_order',CASE WHEN orders=0 THEN 0 ELSE round(gross/orders,2) END,'currency','VND');
    ELSE
        SELECT coalesce(sum(amount_vnd) FILTER(WHERE component='A'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='B'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='D'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='E'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='G1'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='G2'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='G3'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='G4'),0)
          INTO a,b,d,e,g1,g2,g3,g4
          FROM report_allocations WHERE report_kind=p_kind AND cinema_id=p_cinema AND recognition_month=p_month;
        g:=g1+g2+g3+g4;
        totals:=jsonb_build_object('A',a,'B',b,'C',a+b,'D',d,'E',e,'F',a+b-d-e,'G',g,
          'G1',g1,'G2',g2,'G3',g3,'G4',g4,'I',a+b-d-e-g,'currency','VND');
    END IF;
    INSERT INTO report_snapshots(report_kind,cinema_id,month,version,cutoff,filters,results,source_manifest,closed_by,closed_at)
    VALUES(p_kind,p_cinema,p_month,1,cutoff_at,jsonb_build_object('cinema',p_cinema,'month',p_month,'timezone','Asia/Ho_Chi_Minh'),
      totals,manifest,p_admin,cutoff_at) RETURNING id INTO snapshot_id;
    UPDATE report_periods SET closed_at=cutoff_at WHERE report_kind=p_kind AND cinema_id=p_cinema AND month=p_month;
    RETURN snapshot_id;
END $$;

CREATE VIEW actual_financial_sources WITH (security_invoker=true) AS
SELECT id, booking_id, kind, payment_method, occurred_at, verified_at,
       coalesce(cash_receipt_id, reversal_id, payment_event_id) AS evidence_id
FROM financial_events WHERE environment='LIVE' AND payment_method<>'FAKE';
REVOKE ALL ON actual_financial_sources FROM PUBLIC;

CREATE OR REPLACE VIEW actual_movie_admissions WITH (security_invoker=true) AS
SELECT x.movie_id,x.cinema_id,l.id AS admission_id,l.scanned_at,l.admitted_count
FROM ticket_validation_logs l
JOIN tickets t ON t.id=l.ticket_id
JOIN report_booking_context x ON x.id=t.booking_id
WHERE l.result='ACCEPTED' AND EXISTS(
    SELECT 1 FROM actual_financial_sources f WHERE f.booking_id=x.id AND f.kind='COLLECTION'
);
CREATE INDEX report_accepted_check_ins ON ticket_validation_logs(scanned_at,ticket_id) WHERE result='ACCEPTED';
CREATE INDEX report_actual_collections ON financial_events(booking_id)
    WHERE kind='COLLECTION' AND environment='LIVE' AND payment_method<>'FAKE';

COMMIT;

-- ===== V18__online_checkout_concessions.sql =====
BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

ALTER TABLE bookings
    ADD COLUMN concessions jsonb NOT NULL DEFAULT '[]' CHECK(jsonb_typeof(concessions)='array'),
    ADD COLUMN concessions_revision integer NOT NULL DEFAULT 0 CHECK(concessions_revision>=0);
ALTER TABLE refund_requests ADD COLUMN concessions_amount numeric(14,2) NOT NULL DEFAULT 0
    CHECK(concessions_amount>=0 AND concessions_amount<=amount);

ALTER TABLE ticket_validation_logs ADD COLUMN first_admission boolean NOT NULL DEFAULT false
    CHECK(NOT first_admission OR result='ACCEPTED');
CREATE OR REPLACE FUNCTION capture_check_in_remaining() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    NEW.first_admission:=false;
    IF NEW.result = 'ACCEPTED' THEN
        SELECT remaining_admissions,admitted_count=NEW.admitted_count INTO STRICT NEW.remaining_after,NEW.first_admission
        FROM ticket_admission_rights WHERE ticket_id=NEW.ticket_id;
    END IF;
    RETURN NEW;
END $$;

CREATE FUNCTION concessions_total(p_lines jsonb) RETURNS numeric LANGUAGE sql IMMUTABLE STRICT
SET search_path = movie_app, pg_temp AS $$
    SELECT coalesce(sum(line.price * line.quantity),0)
    FROM jsonb_to_recordset(p_lines) AS line(price numeric, quantity integer)
$$;

ALTER TABLE report_allocations DROP CONSTRAINT report_allocations_report_kind_financial_event_id_key,
    ADD CONSTRAINT report_allocation_financial_component UNIQUE(report_kind,financial_event_id,component);

CREATE FUNCTION concession_event_amount(p_event financial_events) RETURNS numeric LANGUAGE plpgsql STABLE
SET search_path = movie_app, pg_temp AS $$
DECLARE extra numeric; reversal payment_reversals%ROWTYPE; captured numeric;
BEGIN
    SELECT concessions_total(concessions) INTO STRICT extra FROM bookings WHERE id=p_event.booking_id;
    IF extra=0 OR p_event.kind='COLLECTION' THEN RETURN extra; END IF;
    SELECT * INTO STRICT reversal FROM payment_reversals WHERE id=p_event.reversal_id;
    IF reversal.refund_request_id IS NOT NULL THEN
        RETURN (SELECT concessions_amount FROM refund_requests WHERE id=reversal.refund_request_id);
    END IF;
    SELECT provider_amount INTO STRICT captured FROM payment_attempts WHERE id=p_event.payment_attempt_id;
    RETURN CASE WHEN reversal.amount=captured THEN extra ELSE 0 END;
END $$;


CREATE OR REPLACE FUNCTION guard_booking_changes() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE cfg system_setting_versions%ROWTYPE; st showtimes%ROWTYPE; venue cinemas%ROWTYPE;
BEGIN
    IF TG_OP='UPDATE' THEN
        IF (NEW.concessions,NEW.concessions_revision,NEW.total_amount) IS DISTINCT FROM
           (OLD.concessions,OLD.concessions_revision,OLD.total_amount) AND
           (OLD.channel<>'ONLINE' OR OLD.status<>'HELD' OR NEW.status<>'HELD'
            OR OLD.hold_expires_at<=clock_timestamp()
            OR NEW.concessions IS NOT DISTINCT FROM OLD.concessions
            OR NEW.concessions_revision<>OLD.concessions_revision+1
            OR EXISTS(SELECT 1 FROM payment_attempts WHERE booking_id=OLD.id)) THEN
            RAISE EXCEPTION 'Concessions cannot change after the hold ends or payment starts';
        END IF;
        IF (NEW.customer_id,NEW.showtime_id,NEW.seat_count,NEW.currency,NEW.hold_started_at,
            NEW.hold_expires_at,NEW.channel,NEW.buyer_name,NEW.buyer_contact,NEW.created_by_staff_id,
            NEW.counter_payment_method,NEW.creation_request_id,NEW.settings_version_id,NEW.captured_max_seats,
            NEW.captured_hold_minutes,NEW.captured_refund_minutes,NEW.settings_provenance)
        IS DISTINCT FROM
           (OLD.customer_id,OLD.showtime_id,OLD.seat_count,OLD.currency,OLD.hold_started_at,
            OLD.hold_expires_at,OLD.channel,OLD.buyer_name,OLD.buyer_contact,OLD.created_by_staff_id,
            OLD.counter_payment_method,OLD.creation_request_id,OLD.settings_version_id,OLD.captured_max_seats,
            OLD.captured_hold_minutes,OLD.captured_refund_minutes,OLD.settings_provenance) THEN
            RAISE EXCEPTION 'Original purchase and configuration snapshots are immutable'; END IF;
        IF OLD.status='CONFIRMED' AND NEW.status<>'CONFIRMED' THEN
            RAISE EXCEPTION 'Keep confirmed purchase history; refunds are separate records'; END IF;
        RETURN NEW;
    END IF;
    IF NEW.concessions <> '[]'::jsonb OR NEW.concessions_revision <> 0 THEN
        RAISE EXCEPTION 'Add concessions after creating the online hold';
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

CREATE OR REPLACE FUNCTION assert_booking_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE key uuid; b bookings%ROWTYPE; n integer; total numeric; owned integer; refunded integer;
BEGIN
    IF TG_TABLE_NAME='bookings' THEN key:=NEW.id;
    ELSIF TG_TABLE_NAME='payment_events' THEN SELECT booking_id INTO key FROM payment_attempts WHERE id=NEW.payment_attempt_id;
    ELSE key:=NEW.booking_id; END IF;
    SELECT * INTO b FROM bookings WHERE id=key FOR UPDATE;
    IF NOT FOUND THEN RETURN NULL; END IF;
    SELECT count(*),coalesce(sum(unit_price),0) INTO n,total FROM booking_seats WHERE booking_id=b.id;
    IF n<>b.seat_count OR total+concessions_total(b.concessions)<>b.total_amount THEN RAISE EXCEPTION 'Original selected seat count/total must match purchase'; END IF;
    IF b.status='HELD' THEN
        SELECT count(*) INTO owned FROM showtime_seats WHERE booking_id=b.id AND state='HELD' AND hold_expires_at=b.hold_expires_at;
        IF owned<>b.seat_count THEN RAISE EXCEPTION 'Hold must own all selected seats'; END IF;
    ELSIF b.status='CONFIRMED' THEN
        SELECT count(*) INTO refunded FROM refund_request_seats WHERE booking_id=b.id AND rights_state='REFUNDED';
        SELECT count(*) INTO owned FROM showtime_seats WHERE booking_id=b.id AND state='BOOKED';
        IF owned<>b.seat_count-refunded OR NOT EXISTS(SELECT 1 FROM tickets WHERE booking_id=b.id) OR NOT (
          EXISTS(SELECT 1 FROM cash_receipts WHERE booking_id=b.id AND amount=b.total_amount AND currency=b.currency) OR
          EXISTS(SELECT 1 FROM payment_attempts p JOIN payment_events e ON e.payment_attempt_id=p.id WHERE p.booking_id=b.id
            AND p.status='SUCCESS' AND e.reported_status='SUCCESS' AND e.verification_status='VERIFIED'
            AND p.amount=b.total_amount AND p.currency=b.currency AND e.reported_amount=p.provider_amount
            AND e.reported_currency=p.provider_currency AND e.reported_reference=p.provider_reference)) THEN
            RAISE EXCEPTION 'Confirmation needs retained seats, cash/verified payment and one Ticket'; END IF;
    ELSIF EXISTS(SELECT 1 FROM showtime_seats WHERE booking_id=b.id) THEN RAISE EXCEPTION 'Ended unconfirmed hold must release seats'; END IF;
    RETURN NULL;
END $$;

CREATE OR REPLACE FUNCTION guard_refund_request() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE; entry_count integer; screening_start timestamptz;
BEGIN
    IF TG_OP='UPDATE' AND NEW.concessions_amount IS DISTINCT FROM OLD.concessions_amount THEN
        RAISE EXCEPTION 'Keep the requested concession refund amount';
    END IF;
    SELECT * INTO STRICT b FROM bookings WHERE id=NEW.booking_id FOR UPDATE;
    IF TG_OP='INSERT' THEN
        PERFORM require_actor(NEW.customer_id,'CUSTOMER');
        SELECT admitted_count INTO STRICT entry_count FROM tickets WHERE booking_id=b.id FOR UPDATE;
        SELECT starts_at INTO STRICT screening_start FROM showtimes WHERE id=b.showtime_id;
        IF b.channel<>'ONLINE' OR b.customer_id<>NEW.customer_id OR b.status<>'CONFIRMED' OR entry_count<>0 OR
          clock_timestamp()>=screening_start-make_interval(mins=>b.captured_refund_minutes::integer) OR
          NOT EXISTS(SELECT 1 FROM payment_attempts p JOIN payment_events e ON e.payment_attempt_id=p.id
            WHERE p.booking_id=b.id AND p.status='SUCCESS' AND e.reported_status='SUCCESS'
            AND e.verification_status='VERIFIED' AND e.reported_amount=p.provider_amount
            AND e.reported_currency=p.provider_currency AND e.reported_reference=p.provider_reference) THEN
            RAISE EXCEPTION 'Refund requires owned captured online purchase, zero admissions and strict pre-cutoff creation'; END IF;
        IF NEW.status<>'PENDING_REVIEW' OR NEW.decided_by IS NOT NULL OR NEW.completed_at IS NOT NULL THEN
            RAISE EXCEPTION 'New Customer requests begin pending review'; END IF;
        NEW.requested_at:=clock_timestamp();
    ELSE
        IF NEW.status=OLD.status AND NEW IS DISTINCT FROM OLD THEN
            RAISE EXCEPTION 'Refund decisions/evidence change only through an audited state transition'; END IF;
        IF (NEW.booking_id,NEW.customer_id,NEW.request_id,NEW.reason,NEW.amount,NEW.currency,NEW.requested_at)
          IS DISTINCT FROM (OLD.booking_id,OLD.customer_id,OLD.request_id,OLD.reason,OLD.amount,OLD.currency,OLD.requested_at) THEN
          RAISE EXCEPTION 'Refund request identity, seat price budget and creation evidence are immutable'; END IF;
        IF OLD.status IN ('COMPLETED','REJECTED','CLOSED_FAILED') AND NEW IS DISTINCT FROM OLD THEN
          RAISE EXCEPTION 'Final refund decision is immutable'; END IF;
        IF NEW.status IS DISTINCT FROM OLD.status THEN
            IF OLD.status='PENDING_REVIEW' AND NEW.status IN ('APPROVED','REJECTED') THEN
                PERFORM require_actor(NEW.decided_by,'ADMIN');
                IF NEW.decision_reason IS NULL OR btrim(NEW.decision_reason)='' THEN RAISE EXCEPTION 'Decision reason required'; END IF;
                NEW.decided_at:=clock_timestamp();
            ELSIF OLD.status IN ('APPROVED','PROCESSING','UNCERTAIN') AND NEW.status IN ('PROCESSING','UNCERTAIN','COMPLETED','CLOSED_FAILED') THEN
                IF NEW.decided_by IS DISTINCT FROM OLD.decided_by OR NEW.decided_at IS DISTINCT FROM OLD.decided_at
                  OR NEW.decision_reason IS DISTINCT FROM OLD.decision_reason THEN RAISE EXCEPTION 'Preserve approval evidence'; END IF;
            ELSE RAISE EXCEPTION 'Invalid refund transition'; END IF;
            IF NEW.status='COMPLETED' THEN
                IF NOT EXISTS(SELECT 1 FROM payment_reversals v WHERE v.refund_request_id=NEW.id
                  AND v.status='SUCCESS' AND v.verified_at IS NOT NULL AND v.provider_reference IS NOT NULL
                  AND v.provider_occurred_at IS NOT NULL AND v.verification_evidence IS NOT NULL) THEN
                  RAISE EXCEPTION 'Completion requires approved verified provider refund evidence'; END IF;
                NEW.completed_at:=clock_timestamp();
            END IF;
            IF NEW.status='CLOSED_FAILED' AND
              (NEW.closure_reason IS NULL OR btrim(NEW.closure_reason)='' OR NEW.safe_closure_evidence IS NULL
               OR NEW.safe_closure_evidence->>'no_operation_can_succeed' IS DISTINCT FROM 'true'
               OR NEW.safe_closure_evidence->>'no_money_returned' IS DISTINCT FROM 'true') THEN
                RAISE EXCEPTION 'Safe closure requires authoritative no-refund/no-outstanding-operation evidence'; END IF;
            IF NEW.status IN ('REJECTED','CLOSED_FAILED') AND EXISTS(SELECT 1 FROM payment_reversals
              WHERE refund_request_id=NEW.id AND status IN ('REQUESTED','PENDING','UNKNOWN','SUCCESS')) THEN
                RAISE EXCEPTION 'Outstanding or successful operation cannot be closed unsuccessfully'; END IF;
            IF NEW.status='CLOSED_FAILED' AND EXISTS(SELECT 1 FROM payment_reversals
              WHERE refund_request_id=NEW.id AND (status<>'FAILED' OR verified_at IS NULL OR
                verification_evidence->>'no_money_returned' IS DISTINCT FROM 'true' OR
                verification_evidence->>'no_operation_can_succeed' IS DISTINCT FROM 'true')) THEN
                RAISE EXCEPTION 'Safe closure requires verified final failure evidence for the dispatched operation'; END IF;
        END IF;
    END IF;
    IF NEW.amount+coalesce((SELECT sum(amount) FROM refund_requests WHERE booking_id=b.id AND id<>NEW.id
        AND status NOT IN ('REJECTED','CLOSED_FAILED')),0)>b.total_amount THEN
        RAISE EXCEPTION 'Refund completed and reserved budget exceeds original captured purchase'; END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION request_customer_refund(p_customer uuid,p_booking uuid,p_request uuid,p_seats uuid[],p_reason text)
RETURNS uuid LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE result uuid; total numeric; prior refund_requests%ROWTYPE; actual integer; extra numeric; remaining integer;
BEGIN
    PERFORM require_actor(p_customer,'CUSTOMER');
    PERFORM pg_advisory_xact_lock(hashtextextended(p_request::text,0));
    PERFORM 1 FROM bookings WHERE id=p_booking FOR UPDATE;
    SELECT * INTO prior FROM refund_requests WHERE request_id=p_request;
    IF FOUND THEN
        IF prior.booking_id<>p_booking OR prior.customer_id<>p_customer OR prior.reason IS DISTINCT FROM p_reason OR
          (SELECT array_agg(seat_id ORDER BY seat_id) FROM refund_request_seats WHERE refund_request_id=prior.id)
          IS DISTINCT FROM (SELECT array_agg(x ORDER BY x) FROM unnest(p_seats) x) THEN
          RAISE EXCEPTION 'Refund request key reused with different payload'; END IF;
        RETURN prior.id;
    END IF;
    SELECT count(*),sum(unit_price) INTO actual,total FROM booking_seats WHERE booking_id=p_booking AND seat_id=ANY(p_seats);
    IF actual=0 OR actual IS DISTINCT FROM cardinality(p_seats) THEN RAISE EXCEPTION 'Select distinct purchased seats'; END IF;
    SELECT concessions_total(b.concessions), b.seat_count-(SELECT count(*) FROM refund_request_seats s
        WHERE s.booking_id=b.id AND s.rights_state='REFUNDED') INTO extra,remaining FROM bookings b WHERE b.id=p_booking;
    IF extra>0 THEN
        IF actual<remaining AND actual+(SELECT count(*) FROM refund_request_seats s
            WHERE s.booking_id=p_booking AND s.rights_state='BLOCKED')>=remaining THEN
            RAISE EXCEPTION USING ERRCODE='P1013', MESSAGE='Wait for ongoing refunds before refunding the last seats and concessions';
        END IF;
        IF actual<>remaining THEN extra:=0; END IF;
    END IF;
    INSERT INTO refund_requests(booking_id,customer_id,request_id,reason,amount,currency,concessions_amount)
    VALUES(p_booking,p_customer,p_request,p_reason,total+coalesce(extra,0),'VND',coalesce(extra,0)) RETURNING id INTO result;
    INSERT INTO refund_request_seats(refund_request_id,booking_id,seat_id,unit_price)
    SELECT result,booking_id,seat_id,unit_price FROM booking_seats WHERE booking_id=p_booking AND seat_id=ANY(p_seats);
    RETURN result;
END $$;

CREATE OR REPLACE FUNCTION assert_refund_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE req refund_requests%ROWTYPE; n integer; total numeric;
BEGIN
    IF TG_TABLE_NAME='refund_requests' THEN req:=NEW;
    ELSE SELECT * INTO STRICT req FROM refund_requests WHERE id=NEW.refund_request_id; END IF;
    -- Fetch final transaction state, not an earlier queued trigger's NEW image.
    SELECT * INTO STRICT req FROM refund_requests WHERE id=req.id;
    SELECT count(*),sum(unit_price) INTO n,total FROM refund_request_seats WHERE refund_request_id=req.id;
    IF n<1 OR req.amount IS DISTINCT FROM total+req.concessions_amount OR EXISTS(SELECT 1 FROM refund_request_seats WHERE refund_request_id=req.id
      AND rights_state<>CASE WHEN req.status='COMPLETED' THEN 'REFUNDED'
        WHEN req.status IN ('REJECTED','CLOSED_FAILED') THEN 'RESTORED' ELSE 'BLOCKED' END) THEN
      RAISE EXCEPTION 'Refund must contain selected historic-price seats with consistent rights'; END IF;
    IF req.concessions_amount>0 AND
        (req.concessions_amount IS DISTINCT FROM (SELECT concessions_total(concessions) FROM bookings WHERE id=req.booking_id)
        OR (req.status NOT IN ('REJECTED','CLOSED_FAILED') AND EXISTS(SELECT 1 FROM booking_seats b
          WHERE b.booking_id=req.booking_id AND NOT EXISTS(SELECT 1 FROM refund_request_seats s
            WHERE s.booking_id=b.booking_id AND s.seat_id=b.seat_id
            AND (s.refund_request_id=req.id OR s.rights_state='REFUNDED'))))) THEN
        RAISE EXCEPTION 'Concession refunds require all original seats to be refunded';
    END IF;
    IF EXISTS(SELECT 1 FROM ticket_admission_rights WHERE booking_id=req.booking_id AND remaining_admissions<0) THEN
      RAISE EXCEPTION 'Refund and check-in cannot exceed original rights'; END IF;
    RETURN NULL;
END $$;

CREATE OR REPLACE FUNCTION guard_report_allocation() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE f financial_events%ROWTYPE; i external_report_inputs%ROWTYPE; expected_amount numeric;
    extra numeric; expected_component text; source_day date; target_month date;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||NEW.report_kind,0));
    IF NEW.financial_event_id IS NOT NULL THEN
        SELECT * INTO STRICT f FROM financial_events WHERE id=NEW.financial_event_id;
        IF f.environment<>'LIVE' OR f.payment_method='FAKE' OR f.cinema_id<>NEW.cinema_id THEN
            RAISE EXCEPTION 'Actual allocation requires matching live source'; END IF;
        expected_amount:=f.amount_vnd*CASE WHEN f.kind='REFUND' THEN -1 ELSE 1 END;
        expected_component:=f.kind;
        IF NEW.report_kind='BM23' THEN
            extra:=concession_event_amount(f)*CASE WHEN f.kind='REFUND' THEN -1 ELSE 1 END;
            IF NEW.component='B' AND extra<>0 THEN
                expected_component:='B'; expected_amount:=extra;
            ELSE
                expected_component:='A'; expected_amount:=expected_amount-extra;
            END IF;
        END IF;
        IF NEW.report_kind='BM22' THEN source_day:=(f.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
        ELSE SELECT x.screening_on INTO STRICT source_day FROM report_booking_context x WHERE x.id=f.booking_id; END IF;
    ELSE
        SELECT * INTO STRICT i FROM external_report_inputs WHERE id=NEW.external_input_id;
        IF NEW.report_kind<>'BM23' OR i.cinema_id<>NEW.cinema_id THEN RAISE EXCEPTION 'External inputs belong to BM23/source Cinema'; END IF;
        expected_amount:=i.amount_vnd-coalesce((SELECT amount_vnd FROM external_report_inputs WHERE id=i.supersedes_id),0);
        expected_component:=i.component; source_day:=i.occurred_on;
    END IF;
    target_month:=date_trunc('month',source_day)::date;
    IF NEW.original_month<>target_month OR NEW.amount_vnd<>expected_amount OR NEW.component<>expected_component THEN
        RAISE EXCEPTION 'Allocation must retain exact source basis, component and amount'; END IF;
    WHILE EXISTS(SELECT 1 FROM report_periods WHERE report_kind=NEW.report_kind AND cinema_id=NEW.cinema_id
      AND month=target_month AND closed_at IS NOT NULL) LOOP target_month:=(target_month+interval '1 month')::date; END LOOP;
    IF NEW.recognition_month<>target_month OR NEW.effective_on<>
      (CASE WHEN NEW.original_month=target_month THEN source_day ELSE target_month END) THEN
        RAISE EXCEPTION 'Late adjustment uses first day of the next open period, retaining source date separately'; END IF;
    IF EXISTS(SELECT 1 FROM report_periods WHERE report_kind=NEW.report_kind AND cinema_id=NEW.cinema_id
      AND month=NEW.recognition_month AND closed_at IS NOT NULL) THEN RAISE EXCEPTION 'Closed recognition period is immutable'; END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION allocate_report_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE report text; source_month date; posting_month date; source_day date; value numeric;
    extra numeric; comp text; previous_input external_report_inputs%ROWTYPE;
BEGIN
    -- Stable lock order also used by finalization; no partial cutoff/source race.
    FOREACH report IN ARRAY ARRAY['BM22','BM23'] LOOP
        IF TG_TABLE_NAME='external_report_inputs' AND report='BM22' THEN CONTINUE; END IF;
        PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||report,0));
        IF TG_TABLE_NAME='financial_events' THEN
            IF NEW.environment<>'LIVE' OR NEW.payment_method='FAKE' THEN CONTINUE; END IF;
            IF report='BM22' THEN source_day:=(NEW.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
            ELSE SELECT x.screening_on INTO STRICT source_day FROM report_booking_context x WHERE x.id=NEW.booking_id; END IF;
            value:=NEW.amount_vnd*CASE WHEN NEW.kind='REFUND' THEN -1 ELSE 1 END;
            comp:=CASE WHEN report='BM23' THEN 'A' ELSE NEW.kind END;
        ELSE
            source_day:=NEW.occurred_on; value:=NEW.amount_vnd; comp:=NEW.component;
            IF NEW.supersedes_id IS NOT NULL THEN
                SELECT * INTO STRICT previous_input FROM external_report_inputs WHERE id=NEW.supersedes_id;
                value:=value-previous_input.amount_vnd;
            END IF;
        END IF;
        extra:=0;
        IF TG_TABLE_NAME='financial_events' AND report='BM23' THEN
            extra:=concession_event_amount(NEW)*CASE WHEN NEW.kind='REFUND' THEN -1 ELSE 1 END;
            value:=value-extra;
        END IF;
        source_month:=date_trunc('month',source_day)::date; posting_month:=source_month;
        WHILE EXISTS(SELECT 1 FROM report_periods WHERE report_kind=report AND cinema_id=NEW.cinema_id
          AND month=posting_month AND closed_at IS NOT NULL) LOOP posting_month:=(posting_month+interval '1 month')::date; END LOOP;
        INSERT INTO report_periods(report_kind,cinema_id,month) VALUES(report,NEW.cinema_id,posting_month) ON CONFLICT DO NOTHING;
        INSERT INTO report_allocations(report_kind,cinema_id,financial_event_id,external_input_id,component,
          original_month,recognition_month,effective_on,amount_vnd,adjustment_reason)
        VALUES(report,NEW.cinema_id,CASE WHEN TG_TABLE_NAME='financial_events' THEN NEW.id END,
          CASE WHEN TG_TABLE_NAME='external_report_inputs' THEN NEW.id END,comp,source_month,posting_month,
          CASE WHEN posting_month=source_month THEN source_day ELSE posting_month END,value,
          CASE WHEN posting_month<>source_month THEN 'Source period closed; adjustment in next open period' END);
        IF extra<>0 THEN
            INSERT INTO report_allocations(report_kind,cinema_id,financial_event_id,component,
              original_month,recognition_month,effective_on,amount_vnd,adjustment_reason)
            VALUES(report,NEW.cinema_id,NEW.id,'B',source_month,posting_month,
              CASE WHEN posting_month=source_month THEN source_day ELSE posting_month END,extra,
              CASE WHEN posting_month<>source_month THEN 'Source period closed; adjustment in next open period' END);
        END IF;
    END LOOP;
    RETURN NEW;
END $$;

REVOKE ALL ON FUNCTION concessions_total(jsonb),concession_event_amount(financial_events) FROM PUBLIC;
COMMIT;

-- ===== V19__concession_refund_provider_quote.sql =====
BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

-- Preserve the existing per-seat rounding. Concessions occupy the final part
-- of the captured amount and are returned only by the final eligible request.
CREATE OR REPLACE FUNCTION customer_refund_quote(p_request uuid,p_attempt uuid) RETURNS numeric
LANGUAGE sql STABLE SET search_path=movie_app,pg_temp AS $$
    WITH capture AS (
        SELECT r.booking_id,r.concessions_amount,p.amount,p.provider_amount
        FROM refund_requests r JOIN payment_attempts p ON p.booking_id=r.booking_id
        WHERE r.id=p_request AND p.id=p_attempt AND p.status='SUCCESS'
    ), priced AS (
        SELECT bs.seat_id,bs.unit_price,c.provider_amount,c.amount,
            sum(bs.unit_price) OVER(ORDER BY bs.seat_id) AS cumulative
        FROM capture c JOIN booking_seats bs ON bs.booking_id=c.booking_id
    ), seat_quote AS (
        SELECT sum(round(priced.cumulative*provider_amount/amount,2)
                 - round((priced.cumulative-priced.unit_price)*provider_amount/amount,2)) AS value
        FROM priced JOIN refund_request_seats s ON s.seat_id=priced.seat_id AND s.refund_request_id=p_request
    )
    SELECT q.value + c.provider_amount-round((c.amount-c.concessions_amount)*c.provider_amount/c.amount,2)
    FROM capture c CROSS JOIN seat_quote q;
$$;
COMMIT;

-- ===== V20__manual_customer_refunds.sql =====
BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

CREATE UNIQUE INDEX one_manual_refund_per_transfer ON payment_reversals(lower(btrim(provider_reference)))
    WHERE verification_evidence ? 'manual_admin_id';

CREATE FUNCTION guard_manual_customer_refund() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
DECLARE request refund_requests%ROWTYPE;
BEGIN
    IF NEW.refund_request_id IS NULL THEN RETURN NEW; END IF;
    IF TG_OP='UPDATE' AND NEW.dispatch_started_at IS DISTINCT FROM OLD.dispatch_started_at
        AND NEW.dispatch_started_at IS NOT NULL THEN
        RAISE EXCEPTION 'Customer refunds are recorded manually';
    END IF;
    IF NEW.verification_evidence ? 'manual_admin_id' THEN
        SELECT * INTO STRICT request FROM refund_requests WHERE id=NEW.refund_request_id;
        IF TG_OP<>'INSERT' OR NEW.status<>'SUCCESS' OR NEW.dispatch_started_at IS NOT NULL
            OR NEW.provider_reference IS NULL OR btrim(NEW.provider_reference)=''
            OR length(NEW.provider_reference)>200 OR NEW.provider_occurred_at IS NULL
            OR NEW.provider_occurred_at<request.requested_at OR NEW.provider_occurred_at>clock_timestamp() THEN
            RAISE EXCEPTION 'Manual refunds require an actual transfer reference and occurrence time';
        END IF;
        PERFORM require_actor((NEW.verification_evidence->>'manual_admin_id')::uuid,'ADMIN');
        NEW.verification_evidence:=NEW.verification_evidence || jsonb_build_object(
            'reference',NEW.provider_reference,'occurred_at',NEW.provider_occurred_at,'amount',NEW.amount,'currency',NEW.currency);
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_manual_customer_refund BEFORE INSERT OR UPDATE ON payment_reversals
    FOR EACH ROW EXECUTE FUNCTION guard_manual_customer_refund();
REVOKE ALL ON FUNCTION guard_manual_customer_refund() FROM PUBLIC;

CREATE OR REPLACE FUNCTION apply_refund_transition() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE target_state text; remaining_retained integer; latest_staff uuid; manual_actor uuid; actual_evidence jsonb;
BEGIN
    IF TG_OP='UPDATE' AND NEW.status='COMPLETED' AND OLD.status<>NEW.status THEN
        SELECT (verification_evidence->>'manual_admin_id')::uuid,verification_evidence INTO manual_actor,actual_evidence
        FROM payment_reversals WHERE refund_request_id=NEW.id AND status='SUCCESS'
            AND verification_evidence ? 'manual_admin_id';
    END IF;
    IF TG_OP='INSERT' OR NEW.status IS DISTINCT FROM OLD.status THEN
        INSERT INTO refund_decision_audit(refund_request_id,old_status,new_status,actor_id,actor_kind,reason,evidence)
        VALUES(NEW.id,CASE WHEN TG_OP='UPDATE' THEN OLD.status END,NEW.status,
          CASE WHEN TG_OP='INSERT' THEN NEW.customer_id WHEN NEW.status IN ('APPROVED','REJECTED') THEN NEW.decided_by ELSE manual_actor END,
          CASE WHEN TG_OP='INSERT' THEN 'CUSTOMER' WHEN NEW.status IN ('APPROVED','REJECTED') THEN 'ADMIN' WHEN manual_actor IS NOT NULL THEN 'ADMIN' ELSE 'SYSTEM' END,
          CASE WHEN manual_actor IS NOT NULL THEN 'Manual refund confirmed' ELSE coalesce(NEW.closure_reason,NEW.decision_reason,NEW.reason) END,
          coalesce(NEW.safe_closure_evidence,actual_evidence));
    END IF;
    IF TG_OP='UPDATE' AND NEW.status IS DISTINCT FROM OLD.status AND NEW.status IN ('COMPLETED','REJECTED','CLOSED_FAILED') THEN
        target_state:=CASE WHEN NEW.status='COMPLETED' THEN 'REFUNDED' ELSE 'RESTORED' END;
        UPDATE refund_request_seats SET rights_state=target_state WHERE refund_request_id=NEW.id;
        IF NEW.status='COMPLETED' THEN
            UPDATE showtime_seats s SET state='AVAILABLE',booking_id=NULL,hold_expires_at=NULL
            WHERE s.booking_id=NEW.booking_id AND s.state='BOOKED' AND EXISTS(
              SELECT 1 FROM refund_request_seats r WHERE r.refund_request_id=NEW.id AND r.seat_id=s.seat_id);
        END IF;
        SELECT b.seat_count-count(r.seat_id) INTO remaining_retained FROM bookings b
          LEFT JOIN refund_request_seats r ON r.booking_id=b.id AND r.rights_state='REFUNDED'
          WHERE b.id=NEW.booking_id GROUP BY b.seat_count;
        SELECT staff_id INTO latest_staff FROM ticket_validation_logs WHERE ticket_id=(SELECT id FROM tickets WHERE booking_id=NEW.booking_id)
          AND result='ACCEPTED' ORDER BY scanned_at DESC LIMIT 1;
        UPDATE tickets SET used_at=CASE WHEN remaining_retained>0 AND admitted_count=remaining_retained THEN coalesce(used_at,clock_timestamp()) END,
          used_by=CASE WHEN remaining_retained>0 AND admitted_count=remaining_retained THEN coalesce(used_by,latest_staff) END
        WHERE booking_id=NEW.booking_id;
    END IF;
    RETURN NEW;
END $$;

COMMIT;
