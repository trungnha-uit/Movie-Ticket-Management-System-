-- A complete provider refund reverses the original collection, not a second FX conversion.
BEGIN;
SET LOCAL search_path=movie_app,pg_temp;
CREATE OR REPLACE FUNCTION guard_financial_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE p payment_attempts%ROWTYPE; e payment_events%ROWTYPE; v payment_reversals%ROWTYPE;
    c cash_receipts%ROWTYPE; expected_amount numeric; source_booking uuid; source_time timestamptz;
BEGIN
    IF NEW.cash_receipt_id IS NOT NULL THEN
        SELECT * INTO STRICT c FROM cash_receipts WHERE id=NEW.cash_receipt_id;
        source_booking:=c.booking_id; expected_amount:=c.amount; source_time:=c.collected_at;
        NEW.environment:=c.environment; NEW.payment_method:='CASH';
    ELSE
        SELECT * INTO STRICT p FROM payment_attempts WHERE id=NEW.payment_attempt_id;
        source_booking:=p.booking_id; NEW.environment:=p.provider_environment; NEW.payment_method:=p.payment_method;
        IF NEW.kind='COLLECTION' THEN
            SELECT * INTO STRICT e FROM payment_events WHERE id=NEW.payment_event_id;
            IF e.payment_attempt_id<>p.id OR e.verification_status<>'VERIFIED' OR e.reported_status<>'SUCCESS'
              OR p.status<>'SUCCESS' OR p.provider_reference IS NULL OR btrim(p.provider_reference)=''
              OR e.reported_reference IS DISTINCT FROM p.provider_reference
              OR e.reported_amount IS DISTINCT FROM p.provider_amount OR e.reported_currency IS DISTINCT FROM p.provider_currency THEN
              RAISE EXCEPTION 'Collection source is not verified captured payment'; END IF;
            expected_amount:=p.amount; source_time:=e.provider_occurred_at;
        ELSE
            SELECT * INTO STRICT v FROM payment_reversals WHERE id=NEW.reversal_id;
            IF v.payment_attempt_id<>p.id OR v.operation_type<>'REFUND' OR v.status<>'SUCCESS'
              OR v.verified_at IS NULL OR v.verification_evidence IS NULL THEN RAISE EXCEPTION 'Refund source lacks verified completion'; END IF;
            source_time:=v.provider_occurred_at;
            IF v.refund_request_id IS NOT NULL THEN
                IF NOT EXISTS(SELECT 1 FROM refund_requests WHERE id=v.refund_request_id AND status='COMPLETED') THEN
                    RAISE EXCEPTION 'Customer refund source requires consistent local completion'; END IF;
                SELECT amount INTO expected_amount FROM refund_requests WHERE id=v.refund_request_id;
            ELSIF v.amount=p.provider_amount THEN expected_amount:=p.amount;
            ELSE expected_amount:=round(v.amount/p.exchange_rate,2); END IF;
        END IF;
    END IF;
    IF NEW.booking_id<>source_booking OR NEW.amount_vnd<>expected_amount OR source_time IS NULL
      OR NEW.occurred_at IS DISTINCT FROM source_time THEN RAISE EXCEPTION 'Preserve original VND and trusted transaction occurrence'; END IF;
    SELECT h.cinema_id INTO NEW.cinema_id FROM bookings b JOIN showtimes s ON s.id=b.showtime_id
      JOIN halls h ON h.id=s.hall_id WHERE b.id=source_booking;
    NEW.verified_at:=CASE WHEN NEW.cash_receipt_id IS NOT NULL THEN c.collected_at
      WHEN NEW.kind='REFUND' THEN v.verified_at ELSE coalesce(e.processed_at,NEW.verified_at) END;
    NEW.recorded_at:=clock_timestamp(); RETURN NEW;
END $$;
COMMIT;
