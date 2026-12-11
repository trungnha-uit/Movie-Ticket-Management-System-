package com.se113.movie_ticket_ms.modules.payment.application;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerRefundPayments {
    private final JdbcTemplate jdbc;
    private final PaymentOperations payments;
    public CustomerRefundPayments(JdbcTemplate jdbc, PaymentOperations payments) {
        this.jdbc = jdbc;
        this.payments = payments;
    }

    public record Operation(UUID id, UUID attemptId, UUID key, BigDecimal amount, String currency,
        String status, String reference, Instant dispatchedAt) {}

    public Optional<PaymentOperations.Attempt> captured(UUID booking) {
        var ids = jdbc.query("""
            select a.id from movie_app.payment_attempts a where a.booking_id=? and a.status='SUCCESS'
            and exists(select 1 from movie_app.payment_events e where e.payment_attempt_id=a.id
                and e.reported_status='SUCCESS' and e.verification_status='VERIFIED'
                and e.reported_amount=a.provider_amount and e.reported_currency=a.provider_currency
                and e.reported_reference=a.provider_reference)
            and not exists(select 1 from movie_app.payment_reversals v
                where v.payment_attempt_id=a.id and v.operation_type='REFUND' and v.refund_request_id is null)
            """,(rs,row)->rs.getObject(1,UUID.class),booking);
        return ids.size() == 1 ? Optional.of(payments.get(ids.getFirst())) : Optional.empty();
    }

    public BigDecimal quote(UUID refund, UUID attempt) {
        return jdbc.queryForObject("select movie_app.customer_refund_quote(?,?)",BigDecimal.class,refund,attempt);
    }

    public Optional<Operation> operation(UUID refund) {
        return jdbc.query("""
            select id,payment_attempt_id,idempotency_key,amount,currency,status,provider_reference,dispatch_started_at
            from movie_app.payment_reversals where refund_request_id=?
            """,(rs,row)->{
                var dispatched=rs.getTimestamp("dispatch_started_at");
                return new Operation(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),
                    rs.getBigDecimal(4),rs.getString(5),rs.getString(6),rs.getString(7),
                    dispatched == null ? null : dispatched.toInstant());
            },refund).stream().findFirst();
    }

    public boolean matchesManual(UUID refund, UUID actor, UUID key, String reference, Instant occurredAt) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            select exists(select 1 from movie_app.payment_reversals where refund_request_id=?
                and idempotency_key=? and provider_reference=? and provider_occurred_at=?
                and verification_evidence->>'manual_admin_id'=? and status='SUCCESS')
            """,Boolean.class,refund,key,reference,Timestamp.from(occurredAt),actor.toString()));
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public UUID recordManual(UUID refund, PaymentOperations.Attempt capture, UUID actor, UUID key, String reference, Instant occurredAt) {
        return jdbc.queryForObject("""
            insert into movie_app.payment_reversals(payment_attempt_id,refund_request_id,idempotency_key,operation_type,
                reason,amount,currency,status,provider_reference,provider_occurred_at,verified_at,verification_evidence)
            values(?,?,?,'REFUND','Admin confirmed manual refund',movie_app.customer_refund_quote(?,?),?,'SUCCESS',
                ?,?,clock_timestamp(),jsonb_build_object('manual_admin_id',cast(? as text))) returning id
            """,UUID.class,capture.id(),refund,key,refund,capture.id(),capture.providerCurrency(),reference,Timestamp.from(occurredAt),actor.toString());
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public void recognize(PaymentOperations.Attempt capture, UUID cinema, BigDecimal amountVnd, UUID reversal) {
        jdbc.update("""
            insert into movie_app.financial_events(booking_id,cinema_id,kind,payment_attempt_id,reversal_id,
                amount_vnd,payment_method,environment,occurred_at,verified_at)
            select ?,?,'REFUND',?,?,?, ?,?,provider_occurred_at,verified_at
            from movie_app.payment_reversals where id=?
            on conflict(reversal_id) do nothing
            """,capture.bookingId(),cinema,capture.id(),reversal,amountVnd,capture.method(),capture.environment(),reversal);
    }
}
