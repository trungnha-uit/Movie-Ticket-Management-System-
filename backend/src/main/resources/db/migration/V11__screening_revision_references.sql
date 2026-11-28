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
