BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

CREATE UNIQUE INDEX one_manual_refund_per_transfer ON payment_reversals(lower(btrim(provider_reference)))
    WHERE verification_evidence ? 'manual_admin_id';

CREATE FUNCTION guard_manual_customer_refund() RETURNS trigger LANGUAGE plpgsql
SET search_path=movie_app,pg_temp AS $$
DECLARE request refund_requests%ROWTYPE;
BEGIN
    IF NEW.refund_request_id IS NULL THEN RETURN NEW; END IF;
    IF TG_OP='UPDATE' AND NEW.dispatch_started_at IS DISTINCT FROM OLD.dispatch_started_at
        AND NEW.dispatch_started_at IS NOT NULL THEN
        RAISE EXCEPTION 'Customer refunds are recorded manually';
    END IF;
    IF NEW.verification_evidence ? 'manual_admin_id' THEN
        SELECT * INTO STRICT request FROM refund_requests WHERE id=NEW.refund_request_id;
        IF TG_OP<>'INSERT' OR NEW.status<>'SUCCESS' OR NEW.dispatch_started_at IS NOT NULL
            OR NEW.provider_reference IS NULL OR btrim(NEW.provider_reference)=''
            OR length(NEW.provider_reference)>200 OR NEW.provider_occurred_at IS NULL
            OR NEW.provider_occurred_at<request.requested_at OR NEW.provider_occurred_at>clock_timestamp() THEN
            RAISE EXCEPTION 'Manual refunds require an actual transfer reference and occurrence time';
        END IF;
        PERFORM require_actor((NEW.verification_evidence->>'manual_admin_id')::uuid,'ADMIN');
        NEW.verification_evidence:=NEW.verification_evidence || jsonb_build_object(
            'reference',NEW.provider_reference,'occurred_at',NEW.provider_occurred_at,'amount',NEW.amount,'currency',NEW.currency);
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_manual_customer_refund BEFORE INSERT OR UPDATE ON payment_reversals
    FOR EACH ROW EXECUTE FUNCTION guard_manual_customer_refund();
REVOKE ALL ON FUNCTION guard_manual_customer_refund() FROM PUBLIC;

CREATE OR REPLACE FUNCTION apply_refund_transition() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE target_state text; remaining_retained integer; latest_staff uuid; manual_actor uuid; actual_evidence jsonb;
BEGIN
    IF TG_OP='UPDATE' AND NEW.status='COMPLETED' AND OLD.status<>NEW.status THEN
        SELECT (verification_evidence->>'manual_admin_id')::uuid,verification_evidence INTO manual_actor,actual_evidence
        FROM payment_reversals WHERE refund_request_id=NEW.id AND status='SUCCESS'
            AND verification_evidence ? 'manual_admin_id';
    END IF;
    IF TG_OP='INSERT' OR NEW.status IS DISTINCT FROM OLD.status THEN
        INSERT INTO refund_decision_audit(refund_request_id,old_status,new_status,actor_id,actor_kind,reason,evidence)
        VALUES(NEW.id,CASE WHEN TG_OP='UPDATE' THEN OLD.status END,NEW.status,
          CASE WHEN TG_OP='INSERT' THEN NEW.customer_id WHEN NEW.status IN ('APPROVED','REJECTED') THEN NEW.decided_by ELSE manual_actor END,
          CASE WHEN TG_OP='INSERT' THEN 'CUSTOMER' WHEN NEW.status IN ('APPROVED','REJECTED') THEN 'ADMIN' WHEN manual_actor IS NOT NULL THEN 'ADMIN' ELSE 'SYSTEM' END,
          CASE WHEN manual_actor IS NOT NULL THEN 'Manual refund confirmed' ELSE coalesce(NEW.closure_reason,NEW.decision_reason,NEW.reason) END,
          coalesce(NEW.safe_closure_evidence,actual_evidence));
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

COMMIT;
