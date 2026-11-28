DO $$
DECLARE v_admin uuid; v_location uuid; v_cinema uuid; v_layout uuid; v_hall uuid; v_film uuid; v_screening uuid; n integer;
BEGIN
 IF current_database()<>'g5_browser_tests' THEN RAISE EXCEPTION 'Disposable G5 browser DB required'; END IF;
 INSERT INTO movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
 VALUES('g5-admin-__RUN__@example.test','synthetic-unusable-hash','G5 fixture Admin','ADMIN','ACTIVE',now()) RETURNING id INTO v_admin;
 PERFORM movie_app.change_system_settings(v_admin,(SELECT version_id FROM movie_app.current_system_settings),2,10,15,180);
 INSERT INTO movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
 VALUES('g5-customer-__RUN__@example.test',extensions.crypt('G5BrowserTests2026!',extensions.gen_salt('bf')),'G5 Customer','CUSTOMER','ACTIVE',now());
 INSERT INTO movie_app.locations(name,code) VALUES('G5 Location __RUN__','g5-__RUN__') RETURNING id INTO v_location;
 INSERT INTO movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes) VALUES(v_location,'G5 Cinema','Synthetic',60,60) RETURNING id INTO v_cinema;
 INSERT INTO movie_app.seat_layouts(name) VALUES('G5 template __RUN__') RETURNING id INTO v_layout;
 FOR n IN 1..4 LOOP
  INSERT INTO movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y)
  VALUES(v_layout,'E'||n,'E',n,n,0);
 END LOOP;
 INSERT INTO movie_app.halls(cinema_id,seat_layout_id,name) VALUES(v_cinema,v_layout,'G5 Hall') RETURNING id INTO v_hall;
 INSERT INTO movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code)
 SELECT v_hall,v_layout,id,seat_code FROM movie_app.seat_layout_positions WHERE seat_layout_id=v_layout;
 INSERT INTO movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url)
 VALUES('g5-__RUN__','G5 film','Synthetic',120,'P','http://127.0.0.1:15180/images/chronicles-of-dust.png') RETURNING id INTO v_film;
 FOR n IN 1..4 LOOP
  INSERT INTO movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status)
  VALUES(v_film,v_hall,'2038-01-01T12:00:00Z'::timestamptz+make_interval(days=>n),100000,'PUBLISHED') RETURNING id INTO v_screening;
  INSERT INTO movie_app.showtime_seats(showtime_id,hall_id,seat_id) SELECT v_screening,v_hall,id FROM movie_app.seats WHERE hall_id=v_hall;
 END LOOP;
END $$;
