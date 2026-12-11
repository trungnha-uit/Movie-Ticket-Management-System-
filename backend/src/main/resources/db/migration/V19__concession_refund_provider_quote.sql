BEGIN;
SET LOCAL search_path=movie_app,pg_temp;

-- Preserve the existing per-seat rounding. Concessions occupy the final part
-- of the captured amount and are returned only by the final eligible request.
CREATE OR REPLACE FUNCTION customer_refund_quote(p_request uuid,p_attempt uuid) RETURNS numeric
LANGUAGE sql STABLE SET search_path=movie_app,pg_temp AS $$
    WITH capture AS (
        SELECT r.booking_id,r.concessions_amount,p.amount,p.provider_amount
        FROM refund_requests r JOIN payment_attempts p ON p.booking_id=r.booking_id
        WHERE r.id=p_request AND p.id=p_attempt AND p.status='SUCCESS'
    ), priced AS (
        SELECT bs.seat_id,bs.unit_price,c.provider_amount,c.amount,
            sum(bs.unit_price) OVER(ORDER BY bs.seat_id) AS cumulative
        FROM capture c JOIN booking_seats bs ON bs.booking_id=c.booking_id
    ), seat_quote AS (
        SELECT sum(round(priced.cumulative*provider_amount/amount,2)
                 - round((priced.cumulative-priced.unit_price)*provider_amount/amount,2)) AS value
        FROM priced JOIN refund_request_seats s ON s.seat_id=priced.seat_id AND s.refund_request_id=p_request
    )
    SELECT q.value + c.provider_amount-round((c.amount-c.concessions_amount)*c.provider_amount/c.amount,2)
    FROM capture c CROSS JOIN seat_quote q;
$$;
COMMIT;
