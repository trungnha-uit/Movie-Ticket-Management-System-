BEGIN;
SET LOCAL search_path=movie_app,pg_catalog;
SET LOCAL lock_timeout='5s';

CREATE TEMP TABLE demo_result (daily int, checkin uuid, created boolean, opens_at timestamptz) ON COMMIT DROP;

DO $$
DECLARE
    first_day date := DATE '__FROM__'; days int := __DAYS__;
    today date := (clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
    customer users%ROWTYPE; cinema cinemas%ROWTYPE; layout uuid; film movies%ROWTYPE;
    room uuid; room_name text; screening showtimes%ROWTYPE; instant timestamptz;
    demo_show uuid; selected uuid[]; labels text[]; request_key uuid; booking bookings%ROWTYPE;
    attempt payment_attempts%ROWTYPE; verified uuid;
    code jsonb := convert_from(decode('__CODE__','base64'),'UTF8')::jsonb;
    daily_count int := 0; checkin_opens_at timestamptz;
BEGIN
    IF current_database()<>'movie_ticket_dev' OR current_user<>'movie_ticket_dev' OR inet_server_addr() IS NOT NULL THEN
        RAISE EXCEPTION 'Demo data requires a socket connection to the Docker development database';
    END IF;
    IF first_day <= today THEN RAISE EXCEPTION 'Choose tomorrow or a later date in Vietnam time'; END IF;
    PERFORM pg_advisory_xact_lock(hashtext('movie_ticket_dev_demo_sales'));
    SELECT * INTO STRICT customer FROM users WHERE email='customer@movie-ticket.test' AND role='CUSTOMER'
        AND status='ACTIVE' AND email_verified_at IS NOT NULL;
    SELECT c.* INTO STRICT cinema FROM cinemas c JOIN staff_cinema_assignments a ON a.cinema_id=c.id
        JOIN users u ON u.id=a.staff_id WHERE u.email='staff@movie-ticket.test' AND u.role='CINEMA_STAFF' AND u.status='ACTIVE';
    SELECT id INTO STRICT layout FROM seat_layouts WHERE name='Dev Standard';

    FOR film IN SELECT * FROM movies WHERE status='ACTIVE' ORDER BY id LOOP
        room_name := 'Demo ' || film.title || ' [' || left(film.id::text, 8) || ']';
        INSERT INTO halls(cinema_id,seat_layout_id,name) VALUES(cinema.id,layout,room_name)
        ON CONFLICT (cinema_id,name) DO NOTHING;
        SELECT id INTO STRICT room FROM halls WHERE cinema_id=cinema.id AND name=room_name AND seat_layout_id=layout;
        INSERT INTO seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code)
        SELECT room,layout,p.id,p.seat_code FROM seat_layout_positions p WHERE p.seat_layout_id=layout
        AND NOT EXISTS(SELECT 1 FROM seats s WHERE s.hall_id=room AND s.seat_code=p.seat_code)
        ON CONFLICT (hall_id,seat_code) DO NOTHING;
        FOR offset_days IN 0..days-1 LOOP
            instant := ((first_day + offset_days) + time '12:00') AT TIME ZONE 'Asia/Ho_Chi_Minh';
            INSERT INTO showtimes(movie_id,hall_id,starts_at,base_price,status)
            SELECT film.id,room,instant,80000,'PUBLISHED' WHERE NOT EXISTS(
                SELECT 1 FROM showtimes s WHERE s.hall_id=room AND s.movie_id=film.id AND s.starts_at=instant AND s.status='PUBLISHED')
            ON CONFLICT ON CONSTRAINT showtimes_no_overlap DO NOTHING;
            SELECT id INTO STRICT demo_show FROM showtimes WHERE hall_id=room AND movie_id=film.id AND starts_at=instant AND status='PUBLISHED';
            INSERT INTO showtime_seats(showtime_id,hall_id,seat_id)
            SELECT demo_show,s.hall_id,s.id FROM seats s WHERE s.hall_id=room
            ON CONFLICT (showtime_id,seat_id) DO NOTHING;
            daily_count := daily_count+1;
        END LOOP;
    END LOOP;

    IF daily_count=0 THEN RAISE EXCEPTION 'Seed the local movie catalog before creating demo showtimes'; END IF;

    SELECT s.id,s.starts_at-make_interval(mins=>cinema.check_in_opens_before_minutes)
    INTO demo_show,checkin_opens_at FROM showtimes s JOIN halls h ON h.id=s.hall_id
    JOIN bookings b ON b.showtime_id=s.id AND b.creation_request_id=md5('local-demo-sale:' || s.id::text)::uuid
    JOIN ticket_admission_rights r ON r.booking_id=b.id AND r.remaining_admissions>0
    WHERE h.cinema_id=cinema.id AND h.name LIKE 'Demo check-in [%'
        AND s.status='PUBLISHED' AND clock_timestamp() BETWEEN
            s.starts_at-make_interval(mins=>cinema.check_in_opens_before_minutes)
            AND s.starts_at+make_interval(mins=>cinema.check_in_closes_after_minutes)
    ORDER BY s.starts_at DESC LIMIT 1;
    IF demo_show IS NOT NULL THEN
        INSERT INTO demo_result VALUES(daily_count,demo_show,false,checkin_opens_at);
        RETURN;
    END IF;

    IF cinema.check_in_opens_before_minutes=0 AND cinema.check_in_closes_after_minutes=0 THEN
        RAISE EXCEPTION 'Configure a check-in window for the demo Cinema';
    END IF;
    SELECT * INTO STRICT film FROM movies WHERE status='ACTIVE' ORDER BY slug LIMIT 1;
    instant := clock_timestamp()+interval '5 seconds';
    checkin_opens_at := instant-make_interval(mins=>cinema.check_in_opens_before_minutes);

    room_name := 'Demo check-in [' || to_char(instant AT TIME ZONE 'Asia/Ho_Chi_Minh','YYYY-MM-DD HH24:MI:SS.US') || ']';
    INSERT INTO halls(cinema_id,seat_layout_id,name) VALUES(cinema.id,layout,room_name) RETURNING id INTO room;
    INSERT INTO seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code)
    SELECT room,layout,p.id,p.seat_code FROM seat_layout_positions p WHERE p.seat_layout_id=layout;
    INSERT INTO showtimes(movie_id,hall_id,starts_at,base_price,status) VALUES(film.id,room,instant,80000,'PUBLISHED') RETURNING id INTO demo_show;
    request_key := md5('local-demo-sale:' || demo_show::text)::uuid;
    PERFORM pg_advisory_xact_lock(showtime_lock_key(demo_show));
    SELECT * INTO STRICT screening FROM showtimes s WHERE s.id=demo_show FOR UPDATE;
    INSERT INTO showtime_seats(showtime_id,hall_id,seat_id)
    SELECT screening.id,s.hall_id,s.id FROM seats s WHERE s.hall_id=screening.hall_id
    ON CONFLICT (showtime_id,seat_id) DO NOTHING;
    SELECT array_agg(chosen.id),array_agg(chosen.seat_code) INTO selected,labels FROM (
        SELECT s.id,s.seat_code FROM showtime_seats ss JOIN seats s ON s.id=ss.seat_id
        WHERE ss.showtime_id=screening.id AND ss.state='AVAILABLE' ORDER BY ss.seat_id
        LIMIT (SELECT least(v.max_seats::int,2)
            FROM current_system_settings c JOIN system_setting_versions v ON v.id=c.version_id)
        FOR UPDATE OF ss
    ) chosen;
    IF selected IS NULL THEN RAISE EXCEPTION 'No available demo seats for Showtime %', screening.id; END IF;
    INSERT INTO bookings(customer_id,showtime_id,seat_count,hold_started_at,hold_expires_at,total_amount,currency,creation_request_id)
    VALUES(customer.id,screening.id,cardinality(selected),now(),now(),screening.base_price*cardinality(selected),'VND',request_key)
    RETURNING * INTO booking;
    INSERT INTO booking_seats(booking_id,showtime_id,seat_id,unit_price)
    SELECT booking.id,screening.id,seat,screening.base_price FROM unnest(selected) seat;
    UPDATE showtime_seats ss SET state='HELD',booking_id=booking.id,hold_expires_at=booking.hold_expires_at
    WHERE ss.showtime_id=screening.id AND ss.seat_id=ANY(selected);
    INSERT INTO payment_attempts(booking_id,provider,provider_environment,payment_method,provider_reference,
        amount,currency,provider_amount,provider_currency,exchange_rate,status,is_active)
    VALUES(booking.id,'FAKE','TEST','FAKE','local-demo-' || booking.id,booking.total_amount,'VND',booking.total_amount,'VND',1,'SUCCESS',false)
    RETURNING * INTO attempt;
    INSERT INTO payment_events(payment_attempt_id,event_type,reported_status,verification_status,reported_reference,
        reported_amount,reported_currency,provider_occurred_at,processed_at,verification_reason)
    VALUES(attempt.id,'RECONCILIATION','SUCCESS','VERIFIED',attempt.provider_reference,attempt.amount,'VND',clock_timestamp(),clock_timestamp(),'Local demo fixture')
    RETURNING id INTO verified;
    INSERT INTO financial_events(booking_id,cinema_id,kind,payment_attempt_id,payment_event_id,amount_vnd,payment_method,environment,occurred_at,verified_at)
    SELECT booking.id,cinema.id,'COLLECTION',attempt.id,e.id,attempt.amount,'FAKE','TEST',e.provider_occurred_at,e.processed_at
    FROM payment_events e WHERE e.id=verified;
    UPDATE bookings SET status='CONFIRMED',confirmed_at=clock_timestamp() WHERE id=booking.id;
    UPDATE showtime_seats SET state='BOOKED',hold_expires_at=NULL WHERE booking_id=booking.id;
    INSERT INTO tickets(booking_id,qr_token_hash,qr_token_ciphertext,qr_key_version,customer_name_snapshot,ticket_details_snapshot)
    SELECT booking.id,code->>'hash',decode(code->>'ciphertext','hex'),code->>'version',customer.full_name,
        jsonb_build_object('movie',m.title,'movie_id',m.id,'cinema',cinema.name,'cinema_id',cinema.id,'hall',h.name,
            'showtime',r.definition,'seats',labels,'booking_id',booking.id,'price',booking.total_amount,'currency','VND')
    FROM booking_screening_revisions br JOIN showtime_revisions r ON (r.showtime_id,r.version)=(br.showtime_id,br.version)
    JOIN movies m ON m.id=screening.movie_id JOIN halls h ON h.id=screening.hall_id WHERE br.booking_id=booking.id;
    INSERT INTO demo_result VALUES(daily_count,demo_show,true,checkin_opens_at);
END $$;

SELECT json_build_object('daily',daily,'created',created,'checkin',checkin,
    'waitMs',greatest(0,ceil(extract(epoch FROM (opens_at-clock_timestamp()))*1000))) FROM demo_result;
COMMIT;
