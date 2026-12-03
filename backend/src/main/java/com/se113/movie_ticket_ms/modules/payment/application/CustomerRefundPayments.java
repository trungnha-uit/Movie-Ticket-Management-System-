package com.se113.movie_ticket_ms.modules.payment.application;

import com.se113.movie_ticket_ms.modules.payment.infrastructure.PaymentProviders;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class CustomerRefundPayments {
    private final JdbcTemplate jdbc;
    private final PaymentOperations payments;
    private final PaymentProviders providers;
    private final JsonMapper json = JsonMapper.builder().build();

    public CustomerRefundPayments(JdbcTemplate jdbc, PaymentOperations payments, PaymentProviders providers) {
        this.jdbc = jdbc;
        this.payments = payments;
        this.providers = providers;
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

    @Transactional(propagation=Propagation.MANDATORY)
    public Operation prepare(UUID refund, PaymentOperations.Attempt capture) {
        return operation(refund).orElseGet(() -> {
            jdbc.update("""
                insert into movie_app.payment_reversals(payment_attempt_id,refund_request_id,operation_type,reason,amount,currency)
                values(?,?,'REFUND','Approved Customer request',movie_app.customer_refund_quote(?,?),?)
                """,capture.id(),refund,refund,capture.id(),capture.providerCurrency());
            return operation(refund).orElseThrow();
        });
    }

    public boolean supported(PaymentOperations.Attempt capture) {
        try { return providers.get(capture.provider(),capture.environment()).capabilities().refund(); }
        catch (IllegalArgumentException unavailable) { return false; }
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public boolean claim(Operation work) {
        return jdbc.update("""
            update movie_app.payment_reversals set status='PENDING', dispatch_started_at=clock_timestamp()
            where id=? and status='REQUESTED' and dispatch_started_at is null
            """,work.id()) == 1;
    }

    public PaymentProvider.Reversal observe(PaymentOperations.Attempt capture, Operation work, boolean send) {
        var provider = providers.get(capture.provider(),capture.environment());
        var original = capture.order();
        var order = new PaymentProvider.Order(original.attemptId(),original.bookingId(),work.key(),
            work.amount(),work.currency(),original.orderReference(),original.captureReference(),original.createdAt());
        if (send) return provider.refundCustomer(order,work.key());
        if (provider.capabilities().queryRefund() && (work.reference()!=null || "FAKE".equals(capture.provider())))
            return provider.queryCustomerRefund(order,work.reference()==null ? work.key().toString() : work.reference());
        return new PaymentProvider.Reversal("UNKNOWN",work.reference(),null);
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public String record(PaymentOperations.Attempt capture, Operation work, PaymentProvider.Reversal observation) {
        var ref = observation.reference();
        boolean compatible = ref != null && !ref.isBlank() && (work.reference()==null || work.reference().equals(ref));
        if (compatible && "SUCCESS".equals(observation.status()) && observation.occurredAt()!=null) {
            verified(capture,work,observation,"SUCCESS");
            return "SUCCESS";
        }
        if (compatible && "FAILED".equals(observation.status()) && observation.verifiedNoRefund()) {
            verified(capture,work,observation,"FAILED");
            return "FAILED";
        }
        String status = compatible && "PENDING".equals(observation.status()) ? "PENDING" : "UNKNOWN";
        jdbc.update("""
            update movie_app.payment_reversals set status=?,provider_reference=coalesce(provider_reference,?),
                last_error=? where id=?
            """,status,compatible?ref:null,status.equals("UNKNOWN")?"Provider result requires verification":null,work.id());
        return status;
    }

    private void verified(PaymentOperations.Attempt capture, Operation work, PaymentProvider.Reversal result, String status) {
        Map<String,Object> evidence = new LinkedHashMap<>(Map.of("provider",capture.provider(),"environment",capture.environment(),
            "operation_key",work.key(),"reference",result.reference(),"amount",work.amount(),"currency",work.currency(),
            "capture",capture.captureReference()));
        if ("FAILED".equals(status)) {
            evidence.put("no_operation_can_succeed",true);
            evidence.put("no_money_returned",true);
        }
        jdbc.update("""
            update movie_app.payment_reversals set status=?,provider_reference=?,provider_occurred_at=?,
                verified_at=clock_timestamp(),verification_evidence=cast(? as jsonb),last_error=null where id=?
            """,status,result.reference(),result.occurredAt()==null?null:Timestamp.from(result.occurredAt()),
            json.writeValueAsString(evidence),work.id());
    }

    public String closureEvidence(Operation work) {
        return jdbc.queryForObject("""
            select verification_evidence::text from movie_app.payment_reversals where id=? and status='FAILED'
            """,String.class,work.id());
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public void recognize(PaymentOperations.Attempt capture, UUID cinema, BigDecimal amountVnd, Operation work) {
        jdbc.update("""
            insert into movie_app.financial_events(booking_id,cinema_id,kind,payment_attempt_id,reversal_id,
                amount_vnd,payment_method,environment,occurred_at,verified_at)
            select ?,?,'REFUND',?,?,?, ?,?,provider_occurred_at,verified_at
            from movie_app.payment_reversals where id=?
            on conflict(reversal_id) do nothing
            """,capture.bookingId(),cinema,capture.id(),work.id(),amountVnd,capture.method(),capture.environment(),work.id());
    }
}
