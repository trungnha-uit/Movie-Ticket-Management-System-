BEGIN;
SET LOCAL search_path = movie_app, extensions, public;

-- Immutable verified source facts. Missing historic provider times are never fabricated.
CREATE TABLE financial_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), booking_id uuid NOT NULL REFERENCES bookings(id),
    cinema_id uuid NOT NULL REFERENCES cinemas(id), kind text NOT NULL CHECK(kind IN ('COLLECTION','REFUND')),
    payment_attempt_id uuid REFERENCES payment_attempts(id), payment_event_id uuid REFERENCES payment_events(id),
    reversal_id uuid UNIQUE REFERENCES payment_reversals(id), cash_receipt_id uuid UNIQUE REFERENCES cash_receipts(id),
    amount_vnd numeric(14,2) NOT NULL CHECK(amount_vnd>0),
    payment_method text NOT NULL CHECK(payment_method IN ('CASH','BANK_TRANSFER','CARD','FAKE')),
    environment text NOT NULL CHECK(environment IN ('LIVE','TEST','SANDBOX')),
    occurred_at timestamptz NOT NULL, verified_at timestamptz NOT NULL,
    recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK((kind='COLLECTION' AND reversal_id IS NULL AND
       ((cash_receipt_id IS NOT NULL AND payment_attempt_id IS NULL AND payment_event_id IS NULL) OR
        (cash_receipt_id IS NULL AND payment_attempt_id IS NOT NULL AND payment_event_id IS NOT NULL))) OR
       (kind='REFUND' AND reversal_id IS NOT NULL AND payment_attempt_id IS NOT NULL AND cash_receipt_id IS NULL))
);
CREATE UNIQUE INDEX one_collection_per_attempt ON financial_events(payment_attempt_id) WHERE kind='COLLECTION';
CREATE TRIGGER financial_event_history BEFORE UPDATE OR DELETE ON financial_events
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE TABLE external_report_inputs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), cinema_id uuid NOT NULL REFERENCES cinemas(id),
    source_key text NOT NULL CHECK(btrim(source_key)<>''), revision integer NOT NULL CHECK(revision>0),
    supersedes_id uuid UNIQUE REFERENCES external_report_inputs(id),
    component text NOT NULL CHECK(component IN ('B','D','E','G1','G2','G3','G4')),
    amount_vnd numeric(14,2) NOT NULL, occurred_on date NOT NULL,
    source_reference text NOT NULL CHECK(btrim(source_reference)<>''),
    recorded_by uuid NOT NULL REFERENCES users(id), recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(cinema_id,source_key,revision), CHECK(component='B' OR amount_vnd>=0),
    CHECK((revision=1)=(supersedes_id IS NULL))
);
CREATE TRIGGER external_input_history BEFORE UPDATE OR DELETE ON external_report_inputs
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE TABLE report_periods (
    report_kind text NOT NULL CHECK(report_kind IN ('BM22','BM23')), cinema_id uuid NOT NULL REFERENCES cinemas(id),
    month date NOT NULL CHECK(extract(day FROM month)=1), closed_at timestamptz,
    PRIMARY KEY(report_kind,cinema_id,month)
);
CREATE TABLE report_allocations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), report_kind text NOT NULL CHECK(report_kind IN ('BM22','BM23')),
    cinema_id uuid NOT NULL REFERENCES cinemas(id), financial_event_id uuid REFERENCES financial_events(id),
    external_input_id uuid REFERENCES external_report_inputs(id), component text NOT NULL,
    original_month date NOT NULL CHECK(extract(day FROM original_month)=1),
    recognition_month date NOT NULL CHECK(extract(day FROM recognition_month)=1),
    effective_on date NOT NULL, amount_vnd numeric(14,2) NOT NULL,
    adjustment_reason text, recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK(num_nonnulls(financial_event_id,external_input_id)=1),
    CHECK(recognition_month>=original_month),
    CHECK(recognition_month=original_month OR (adjustment_reason IS NOT NULL AND btrim(adjustment_reason)<>'')),
    UNIQUE(report_kind,financial_event_id), UNIQUE(report_kind,external_input_id),
    FOREIGN KEY(report_kind,cinema_id,recognition_month) REFERENCES report_periods(report_kind,cinema_id,month)
);
CREATE TRIGGER report_allocation_history BEFORE UPDATE OR DELETE ON report_allocations
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE TABLE report_snapshots (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), report_kind text NOT NULL, cinema_id uuid NOT NULL,
    month date NOT NULL, version integer NOT NULL CHECK(version>0), cutoff timestamptz NOT NULL,
    filters jsonb NOT NULL CHECK(jsonb_typeof(filters)='object'),
    results jsonb NOT NULL CHECK(jsonb_typeof(results)='object'),
    source_manifest jsonb NOT NULL CHECK(jsonb_typeof(source_manifest)='array'),
    closed_by uuid NOT NULL REFERENCES users(id), closed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(report_kind,cinema_id,month),
    FOREIGN KEY(report_kind,cinema_id,month) REFERENCES report_periods(report_kind,cinema_id,month)
);
CREATE TRIGGER report_snapshot_history BEFORE UPDATE OR DELETE ON report_snapshots
FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION guard_financial_source() RETURNS trigger LANGUAGE plpgsql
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
CREATE TRIGGER guard_financial_source BEFORE INSERT ON financial_events FOR EACH ROW EXECUTE FUNCTION guard_financial_source();

CREATE FUNCTION allocate_report_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE report text; source_month date; posting_month date; source_day date; value numeric;
    comp text; previous_input external_report_inputs%ROWTYPE;
BEGIN
    -- Stable lock order also used by finalization; no partial cutoff/source race.
    FOREACH report IN ARRAY ARRAY['BM22','BM23'] LOOP
        PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||report,0));
        IF TG_TABLE_NAME='financial_events' THEN
            IF NEW.environment<>'LIVE' OR NEW.payment_method='FAKE' THEN CONTINUE; END IF;
            IF report='BM22' THEN source_day:=(NEW.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
            ELSE SELECT (s.starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date INTO source_day
                FROM showtimes s JOIN bookings b ON b.showtime_id=s.id WHERE b.id=NEW.booking_id; END IF;
            value:=NEW.amount_vnd*CASE WHEN NEW.kind='REFUND' THEN -1 ELSE 1 END;
            comp:=CASE WHEN report='BM23' THEN 'A' ELSE NEW.kind END;
        ELSE
            IF report<>'BM23' THEN CONTINUE; END IF;
            source_day:=NEW.occurred_on; value:=NEW.amount_vnd; comp:=NEW.component;
            IF NEW.supersedes_id IS NOT NULL THEN
                SELECT * INTO STRICT previous_input FROM external_report_inputs WHERE id=NEW.supersedes_id;
                value:=value-previous_input.amount_vnd;
            END IF;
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
    END LOOP;
    RETURN NEW;
END $$;
CREATE TRIGGER allocate_financial_source AFTER INSERT ON financial_events FOR EACH ROW EXECUTE FUNCTION allocate_report_source();
CREATE TRIGGER allocate_external_input AFTER INSERT ON external_report_inputs FOR EACH ROW EXECUTE FUNCTION allocate_report_source();

CREATE FUNCTION guard_external_input() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE prior external_report_inputs%ROWTYPE;
BEGIN
    PERFORM require_actor(NEW.recorded_by,'ADMIN');
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:BM23',0));
    IF NEW.supersedes_id IS NOT NULL THEN
        SELECT * INTO STRICT prior FROM external_report_inputs WHERE id=NEW.supersedes_id;
        IF (NEW.cinema_id,NEW.source_key,NEW.component,NEW.occurred_on,NEW.revision)
          IS DISTINCT FROM (prior.cinema_id,prior.source_key,prior.component,prior.occurred_on,prior.revision+1) THEN
          RAISE EXCEPTION 'Input revision must retain source identity/period and increment once'; END IF;
    END IF;
    NEW.recorded_at:=clock_timestamp(); RETURN NEW;
END $$;
CREATE TRIGGER guard_external_input BEFORE INSERT ON external_report_inputs FOR EACH ROW EXECUTE FUNCTION guard_external_input();

CREATE FUNCTION guard_report_allocation() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE f financial_events%ROWTYPE; i external_report_inputs%ROWTYPE; expected_amount numeric;
    expected_component text; source_day date; target_month date;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||NEW.report_kind,0));
    IF NEW.financial_event_id IS NOT NULL THEN
        SELECT * INTO STRICT f FROM financial_events WHERE id=NEW.financial_event_id;
        IF f.environment<>'LIVE' OR f.payment_method='FAKE' OR f.cinema_id<>NEW.cinema_id THEN
            RAISE EXCEPTION 'Actual allocation requires matching live source'; END IF;
        expected_amount:=f.amount_vnd*CASE WHEN f.kind='REFUND' THEN -1 ELSE 1 END;
        expected_component:=CASE WHEN NEW.report_kind='BM23' THEN 'A' ELSE f.kind END;
        IF NEW.report_kind='BM22' THEN source_day:=(f.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;
        ELSE SELECT (s.starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date INTO source_day
          FROM bookings b JOIN showtimes s ON s.id=b.showtime_id WHERE b.id=f.booking_id; END IF;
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
CREATE TRIGGER guard_report_allocation BEFORE INSERT ON report_allocations FOR EACH ROW EXECUTE FUNCTION guard_report_allocation();

CREATE FUNCTION guard_closed_period() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Report period history is retained'; END IF;
    IF TG_OP='INSERT' THEN
        IF NEW.closed_at IS NOT NULL THEN RAISE EXCEPTION 'New report periods start open'; END IF;
        RETURN NEW;
    END IF;
    IF (NEW.report_kind,NEW.cinema_id,NEW.month) IS DISTINCT FROM (OLD.report_kind,OLD.cinema_id,OLD.month) OR
      (OLD.closed_at IS NOT NULL AND NEW IS DISTINCT FROM OLD) THEN RAISE EXCEPTION 'Closed period cannot be rewritten/reopened'; END IF;
    IF NEW.closed_at IS NOT NULL AND NOT EXISTS(SELECT 1 FROM report_snapshots WHERE report_kind=NEW.report_kind
      AND cinema_id=NEW.cinema_id AND month=NEW.month AND closed_at=NEW.closed_at) THEN
      RAISE EXCEPTION 'Closing requires its immutable snapshot'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_closed_period BEFORE INSERT OR UPDATE OR DELETE ON report_periods FOR EACH ROW EXECUTE FUNCTION guard_closed_period();

CREATE FUNCTION close_report_month(p_admin uuid,p_cinema uuid,p_kind text,p_month date) RETURNS uuid
LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE snapshot_id uuid; cutoff_at timestamptz; totals jsonb; manifest jsonb; missing integer;
    a numeric; b numeric; d numeric; e numeric; g numeric; gross numeric; refunds numeric; orders bigint;
BEGIN
    PERFORM require_actor(p_admin,'ADMIN');
    IF p_kind NOT IN ('BM22','BM23') OR extract(day FROM p_month)<>1 OR
      p_month>=date_trunc('month',clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date THEN
      RAISE EXCEPTION 'Only an ended calendar month can close'; END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('reporting:'||p_kind,0));
    INSERT INTO report_periods VALUES(p_kind,p_cinema,p_month,NULL) ON CONFLICT DO NOTHING;
    IF EXISTS(SELECT 1 FROM report_periods WHERE report_kind=p_kind AND cinema_id=p_cinema AND month=p_month AND closed_at IS NOT NULL) THEN
      RAISE EXCEPTION 'Month already closed; preserve its snapshot'; END IF;
    IF EXISTS(SELECT 1 FROM bookings x JOIN showtimes s ON s.id=x.showtime_id JOIN halls h ON h.id=s.hall_id
      WHERE h.cinema_id=p_cinema AND
      ((p_kind='BM23' AND date_trunc('month',s.starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date=p_month) OR
       (p_kind='BM22' AND x.created_at<((p_month+interval '1 month')::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh')))
      AND (EXISTS(SELECT 1 FROM payment_attempts p WHERE p.booking_id=x.id AND p.status IN ('CREATED','PENDING','UNKNOWN')) OR
        EXISTS(SELECT 1 FROM refund_requests r WHERE r.booking_id=x.id AND r.status NOT IN ('COMPLETED','REJECTED','CLOSED_FAILED')) OR
        EXISTS(SELECT 1 FROM payment_reversals v JOIN payment_attempts p ON p.id=v.payment_attempt_id WHERE p.booking_id=x.id
          AND v.status IN ('REQUESTED','PENDING','UNKNOWN')) OR
        EXISTS(SELECT 1 FROM payment_attempts p WHERE p.booking_id=x.id AND p.status='SUCCESS' AND p.provider_environment='LIVE'
          AND NOT EXISTS(SELECT 1 FROM financial_events f WHERE f.payment_attempt_id=p.id AND f.kind='COLLECTION')) OR
        EXISTS(SELECT 1 FROM cash_receipts c WHERE c.booking_id=x.id AND c.environment='LIVE'
          AND NOT EXISTS(SELECT 1 FROM financial_events f WHERE f.cash_receipt_id=c.id)) OR
        EXISTS(SELECT 1 FROM payment_reversals v JOIN payment_attempts p ON p.id=v.payment_attempt_id
          WHERE p.booking_id=x.id AND p.provider_environment='LIVE' AND v.operation_type='REFUND' AND v.status='SUCCESS'
          AND NOT EXISTS(SELECT 1 FROM financial_events f WHERE f.reversal_id=v.id)))) THEN
      RAISE EXCEPTION 'Related payment/refund evidence is unresolved or missing source recognition'; END IF;
    IF p_kind='BM23' THEN
        SELECT count(*) INTO missing FROM unnest(ARRAY['B','D','E','G1','G2','G3','G4']) required(component)
        WHERE NOT EXISTS(SELECT 1 FROM external_report_inputs i WHERE i.cinema_id=p_cinema AND i.component=required.component
          AND date_trunc('month',i.occurred_on)::date=p_month);
        IF missing>0 THEN RAISE EXCEPTION 'Missing external inputs are not zero'; END IF;
    END IF;
    cutoff_at:=clock_timestamp();
    SELECT coalesce(jsonb_agg(id ORDER BY id),'[]') INTO manifest FROM report_allocations
      WHERE report_kind=p_kind AND cinema_id=p_cinema AND recognition_month=p_month;
    IF p_kind='BM22' THEN
        SELECT coalesce(sum(r.amount_vnd) FILTER(WHERE component='COLLECTION'),0),
          -coalesce(sum(r.amount_vnd) FILTER(WHERE component='REFUND'),0),
          count(DISTINCT f.booking_id) FILTER(WHERE component='COLLECTION') INTO gross,refunds,orders
        FROM report_allocations r JOIN financial_events f ON f.id=r.financial_event_id
        WHERE r.report_kind=p_kind AND r.cinema_id=p_cinema AND r.recognition_month=p_month;
        totals:=jsonb_build_object('gross',gross,'refunds',refunds,'net',gross-refunds,'paid_orders',orders,
          'average_collected_order',CASE WHEN orders=0 THEN 0 ELSE gross/orders END,'currency','VND');
    ELSE
        SELECT coalesce(sum(amount_vnd) FILTER(WHERE component='A'),0),coalesce(sum(amount_vnd) FILTER(WHERE component='B'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='D'),0),coalesce(sum(amount_vnd) FILTER(WHERE component='E'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component IN ('G1','G2','G3','G4')),0) INTO a,b,d,e,g
        FROM report_allocations WHERE report_kind=p_kind AND cinema_id=p_cinema AND recognition_month=p_month;
        totals:=jsonb_build_object('A',a,'B',b,'C',a+b,'D',d,'E',e,'F',a+b-d-e,'G',g,'I',a+b-d-e-g,'currency','VND');
    END IF;
    INSERT INTO report_snapshots(report_kind,cinema_id,month,version,cutoff,filters,results,source_manifest,closed_by,closed_at)
    VALUES(p_kind,p_cinema,p_month,1,cutoff_at,jsonb_build_object('cinema',p_cinema,'month',p_month,'timezone','Asia/Ho_Chi_Minh'),
      totals,manifest,p_admin,cutoff_at) RETURNING id INTO snapshot_id;
    UPDATE report_periods SET closed_at=cutoff_at WHERE report_kind=p_kind AND cinema_id=p_cinema AND month=p_month;
    RETURN snapshot_id;
END $$;

CREATE VIEW actual_movie_admissions AS
SELECT s.movie_id,h.cinema_id,l.id AS admission_id,l.scanned_at,l.admitted_count
FROM ticket_validation_logs l JOIN tickets t ON t.id=l.ticket_id JOIN bookings b ON b.id=t.booking_id
JOIN showtimes s ON s.id=b.showtime_id JOIN halls h ON h.id=s.hall_id
WHERE l.result='ACCEPTED' AND EXISTS(SELECT 1 FROM financial_events f WHERE f.booking_id=b.id AND f.kind='COLLECTION'
    AND f.environment='LIVE' AND f.payment_method<>'FAKE');

CREATE TABLE transaction_retention (
    booking_id uuid PRIMARY KEY REFERENCES bookings(id),
    last_business_activity_at timestamptz NOT NULL, last_intentional_access_at timestamptz NOT NULL,
    tracking_baseline_at timestamptz NOT NULL, source_version bigint NOT NULL DEFAULT 1 CHECK(source_version>0),
    provenance text NOT NULL CHECK(provenance IN ('MIGRATION_BASELINE','CAPTURED'))
);
-- Establish a baseline; never infer a year of non-access from missing old telemetry.
INSERT INTO transaction_retention SELECT id,clock_timestamp(),clock_timestamp(),clock_timestamp(),1,'MIGRATION_BASELINE' FROM bookings;
CREATE TABLE transaction_access_audit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, booking_id uuid NOT NULL REFERENCES bookings(id),
    actor_id uuid NOT NULL REFERENCES users(id), purpose text NOT NULL CHECK(purpose IN ('DETAIL','DETAIL_EXPORT')),
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER access_audit_history BEFORE UPDATE OR DELETE ON transaction_access_audit FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE FUNCTION record_intentional_access(p_actor uuid,p_booking uuid,p_purpose text) RETURNS void
LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM users u JOIN bookings b ON b.id=p_booking WHERE u.id=p_actor AND u.status='ACTIVE'
      AND (u.role='ADMIN' OR (u.role='CUSTOMER' AND b.customer_id=u.id) OR
        (u.role='CINEMA_STAFF' AND b.channel='COUNTER' AND EXISTS(SELECT 1 FROM staff_cinema_assignments a
          JOIN halls h ON h.cinema_id=a.cinema_id JOIN showtimes s ON s.hall_id=h.id
          WHERE a.staff_id=u.id AND s.id=b.showtime_id)))) THEN RAISE EXCEPTION 'Unauthorized intentional detail access'; END IF;
    UPDATE transaction_retention SET last_intentional_access_at=clock_timestamp(),source_version=source_version+1 WHERE booking_id=p_booking;
    INSERT INTO transaction_access_audit(booking_id,actor_id,purpose) VALUES(p_booking,p_actor,p_purpose);
END $$;
CREATE FUNCTION track_business_activity() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE key uuid;
BEGIN
    IF TG_OP='UPDATE' AND (to_jsonb(NEW)-'updated_at') IS NOT DISTINCT FROM (to_jsonb(OLD)-'updated_at') THEN RETURN NEW; END IF;
    IF TG_TABLE_NAME='tickets' AND TG_OP='UPDATE' THEN
        IF NEW.admitted_count=OLD.admitted_count AND NEW.used_at IS NOT DISTINCT FROM OLD.used_at THEN RETURN NEW; END IF;
    END IF;
    IF TG_TABLE_NAME='bookings' THEN key:=NEW.id;
    ELSIF TG_TABLE_NAME IN ('payment_events','payment_reversals') THEN
      SELECT booking_id INTO key FROM payment_attempts WHERE id=NEW.payment_attempt_id;
    ELSIF TG_TABLE_NAME='ticket_validation_logs' THEN
      IF NEW.result<>'ACCEPTED' THEN RETURN NEW; END IF;
      SELECT booking_id INTO key FROM tickets WHERE id=NEW.ticket_id;
    ELSE key:=NEW.booking_id; END IF;
    INSERT INTO transaction_retention VALUES(key,clock_timestamp(),clock_timestamp(),clock_timestamp(),1,'CAPTURED')
    ON CONFLICT(booking_id) DO UPDATE SET last_business_activity_at=clock_timestamp(),source_version=transaction_retention.source_version+1;
    RETURN NEW;
END $$;
DO $$ DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['bookings','booking_seats','payment_attempts','payment_events','payment_reversals',
        'cash_receipts','refund_requests','refund_request_seats','tickets','ticket_validation_logs'] LOOP
      EXECUTE format('CREATE TRIGGER retention_activity AFTER INSERT OR UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION track_business_activity()',t);
    END LOOP;
END $$;
CREATE TABLE archive_packages (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), object_uri text NOT NULL UNIQUE CHECK(btrim(object_uri)<>''),
    format_version integer NOT NULL CHECK(format_version>0), encryption_key_reference text NOT NULL CHECK(btrim(encryption_key_reference)<>''),
    sha256 text NOT NULL CHECK(sha256 ~ '^[a-f0-9]{64}$'), manifest jsonb NOT NULL CHECK(jsonb_typeof(manifest)='object'),
    copied_at timestamptz NOT NULL, integrity_verified_at timestamptz, restore_verified_at timestamptz,
    verification_evidence jsonb, created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK(restore_verified_at IS NULL OR (integrity_verified_at IS NOT NULL AND verification_evidence IS NOT NULL))
);
CREATE TABLE transaction_archive_index (
    booking_id uuid PRIMARY KEY REFERENCES bookings(id), package_id uuid NOT NULL REFERENCES archive_packages(id),
    source_version bigint NOT NULL, state text NOT NULL CHECK(state IN ('COPIED','VERIFIED','ARCHIVED')),
    indexed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE archive_retrieval_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), booking_id uuid NOT NULL REFERENCES transaction_archive_index(booking_id),
    requested_by uuid NOT NULL REFERENCES users(id), requested_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    due_at timestamptz NOT NULL DEFAULT(clock_timestamp()+interval '24 hours'),
    operator_reference text, fulfilled_at timestamptz, evidence jsonb,
    CHECK(fulfilled_at IS NULL OR (operator_reference IS NOT NULL AND evidence IS NOT NULL))
);
CREATE TABLE recovery_runs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(), kind text NOT NULL CHECK(kind IN ('WEEKLY_BACKUP','MONTHLY_BACKUP','RESTORE_DRILL')),
    operator_reference text NOT NULL, object_uri text, recoverable_cutoff timestamptz NOT NULL,
    started_at timestamptz NOT NULL, finished_at timestamptz, verified_at timestamptz,
    evidence jsonb, status text NOT NULL CHECK(status IN ('STARTED','VERIFIED','FAILED')),
    CHECK(status<>'VERIFIED' OR (verified_at IS NOT NULL AND evidence IS NOT NULL AND finished_at IS NOT NULL))
);
CREATE VIEW eligible_transaction_archives AS
SELECT r.* FROM transaction_retention r JOIN bookings b ON b.id=r.booking_id JOIN showtimes s ON s.id=b.showtime_id
WHERE (clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')>(r.last_business_activity_at AT TIME ZONE 'Asia/Ho_Chi_Minh')+interval '1 year'
  AND (clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')>(r.last_intentional_access_at AT TIME ZONE 'Asia/Ho_Chi_Minh')+interval '1 year'
  AND s.starts_at<clock_timestamp() AND b.status<>'HELD'
  AND NOT EXISTS(SELECT 1 FROM halls h JOIN cinemas c ON c.id=h.cinema_id WHERE h.id=s.hall_id
    AND clock_timestamp()<=s.starts_at+make_interval(mins=>c.check_in_closes_after_minutes))
  AND NOT EXISTS(SELECT 1 FROM payment_attempts p WHERE p.booking_id=b.id AND (p.is_active OR p.status IN ('CREATED','PENDING','UNKNOWN')))
  AND NOT EXISTS(SELECT 1 FROM refund_requests q WHERE q.booking_id=b.id AND q.status NOT IN ('COMPLETED','REJECTED','CLOSED_FAILED'))
  AND NOT EXISTS(SELECT 1 FROM payment_reversals v JOIN payment_attempts p ON p.id=v.payment_attempt_id
    WHERE p.booking_id=b.id AND v.status IN ('REQUESTED','PENDING','UNKNOWN'));
CREATE FUNCTION guard_archive_index() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    PERFORM 1 FROM transaction_retention WHERE booking_id=NEW.booking_id FOR UPDATE;
    IF NOT EXISTS(SELECT 1 FROM eligible_transaction_archives WHERE booking_id=NEW.booking_id AND source_version=NEW.source_version) THEN
      RAISE EXCEPTION 'Archive eligibility/source version changed or evidence is incomplete'; END IF;
    IF NEW.state IN ('VERIFIED','ARCHIVED') AND NOT EXISTS(SELECT 1 FROM archive_packages WHERE id=NEW.package_id
      AND integrity_verified_at IS NOT NULL AND restore_verified_at IS NOT NULL AND verification_evidence IS NOT NULL) THEN
      RAISE EXCEPTION 'Archive requires complete integrity and isolated restore evidence'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_archive_index BEFORE INSERT OR UPDATE ON transaction_archive_index FOR EACH ROW EXECUTE FUNCTION guard_archive_index();
CREATE TRIGGER archive_package_history BEFORE DELETE ON archive_packages FOR EACH ROW EXECUTE FUNCTION forbid_history_change();
CREATE TRIGGER archive_index_history BEFORE DELETE ON transaction_archive_index FOR EACH ROW EXECUTE FUNCTION forbid_history_change();

CREATE FUNCTION guard_archive_package() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF (NEW.object_uri,NEW.format_version,NEW.encryption_key_reference,NEW.sha256,NEW.manifest,NEW.copied_at)
      IS DISTINCT FROM (OLD.object_uri,OLD.format_version,OLD.encryption_key_reference,OLD.sha256,OLD.manifest,OLD.copied_at)
      OR (OLD.restore_verified_at IS NOT NULL AND NEW IS DISTINCT FROM OLD) THEN
      RAISE EXCEPTION 'Archive package identity/content and completed verification are immutable'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_archive_package BEFORE UPDATE ON archive_packages FOR EACH ROW EXECUTE FUNCTION guard_archive_package();
CREATE FUNCTION guard_archive_retrieval() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
BEGIN
    IF TG_OP='INSERT' THEN
        PERFORM require_actor(NEW.requested_by,'ADMIN');
        NEW.requested_at:=clock_timestamp(); NEW.due_at:=NEW.requested_at+interval '24 hours';
        IF NEW.fulfilled_at IS NOT NULL THEN RAISE EXCEPTION 'Retrieval starts as an unfulfilled Admin request'; END IF;
    ELSIF (NEW.booking_id,NEW.requested_by,NEW.requested_at,NEW.due_at)
      IS DISTINCT FROM (OLD.booking_id,OLD.requested_by,OLD.requested_at,OLD.due_at) OR
      (OLD.fulfilled_at IS NOT NULL AND NEW IS DISTINCT FROM OLD) THEN
      RAISE EXCEPTION 'Retrieval request and fulfillment evidence are immutable'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_archive_retrieval BEFORE INSERT OR UPDATE ON archive_retrieval_requests FOR EACH ROW EXECUTE FUNCTION guard_archive_retrieval();
ALTER VIEW actual_movie_admissions SET(security_invoker=true);
ALTER VIEW eligible_transaction_archives SET(security_invoker=true);

-- No purge/backup scheduler/storage credentials are implemented by SQL.
-- Shared identity/master/stub rows and historical FK protections remain intact.
DO $$ DECLARE t text; r text;
BEGIN
    FOREACH t IN ARRAY ARRAY['financial_events','external_report_inputs','report_periods','report_allocations','report_snapshots',
      'transaction_retention','transaction_access_audit','archive_packages','transaction_archive_index','archive_retrieval_requests','recovery_runs'] LOOP
      EXECUTE format('ALTER TABLE movie_app.%I ENABLE ROW LEVEL SECURITY',t);
    END LOOP;
    REVOKE ALL ON ALL TABLES IN SCHEMA movie_app FROM PUBLIC;
    REVOKE ALL ON ALL FUNCTIONS IN SCHEMA movie_app FROM PUBLIC;
    FOREACH r IN ARRAY ARRAY['anon','authenticated','service_role'] LOOP
      IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname=r) THEN
        EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA movie_app FROM %I',r);
        EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA movie_app FROM %I',r);
      END IF;
    END LOOP;
END $$;
COMMIT;
