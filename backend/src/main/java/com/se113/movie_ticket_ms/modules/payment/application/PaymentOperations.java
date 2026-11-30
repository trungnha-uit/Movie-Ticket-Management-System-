package com.se113.movie_ticket_ms.modules.payment.application;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.json.JsonMapper;

/** Payment-owned persistence contract. Booking serialization must precede its writes. */
@Service
public class PaymentOperations {
    public record Attempt(UUID id,UUID bookingId,UUID key,String provider,String environment,String method,
        BigDecimal amount,String currency,BigDecimal providerAmount,String providerCurrency,BigDecimal rate,String rateSource,
        Instant quotedAt,String status,boolean active,String orderReference,String captureReference,Instant createdAt,
        Instant dispatchStartedAt,PaymentProvider.Checkout checkout) {
        public PaymentProvider.Order order(){return new PaymentProvider.Order(id,bookingId,key,providerAmount,providerCurrency,orderReference,captureReference,createdAt);}
    }
    private final JdbcTemplate jdbc;
    private final JsonMapper json=JsonMapper.builder().build();
    public PaymentOperations(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public void requestLock(UUID key){jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?::text,6246))",Object.class,key.toString());}
    private List<Attempt> find(String where,Object...args){return jdbc.query("select * from movie_app.payment_attempts where "+where,(r,n)->
        new Attempt(r.getObject("id",UUID.class),r.getObject("booking_id",UUID.class),r.getObject("idempotency_key",UUID.class),
            r.getString("provider"),r.getString("provider_environment"),r.getString("payment_method"),r.getBigDecimal("amount"),r.getString("currency"),
            r.getBigDecimal("provider_amount"),r.getString("provider_currency"),r.getBigDecimal("exchange_rate"),r.getString("exchange_rate_source"),
            instant(r.getTimestamp("exchange_rate_quoted_at")),r.getString("status"),r.getBoolean("is_active"),r.getString("provider_order_reference"),
            r.getString("provider_reference"),instant(r.getTimestamp("created_at")),instant(r.getTimestamp("dispatch_started_at")),
            r.getString("checkout")==null?null:json.readValue(r.getString("checkout"),PaymentProvider.Checkout.class)),args);}
    private static Instant instant(Timestamp t){return t==null?null:t.toInstant();}
    public Attempt get(UUID id){return find("id=?",id).stream().findFirst().orElseThrow(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Missing::new);}
    public Optional<Attempt> byKey(UUID key){return find("idempotency_key=?",key).stream().findFirst();}
    public Optional<Attempt> latest(UUID booking){return find("booking_id=? order by created_at desc,id desc limit 1",booking).stream().findFirst();}
    public Optional<Attempt> active(UUID booking){return find("booking_id=? and is_active",booking).stream().findFirst();}
    @Transactional(propagation=Propagation.MANDATORY)
    public Attempt create(UUID booking,UUID key,BigDecimal amount,String currency,PaymentProvider.Quote q){
        UUID id=jdbc.queryForObject("""
            insert into movie_app.payment_attempts(booking_id,idempotency_key,provider,provider_environment,payment_method,
                amount,currency,provider_amount,provider_currency,exchange_rate,exchange_rate_source,exchange_rate_quoted_at)
            values(?,?,?,?,?,?,?,?,?,?,?,?) returning id
            """,UUID.class,booking,key,q.provider(),q.environment(),q.method(),amount,currency,q.amount(),q.currency(),q.rate(),q.source(),q.quotedAt()==null?null:Timestamp.from(q.quotedAt()));
        return get(id);
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public boolean claim(UUID id){return jdbc.update("update movie_app.payment_attempts set dispatch_started_at=clock_timestamp() where id=? and dispatch_started_at is null and status='CREATED'",id)==1;}
    @Transactional(propagation=Propagation.MANDATORY)
    public void checkout(UUID id,PaymentProvider.Checkout checkout){
        if(checkout.orderReference()==null||checkout.orderReference().isBlank())throw new IllegalArgumentException("Missing provider order");
        jdbc.update("update movie_app.payment_attempts set provider_order_reference=?,checkout=cast(? as jsonb),status=case when status='CREATED' then 'PENDING' else status end where id=? and checkout is null",
            checkout.orderReference(),json.writeValueAsString(checkout),id);
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void uncertain(UUID id){jdbc.update("update movie_app.payment_attempts set status='UNKNOWN' where id=? and is_active and status in ('CREATED','PENDING','UNKNOWN')",id);}
}
