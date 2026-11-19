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
