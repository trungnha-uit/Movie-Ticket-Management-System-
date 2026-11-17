BEGIN;
SET LOCAL search_path = movie_app, extensions, public;

CREATE TABLE refund_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), booking_id uuid NOT NULL REFERENCES bookings(id),
    customer_id uuid NOT NULL REFERENCES users(id), request_id uuid NOT NULL UNIQUE,
    reason text NOT NULL CHECK(btrim(reason)<>''), amount numeric(14,2) NOT NULL CHECK(amount>0),
    currency text NOT NULL CHECK(currency='VND'),
    status text NOT NULL DEFAULT 'PENDING_REVIEW' CHECK(status IN
      ('PENDING_REVIEW','APPROVED','PROCESSING','UNCERTAIN','COMPLETED','REJECTED','CLOSED_FAILED')),
    requested_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    decided_by uuid REFERENCES users(id), decided_at timestamptz, decision_reason text,
    safe_closure_evidence jsonb, closure_reason text,
    completed_at timestamptz,
    UNIQUE(id,booking_id),
    CHECK((decided_by IS NULL)=(decided_at IS NULL)),
    CHECK((status='COMPLETED')=(completed_at IS NOT NULL))
);
CREATE TABLE refund_request_seats (
    refund_request_id uuid NOT NULL, booking_id uuid NOT NULL, seat_id uuid NOT NULL,
    unit_price numeric(14,2) NOT NULL CHECK(unit_price>0),
    rights_state text NOT NULL DEFAULT 'BLOCKED' CHECK(rights_state IN ('BLOCKED','REFUNDED','RESTORED')),
    PRIMARY KEY(refund_request_id,seat_id),
    FOREIGN KEY(refund_request_id,booking_id) REFERENCES refund_requests(id,booking_id),
    FOREIGN KEY(booking_id,seat_id) REFERENCES booking_seats(booking_id,seat_id)
);
CREATE UNIQUE INDEX refund_seat_one_claim ON refund_request_seats(booking_id,seat_id)
WHERE rights_state IN ('BLOCKED','REFUNDED');
CREATE TABLE refund_decision_audit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    refund_request_id uuid NOT NULL REFERENCES refund_requests(id),
    old_status text, new_status text NOT NULL, actor_id uuid REFERENCES users(id),
    actor_kind text NOT NULL CHECK(actor_kind IN ('CUSTOMER','ADMIN','SYSTEM')),
    reason text, evidence jsonb, occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER refund_audit_history BEFORE UPDATE OR DELETE ON refund_decision_audit
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

ALTER TABLE payment_events ADD COLUMN provider_occurred_at timestamptz;
ALTER TABLE payment_reversals ADD COLUMN refund_request_id uuid UNIQUE REFERENCES refund_requests(id),
    ADD COLUMN verified_at timestamptz, ADD COLUMN provider_occurred_at timestamptz,
    ADD COLUMN verification_evidence jsonb CHECK(verification_evidence IS NULL OR jsonb_typeof(verification_evidence)='object');
DO $$ DECLARE c record;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='movie_app.payment_reversals'::regclass
      AND contype='u' AND pg_get_constraintdef(oid)='UNIQUE (payment_attempt_id, operation_type)'
    LOOP EXECUTE format('ALTER TABLE payment_reversals DROP CONSTRAINT %I',c.conname); END LOOP;
END $$;
CREATE UNIQUE INDEX one_system_reversal_per_operation ON payment_reversals(payment_attempt_id,operation_type)
WHERE refund_request_id IS NULL;
CREATE TABLE payment_reversal_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), reversal_id uuid NOT NULL REFERENCES payment_reversals(id),
    observed_status text NOT NULL, recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    operation_snapshot jsonb NOT NULL CHECK(jsonb_typeof(operation_snapshot)='object')
);
CREATE FUNCTION audit_reversal_result() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF TG_OP='INSERT' OR NEW IS DISTINCT FROM OLD THEN
      INSERT INTO payment_reversal_events(reversal_id,observed_status,operation_snapshot) VALUES(NEW.id,NEW.status,to_jsonb(NEW));
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER audit_reversal_result AFTER INSERT OR UPDATE ON payment_reversals FOR EACH ROW EXECUTE FUNCTION audit_reversal_result();
CREATE TRIGGER reversal_event_history BEFORE UPDATE OR DELETE ON payment_reversal_events FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE VIEW ticket_admission_rights AS
SELECT t.id AS ticket_id,b.id AS booking_id,b.seat_count AS purchased_count,t.admitted_count,
    coalesce(r.refunded,0)::integer AS refunded_count,coalesce(r.blocked,0)::integer AS blocked_count,
    (b.seat_count-t.admitted_count-coalesce(r.refunded,0)-coalesce(r.blocked,0))::integer AS remaining_admissions,
    CASE WHEN coalesce(r.refunded,0)=b.seat_count THEN 'REFUNDED'
      WHEN b.seat_count-t.admitted_count-coalesce(r.refunded,0)-coalesce(r.blocked,0)=0 AND coalesce(r.blocked,0)>0 THEN 'AWAITING_REFUND'
      WHEN b.seat_count-t.admitted_count-coalesce(r.refunded,0)=0 THEN 'USED'
      WHEN t.admitted_count>0 THEN 'PARTIALLY_USED' ELSE 'VALID' END AS rights_status
FROM tickets t JOIN bookings b ON b.id=t.booking_id
LEFT JOIN LATERAL (SELECT count(*) FILTER(WHERE rights_state='REFUNDED') AS refunded,
    count(*) FILTER(WHERE rights_state='BLOCKED') AS blocked FROM refund_request_seats WHERE booking_id=b.id) r ON true;

CREATE FUNCTION guard_refund_request() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE; entry_count integer; screening_start timestamptz;
BEGIN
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
CREATE TRIGGER guard_refund_request BEFORE INSERT OR UPDATE ON refund_requests
FOR EACH ROW EXECUTE FUNCTION guard_refund_request();
CREATE TRIGGER refund_request_history BEFORE DELETE ON refund_requests FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION guard_refund_seat() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE req refund_requests%ROWTYPE; price numeric; expected_state text;
BEGIN
    SELECT * INTO STRICT req FROM refund_requests WHERE id=NEW.refund_request_id;
    PERFORM 1 FROM bookings WHERE id=req.booking_id FOR UPDATE;
    SELECT unit_price INTO STRICT price FROM booking_seats WHERE booking_id=req.booking_id AND seat_id=NEW.seat_id;
    expected_state:=CASE WHEN req.status='COMPLETED' THEN 'REFUNDED'
      WHEN req.status IN ('REJECTED','CLOSED_FAILED') THEN 'RESTORED' ELSE 'BLOCKED' END;
    IF NEW.booking_id<>req.booking_id OR NEW.unit_price<>price OR NEW.rights_state<>expected_state OR
       (TG_OP='INSERT' AND req.status<>'PENDING_REVIEW') THEN RAISE EXCEPTION 'Refund seat must match purchase and current request state'; END IF;
    IF TG_OP='UPDATE' AND (NEW.refund_request_id,NEW.booking_id,NEW.seat_id,NEW.unit_price)
      IS DISTINCT FROM (OLD.refund_request_id,OLD.booking_id,OLD.seat_id,OLD.unit_price) THEN
      RAISE EXCEPTION 'Refund seat selection and historic price are immutable'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_refund_seat BEFORE INSERT OR UPDATE ON refund_request_seats FOR EACH ROW EXECUTE FUNCTION guard_refund_seat();
CREATE TRIGGER refund_seat_history BEFORE DELETE ON refund_request_seats FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE OR REPLACE FUNCTION guard_reversal_values() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE p payment_attempts%ROWTYPE; req refund_requests%ROWTYPE; reserved numeric;
BEGIN
    SELECT a.* INTO STRICT p FROM payment_attempts a WHERE a.id=NEW.payment_attempt_id;
    PERFORM 1 FROM bookings WHERE id=p.booking_id FOR UPDATE;
    PERFORM 1 FROM payment_attempts WHERE id=p.id FOR UPDATE;
    IF NEW.amount>p.provider_amount OR NEW.currency<>p.provider_currency OR
      (NEW.operation_type='REFUND' AND p.status<>'SUCCESS') THEN RAISE EXCEPTION 'Reversal exceeds captured provider funds'; END IF;
    IF NEW.refund_request_id IS NOT NULL THEN
        SELECT * INTO STRICT req FROM refund_requests WHERE id=NEW.refund_request_id;
        IF req.booking_id<>p.booking_id OR req.status NOT IN ('APPROVED','PROCESSING','UNCERTAIN','COMPLETED') OR
           NEW.operation_type<>'REFUND' OR NEW.amount<>round(req.amount*p.exchange_rate,2) THEN
            RAISE EXCEPTION 'Customer reversal requires matching approved request and original quote'; END IF;
    END IF;
    SELECT coalesce(sum(amount),0) INTO reserved FROM payment_reversals WHERE payment_attempt_id=p.id AND id<>NEW.id
      AND operation_type='REFUND' AND (status<>'FAILED' OR verified_at IS NULL
        OR verification_evidence->>'no_money_returned' IS DISTINCT FROM 'true'
        OR verification_evidence->>'no_operation_can_succeed' IS DISTINCT FROM 'true');
    IF NEW.operation_type='REFUND' AND NEW.amount+reserved>p.provider_amount THEN RAISE EXCEPTION 'Provider refund budget exhausted'; END IF;
    IF TG_OP='UPDATE' THEN
        IF (NEW.payment_attempt_id,NEW.refund_request_id,NEW.operation_type,NEW.amount,NEW.currency,NEW.idempotency_key)
          IS DISTINCT FROM (OLD.payment_attempt_id,OLD.refund_request_id,OLD.operation_type,OLD.amount,OLD.currency,OLD.idempotency_key) THEN
          RAISE EXCEPTION 'Reconcile the same reversal identity and amount'; END IF;
        IF OLD.status='SUCCESS' AND OLD.verified_at IS NOT NULL AND NEW IS DISTINCT FROM OLD THEN
            RAISE EXCEPTION 'Completed reversal evidence is immutable'; END IF;
        IF OLD.status='SUCCESS' AND NEW.status<>'SUCCESS' THEN RAISE EXCEPTION 'Preserve recorded reversal outcome'; END IF;
    END IF;
    IF NEW.status='SUCCESS' AND (NEW.verified_at IS NULL OR NEW.provider_occurred_at IS NULL OR
      NEW.provider_reference IS NULL OR NEW.verification_evidence IS NULL) THEN
      RAISE EXCEPTION 'Successful reversal requires verified provider evidence, reference and occurrence time'; END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION guard_ticket() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE b bookings%ROWTYPE; refunded integer; blocked integer; retained integer;
BEGIN
    SELECT * INTO STRICT b FROM bookings WHERE id=NEW.booking_id FOR UPDATE;
    SELECT count(*) FILTER(WHERE rights_state='REFUNDED'),count(*) FILTER(WHERE rights_state='BLOCKED')
      INTO refunded,blocked FROM refund_request_seats WHERE booking_id=b.id;
    retained:=b.seat_count-refunded;
    IF b.status<>'CONFIRMED' OR NEW.admitted_count+refunded+blocked>b.seat_count THEN
      RAISE EXCEPTION 'Invalid confirmed Ticket admission rights'; END IF;
    IF TG_OP='INSERT' AND NEW.admitted_count<>0 THEN RAISE EXCEPTION 'New Ticket starts with zero real admissions'; END IF;
    IF TG_OP='UPDATE' AND ((NEW.booking_id,NEW.qr_token_hash,NEW.customer_name_snapshot,NEW.ticket_details_snapshot,NEW.issued_at)
      IS DISTINCT FROM (OLD.booking_id,OLD.qr_token_hash,OLD.customer_name_snapshot,OLD.ticket_details_snapshot,OLD.issued_at)
      OR NEW.admitted_count<OLD.admitted_count) THEN RAISE EXCEPTION 'Preserve original purchase and actual admission history'; END IF;
    IF (NEW.used_at IS NOT NULL) IS DISTINCT FROM (retained>0 AND NEW.admitted_count=retained) THEN
      RAISE EXCEPTION 'USED requires actual consumption of all retained rights, not pending blocks/full refund'; END IF;
    RETURN NEW;
END $$;

CREATE FUNCTION apply_refund_transition() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE target_state text; remaining_retained integer; latest_staff uuid;
BEGIN
    IF TG_OP='INSERT' OR NEW.status IS DISTINCT FROM OLD.status THEN
        INSERT INTO refund_decision_audit(refund_request_id,old_status,new_status,actor_id,actor_kind,reason,evidence)
        VALUES(NEW.id,CASE WHEN TG_OP='UPDATE' THEN OLD.status END,NEW.status,
          CASE WHEN TG_OP='INSERT' THEN NEW.customer_id WHEN NEW.status IN ('APPROVED','REJECTED') THEN NEW.decided_by END,
          CASE WHEN TG_OP='INSERT' THEN 'CUSTOMER' WHEN NEW.status IN ('APPROVED','REJECTED') THEN 'ADMIN' ELSE 'SYSTEM' END,
          coalesce(NEW.closure_reason,NEW.decision_reason,NEW.reason),NEW.safe_closure_evidence);
    END IF;
    IF TG_OP='UPDATE' AND NEW.status IS DISTINCT FROM OLD.status AND NEW.status IN ('COMPLETED','REJECTED','CLOSED_FAILED') THEN
        target_state:=CASE WHEN NEW.status='COMPLETED' THEN 'REFUNDED' ELSE 'RESTORED' END;
        UPDATE refund_request_seats SET rights_state=target_state WHERE refund_request_id=NEW.id;
        IF NEW.status='COMPLETED' THEN
            UPDATE showtime_seats s SET state='AVAILABLE',booking_id=NULL,hold_expires_at=NULL
            WHERE s.booking_id=NEW.booking_id AND s.state='BOOKED' AND EXISTS(
              SELECT 1 FROM refund_request_seats r WHERE r.refund_request_id=NEW.id AND r.seat_id=s.seat_id);
        END IF;
        SELECT b.seat_count-count(r.seat_id) INTO remaining_retained FROM bookings b
          LEFT JOIN refund_request_seats r ON r.booking_id=b.id AND r.rights_state='REFUNDED'
          WHERE b.id=NEW.booking_id GROUP BY b.seat_count;
        SELECT staff_id INTO latest_staff FROM ticket_validation_logs WHERE ticket_id=(SELECT id FROM tickets WHERE booking_id=NEW.booking_id)
          AND result='ACCEPTED' ORDER BY scanned_at DESC LIMIT 1;
        UPDATE tickets SET used_at=CASE WHEN remaining_retained>0 AND admitted_count=remaining_retained THEN coalesce(used_at,clock_timestamp()) END,
          used_by=CASE WHEN remaining_retained>0 AND admitted_count=remaining_retained THEN coalesce(used_by,latest_staff) END
        WHERE booking_id=NEW.booking_id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER apply_refund_transition AFTER INSERT OR UPDATE ON refund_requests
FOR EACH ROW EXECUTE FUNCTION apply_refund_transition();

CREATE FUNCTION assert_refund_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE req refund_requests%ROWTYPE; n integer; total numeric;
BEGIN
    IF TG_TABLE_NAME='refund_requests' THEN req:=NEW;
    ELSE SELECT * INTO STRICT req FROM refund_requests WHERE id=NEW.refund_request_id; END IF;
    -- Fetch final transaction state, not an earlier queued trigger's NEW image.
    SELECT * INTO STRICT req FROM refund_requests WHERE id=req.id;
    SELECT count(*),sum(unit_price) INTO n,total FROM refund_request_seats WHERE refund_request_id=req.id;
    IF n<1 OR req.amount IS DISTINCT FROM total OR EXISTS(SELECT 1 FROM refund_request_seats WHERE refund_request_id=req.id
      AND rights_state<>CASE WHEN req.status='COMPLETED' THEN 'REFUNDED'
        WHEN req.status IN ('REJECTED','CLOSED_FAILED') THEN 'RESTORED' ELSE 'BLOCKED' END) THEN
      RAISE EXCEPTION 'Refund must contain selected historic-price seats with consistent rights'; END IF;
    IF EXISTS(SELECT 1 FROM ticket_admission_rights WHERE booking_id=req.booking_id AND remaining_admissions<0) THEN
      RAISE EXCEPTION 'Refund and check-in cannot exceed original rights'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER refund_consistent AFTER INSERT OR UPDATE ON refund_requests
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_refund_consistency();
CREATE CONSTRAINT TRIGGER refund_seats_consistent AFTER INSERT OR UPDATE ON refund_request_seats
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_refund_consistency();

CREATE FUNCTION request_customer_refund(p_customer uuid,p_booking uuid,p_request uuid,p_seats uuid[],p_reason text)
RETURNS uuid LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE result uuid; total numeric; prior refund_requests%ROWTYPE; actual integer;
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
    INSERT INTO refund_requests(booking_id,customer_id,request_id,reason,amount,currency)
    VALUES(p_booking,p_customer,p_request,p_reason,total,'VND') RETURNING id INTO result;
    INSERT INTO refund_request_seats(refund_request_id,booking_id,seat_id,unit_price)
    SELECT result,booking_id,seat_id,unit_price FROM booking_seats WHERE booking_id=p_booking AND seat_id=ANY(p_seats);
    RETURN result;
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
    IF n<>b.seat_count OR total<>b.total_amount THEN RAISE EXCEPTION 'Original selected seat count/total must match purchase'; END IF;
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
CREATE CONSTRAINT TRIGGER refund_booking_consistent AFTER INSERT OR UPDATE ON refund_requests
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_booking_consistency();
CREATE CONSTRAINT TRIGGER cash_booking_consistent AFTER INSERT ON cash_receipts
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_booking_consistency();

CREATE OR REPLACE FUNCTION assert_seat_consistency() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE s showtime_seats%ROWTYPE; b bookings%ROWTYPE;
BEGIN
    SELECT * INTO s FROM showtime_seats WHERE id=NEW.id;
    IF s.booking_id IS NOT NULL THEN
        SELECT * INTO STRICT b FROM bookings WHERE id=s.booking_id;
        IF (s.state='HELD' AND (b.status<>'HELD' OR s.hold_expires_at<>b.hold_expires_at)) OR
           (s.state='BOOKED' AND b.status<>'CONFIRMED') THEN RAISE EXCEPTION 'Seat owner/state mismatch'; END IF;
        IF EXISTS(SELECT 1 FROM refund_request_seats WHERE booking_id=b.id AND seat_id=s.seat_id AND rights_state='REFUNDED') THEN
          RAISE EXCEPTION 'Refunded original purchase cannot retain the seat'; END IF;
    END IF;
    IF TG_OP='UPDATE' AND OLD.state='BOOKED' AND (NEW.state<>'BOOKED' OR NEW.booking_id IS DISTINCT FROM OLD.booking_id)
       AND NOT EXISTS(SELECT 1 FROM refund_request_seats r JOIN refund_requests q ON q.id=r.refund_request_id
        WHERE r.booking_id=OLD.booking_id AND r.seat_id=OLD.seat_id AND r.rights_state='REFUNDED' AND q.status='COMPLETED') THEN
        RAISE EXCEPTION 'Booked seat release requires verified completed refund'; END IF;
    IF TG_OP='UPDATE' AND OLD.booking_id IS DISTINCT FROM NEW.booking_id AND OLD.booking_id IS NOT NULL AND
       EXISTS(SELECT 1 FROM bookings WHERE id=OLD.booking_id AND status='HELD') THEN
        RAISE EXCEPTION 'Cannot take another active hold'; END IF;
    RETURN NULL;
END $$;

ALTER TABLE ticket_validation_logs DROP CONSTRAINT ticket_validation_logs_result_check;
ALTER TABLE ticket_validation_logs ADD CHECK(result IN ('ACCEPTED','INVALID_QR','FULLY_USED','WRONG_SHOWTIME',
    'INVALID_COUNT','EXCEEDS_REMAINING','INVALID_SHOWTIME','CHECK_IN_TOO_EARLY','CHECK_IN_TOO_LATE','AWAITING_REFUND','REFUNDED'));
CREATE OR REPLACE FUNCTION check_in_ticket(p_request_id uuid,p_qr_hash text,p_staff_id uuid,p_showtime_id uuid,p_count integer)
RETURNS ticket_validation_logs LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE previous ticket_validation_logs%ROWTYPE; t tickets%ROWTYPE; b bookings%ROWTYPE;
    result_row ticket_validation_logs%ROWTYPE; rights ticket_admission_rights%ROWTYPE;
    outcome text; screening showtimes%ROWTYPE; venue cinemas%ROWTYPE; checked_at timestamptz;
BEGIN
    IF p_request_id IS NULL OR p_qr_hash IS NULL THEN RAISE EXCEPTION 'Request ID and QR hash required'; END IF;
    PERFORM require_actor(p_staff_id,'CINEMA_STAFF');
    PERFORM pg_advisory_xact_lock(hashtextextended(p_request_id::text,0));
    SELECT * INTO previous FROM ticket_validation_logs WHERE request_id=p_request_id;
    IF FOUND THEN
        IF (previous.qr_token_hash,previous.staff_id,previous.expected_showtime_id,previous.requested_count)
          IS DISTINCT FROM (p_qr_hash,p_staff_id,p_showtime_id,p_count) THEN RAISE EXCEPTION 'Check-in key payload conflict'; END IF;
        RETURN previous;
    END IF;
    SELECT * INTO t FROM tickets WHERE qr_token_hash=p_qr_hash;
    IF NOT FOUND THEN outcome:='INVALID_QR';
    ELSE
        -- Same Booking-before-Ticket lock order as refund creation/resolution.
        SELECT * INTO STRICT b FROM bookings WHERE id=t.booking_id FOR UPDATE;
        SELECT * INTO STRICT t FROM tickets WHERE id=t.id FOR UPDATE;
        SELECT * INTO STRICT screening FROM showtimes WHERE id=b.showtime_id FOR SHARE;
        SELECT c.* INTO STRICT venue FROM cinemas c JOIN halls h ON h.cinema_id=c.id WHERE h.id=screening.hall_id FOR SHARE OF c;
        SELECT * INTO STRICT rights FROM ticket_admission_rights WHERE ticket_id=t.id;
        checked_at:=clock_timestamp();
        IF b.showtime_id<>p_showtime_id THEN outcome:='WRONG_SHOWTIME';
        ELSIF screening.status<>'PUBLISHED' THEN outcome:='INVALID_SHOWTIME';
        ELSIF rights.rights_status='REFUNDED' THEN outcome:='REFUNDED';
        ELSIF rights.rights_status='AWAITING_REFUND' THEN outcome:='AWAITING_REFUND';
        ELSIF rights.rights_status='USED' THEN outcome:='FULLY_USED';
        ELSIF checked_at<screening.starts_at-make_interval(mins=>venue.check_in_opens_before_minutes) THEN outcome:='CHECK_IN_TOO_EARLY';
        ELSIF checked_at>screening.starts_at+make_interval(mins=>venue.check_in_closes_after_minutes) THEN outcome:='CHECK_IN_TOO_LATE';
        ELSIF p_count IS NULL OR p_count<=0 THEN outcome:='INVALID_COUNT';
        ELSIF p_count>rights.remaining_admissions THEN outcome:='EXCEEDS_REMAINING';
        ELSE
            outcome:='ACCEPTED';
            UPDATE tickets SET admitted_count=admitted_count+p_count,
              used_at=CASE WHEN admitted_count+p_count=b.seat_count-rights.refunded_count THEN checked_at END,
              used_by=CASE WHEN admitted_count+p_count=b.seat_count-rights.refunded_count THEN p_staff_id END WHERE id=t.id;
        END IF;
    END IF;
    INSERT INTO ticket_validation_logs(ticket_id,staff_id,expected_showtime_id,request_id,qr_token_hash,requested_count,admitted_count,result,scanned_at)
    VALUES(t.id,p_staff_id,p_showtime_id,p_request_id,p_qr_hash,p_count,CASE WHEN outcome='ACCEPTED' THEN p_count ELSE 0 END,
      outcome,coalesce(checked_at,clock_timestamp())) RETURNING * INTO result_row;
    RETURN result_row;
END $$;

CREATE VIEW customer_ticket_history AS
SELECT b.customer_id,t.id AS ticket_id,b.id AS booking_id,s.starts_at,t.issued_at,
    s.starts_at-make_interval(mins=>c.check_in_opens_before_minutes) AS check_in_opens_at,
    s.starts_at+make_interval(mins=>c.check_in_closes_after_minutes) AS check_in_closes_at,
    r.purchased_count,r.admitted_count,r.refunded_count,r.blocked_count,r.remaining_admissions,r.rights_status
FROM tickets t JOIN bookings b ON b.id=t.booking_id JOIN showtimes s ON s.id=b.showtime_id
JOIN halls h ON h.id=s.hall_id JOIN cinemas c ON c.id=h.cinema_id JOIN ticket_admission_rights r ON r.ticket_id=t.id
WHERE b.channel='ONLINE' AND (clock_timestamp()<=s.starts_at+make_interval(mins=>c.check_in_closes_after_minutes)
    OR clock_timestamp()<=s.starts_at+interval '720 hours');

ALTER VIEW ticket_admission_rights SET(security_invoker=true);
ALTER VIEW customer_ticket_history SET(security_invoker=true);

CREATE INDEX refund_requests_booking ON refund_requests(booking_id,status);
CREATE INDEX refund_seats_booking ON refund_request_seats(booking_id,rights_state);
DO $$ DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['refund_requests','refund_request_seats','refund_decision_audit','payment_reversal_events'] LOOP
      EXECUTE format('ALTER TABLE movie_app.%I ENABLE ROW LEVEL SECURITY',t);
    END LOOP;
END $$;
REVOKE ALL ON ALL TABLES IN SCHEMA movie_app FROM PUBLIC;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA movie_app FROM PUBLIC;
COMMIT;
