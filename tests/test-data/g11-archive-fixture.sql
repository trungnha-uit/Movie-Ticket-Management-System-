DO $$
DECLARE
    customer_id uuid;
    showtime_id uuid;
    old_booking uuid:=gen_random_uuid();
    booking_time timestamptz:=clock_timestamp()-interval '3 years 1 day';
    fixture_show movie_app.showtimes%ROWTYPE;
BEGIN
    IF current_database()!~'^g11_[0-9a-f]{12}_source$' THEN RAISE EXCEPTION 'Isolated G11 database required'; END IF;
    SELECT * INTO STRICT fixture_show FROM movie_app.showtimes ORDER BY id LIMIT 1;
    SELECT id INTO STRICT customer_id FROM movie_app.users
    WHERE role='CUSTOMER' AND email_verified_at IS NOT NULL ORDER BY id LIMIT 1;
    INSERT INTO movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status)
    VALUES(fixture_show.movie_id,fixture_show.hall_id,booking_time+interval '1 day',100000,'PUBLISHED')
    RETURNING id INTO showtime_id;
    INSERT INTO movie_app.showtime_seats(showtime_id,hall_id,seat_id)
    SELECT showtime_id,fixture_show.hall_id,s.id FROM movie_app.seats s WHERE s.hall_id=fixture_show.hall_id;
    -- Manufacture the historical row without overriding the real server clock.
    -- Temporarily bypass the two current-time insert guards in this isolated fixture.
    ALTER TABLE movie_app.bookings DISABLE TRIGGER guard_booking_changes;
    ALTER TABLE movie_app.booking_seats DISABLE TRIGGER validate_seat_price;
    INSERT INTO movie_app.bookings(id,customer_id,showtime_id,status,seat_count,hold_started_at,hold_expires_at,
        total_amount,currency,creation_request_id,settings_version_id,captured_max_seats,captured_hold_minutes,
        captured_refund_minutes,settings_provenance,created_at,updated_at)
    SELECT old_booking,customer_id,showtime_id,'EXPIRED',1,booking_time,
        booking_time+make_interval(mins=>v.m_seat_holds::integer),100000,'VND',gen_random_uuid(),v.id,
        v.max_seats,v.m_seat_holds,v.m_refund,'CAPTURED',booking_time,booking_time
    FROM movie_app.system_setting_versions v JOIN movie_app.current_system_settings c ON c.version_id=v.id;
    INSERT INTO movie_app.booking_seats(booking_id,showtime_id,seat_id,unit_price)
    SELECT old_booking,showtime_id,s.id,100000 FROM movie_app.seats s WHERE s.hall_id=fixture_show.hall_id ORDER BY s.id LIMIT 1;
    SET CONSTRAINTS ALL IMMEDIATE;
    ALTER TABLE movie_app.bookings ENABLE TRIGGER guard_booking_changes;
    ALTER TABLE movie_app.booking_seats ENABLE TRIGGER validate_seat_price;
    UPDATE movie_app.transaction_retention SET
        last_business_activity_at=booking_time,last_intentional_access_at=booking_time,tracking_baseline_at=booking_time
    WHERE booking_id=old_booking;
    PERFORM movie_app.close_report_month(
        (SELECT id FROM movie_app.users WHERE role='ADMIN' AND status='ACTIVE' ORDER BY id LIMIT 1),
        (SELECT cinema_id FROM movie_app.halls WHERE id=fixture_show.hall_id),
        'BM22', date_trunc('month',booking_time AT TIME ZONE 'Asia/Ho_Chi_Minh')::date);
    PERFORM set_config('g11.fixture_booking',old_booking::text,false);
END $$;
SELECT current_setting('g11.fixture_booking');
