BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

ALTER TABLE refund_requests ADD COLUMN decision_request_id uuid UNIQUE;
ALTER TABLE payment_reversals ADD COLUMN dispatch_started_at timestamptz;

-- Allocate the original captured minor units over the original ordered seats.
-- Rounding cumulative totals makes disjoint subsets additive even after retries.
CREATE FUNCTION customer_refund_quote(p_request uuid,p_attempt uuid) RETURNS numeric
LANGUAGE sql STABLE SET search_path=movie_app,pg_temp AS $$
    WITH priced AS (
        SELECT bs.seat_id, bs.unit_price, p.provider_amount, p.amount,
            sum(bs.unit_price) OVER(ORDER BY bs.seat_id) AS cumulative
        FROM refund_requests r JOIN payment_attempts p ON p.booking_id=r.booking_id
        JOIN booking_seats bs ON bs.booking_id=r.booking_id
        WHERE r.id=p_request AND p.id=p_attempt AND p.status='SUCCESS'
    )
    SELECT sum(round(priced.cumulative*provider_amount/amount,2)
             - round((priced.cumulative-priced.unit_price)*provider_amount/amount,2))
    FROM priced JOIN refund_request_seats s ON s.seat_id=priced.seat_id AND s.refund_request_id=p_request;
$$;

CREATE FUNCTION guard_refund_dispatch_key() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
BEGIN
    IF TG_OP='INSERT' AND NEW.decision_request_id IS NOT NULL THEN
        RAISE EXCEPTION 'New Customer requests have no review key';
    ELSIF TG_OP='UPDATE' AND NEW.decision_request_id IS DISTINCT FROM OLD.decision_request_id
      AND (OLD.decision_request_id IS NOT NULL OR OLD.status<>'PENDING_REVIEW' OR NEW.status NOT IN ('APPROVED','REJECTED')) THEN
        RAISE EXCEPTION 'Preserve the original review request key';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_refund_dispatch_key BEFORE INSERT OR UPDATE ON refund_requests
    FOR EACH ROW EXECUTE FUNCTION guard_refund_dispatch_key();

CREATE INDEX refund_requests_customer_history ON refund_requests(customer_id, requested_at DESC, id DESC);
CREATE INDEX refund_requests_status_history ON refund_requests(status, requested_at DESC, id DESC);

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
           NEW.operation_type<>'REFUND' OR (TG_OP='INSERT' AND NEW.amount IS DISTINCT FROM customer_refund_quote(req.id,p.id)) THEN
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
        IF NEW.refund_request_id IS NOT NULL AND
          ((OLD.dispatch_started_at IS NOT NULL AND NEW.dispatch_started_at IS DISTINCT FROM OLD.dispatch_started_at) OR
           (OLD.provider_reference IS NOT NULL AND NEW.provider_reference IS DISTINCT FROM OLD.provider_reference)) THEN
          RAISE EXCEPTION 'Preserve the customer refund dispatch and provider reference';
        END IF;
        IF OLD.status='SUCCESS' AND OLD.verified_at IS NOT NULL AND NEW IS DISTINCT FROM OLD THEN
            RAISE EXCEPTION 'Completed reversal evidence is immutable'; END IF;
        IF OLD.status='SUCCESS' AND NEW.status<>'SUCCESS' THEN RAISE EXCEPTION 'Preserve recorded reversal outcome'; END IF;
    END IF;
    IF NEW.status='SUCCESS' AND (NEW.verified_at IS NULL OR NEW.provider_occurred_at IS NULL OR
      NEW.provider_reference IS NULL OR NEW.verification_evidence IS NULL) THEN
      RAISE EXCEPTION 'Successful reversal requires verified provider evidence, reference and occurrence time'; END IF;
    RETURN NEW;
END $$;

REVOKE ALL ON FUNCTION customer_refund_quote(uuid,uuid),guard_refund_dispatch_key() FROM PUBLIC;
COMMIT;
