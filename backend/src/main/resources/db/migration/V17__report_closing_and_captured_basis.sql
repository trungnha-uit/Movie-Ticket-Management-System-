BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

CREATE VIEW report_booking_context WITH (security_invoker=true) AS
SELECT b.id, b.created_at, b.status, h.cinema_id, r.movie_id,
       ((r.definition->>'starts_at')::timestamptz AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS screening_on
FROM bookings b
JOIN booking_screening_revisions br ON br.booking_id=b.id
JOIN showtime_revisions r ON (r.showtime_id,r.version)=(br.showtime_id,br.version)
JOIN halls h ON h.id=r.hall_id;
REVOKE ALL ON report_booking_context FROM PUBLIC;

CREATE INDEX report_allocations_effective_date ON report_allocations(report_kind,effective_on,cinema_id);
CREATE INDEX external_input_occurrence ON external_report_inputs(cinema_id,occurred_on,component);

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
    SELECT x.cinema_id INTO STRICT NEW.cinema_id FROM report_booking_context x WHERE x.id=source_booking;
    NEW.verified_at:=CASE WHEN NEW.cash_receipt_id IS NOT NULL THEN c.collected_at
      WHEN NEW.kind='REFUND' THEN v.verified_at ELSE coalesce(e.processed_at,NEW.verified_at) END;
    NEW.recorded_at:=clock_timestamp(); RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION allocate_report_source() RETURNS trigger LANGUAGE plpgsql
SET search_path = movie_app, pg_temp AS $$
DECLARE report text; source_month date; posting_month date; source_day date; value numeric;
    comp text; previous_input external_report_inputs%ROWTYPE;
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

CREATE OR REPLACE FUNCTION guard_external_input() RETURNS trigger LANGUAGE plpgsql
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

CREATE OR REPLACE FUNCTION guard_report_allocation() RETURNS trigger LANGUAGE plpgsql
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

CREATE OR REPLACE FUNCTION close_report_month(p_admin uuid,p_cinema uuid,p_kind text,p_month date) RETURNS uuid
LANGUAGE plpgsql SET search_path = movie_app, pg_temp AS $$
DECLARE snapshot_id uuid; cutoff_at timestamptz; totals jsonb; manifest jsonb; missing integer;
    a numeric; b numeric; d numeric; e numeric; g numeric; g1 numeric; g2 numeric; g3 numeric; g4 numeric; gross numeric; refunds numeric; orders bigint;
BEGIN
    PERFORM require_actor(p_admin,'ADMIN');
    IF p_kind NOT IN ('BM22','BM23') OR extract(day FROM p_month)<>1 OR
      p_month>=date_trunc('month',clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date THEN
      RAISE EXCEPTION 'Only an ended calendar month can close'; END IF;
    -- A writer already in flight is a retryable conflict. After acquisition,
    -- these locks keep unresolved operations and the recognized manifest coherent.
    LOCK TABLE bookings, payment_attempts, payment_reversals, refund_requests,
        cash_receipts, financial_events, external_report_inputs, report_allocations IN SHARE MODE NOWAIT;
    IF NOT pg_try_advisory_xact_lock(hashtextextended('reporting:'||p_kind,0)) THEN
        RAISE EXCEPTION USING ERRCODE='55P03', MESSAGE='Reporting period is busy';
    END IF;
    INSERT INTO report_periods VALUES(p_kind,p_cinema,p_month,NULL) ON CONFLICT DO NOTHING;
    IF EXISTS(SELECT 1 FROM report_periods WHERE report_kind=p_kind AND cinema_id=p_cinema AND month=p_month AND closed_at IS NOT NULL) THEN
      RAISE EXCEPTION USING ERRCODE='P1012', MESSAGE='Month already closed; preserve its snapshot'; END IF;
    IF EXISTS(
      SELECT 1 FROM report_booking_context x
      WHERE x.cinema_id=p_cinema
        AND ((p_kind='BM23' AND x.screening_on>=p_month AND x.screening_on<(p_month+interval '1 month')::date)
          OR (p_kind='BM22' AND x.created_at<((p_month+interval '1 month')::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh')))
        AND (
          EXISTS(SELECT 1 FROM payment_attempts p WHERE p.booking_id=x.id AND p.provider_environment='LIVE' AND p.provider<>'FAKE'
            AND (p.status IN ('CREATED','PENDING','UNKNOWN') OR
              (p.status='SUCCESS' AND (x.status NOT IN ('CONFIRMED','REVERSED') OR NOT EXISTS(
                SELECT 1 FROM financial_events f WHERE f.payment_attempt_id=p.id AND f.kind='COLLECTION')))))
          OR EXISTS(SELECT 1 FROM refund_requests r JOIN payment_attempts p ON p.booking_id=r.booking_id
            WHERE r.booking_id=x.id AND p.provider_environment='LIVE' AND p.provider<>'FAKE'
              AND r.status NOT IN ('COMPLETED','REJECTED','CLOSED_FAILED'))
          OR EXISTS(SELECT 1 FROM payment_reversals v JOIN payment_attempts p ON p.id=v.payment_attempt_id
            WHERE p.booking_id=x.id AND p.provider_environment='LIVE' AND p.provider<>'FAKE'
              AND (v.status IN ('REQUESTED','PENDING','UNKNOWN')
                OR (v.status='SUCCESS' AND v.operation_type='REFUND' AND NOT EXISTS(
                  SELECT 1 FROM financial_events f WHERE f.reversal_id=v.id))))
          OR EXISTS(SELECT 1 FROM cash_receipts c WHERE c.booking_id=x.id AND c.environment='LIVE'
            AND NOT EXISTS(SELECT 1 FROM financial_events f WHERE f.cash_receipt_id=c.id))
        )
    ) THEN RAISE EXCEPTION USING ERRCODE='P1010', MESSAGE='Related payment/refund evidence is unresolved or missing'; END IF;
    IF p_kind='BM23' THEN
        SELECT count(*) INTO missing FROM unnest(ARRAY['B','D','E','G1','G2','G3','G4']) required(component)
        WHERE NOT EXISTS(SELECT 1 FROM external_report_inputs i WHERE i.cinema_id=p_cinema AND i.component=required.component
          AND date_trunc('month',i.occurred_on)::date=p_month);
        IF missing>0 THEN RAISE EXCEPTION USING ERRCODE='P1011', MESSAGE='Missing external inputs are not zero'; END IF;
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
          'average_collected_order',CASE WHEN orders=0 THEN 0 ELSE round(gross/orders,2) END,'currency','VND');
    ELSE
        SELECT coalesce(sum(amount_vnd) FILTER(WHERE component='A'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='B'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='D'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='E'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='G1'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='G2'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='G3'),0),
          coalesce(sum(amount_vnd) FILTER(WHERE component='G4'),0)
          INTO a,b,d,e,g1,g2,g3,g4
          FROM report_allocations WHERE report_kind=p_kind AND cinema_id=p_cinema AND recognition_month=p_month;
        g:=g1+g2+g3+g4;
        totals:=jsonb_build_object('A',a,'B',b,'C',a+b,'D',d,'E',e,'F',a+b-d-e,'G',g,
          'G1',g1,'G2',g2,'G3',g3,'G4',g4,'I',a+b-d-e-g,'currency','VND');
    END IF;
    INSERT INTO report_snapshots(report_kind,cinema_id,month,version,cutoff,filters,results,source_manifest,closed_by,closed_at)
    VALUES(p_kind,p_cinema,p_month,1,cutoff_at,jsonb_build_object('cinema',p_cinema,'month',p_month,'timezone','Asia/Ho_Chi_Minh'),
      totals,manifest,p_admin,cutoff_at) RETURNING id INTO snapshot_id;
    UPDATE report_periods SET closed_at=cutoff_at WHERE report_kind=p_kind AND cinema_id=p_cinema AND month=p_month;
    RETURN snapshot_id;
END $$;

CREATE VIEW actual_financial_sources WITH (security_invoker=true) AS
SELECT id, booking_id, kind, payment_method, occurred_at, verified_at,
       coalesce(cash_receipt_id, reversal_id, payment_event_id) AS evidence_id
FROM financial_events WHERE environment='LIVE' AND payment_method<>'FAKE';
REVOKE ALL ON actual_financial_sources FROM PUBLIC;

CREATE OR REPLACE VIEW actual_movie_admissions WITH (security_invoker=true) AS
SELECT x.movie_id,x.cinema_id,l.id AS admission_id,l.scanned_at,l.admitted_count
FROM ticket_validation_logs l
JOIN tickets t ON t.id=l.ticket_id
JOIN report_booking_context x ON x.id=t.booking_id
WHERE l.result='ACCEPTED' AND EXISTS(
    SELECT 1 FROM actual_financial_sources f WHERE f.booking_id=x.id AND f.kind='COLLECTION'
);
CREATE INDEX report_accepted_check_ins ON ticket_validation_logs(scanned_at,ticket_id) WHERE result='ACCEPTED';
CREATE INDEX report_actual_collections ON financial_events(booking_id)
    WHERE kind='COLLECTION' AND environment='LIVE' AND payment_method<>'FAKE';

COMMIT;
