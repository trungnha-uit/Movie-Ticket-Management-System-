-- WARNING: This schema is for context only and is not meant to be run.
-- Table order and constraints may not be valid for execution.

CREATE TABLE movie_app.users (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  email text NOT NULL UNIQUE CHECK (email = lower(btrim(email)) AND POSITION(('@'::text) IN (email)) > 1),
  password_hash text CHECK (password_hash IS NULL OR btrim(password_hash) <> ''::text),
  full_name text NOT NULL CHECK (btrim(full_name) <> ''::text),
  phone text,
  role text NOT NULL DEFAULT 'CUSTOMER'::text CHECK (role = ANY (ARRAY['CUSTOMER'::text, 'ADMIN'::text, 'CINEMA_STAFF'::text])),
  status text NOT NULL DEFAULT 'PENDING_VERIFICATION'::text CHECK (status = ANY (ARRAY['PENDING_VERIFICATION'::text, 'ACTIVE'::text, 'DISABLED'::text, 'SUSPENSE'::text])),
  email_verified_at timestamp with time zone,
  created_at timestamp with time zone NOT NULL DEFAULT now(),
  updated_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT users_pkey PRIMARY KEY (id)
);
CREATE TABLE movie_app.user_identities (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL,
  provider text NOT NULL CHECK (provider = ANY (ARRAY['GOOGLE'::text, 'APPLE'::text])),
  provider_subject text NOT NULL CHECK (btrim(provider_subject) <> ''::text),
  created_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT user_identities_pkey PRIMARY KEY (id),
  CONSTRAINT user_identities_user_id_fkey FOREIGN KEY (user_id) REFERENCES movie_app.users(id)
);
CREATE TABLE movie_app.email_verifications (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL,
  target_email text NOT NULL CHECK (target_email = lower(btrim(target_email)) AND POSITION(('@'::text) IN (target_email)) > 1),
  purpose text NOT NULL CHECK (purpose = ANY (ARRAY['REGISTRATION'::text, 'EMAIL_CHANGE'::text])),
  token_hash text NOT NULL CHECK (btrim(token_hash) <> ''::text),
  expires_at timestamp with time zone NOT NULL,
  consumed_at timestamp with time zone,
  superseded_at timestamp with time zone,
  failed_attempts integer NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
  created_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT email_verifications_pkey PRIMARY KEY (id),
  CONSTRAINT email_verifications_user_id_fkey FOREIGN KEY (user_id) REFERENCES movie_app.users(id)
);
CREATE TABLE movie_app.password_reset_tokens (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL,
  verified_email_snapshot text NOT NULL,
  token_hash text NOT NULL UNIQUE CHECK (btrim(token_hash) <> ''::text),
  expires_at timestamp with time zone NOT NULL,
  consumed_at timestamp with time zone,
  created_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT password_reset_tokens_pkey PRIMARY KEY (id),
  CONSTRAINT password_reset_tokens_user_id_fkey FOREIGN KEY (user_id) REFERENCES movie_app.users(id)
);
CREATE TABLE movie_app.movies (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  slug text NOT NULL UNIQUE CHECK (btrim(slug) <> ''::text),
  title text NOT NULL CHECK (btrim(title) <> ''::text),
  description text NOT NULL,
  duration_minutes integer NOT NULL CHECK (duration_minutes > 0),
  age_rating text NOT NULL,
  poster_url text NOT NULL,
  release_date date,
  status text NOT NULL DEFAULT 'ACTIVE'::text CHECK (status = ANY (ARRAY['ACTIVE'::text, 'ARCHIVED'::text])),
  created_at timestamp with time zone NOT NULL DEFAULT now(),
  updated_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT movies_pkey PRIMARY KEY (id)
);
CREATE TABLE movie_app.genres (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  name text NOT NULL UNIQUE CHECK (btrim(name) <> ''::text),
  slug text NOT NULL UNIQUE CHECK (btrim(slug) <> ''::text),
  CONSTRAINT genres_pkey PRIMARY KEY (id)
);
CREATE TABLE movie_app.movie_genres (
  movie_id uuid NOT NULL,
  genre_id uuid NOT NULL,
  CONSTRAINT movie_genres_pkey PRIMARY KEY (movie_id, genre_id),
  CONSTRAINT movie_genres_movie_id_fkey FOREIGN KEY (movie_id) REFERENCES movie_app.movies(id),
  CONSTRAINT movie_genres_genre_id_fkey FOREIGN KEY (genre_id) REFERENCES movie_app.genres(id)
);
CREATE TABLE movie_app.locations (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  name text NOT NULL CHECK (btrim(name) <> ''::text),
  code text NOT NULL UNIQUE CHECK (btrim(code) <> ''::text),
  CONSTRAINT locations_pkey PRIMARY KEY (id)
);
CREATE TABLE movie_app.cinemas (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  location_id uuid NOT NULL,
  name text NOT NULL CHECK (btrim(name) <> ''::text),
  address text NOT NULL,
  check_in_opens_before_minutes integer NOT NULL CHECK (check_in_opens_before_minutes >= 0),
  check_in_closes_after_minutes integer NOT NULL CHECK (check_in_closes_after_minutes >= 0),
  CONSTRAINT cinemas_pkey PRIMARY KEY (id),
  CONSTRAINT cinemas_location_id_fkey FOREIGN KEY (location_id) REFERENCES movie_app.locations(id)
);
CREATE TABLE movie_app.seat_layouts (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  name text NOT NULL UNIQUE CHECK (btrim(name) <> ''::text),
  description text,
  CONSTRAINT seat_layouts_pkey PRIMARY KEY (id)
);
CREATE TABLE movie_app.seat_layout_positions (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  seat_layout_id uuid NOT NULL,
  seat_code text NOT NULL CHECK (btrim(seat_code) <> ''::text),
  row_label text NOT NULL,
  column_number integer NOT NULL CHECK (column_number > 0),
  position_x numeric NOT NULL CHECK (position_x >= 0::numeric),
  position_y numeric NOT NULL CHECK (position_y >= 0::numeric),
  CONSTRAINT seat_layout_positions_pkey PRIMARY KEY (id),
  CONSTRAINT seat_layout_positions_seat_layout_id_fkey FOREIGN KEY (seat_layout_id) REFERENCES movie_app.seat_layouts(id)
);
CREATE TABLE movie_app.halls (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  cinema_id uuid NOT NULL,
  seat_layout_id uuid NOT NULL,
  name text NOT NULL CHECK (btrim(name) <> ''::text),
  layout_locked_at timestamp with time zone,
  CONSTRAINT halls_pkey PRIMARY KEY (id),
  CONSTRAINT halls_cinema_id_fkey FOREIGN KEY (cinema_id) REFERENCES movie_app.cinemas(id),
  CONSTRAINT halls_seat_layout_id_fkey FOREIGN KEY (seat_layout_id) REFERENCES movie_app.seat_layouts(id)
);
CREATE TABLE movie_app.seats (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  hall_id uuid NOT NULL,
  seat_layout_id uuid NOT NULL,
  seat_layout_position_id uuid NOT NULL,
  seat_code text NOT NULL,
  CONSTRAINT seats_pkey PRIMARY KEY (id),
  CONSTRAINT seats_hall_id_seat_layout_id_fkey FOREIGN KEY (hall_id) REFERENCES movie_app.halls(id),
  CONSTRAINT seats_hall_id_seat_layout_id_fkey FOREIGN KEY (seat_layout_id) REFERENCES movie_app.halls(seat_layout_id),
  CONSTRAINT seats_seat_layout_position_id_seat_layout_id_seat_code_fkey FOREIGN KEY (seat_layout_position_id) REFERENCES movie_app.seat_layout_positions(id),
  CONSTRAINT seats_seat_layout_position_id_seat_layout_id_seat_code_fkey FOREIGN KEY (seat_layout_id) REFERENCES movie_app.seat_layout_positions(seat_layout_id),
  CONSTRAINT seats_seat_layout_position_id_seat_layout_id_seat_code_fkey FOREIGN KEY (seat_code) REFERENCES movie_app.seat_layout_positions(seat_code)
);
CREATE TABLE movie_app.showtimes (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  movie_id uuid NOT NULL,
  hall_id uuid NOT NULL,
  starts_at timestamp with time zone NOT NULL,
  ends_at timestamp with time zone NOT NULL,
  buffer_ends_at timestamp with time zone NOT NULL,
  base_price numeric NOT NULL CHECK (base_price > 0::numeric),
  currency text NOT NULL DEFAULT 'VND'::text CHECK (currency ~ '^[A-Z]{3}$'::text),
  status text NOT NULL DEFAULT 'PUBLISHED'::text CHECK (status = ANY (ARRAY['DRAFT'::text, 'PUBLISHED'::text, 'REMOVED'::text])),
  created_at timestamp with time zone NOT NULL DEFAULT now(),
  updated_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT showtimes_pkey PRIMARY KEY (id),
  CONSTRAINT showtimes_movie_id_fkey FOREIGN KEY (movie_id) REFERENCES movie_app.movies(id),
  CONSTRAINT showtimes_hall_id_fkey FOREIGN KEY (hall_id) REFERENCES movie_app.halls(id)
);
CREATE TABLE movie_app.bookings (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  customer_id uuid NOT NULL,
  showtime_id uuid NOT NULL,
  status text NOT NULL DEFAULT 'HELD'::text CHECK (status = ANY (ARRAY['HELD'::text, 'EXPIRED'::text, 'CANCELLED'::text, 'CONFIRMED'::text, 'REVERSAL_PENDING'::text, 'REVERSED'::text])),
  seat_count integer NOT NULL CHECK (seat_count >= 1 AND seat_count <= 10),
  hold_started_at timestamp with time zone NOT NULL,
  hold_expires_at timestamp with time zone NOT NULL,
  total_amount numeric NOT NULL CHECK (total_amount > 0::numeric),
  currency text NOT NULL DEFAULT 'VND'::text CHECK (currency ~ '^[A-Z]{3}$'::text),
  confirmed_at timestamp with time zone,
  created_at timestamp with time zone NOT NULL DEFAULT now(),
  updated_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT bookings_pkey PRIMARY KEY (id),
  CONSTRAINT bookings_customer_id_fkey FOREIGN KEY (customer_id) REFERENCES movie_app.users(id),
  CONSTRAINT bookings_showtime_id_fkey FOREIGN KEY (showtime_id) REFERENCES movie_app.showtimes(id)
);
CREATE TABLE movie_app.showtime_seats (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  showtime_id uuid NOT NULL,
  hall_id uuid NOT NULL,
  seat_id uuid NOT NULL,
  state text NOT NULL DEFAULT 'AVAILABLE'::text CHECK (state = ANY (ARRAY['AVAILABLE'::text, 'HELD'::text, 'BOOKED'::text])),
  booking_id uuid,
  hold_expires_at timestamp with time zone,
  CONSTRAINT showtime_seats_pkey PRIMARY KEY (id),
  CONSTRAINT showtime_seats_showtime_id_hall_id_fkey FOREIGN KEY (showtime_id) REFERENCES movie_app.showtimes(id),
  CONSTRAINT showtime_seats_showtime_id_hall_id_fkey FOREIGN KEY (hall_id) REFERENCES movie_app.showtimes(hall_id),
  CONSTRAINT showtime_seats_seat_id_hall_id_fkey FOREIGN KEY (seat_id) REFERENCES movie_app.seats(id),
  CONSTRAINT showtime_seats_seat_id_hall_id_fkey FOREIGN KEY (hall_id) REFERENCES movie_app.seats(hall_id),
  CONSTRAINT showtime_seats_booking_id_showtime_id_fkey FOREIGN KEY (booking_id) REFERENCES movie_app.bookings(id),
  CONSTRAINT showtime_seats_booking_id_showtime_id_fkey FOREIGN KEY (showtime_id) REFERENCES movie_app.bookings(showtime_id),
  CONSTRAINT showtime_seats_booking_selection FOREIGN KEY (booking_id) REFERENCES movie_app.booking_seats(booking_id),
  CONSTRAINT showtime_seats_booking_selection FOREIGN KEY (showtime_id) REFERENCES movie_app.booking_seats(showtime_id),
  CONSTRAINT showtime_seats_booking_selection FOREIGN KEY (seat_id) REFERENCES movie_app.booking_seats(seat_id)
);
CREATE TABLE movie_app.booking_seats (
  booking_id uuid NOT NULL,
  showtime_id uuid NOT NULL,
  seat_id uuid NOT NULL,
  unit_price numeric NOT NULL CHECK (unit_price > 0::numeric),
  CONSTRAINT booking_seats_pkey PRIMARY KEY (booking_id, seat_id),
  CONSTRAINT booking_seats_booking_id_showtime_id_fkey FOREIGN KEY (booking_id) REFERENCES movie_app.bookings(id),
  CONSTRAINT booking_seats_booking_id_showtime_id_fkey FOREIGN KEY (showtime_id) REFERENCES movie_app.bookings(showtime_id),
  CONSTRAINT booking_seats_showtime_id_seat_id_fkey FOREIGN KEY (showtime_id) REFERENCES movie_app.showtime_seats(showtime_id),
  CONSTRAINT booking_seats_showtime_id_seat_id_fkey FOREIGN KEY (seat_id) REFERENCES movie_app.showtime_seats(seat_id)
);
CREATE TABLE movie_app.payment_attempts (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  booking_id uuid NOT NULL,
  provider text NOT NULL CHECK (provider = ANY (ARRAY['SEPAY'::text, 'PAYPAL'::text, 'FAKE'::text])),
  provider_environment text NOT NULL CHECK (provider_environment = ANY (ARRAY['TEST'::text, 'SANDBOX'::text, 'LIVE'::text])),
  payment_method text NOT NULL CHECK (payment_method = ANY (ARRAY['BANK_TRANSFER'::text, 'CARD'::text, 'FAKE'::text])),
  provider_order_reference text,
  provider_reference text,
  idempotency_key uuid NOT NULL DEFAULT gen_random_uuid() UNIQUE,
  amount numeric NOT NULL CHECK (amount > 0::numeric),
  currency text NOT NULL CHECK (currency ~ '^[A-Z]{3}$'::text),
  provider_amount numeric NOT NULL CHECK (provider_amount > 0::numeric),
  provider_currency text NOT NULL CHECK (provider_currency = ANY (ARRAY['VND'::text, 'USD'::text])),
  exchange_rate numeric NOT NULL CHECK (exchange_rate > 0::numeric),
  exchange_rate_source text,
  exchange_rate_quoted_at timestamp with time zone,
  status text NOT NULL DEFAULT 'CREATED'::text CHECK (status = ANY (ARRAY['CREATED'::text, 'PENDING'::text, 'UNKNOWN'::text, 'SUCCESS'::text, 'FAILED'::text, 'CANCELLED'::text])),
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamp with time zone NOT NULL DEFAULT now(),
  updated_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT payment_attempts_pkey PRIMARY KEY (id),
  CONSTRAINT payment_attempts_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES movie_app.bookings(id)
);
CREATE TABLE movie_app.payment_events (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  payment_attempt_id uuid NOT NULL,
  provider_event_id text,
  event_type text NOT NULL CHECK (event_type = ANY (ARRAY['CALLBACK'::text, 'STATUS_QUERY'::text, 'RECONCILIATION'::text])),
  reported_status text NOT NULL CHECK (reported_status = ANY (ARRAY['SUCCESS'::text, 'FAILED'::text, 'CANCELLED'::text, 'UNKNOWN'::text, 'PENDING'::text])),
  verification_status text NOT NULL CHECK (verification_status = ANY (ARRAY['VERIFIED'::text, 'REJECTED'::text])),
  reported_reference text,
  reported_amount numeric,
  reported_currency text,
  verification_reason text,
  received_at timestamp with time zone NOT NULL DEFAULT now(),
  processed_at timestamp with time zone,
  CONSTRAINT payment_events_pkey PRIMARY KEY (id),
  CONSTRAINT payment_events_payment_attempt_id_fkey FOREIGN KEY (payment_attempt_id) REFERENCES movie_app.payment_attempts(id)
);
CREATE TABLE movie_app.payment_reversals (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  payment_attempt_id uuid NOT NULL,
  operation_type text NOT NULL CHECK (operation_type = ANY (ARRAY['REFUND'::text, 'CANCEL'::text])),
  reason text NOT NULL CHECK (btrim(reason) <> ''::text),
  amount numeric NOT NULL CHECK (amount > 0::numeric),
  currency text NOT NULL CHECK (currency = ANY (ARRAY['VND'::text, 'USD'::text])),
  status text NOT NULL DEFAULT 'REQUESTED'::text CHECK (status = ANY (ARRAY['REQUESTED'::text, 'PENDING'::text, 'SUCCESS'::text, 'FAILED'::text, 'UNKNOWN'::text])),
  provider_reference text,
  idempotency_key uuid NOT NULL DEFAULT gen_random_uuid() UNIQUE,
  retry_count integer NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
  last_error text,
  created_at timestamp with time zone NOT NULL DEFAULT now(),
  updated_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT payment_reversals_pkey PRIMARY KEY (id),
  CONSTRAINT payment_reversals_payment_attempt_id_fkey FOREIGN KEY (payment_attempt_id) REFERENCES movie_app.payment_attempts(id)
);
CREATE TABLE movie_app.tickets (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  booking_id uuid NOT NULL UNIQUE,
  qr_token_hash text NOT NULL UNIQUE CHECK (btrim(qr_token_hash) <> ''::text),
  qr_token_ciphertext bytea NOT NULL CHECK (octet_length(qr_token_ciphertext) > 0),
  qr_key_version text NOT NULL CHECK (btrim(qr_key_version) <> ''::text),
  customer_name_snapshot text NOT NULL,
  ticket_details_snapshot jsonb NOT NULL CHECK (jsonb_typeof(ticket_details_snapshot) = 'object'::text AND ticket_details_snapshot ?& ARRAY['movie'::text, 'cinema'::text, 'showtime'::text, 'seats'::text, 'booking_id'::text, 'price'::text, 'currency'::text]),
  admitted_count integer NOT NULL DEFAULT 0 CHECK (admitted_count >= 0 AND admitted_count <= 10),
  issued_at timestamp with time zone NOT NULL DEFAULT now(),
  used_at timestamp with time zone,
  used_by uuid,
  CONSTRAINT tickets_pkey PRIMARY KEY (id),
  CONSTRAINT tickets_booking_id_fkey FOREIGN KEY (booking_id) REFERENCES movie_app.bookings(id),
  CONSTRAINT tickets_used_by_fkey FOREIGN KEY (used_by) REFERENCES movie_app.users(id)
);
CREATE TABLE movie_app.ticket_validation_logs (
  id uuid NOT NULL DEFAULT gen_random_uuid(),
  ticket_id uuid,
  staff_id uuid NOT NULL,
  expected_showtime_id uuid NOT NULL,
  request_id uuid NOT NULL UNIQUE,
  qr_token_hash text NOT NULL,
  requested_count integer,
  admitted_count integer NOT NULL DEFAULT 0 CHECK (admitted_count >= 0 AND admitted_count <= 10),
  result text NOT NULL CHECK (result = ANY (ARRAY['ACCEPTED'::text, 'INVALID_QR'::text, 'FULLY_USED'::text, 'WRONG_SHOWTIME'::text, 'INVALID_COUNT'::text, 'EXCEEDS_REMAINING'::text, 'INVALID_SHOWTIME'::text, 'CHECK_IN_TOO_EARLY'::text, 'CHECK_IN_TOO_LATE'::text])),
  scanned_at timestamp with time zone NOT NULL DEFAULT now(),
  CONSTRAINT ticket_validation_logs_pkey PRIMARY KEY (id),
  CONSTRAINT ticket_validation_logs_staff_id_fkey FOREIGN KEY (staff_id) REFERENCES movie_app.users(id),
  CONSTRAINT ticket_validation_logs_expected_showtime_id_fkey FOREIGN KEY (expected_showtime_id) REFERENCES movie_app.showtimes(id),
  CONSTRAINT ticket_validation_logs_ticket_id_fkey FOREIGN KEY (ticket_id) REFERENCES movie_app.tickets(id)
);