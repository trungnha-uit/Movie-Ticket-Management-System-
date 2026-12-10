-- Run through psql inside the dedicated development container.
BEGIN;

DO $$
BEGIN
    IF current_database() <> 'movie_ticket_dev' OR current_user <> 'movie_ticket_dev'
       OR inet_server_addr() IS NOT NULL THEN
        RAISE EXCEPTION 'Seed requires a socket connection to the local movie_ticket_dev database';
    END IF;
END $$;

SELECT pg_advisory_xact_lock(hashtext('movie_ticket_dev_seed'));
CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA extensions;
SET LOCAL search_path = movie_app, pg_catalog;

INSERT INTO users (email, password_hash, full_name, role, status, email_verified_at)
SELECT fixture.email, extensions.crypt('MovieDev2026!', extensions.gen_salt('bf', 10)),
       fixture.full_name, fixture.role, 'ACTIVE', now()
FROM (VALUES
    ('admin@movie-ticket.test', 'Dev Admin', 'ADMIN'),
    ('staff@movie-ticket.test', 'Dev Cinema Staff', 'CINEMA_STAFF'),
    ('customer@movie-ticket.test', 'Dev Customer', 'CUSTOMER')
) AS fixture(email, full_name, role)
WHERE NOT EXISTS (SELECT 1 FROM users WHERE users.email = fixture.email)
ON CONFLICT (email) DO NOTHING;

INSERT INTO locations (code, name) VALUES
    ('dev-hcm', 'Hồ Chí Minh'),
    ('dev-hanoi', 'Hà Nội')
ON CONFLICT (code) DO NOTHING;

INSERT INTO cinemas (location_id, name, address, check_in_opens_before_minutes, check_in_closes_after_minutes)
SELECT locations.id, fixture.name, fixture.address, 60, 60
FROM (VALUES
    ('dev-hcm', 'Dev Cinema Sài Gòn', 'Quận 1, Hồ Chí Minh'),
    ('dev-hanoi', 'Dev Cinema Hà Nội', 'Hoàn Kiếm, Hà Nội')
) AS fixture(location_code, name, address)
JOIN locations ON locations.code = fixture.location_code
ON CONFLICT (location_id, name) DO NOTHING;

WITH new_layout AS (
    INSERT INTO seat_layouts (name) VALUES ('Dev Standard')
    ON CONFLICT (name) DO NOTHING
    RETURNING id
)
INSERT INTO seat_layout_positions (seat_layout_id, seat_code, row_label, column_number, position_x, position_y)
SELECT new_layout.id, chr(65 + row_index) || column_number, chr(65 + row_index),
       column_number, column_number - 1, row_index
FROM new_layout
CROSS JOIN generate_series(0, 3) AS row_index
CROSS JOIN generate_series(1, 9) AS column_number
WHERE column_number <> 5;

WITH new_halls AS (
    INSERT INTO halls (cinema_id, seat_layout_id, name)
    SELECT cinemas.id, seat_layouts.id, 'Dev Hall 1'
    FROM cinemas
    JOIN locations ON locations.id = cinemas.location_id
    CROSS JOIN seat_layouts
    WHERE (locations.code, cinemas.name) IN (
        ('dev-hcm', 'Dev Cinema Sài Gòn'), ('dev-hanoi', 'Dev Cinema Hà Nội')
    ) AND seat_layouts.name = 'Dev Standard'
    ON CONFLICT (cinema_id, name) DO NOTHING
    RETURNING id, seat_layout_id
)
INSERT INTO seats (hall_id, seat_layout_id, seat_layout_position_id, seat_code)
SELECT new_halls.id, new_halls.seat_layout_id, positions.id, positions.seat_code
FROM new_halls
JOIN seat_layout_positions AS positions ON positions.seat_layout_id = new_halls.seat_layout_id;

INSERT INTO staff_cinema_assignments (staff_id, cinema_id, assigned_by)
SELECT staff.id, cinemas.id, admin.id
FROM users AS staff
CROSS JOIN users AS admin
CROSS JOIN cinemas
JOIN locations ON locations.id = cinemas.location_id
WHERE staff.email = 'staff@movie-ticket.test' AND staff.role = 'CINEMA_STAFF' AND staff.status = 'ACTIVE'
  AND admin.email = 'admin@movie-ticket.test' AND admin.role = 'ADMIN' AND admin.status = 'ACTIVE'
  AND locations.code = 'dev-hcm' AND cinemas.name = 'Dev Cinema Sài Gòn'
  AND NOT EXISTS (SELECT 1 FROM staff_cinema_assignments WHERE staff_id = staff.id)
ON CONFLICT (staff_id) DO NOTHING;

INSERT INTO genres (name, slug) VALUES
    ('Adventure', 'adventure'), ('Mystery', 'mystery'), ('Drama', 'drama'), ('Sci-Fi', 'sci-fi')
ON CONFLICT DO NOTHING;

INSERT INTO movies (slug, title, description, duration_minutes, age_rating, poster_url, release_date)
VALUES
    ('dev-chronicles-of-dust', 'Chronicles of Dust', 'Một đoàn thám hiểm tìm dấu vết của thành phố bị vùi lấp.', 110, 'T13', '/images/chronicles-of-dust.png', current_date - 7),
    ('dev-echoes-of-the-abyss', 'Echoes of the Abyss', 'Một tín hiệu lạ đưa nhóm nghiên cứu xuống vùng biển sâu.', 105, 'T13', '/images/echoes-of-the-abyss.png', current_date - 7),
    ('dev-midnight-in-kyoto', 'Midnight in Kyoto', 'Hai người lạ gặp nhau khi chuyến tàu cuối đêm bị hủy.', 95, 'P', '/images/midnight-in-kyoto.png', current_date - 7),
    ('dev-the-last-nocturne', 'The Last Nocturne', 'Một nhạc sĩ đi tìm bản nhạc thất lạc của người thầy cũ.', 100, 'T13', '/images/the-last-nocturne.png', current_date - 7)
ON CONFLICT (slug) DO NOTHING;

INSERT INTO movie_genres (movie_id, genre_id)
SELECT movies.id, genres.id
FROM (VALUES
    ('dev-chronicles-of-dust', 'adventure'), ('dev-echoes-of-the-abyss', 'sci-fi'),
    ('dev-midnight-in-kyoto', 'drama'), ('dev-the-last-nocturne', 'mystery')
) AS fixture(movie_slug, genre_slug)
JOIN movies ON movies.slug = fixture.movie_slug
JOIN genres ON genres.slug = fixture.genre_slug
ON CONFLICT DO NOTHING;

WITH slots AS (
    SELECT movies.id AS movie_id, halls.id AS hall_id, movies.duration_minutes, fixture.price,
           (((now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date + day_offset) + fixture.starts_at)
               AT TIME ZONE 'Asia/Ho_Chi_Minh' AS starts_at
    FROM (VALUES
        ('dev-chronicles-of-dust', time '10:00', 85000), ('dev-echoes-of-the-abyss', time '13:30', 95000),
        ('dev-midnight-in-kyoto', time '17:00', 105000), ('dev-the-last-nocturne', time '20:30', 115000)
    ) AS fixture(movie_slug, starts_at, price)
    JOIN movies ON movies.slug = fixture.movie_slug AND movies.status = 'ACTIVE'
    CROSS JOIN halls
    JOIN cinemas ON cinemas.id = halls.cinema_id
    JOIN locations ON locations.id = cinemas.location_id
    CROSS JOIN generate_series(0, 4) AS day_offset
    WHERE halls.name = 'Dev Hall 1' AND (locations.code, cinemas.name) IN (
        ('dev-hcm', 'Dev Cinema Sài Gòn'), ('dev-hanoi', 'Dev Cinema Hà Nội')
    )
), new_showtimes AS (
    INSERT INTO showtimes (movie_id, hall_id, starts_at, base_price, status)
    SELECT slots.movie_id, slots.hall_id, slots.starts_at, slots.price, 'PUBLISHED'
    FROM slots
    CROSS JOIN current_system_settings AS current_settings
    JOIN system_setting_versions AS settings ON settings.id = current_settings.version_id
    WHERE slots.starts_at > now()
      AND NOT EXISTS (
          SELECT 1 FROM showtimes AS existing
          WHERE existing.hall_id = slots.hall_id
            AND (existing.starts_at = slots.starts_at OR (existing.status <> 'REMOVED'
                 AND existing.starts_at < slots.starts_at + make_interval(mins => slots.duration_minutes)
                     + make_interval(mins => settings.m_movie_gap::integer)
                 AND existing.buffer_ends_at > slots.starts_at))
      )
    ORDER BY slots.hall_id, slots.starts_at
    ON CONFLICT ON CONSTRAINT showtimes_no_overlap DO NOTHING
    RETURNING id, hall_id
)
INSERT INTO showtime_seats (showtime_id, hall_id, seat_id)
SELECT new_showtimes.id, new_showtimes.hall_id, seats.id
FROM new_showtimes
JOIN seats ON seats.hall_id = new_showtimes.hall_id;

COMMIT;
