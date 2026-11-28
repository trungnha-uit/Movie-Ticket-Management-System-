DO $$
DECLARE loc uuid; theater uuid; template uuid; film uuid;
BEGIN
 IF current_database()<>'g4_browser_tests' THEN RAISE EXCEPTION 'G4 browser DB required'; END IF;
 INSERT INTO movie_app.locations(name,code) VALUES('G4 browser district','g4-browser') ON CONFLICT(code) DO NOTHING;
 SELECT id INTO STRICT loc FROM movie_app.locations WHERE code='g4-browser';
 INSERT INTO movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes)
 VALUES(loc,'G4 browser Cinema','Synthetic',60,60) ON CONFLICT(location_id,name) DO NOTHING;
 SELECT id INTO STRICT theater FROM movie_app.cinemas WHERE location_id=loc AND name='G4 browser Cinema';
 INSERT INTO movie_app.seat_layouts(name) VALUES('G4 browser template') ON CONFLICT(name) DO NOTHING;
 SELECT id INTO STRICT template FROM movie_app.seat_layouts WHERE name='G4 browser template';
 INSERT INTO movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y)
 SELECT template,'A'||n,'A',n,n,0 FROM generate_series(1,2) n
 WHERE NOT EXISTS(SELECT 1 FROM movie_app.seat_layout_positions WHERE seat_layout_id=template AND seat_code='A'||n);
 INSERT INTO movie_app.halls(cinema_id,seat_layout_id,name) VALUES(theater,template,'G4 Hall A'),(theater,template,'G4 Hall B') ON CONFLICT(cinema_id,name) DO NOTHING;
 INSERT INTO movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code)
 SELECT h.id,template,p.id,p.seat_code FROM movie_app.halls h CROSS JOIN movie_app.seat_layout_positions p
 WHERE h.cinema_id=theater AND p.seat_layout_id=template
 AND NOT EXISTS(SELECT 1 FROM movie_app.seats s WHERE s.hall_id=h.id AND s.seat_layout_position_id=p.id);
 INSERT INTO movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url)
 VALUES('g4-browser-film','G4 browser film','Synthetic scheduling film',120,'P','http://127.0.0.1:15180/images/chronicles-of-dust.png') ON CONFLICT(slug) DO NOTHING;
 SELECT id INTO STRICT film FROM movie_app.movies WHERE slug='g4-browser-film';
 -- Reset only unpurchased synthetic scheduling rows from earlier runs.
 UPDATE movie_app.showtimes SET status='REMOVED',starts_at='2030-01-01T00:00:00Z' WHERE movie_id=film
 AND NOT EXISTS(SELECT 1 FROM movie_app.bookings b WHERE b.showtime_id=movie_app.showtimes.id);
END $$;
