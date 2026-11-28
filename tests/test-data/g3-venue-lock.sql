-- Only the fixed disposable g3_browser_tests database. No provider or live data.
DO $$
DECLARE loc uuid; cinema uuid; template uuid; room uuid; movie uuid; screening uuid;
BEGIN
  IF current_database()<>'g3_browser_tests' THEN RAISE EXCEPTION 'G3 browser DB required'; END IF;
  INSERT INTO movie_app.locations(name,code) VALUES('G3 lock district','g3-browser-lock') ON CONFLICT(code) DO NOTHING;
  SELECT id INTO STRICT loc FROM movie_app.locations WHERE code='g3-browser-lock';
  INSERT INTO movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes)
    VALUES(loc,'G3 locked Cinema','Synthetic only',0,0) ON CONFLICT(location_id,name) DO NOTHING;
  SELECT id INTO STRICT cinema FROM movie_app.cinemas WHERE location_id=loc AND name='G3 locked Cinema';
  UPDATE movie_app.cinemas SET check_in_opens_before_minutes=0,check_in_closes_after_minutes=0 WHERE id=cinema;
  SELECT id INTO STRICT template FROM movie_app.seat_layouts WHERE name='G3 browser template';
  INSERT INTO movie_app.halls(cinema_id,seat_layout_id,name) VALUES(cinema,template,'G3 lifetime-locked Hall') ON CONFLICT(cinema_id,name) DO NOTHING;
  SELECT id INTO STRICT room FROM movie_app.halls WHERE cinema_id=cinema AND name='G3 lifetime-locked Hall';
  IF (SELECT layout_locked_at IS NULL FROM movie_app.halls WHERE id=room) THEN
    INSERT INTO movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code)
      SELECT room,template,id,seat_code FROM movie_app.seat_layout_positions p WHERE p.seat_layout_id=template
      AND NOT EXISTS(SELECT 1 FROM movie_app.seats s WHERE s.hall_id=room AND s.seat_layout_position_id=p.id);
    INSERT INTO movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url)
      VALUES('g3-browser-lock-fixture','G3 browser lock fixture','Synthetic only',60,'P','http://127.0.0.1:15178/images/chronicles-of-dust.png')
      ON CONFLICT(slug) DO NOTHING;
    SELECT id INTO STRICT movie FROM movie_app.movies WHERE slug='g3-browser-lock-fixture';
    INSERT INTO movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status)
      VALUES(movie,room,clock_timestamp()+interval '1 day',100,'DRAFT') RETURNING id INTO screening;
    UPDATE movie_app.showtimes SET status='REMOVED' WHERE id=screening;
    DELETE FROM movie_app.showtimes WHERE id=screening;
  END IF;
END $$;
