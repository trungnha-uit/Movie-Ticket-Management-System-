-- Fresh synthetic run; never change an earlier purchase to reset a test.
DO $$
DECLARE theater uuid; template uuid; room uuid; film uuid; screening uuid;
 actor uuid; purchase uuid; payment uuid; allocation record; kind text;
BEGIN
 IF current_database()<>'g4_browser_tests' THEN RAISE EXCEPTION 'Disposable G4 browser DB required'; END IF;
 SELECT c.id INTO STRICT theater FROM movie_app.cinemas c JOIN movie_app.locations l ON l.id=c.location_id WHERE l.code='g4-browser' AND c.name='G4 browser Cinema';
 SELECT id INTO STRICT template FROM movie_app.seat_layouts WHERE name='G4 browser template';
 INSERT INTO movie_app.halls(cinema_id,seat_layout_id,name) VALUES(theater,template,'Public __RUN__') RETURNING id INTO room;
 INSERT INTO movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code)
 SELECT room,template,id,seat_code FROM movie_app.seat_layout_positions WHERE seat_layout_id=template;
 INSERT INTO movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url)
 VALUES('g4-public-__RUN__','G4 public film','Public scheduling synthetic fixture',120,'P','http://127.0.0.1:15180/images/chronicles-of-dust.png') RETURNING id INTO film;
 FOREACH kind IN ARRAY ARRAY['AVAILABLE','DRAFT','REMOVED','HELD','BOOKED'] LOOP
  INSERT INTO movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status)
  VALUES(film,room,CASE kind WHEN 'AVAILABLE' THEN '2037-08-01T00:00:00+07:00'::timestamptz WHEN 'DRAFT' THEN '2037-08-01T03:00:00+07:00'::timestamptz WHEN 'REMOVED' THEN '2037-08-01T06:00:00+07:00'::timestamptz WHEN 'HELD' THEN '2037-08-01T12:00:00+07:00'::timestamptz ELSE '2037-08-01T18:00:00+07:00'::timestamptz END,100000,
   CASE WHEN kind IN ('DRAFT','REMOVED') THEN kind ELSE 'PUBLISHED' END) RETURNING id INTO screening;
  INSERT INTO movie_app.showtime_seats(showtime_id,hall_id,seat_id) SELECT screening,room,id FROM movie_app.seats WHERE hall_id=room;
  IF kind NOT IN ('HELD','BOOKED') THEN CONTINUE; END IF;
  INSERT INTO movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
  VALUES(lower(kind)||'-__RUN__@example.test','synthetic-unusable-hash','G4 fixture Customer','CUSTOMER','ACTIVE',now()) RETURNING id INTO actor;
  INSERT INTO movie_app.bookings(customer_id,showtime_id,seat_count,hold_started_at,hold_expires_at,total_amount)
  VALUES(actor,screening,2,now(),now()+interval '10 minutes',200000) RETURNING id INTO purchase;
  FOR allocation IN SELECT seat_id FROM movie_app.showtime_seats WHERE showtime_id=screening LOOP
   INSERT INTO movie_app.booking_seats(booking_id,showtime_id,seat_id,unit_price) VALUES(purchase,screening,allocation.seat_id,100000);
  END LOOP;
  UPDATE movie_app.showtime_seats SET state='HELD',booking_id=purchase,hold_expires_at=(SELECT hold_expires_at FROM movie_app.bookings WHERE id=purchase) WHERE showtime_id=screening;
  IF kind='BOOKED' THEN
   INSERT INTO movie_app.payment_attempts(booking_id,provider,provider_environment,payment_method,provider_reference,amount,currency,provider_amount,provider_currency,exchange_rate,status,is_active)
   VALUES(purchase,'FAKE','TEST','FAKE',gen_random_uuid()::text,200000,'VND',200000,'VND',1,'SUCCESS',false) RETURNING id INTO payment;
   INSERT INTO movie_app.payment_events(payment_attempt_id,event_type,reported_status,verification_status,reported_reference,reported_amount,reported_currency,provider_occurred_at,processed_at)
   SELECT id,'CALLBACK','SUCCESS','VERIFIED',provider_reference,200000,'VND',clock_timestamp(),clock_timestamp() FROM movie_app.payment_attempts WHERE id=payment;
   UPDATE movie_app.bookings SET status='CONFIRMED',confirmed_at=now() WHERE id=purchase;
   UPDATE movie_app.showtime_seats SET state='BOOKED',hold_expires_at=NULL WHERE showtime_id=screening;
   INSERT INTO movie_app.tickets(booking_id,qr_token_hash,qr_token_ciphertext,qr_key_version,customer_name_snapshot,ticket_details_snapshot)
   VALUES(purchase,gen_random_uuid()::text,decode('01','hex'),'fixture','G4 fixture Customer',jsonb_build_object('movie','G4 public film','cinema','G4 browser Cinema','showtime',screening::text,'booking_id',purchase::text,'seats',jsonb_build_array('A1','A2'),'price',200000,'currency','VND'));
  END IF;
 END LOOP;
END $$;
