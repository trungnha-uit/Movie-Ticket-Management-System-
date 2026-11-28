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
