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
