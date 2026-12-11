BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

ALTER TABLE bookings
    ADD COLUMN concessions jsonb NOT NULL DEFAULT '[]' CHECK(jsonb_typeof(concessions)='array'),
    ADD COLUMN concessions_revision integer NOT NULL DEFAULT 0 CHECK(concessions_revision>=0);
ALTER TABLE refund_requests ADD COLUMN concessions_amount numeric(14,2) NOT NULL DEFAULT 0
    CHECK(concessions_amount>=0 AND concessions_amount<=amount);

ALTER TABLE ticket_validation_logs ADD COLUMN first_admission boolean NOT NULL DEFAULT false
    CHECK(NOT first_admission OR result='ACCEPTED');
CREATE OR REPLACE FUNCTION capture_check_in_remaining() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    NEW.first_admission:=false;
    IF NEW.result = 'ACCEPTED' THEN
        SELECT remaining_admissions,admitted_count=NEW.admitted_count INTO STRICT NEW.remaining_after,NEW.first_admission
        FROM ticket_admission_rights WHERE ticket_id=NEW.ticket_id;
    END IF;
    RETURN NEW;
END $$;

CREATE FUNCTION concessions_total(p_lines jsonb) RETURNS numeric LANGUAGE sql IMMUTABLE STRICT
SET search_path = movie_app, pg_temp AS $$
    SELECT coalesce(sum(line.price * line.quantity),0)
    FROM jsonb_to_recordset(p_lines) AS line(price numeric, quantity integer)
$$;

ALTER TABLE report_allocations DROP CONSTRAINT report_allocations_report_kind_financial_event_id_key,
    ADD CONSTRAINT report_allocation_financial_component UNIQUE(report_kind,financial_event_id,component);

CREATE FUNCTION concession_event_amount(p_event financial_events) RETURNS numeric LANGUAGE plpgsql STABLE
SET search_path = movie_app, pg_temp AS $$
DECLARE extra numeric; reversal payment_reversals%ROWTYPE; captured numeric;
BEGIN
    SELECT concessions_total(concessions) INTO STRICT extra FROM bookings WHERE id=p_event.booking_id;
    IF extra=0 OR p_event.kind='COLLECTION' THEN RETURN extra; END IF;
    SELECT * INTO STRICT reversal FROM payment_reversals WHERE id=p_event.reversal_id;
    IF reversal.refund_request_id IS NOT NULL THEN
        RETURN (SELECT concessions_amount FROM refund_requests WHERE id=reversal.refund_request_id);
    END IF;
    SELECT provider_amount INTO STRICT captured FROM payment_attempts WHERE id=p_event.payment_attempt_id;
    RETURN CASE WHEN reversal.amount=captured THEN extra ELSE 0 END;
END $$;


CREATE OR REPLACE FUNCTION guard_booking_changes() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE cfg system_setting_versions%ROWTYPE; st showtimes%ROWTYPE; venue cinemas%ROWTYPE;
BEGIN
    IF TG_OP='UPDATE' THEN
        IF (NEW.concessions,NEW.concessions_revision,NEW.total_amount) IS DISTINCT FROM
           (OLD.concessions,OLD.concessions_revision,OLD.total_amount) AND
           (OLD.channel<>'ONLINE' OR OLD.status<>'HELD' OR NEW.status<>'HELD'
            OR OLD.hold_expires_at<=clock_timestamp()
            OR NEW.concessions IS NOT DISTINCT FROM OLD.concessions
            OR NEW.concessions_revision<>OLD.concessions_revision+1
            OR EXISTS(SELECT 1 FROM payment_attempts WHERE booking_id=OLD.id)) THEN
            RAISE EXCEPTION 'Concessions cannot change after the hold ends or payment starts';
        END IF;
        IF (NEW.customer_id,NEW.showtime_id,NEW.seat_count,NEW.currency,NEW.hold_started_at,
            NEW.hold_expires_at,NEW.channel,NEW.buyer_name,NEW.buyer_contact,NEW.created_by_staff_id,
            NEW.counter_payment_method,NEW.creation_request_id,NEW.settings_version_id,NEW.captured_max_seats,
            NEW.captured_hold_minutes,NEW.captured_refund_minutes,NEW.settings_provenance)
        IS DISTINCT FROM
           (OLD.customer_id,OLD.showtime_id,OLD.seat_count,OLD.currency,OLD.hold_started_at,
            OLD.hold_expires_at,OLD.channel,OLD.buyer_name,OLD.buyer_contact,OLD.created_by_staff_id,
            OLD.counter_payment_method,OLD.creation_request_id,OLD.settings_version_id,OLD.captured_max_seats,
            OLD.captured_hold_minutes,OLD.captured_refund_minutes,OLD.settings_provenance) THEN
            RAISE EXCEPTION 'Original purchase and configuration snapshots are immutable'; END IF;
        IF OLD.status='CONFIRMED' AND NEW.status<>'CONFIRMED' THEN
            RAISE EXCEPTION 'Keep confirmed purchase history; refunds are separate records'; END IF;
        RETURN NEW;
    END IF;
    IF NEW.concessions <> '[]'::jsonb OR NEW.concessions_revision <> 0 THEN
        RAISE EXCEPTION 'Add concessions after creating the online hold';
    END IF;
    PERFORM 1 FROM current_system_settings WHERE singleton FOR SHARE;
    SELECT v.* INTO STRICT cfg FROM system_setting_versions v JOIN current_system_settings c ON c.version_id=v.id;
    NEW.settings_version_id:=cfg.id; NEW.captured_max_seats:=cfg.max_seats;
    NEW.captured_hold_minutes:=cfg.m_seat_holds; NEW.captured_refund_minutes:=cfg.m_refund;
    NEW.settings_provenance:='CAPTURED'; NEW.hold_started_at:=clock_timestamp();
    NEW.hold_expires_at:=NEW.hold_started_at+make_interval(mins=>cfg.m_seat_holds::integer);
    SELECT * INTO STRICT st FROM showtimes WHERE id=NEW.showtime_id FOR UPDATE;
    IF st.status<>'PUBLISHED' THEN RAISE EXCEPTION 'Published Showtime required'; END IF;
    IF NEW.currency<>'VND' THEN RAISE EXCEPTION 'Original ticket prices must be VND'; END IF;
    IF NEW.channel='ONLINE' THEN
        PERFORM require_actor(NEW.customer_id,'CUSTOMER');
        IF NOT EXISTS(SELECT 1 FROM users WHERE id=NEW.customer_id AND email_verified_at IS NOT NULL) OR
           st.starts_at<=clock_timestamp() THEN RAISE EXCEPTION 'Online purchase requires verified Customer and future Showtime'; END IF;
    ELSE
        PERFORM require_actor(NEW.created_by_staff_id,'CINEMA_STAFF');
        SELECT c.* INTO STRICT venue FROM cinemas c JOIN halls h ON h.cinema_id=c.id WHERE h.id=st.hall_id;
        IF NOT EXISTS(SELECT 1 FROM staff_cinema_assignments WHERE staff_id=NEW.created_by_staff_id AND cinema_id=venue.id) THEN
            RAISE EXCEPTION 'Staff is not assigned to this Cinema'; END IF;
        IF clock_timestamp()<st.starts_at-make_interval(mins=>venue.check_in_opens_before_minutes) OR
           clock_timestamp()>st.starts_at+make_interval(mins=>venue.check_in_closes_after_minutes) THEN
            RAISE EXCEPTION 'Counter creation is outside Cinema check-in window'; END IF;
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION assert_booking_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE key uuid; b bookings%ROWTYPE; n integer; total numeric; owned integer; refunded integer;
BEGIN
    IF TG_TABLE_NAME='bookings' THEN key:=NEW.id;
    ELSIF TG_TABLE_NAME='payment_events' THEN SELECT booking_id INTO key FROM payment_attempts WHERE id=NEW.payment_attempt_id;
    ELSE key:=NEW.booking_id; END IF;
    SELECT * INTO b FROM bookings WHERE id=key FOR UPDATE;
    IF NOT FOUND THEN RETURN NULL; END IF;
    SELECT count(*),coalesce(sum(unit_price),0) INTO n,total FROM booking_seats WHERE booking_id=b.id;
    IF n<>b.seat_count OR total+concessions_total(b.concessions)<>b.total_amount THEN RAISE EXCEPTION 'Original selected seat count/total must match purchase'; END IF;
    IF b.status='HELD' THEN
        SELECT count(*) INTO owned FROM showtime_seats WHERE booking_id=b.id AND state='HELD' AND hold_expires_at=b.hold_expires_at;
        IF owned<>b.seat_count THEN RAISE EXCEPTION 'Hold must own all selected seats'; END IF;
    ELSIF b.status='CONFIRMED' THEN
        SELECT count(*) INTO refunded FROM refund_request_seats WHERE booking_id=b.id AND rights_state='REFUNDED';
        SELECT count(*) INTO owned FROM showtime_seats WHERE booking_id=b.id AND state='BOOKED';
        IF owned<>b.seat_count-refunded OR NOT EXISTS(SELECT 1 FROM tickets WHERE booking_id=b.id) OR NOT (
          EXISTS(SELECT 1 FROM cash_receipts WHERE booking_id=b.id AND amount=b.total_amount AND currency=b.currency) OR
          EXISTS(SELECT 1 FROM payment_attempts p JOIN payment_events e ON e.payment_attempt_id=p.id WHERE p.booking_id=b.id
            AND p.status='SUCCESS' AND e.reported_status='SUCCESS' AND e.verification_status='VERIFIED'
            AND p.amount=b.total_amount AND p.currency=b.currency AND e.reported_amount=p.provider_amount
            AND e.reported_currency=p.provider_currency AND e.reported_reference=p.provider_reference)) THEN
            RAISE EXCEPTION 'Confirmation needs retained seats, cash/verified payment and one Ticket'; END IF;
    ELSIF EXISTS(SELECT 1 FROM showtime_seats WHERE booking_id=b.id) THEN RAISE EXCEPTION 'Ended unconfirmed hold must release seats'; END IF;
    RETURN NULL;
END $$;

CREATE OR REPLACE FUNCTION guard_refund_request() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE; entry_count integer; screening_start timestamptz;
BEGIN
    IF TG_OP='UPDATE' AND NEW.concessions_amount IS DISTINCT FROM OLD.concessions_amount THEN
        RAISE EXCEPTION 'Keep the requested concession refund amount';
    END IF;
    SELECT * INTO STRICT b FROM bookings WHERE id=NEW.booking_id FOR UPDATE;
    IF TG_OP='INSERT' THEN
        PERFORM require_actor(NEW.customer_id,'CUSTOMER');
        SELECT admitted_count INTO STRICT entry_count FROM tickets WHERE booking_id=b.id FOR UPDATE;
        SELECT starts_at INTO STRICT screening_start FROM showtimes WHERE id=b.showtime_id;
        IF b.channel<>'ONLINE' OR b.customer_id<>NEW.customer_id OR b.status<>'CONFIRMED' OR entry_count<>0 OR
          clock_timestamp()>=screening_start-make_interval(mins=>b.captured_refund_minutes::integer) OR
          NOT EXISTS(SELECT 1 FROM payment_attempts p JOIN payment_events e ON e.payment_attempt_id=p.id
            WHERE p.booking_id=b.id AND p.status='SUCCESS' AND e.reported_status='SUCCESS'
            AND e.verification_status='VERIFIED' AND e.reported_amount=p.provider_amount
            AND e.reported_currency=p.provider_currency AND e.reported_reference=p.provider_reference) THEN
            RAISE EXCEPTION 'Refund requires owned captured online purchase, zero admissions and strict pre-cutoff creation'; END IF;
        IF NEW.status<>'PENDING_REVIEW' OR NEW.decided_by IS NOT NULL OR NEW.completed_at IS NOT NULL THEN
            RAISE EXCEPTION 'New Customer requests begin pending review'; END IF;
        NEW.requested_at:=clock_timestamp();
    ELSE
        IF NEW.status=OLD.status AND NEW IS DISTINCT FROM OLD THEN
            RAISE EXCEPTION 'Refund decisions/evidence change only through an audited state transition'; END IF;
        IF (NEW.booking_id,NEW.customer_id,NEW.request_id,NEW.reason,NEW.amount,NEW.currency,NEW.requested_at)
          IS DISTINCT FROM (OLD.booking_id,OLD.customer_id,OLD.request_id,OLD.reason,OLD.amount,OLD.currency,OLD.requested_at) THEN
          RAISE EXCEPTION 'Refund request identity, seat price budget and creation evidence are immutable'; END IF;
        IF OLD.status IN ('COMPLETED','REJECTED','CLOSED_FAILED') AND NEW IS DISTINCT FROM OLD THEN
          RAISE EXCEPTION 'Final refund decision is immutable'; END IF;
        IF NEW.status IS DISTINCT FROM OLD.status THEN
            IF OLD.status='PENDING_REVIEW' AND NEW.status IN ('APPROVED','REJECTED') THEN
                PERFORM require_actor(NEW.decided_by,'ADMIN');
                IF NEW.decision_reason IS NULL OR btrim(NEW.decision_reason)='' THEN RAISE EXCEPTION 'Decision reason required'; END IF;
                NEW.decided_at:=clock_timestamp();
            ELSIF OLD.status IN ('APPROVED','PROCESSING','UNCERTAIN') AND NEW.status IN ('PROCESSING','UNCERTAIN','COMPLETED','CLOSED_FAILED') THEN
                IF NEW.decided_by IS DISTINCT FROM OLD.decided_by OR NEW.decided_at IS DISTINCT FROM OLD.decided_at
                  OR NEW.decision_reason IS DISTINCT FROM OLD.decision_reason THEN RAISE EXCEPTION 'Preserve approval evidence'; END IF;
            ELSE RAISE EXCEPTION 'Invalid refund transition'; END IF;
            IF NEW.status='COMPLETED' THEN
                IF NOT EXISTS(SELECT 1 FROM payment_reversals v WHERE v.refund_request_id=NEW.id
                  AND v.status='SUCCESS' AND v.verified_at IS NOT NULL AND v.provider_reference IS NOT NULL
                  AND v.provider_occurred_at IS NOT NULL AND v.verification_evidence IS NOT NULL) THEN
                  RAISE EXCEPTION 'Completion requires approved verified provider refund evidence'; END IF;
                NEW.completed_at:=clock_timestamp();
            END IF;
            IF NEW.status='CLOSED_FAILED' AND
              (NEW.closure_reason IS NULL OR btrim(NEW.closure_reason)='' OR NEW.safe_closure_evidence IS NULL
               OR NEW.safe_closure_evidence->>'no_operation_can_succeed' IS DISTINCT FROM 'true'
               OR NEW.safe_closure_evidence->>'no_money_returned' IS DISTINCT FROM 'true') THEN
                RAISE EXCEPTION 'Safe closure requires authoritative no-refund/no-outstanding-operation evidence'; END IF;
            IF NEW.status IN ('REJECTED','CLOSED_FAILED') AND EXISTS(SELECT 1 FROM payment_reversals
              WHERE refund_request_id=NEW.id AND status IN ('REQUESTED','PENDING','UNKNOWN','SUCCESS')) THEN
                RAISE EXCEPTION 'Outstanding or successful operation cannot be closed unsuccessfully'; END IF;
            IF NEW.status='CLOSED_FAILED' AND EXISTS(SELECT 1 FROM payment_reversals
              WHERE refund_request_id=NEW.id AND (status<>'FAILED' OR verified_at IS NULL OR
                verification_evidence->>'no_money_returned' IS DISTINCT FROM 'true' OR
                verification_evidence->>'no_operation_can_succeed' IS DISTINCT FROM 'true')) THEN
                RAISE EXCEPTION 'Safe closure requires verified final failure evidence for the dispatched operation'; END IF;
        END IF;
    END IF;
    IF NEW.amount+coalesce((SELECT sum(amount) FROM refund_requests WHERE booking_id=b.id AND id<>NEW.id
        AND status NOT IN ('REJECTED','CLOSED_FAILED')),0)>b.total_amount THEN
        RAISE EXCEPTION 'Refund completed and reserved budget exceeds original captured purchase'; END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION request_customer_refund(p_customer uuid,p_booking uuid,p_request uuid,p_seats uuid[],p_reason text)
RETURNS uuid LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE result uuid; total numeric; prior refund_requests%ROWTYPE; actual integer; extra numeric; remaining integer;
BEGIN
    PERFORM require_actor(p_customer,'CUSTOMER');
    PERFORM pg_advisory_xact_lock(hashtextextended(p_request::text,0));
    PERFORM 1 FROM bookings WHERE id=p_booking FOR UPDATE;
    SELECT * INTO prior FROM refund_requests WHERE request_id=p_request;
    IF FOUND THEN
        IF prior.booking_id<>p_booking OR prior.customer_id<>p_customer OR prior.reason IS DISTINCT FROM p_reason OR
          (SELECT array_agg(seat_id ORDER BY seat_id) FROM refund_request_seats WHERE refund_request_id=prior.id)
          IS DISTINCT FROM (SELECT array_agg(x ORDER BY x) FROM unnest(p_seats) x) THEN
          RAISE EXCEPTION 'Refund request key reused with different payload'; END IF;
        RETURN prior.id;
    END IF;
    SELECT count(*),sum(unit_price) INTO actual,total FROM booking_seats WHERE booking_id=p_booking AND seat_id=ANY(p_seats);
    IF actual=0 OR actual IS DISTINCT FROM cardinality(p_seats) THEN RAISE EXCEPTION 'Select distinct purchased seats'; END IF;
    SELECT concessions_total(b.concessions), b.seat_count-(SELECT count(*) FROM refund_request_seats s
        WHERE s.booking_id=b.id AND s.rights_state='REFUNDED') INTO extra,remaining FROM bookings b WHERE b.id=p_booking;
    IF extra>0 THEN
        IF actual<remaining AND actual+(SELECT count(*) FROM refund_request_seats s
            WHERE s.booking_id=p_booking AND s.rights_state='BLOCKED')>=remaining THEN
            RAISE EXCEPTION USING ERRCODE='P1013', MESSAGE='Wait for ongoing refunds before refunding the last seats and concessions';
        END IF;
        IF actual<>remaining THEN extra:=0; END IF;
    END IF;
    INSERT INTO refund_requests(booking_id,customer_id,request_id,reason,amount,currency,concessions_amount)
    VALUES(p_booking,p_customer,p_request,p_reason,total+coalesce(extra,0),'VND',coalesce(extra,0)) RETURNING id INTO result;
    INSERT INTO refund_request_seats(refund_request_id,booking_id,seat_id,unit_price)
    SELECT result,booking_id,seat_id,unit_price FROM booking_seats WHERE booking_id=p_booking AND seat_id=ANY(p_seats);
    RETURN result;
END $$;

CREATE OR REPLACE FUNCTION assert_refund_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE req refund_requests%ROWTYPE; n integer; total numeric;
BEGIN
    IF TG_TABLE_NAME='refund_requests' THEN req:=NEW;
    ELSE SELECT * INTO STRICT req FROM refund_requests WHERE id=NEW.refund_request_id; END IF;
    -- Fetch final transaction state, not an earlier queued trigger's NEW image.
    SELECT * INTO STRICT req FROM refund_requests WHERE id=req.id;
    SELECT count(*),sum(unit_price) INTO n,total FROM refund_request_seats WHERE refund_request_id=req.id;
    IF n<1 OR req.amount IS DISTINCT FROM total+req.concessions_amount OR EXISTS(SELECT 1 FROM refund_request_seats WHERE refund_request_id=req.id
      AND rights_state<>CASE WHEN req.status='COMPLETED' THEN 'REFUNDED'
        WHEN req.status IN ('REJECTED','CLOSED_FAILED') THEN 'RESTORED' ELSE 'BLOCKED' END) THEN
      RAISE EXCEPTION 'Refund must contain selected historic-price seats with consistent rights'; END IF;
    IF req.concessions_amount>0 AND
        (req.concessions_amount IS DISTINCT FROM (SELECT concessions_total(concessions) FROM bookings WHERE id=req.booking_id)
        OR (req.status NOT IN ('REJECTED','CLOSED_FAILED') AND EXISTS(SELECT 1 FROM booking_seats b
          WHERE b.booking_id=req.booking_id AND NOT EXISTS(SELECT 1 FROM refund_request_seats s
            WHERE s.booking_id=b.booking_id AND s.seat_id=b.seat_id
            AND (s.refund_request_id=req.id OR s.rights_state='REFUNDED'))))) THEN
        RAISE EXCEPTION 'Concession refunds require all original seats to be refunded';
    END IF;
    IF EXISTS(SELECT 1 FROM ticket_admission_rights WHERE booking_id=req.booking_id AND remaining_admissions<0) THEN
      RAISE EXCEPTION 'Refund and check-in cannot exceed original rights'; END IF;
    RETURN NULL;
END $$;

CREATE OR REPLACE FUNCTION guard_report_allocation() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE f financial_events%ROWTYPE; i external_report_inputs%ROWTYPE; expected_amount numeric;
    extra numeric; expected_component text; source_day date; target_month date;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||NEW.report_kind,0));
    IF NEW.financial_event_id IS NOT NULL THEN
        SELECT * INTO STRICT f FROM financial_events WHERE id=NEW.financial_event_id;
        IF f.environment<>'LIVE' OR f.payment_method='FAKE' OR f.cinema_id<>NEW.cinema_id THEN
            RAISE EXCEPTION 'Actual allocation requires matching live source'; END IF;
        expected_amount:=f.amount_vnd*CASE WHEN f.kind='REFUND' THEN -1 ELSE 1 END;
        expected_component:=f.kind;
        IF NEW.report_kind='BM23' THEN
            extra:=concession_event_amount(f)*CASE WHEN f.kind='REFUND' THEN -1 ELSE 1 END;
            IF NEW.component='B' AND extra<>0 THEN
                expected_component:='B'; expected_amount:=extra;
            ELSE
                expected_component:='A'; expected_amount:=expected_amount-extra;
            END IF;
        END IF;
        IF NEW.report_kind='BM22' THEN source_day:=(f.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
        ELSE SELECT x.screening_on INTO STRICT source_day FROM report_booking_context x WHERE x.id=f.booking_id; END IF;
    ELSE
        SELECT * INTO STRICT i FROM external_report_inputs WHERE id=NEW.external_input_id;
        IF NEW.report_kind<>'BM23' OR i.cinema_id<>NEW.cinema_id THEN RAISE EXCEPTION 'External inputs belong to BM23/source Cinema'; END IF;
        expected_amount:=i.amount_vnd-coalesce((SELECT amount_vnd FROM external_report_inputs WHERE id=i.supersedes_id),0);
        expected_component:=i.component; source_day:=i.occurred_on;
    END IF;
    target_month:=date_trunc('month',source_day)::date;
    IF NEW.original_month<>target_month OR NEW.amount_vnd<>expected_amount OR NEW.component<>expected_component THEN
        RAISE EXCEPTION 'Allocation must retain exact source basis, component and amount'; END IF;
    WHILE EXISTS(SELECT 1 FROM report_periods WHERE report_kind=NEW.report_kind AND cinema_id=NEW.cinema_id
      AND month=target_month AND closed_at IS NOT NULL) LOOP target_month:=(target_month+interval '1 month')::date; END LOOP;
    IF NEW.recognition_month<>target_month OR NEW.effective_on<>
      (CASE WHEN NEW.original_month=target_month THEN source_day ELSE target_month END) THEN
        RAISE EXCEPTION 'Late adjustment uses first day of the next open period, retaining source date separately'; END IF;
    IF EXISTS(SELECT 1 FROM report_periods WHERE report_kind=NEW.report_kind AND cinema_id=NEW.cinema_id
      AND month=NEW.recognition_month AND closed_at IS NOT NULL) THEN RAISE EXCEPTION 'Closed recognition period is immutable'; END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION allocate_report_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE report text; source_month date; posting_month date; source_day date; value numeric;
    extra numeric; comp text; previous_input external_report_inputs%ROWTYPE;
BEGIN
    -- Stable lock order also used by finalization; no partial cutoff/source race.
    FOREACH report IN ARRAY ARRAY['BM22','BM23'] LOOP
        IF TG_TABLE_NAME='external_report_inputs' AND report='BM22' THEN CONTINUE; END IF;
        PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||report,0));
        IF TG_TABLE_NAME='financial_events' THEN
            IF NEW.environment<>'LIVE' OR NEW.payment_method='FAKE' THEN CONTINUE; END IF;
            IF report='BM22' THEN source_day:=(NEW.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
            ELSE SELECT x.screening_on INTO STRICT source_day FROM report_booking_context x WHERE x.id=NEW.booking_id; END IF;
            value:=NEW.amount_vnd*CASE WHEN NEW.kind='REFUND' THEN -1 ELSE 1 END;
            comp:=CASE WHEN report='BM23' THEN 'A' ELSE NEW.kind END;
        ELSE
            source_day:=NEW.occurred_on; value:=NEW.amount_vnd; comp:=NEW.component;
            IF NEW.supersedes_id IS NOT NULL THEN
                SELECT * INTO STRICT previous_input FROM external_report_inputs WHERE id=NEW.supersedes_id;
                value:=value-previous_input.amount_vnd;
            END IF;
        END IF;
        extra:=0;
        IF TG_TABLE_NAME='financial_events' AND report='BM23' THEN
            extra:=concession_event_amount(NEW)*CASE WHEN NEW.kind='REFUND' THEN -1 ELSE 1 END;
            value:=value-extra;
        END IF;
        source_month:=date_trunc('month',source_day)::date; posting_month:=source_month;
        WHILE EXISTS(SELECT 1 FROM report_periods WHERE report_kind=report AND cinema_id=NEW.cinema_id
          AND month=posting_month AND closed_at IS NOT NULL) LOOP posting_month:=(posting_month+interval '1 month')::date; END LOOP;
        INSERT INTO report_periods(report_kind,cinema_id,month) VALUES(report,NEW.cinema_id,posting_month) ON CONFLICT DO NOTHING;
        INSERT INTO report_allocations(report_kind,cinema_id,financial_event_id,external_input_id,component,
          original_month,recognition_month,effective_on,amount_vnd,adjustment_reason)
        VALUES(report,NEW.cinema_id,CASE WHEN TG_TABLE_NAME='financial_events' THEN NEW.id END,
          CASE WHEN TG_TABLE_NAME='external_report_inputs' THEN NEW.id END,comp,source_month,posting_month,
          CASE WHEN posting_month=source_month THEN source_day ELSE posting_month END,value,
          CASE WHEN posting_month<>source_month THEN 'Source period closed; adjustment in next open period' END);
        IF extra<>0 THEN
            INSERT INTO report_allocations(report_kind,cinema_id,financial_event_id,component,
              original_month,recognition_month,effective_on,amount_vnd,adjustment_reason)
            VALUES(report,NEW.cinema_id,NEW.id,'B',source_month,posting_month,
              CASE WHEN posting_month=source_month THEN source_day ELSE posting_month END,extra,
              CASE WHEN posting_month<>source_month THEN 'Source period closed; adjustment in next open period' END);
        END IF;
    END LOOP;
    RETURN NEW;
END $$;

REVOKE ALL ON FUNCTION concessions_total(jsonb),concession_event_amount(financial_events) FROM PUBLIC;
COMMIT;
