-- Synthetic purchase only, in the guarded disposable g2_tests database.
DO $$
DECLARE
  actor uuid := '%s'; loc uuid; cinema uuid; layout uuid; hall uuid;
  pos uuid; seat uuid; movie uuid; screening uuid; booking uuid; payment uuid;
BEGIN
  IF NOT EXISTS (SELECT 1 FROM movie_app.current_system_settings) THEN
    WITH v AS (INSERT INTO movie_app.system_setting_versions(max_seats,m_seat_holds,m_movie_gap,m_refund,source)
      VALUES(10,10,15,180,'INITIAL_OWNER_POLICY') RETURNING id)
    INSERT INTO movie_app.current_system_settings SELECT true,id FROM v;
  END IF;
  INSERT INTO movie_app.locations(name,code) VALUES('G2 fixture',gen_random_uuid()::text) RETURNING id INTO loc;
  INSERT INTO movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes)
    VALUES(loc,'G2 fixture','Test only',60,60) RETURNING id INTO cinema;
  INSERT INTO movie_app.seat_layouts(name) VALUES(gen_random_uuid()::text) RETURNING id INTO layout;
  INSERT INTO movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y)
    VALUES(layout,'A1','A',1,1,1) RETURNING id INTO pos;
  INSERT INTO movie_app.halls(cinema_id,seat_layout_id,name) VALUES(cinema,layout,'G2') RETURNING id INTO hall;
  INSERT INTO movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code) VALUES(hall,layout,pos,'A1') RETURNING id INTO seat;
  INSERT INTO movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url)
    VALUES(gen_random_uuid()::text,'G2 fixture','Test only',100,'P','fixture://poster') RETURNING id INTO movie;
  INSERT INTO movie_app.showtimes(movie_id,hall_id,starts_at,base_price)
    VALUES(movie,hall,now()+interval '4 hours',100) RETURNING id INTO screening;
  INSERT INTO movie_app.showtime_seats(showtime_id,hall_id,seat_id) VALUES(screening,hall,seat);
  INSERT INTO movie_app.bookings(customer_id,showtime_id,seat_count,hold_started_at,hold_expires_at,total_amount)
    VALUES(actor,screening,1,now(),now()+interval '10 minutes',100) RETURNING id INTO booking;
  INSERT INTO movie_app.booking_seats VALUES(booking,screening,seat,100);
  UPDATE movie_app.showtime_seats SET state='HELD',booking_id=booking,
    hold_expires_at=(SELECT b.hold_expires_at FROM movie_app.bookings b WHERE b.id=booking) WHERE showtime_id=screening;
  INSERT INTO movie_app.payment_attempts(booking_id,provider,provider_environment,payment_method,provider_reference,
    amount,currency,provider_amount,provider_currency,exchange_rate,status,is_active)
    VALUES(booking,'FAKE','TEST','FAKE',gen_random_uuid()::text,100,'VND',100,'VND',1,'SUCCESS',false) RETURNING id INTO payment;
  INSERT INTO movie_app.payment_events(payment_attempt_id,event_type,reported_status,verification_status,
    reported_reference,reported_amount,reported_currency,provider_occurred_at,processed_at)
    SELECT id,'CALLBACK','SUCCESS','VERIFIED',provider_reference,100,'VND',clock_timestamp(),clock_timestamp()
    FROM movie_app.payment_attempts WHERE id=payment;
  UPDATE movie_app.bookings SET status='CONFIRMED',confirmed_at=now() WHERE id=booking;
  UPDATE movie_app.showtime_seats SET state='BOOKED',hold_expires_at=NULL WHERE booking_id=booking;
  INSERT INTO movie_app.tickets(booking_id,qr_token_hash,qr_token_ciphertext,qr_key_version,customer_name_snapshot,ticket_details_snapshot)
    VALUES(booking,gen_random_uuid()::text,decode('01','hex'),'fixture','Historical Customer',
      jsonb_build_object('movie','Historical movie','cinema','Historical cinema','showtime',screening::text,
        'seats',jsonb_build_array('A1'),'booking_id',booking::text,'price',100,'currency','VND'));
END $$;
