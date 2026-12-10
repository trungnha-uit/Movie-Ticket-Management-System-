SET TIME ZONE 'UTC';
WITH purchase AS (
    SELECT * FROM movie_app.bookings WHERE id=:'booking'::uuid
), retained AS (
    SELECT r.* FROM movie_app.transaction_retention r JOIN purchase b ON b.id=r.booking_id
), screening AS (
    SELECT r.* FROM movie_app.showtime_revisions r
    JOIN movie_app.booking_screening_revisions a USING(showtime_id, version)
    JOIN purchase b ON b.id=a.booking_id
), attempts AS (
    SELECT p.* FROM movie_app.payment_attempts p JOIN purchase b ON b.id=p.booking_id
), reversals AS (
    SELECT r.* FROM movie_app.payment_reversals r JOIN attempts p ON p.id=r.payment_attempt_id
), refunds AS (
    SELECT r.* FROM movie_app.refund_requests r JOIN purchase b ON b.id=r.booking_id
), ticket AS (
    SELECT t.* FROM movie_app.tickets t JOIN purchase b ON b.id=t.booking_id
), facts AS (
    SELECT f.* FROM movie_app.financial_events f JOIN purchase b ON b.id=f.booking_id
), allocations AS (
    SELECT a.* FROM movie_app.report_allocations a JOIN facts f ON f.id=a.financial_event_id
), seats AS (
    SELECT s.* FROM movie_app.booking_seats s JOIN purchase b ON b.id=s.booking_id
)
SELECT jsonb_build_object(
    'format',1,
    'booking',to_jsonb(b),
    'retention',to_jsonb(r),
    'screening',to_jsonb(sc),
    'screeningReference',(SELECT to_jsonb(x) FROM movie_app.booking_screening_revisions x WHERE x.booking_id=b.id),
    'settings',(SELECT to_jsonb(x) FROM movie_app.system_setting_versions x WHERE x.id=b.settings_version_id),
    'screeningSettings',(SELECT to_jsonb(x) FROM movie_app.system_setting_versions x
        WHERE x.id=(sc.definition->>'settings_version_id')::bigint),
    'bookingSeats',(SELECT coalesce(jsonb_agg(x ORDER BY x.seat_id),'[]') FROM seats x),
    'physicalSeats',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM movie_app.seats x JOIN seats s ON s.seat_id=x.id),
    'hall',(SELECT to_jsonb(x) FROM movie_app.halls x WHERE x.id=(sc.definition->>'hall_id')::uuid),
    'movieReference',(sc.definition->>'movie_id'),
    'paymentAttempts',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM attempts x),
    'paymentEvents',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM movie_app.payment_events x JOIN attempts p ON p.id=x.payment_attempt_id),
    'paymentReversals',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM reversals x),
    'reversalEvents',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM movie_app.payment_reversal_events x JOIN reversals rv ON rv.id=x.reversal_id),
    'cashReceipt',(SELECT to_jsonb(x) FROM movie_app.cash_receipts x WHERE x.booking_id=b.id),
    'ticket',(SELECT to_jsonb(x) FROM ticket x),
    'validationLogs',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM movie_app.ticket_validation_logs x JOIN ticket t ON t.id=x.ticket_id),
    'refundRequests',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM refunds x),
    'refundSeats',(SELECT coalesce(jsonb_agg(x ORDER BY x.refund_request_id,x.seat_id),'[]')
        FROM movie_app.refund_request_seats x WHERE x.booking_id=b.id),
    'refundAudit',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM movie_app.refund_decision_audit x JOIN refunds q ON q.id=x.refund_request_id),
    'financialEvents',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM facts x),
    'reportAllocations',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM allocations x),
    'closedReportReferences',(SELECT coalesce(jsonb_agg(x.id ORDER BY x.id),'[]') FROM movie_app.report_snapshots x
        WHERE EXISTS(SELECT 1 FROM allocations a WHERE (a.report_kind,a.cinema_id,a.recognition_month)=(x.report_kind,x.cinema_id,x.month))),
    'accessAudit',(SELECT coalesce(jsonb_agg(x ORDER BY x.id),'[]') FROM movie_app.transaction_access_audit x WHERE x.booking_id=b.id)
)
FROM purchase b JOIN retained r ON r.booking_id=b.id
JOIN screening sc ON sc.showtime_id=b.showtime_id;
