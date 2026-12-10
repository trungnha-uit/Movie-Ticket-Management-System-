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
    public boolean hasVerifiedCollection(UUID booking) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            select exists(select 1 from movie_app.financial_events where booking_id=? and kind='COLLECTION')
            """, Boolean.class, booking));
    }
    public Optional<Attempt> active(UUID booking){return find("booking_id=? and is_active",booking).stream().findFirst();}
    public Optional<Attempt> byOrder(String provider,String environment,String reference){return find("provider=? and provider_environment=? and provider_order_reference=?",provider,environment,reference).stream().findFirst();}
    public record Verified(UUID eventId,boolean accepted,PaymentProvider.Evidence evidence) {}
    /** Adapter-authenticated evidence still must match every immutable expectation. No browser input calls this port. */
    public boolean matches(Attempt attempt,PaymentProvider.Evidence e){
        String expected=attempt.orderReference();
        if(expected==null&&attempt.provider().equals("FAKE"))expected=attempt.id().toString();
        if(expected==null&&attempt.provider().equals("SEPAY"))expected=com.se113.movie_ticket_ms.modules.payment.infrastructure.SePayTestProvider.code(attempt.order());
        return e!=null&&Set.of("SUCCESS","FAILED","CANCELLED","PENDING","UNKNOWN").contains(e.status())
            &&attempt.id().equals(e.attemptId())&&attempt.bookingId().equals(e.bookingId())
            &&expected!=null&&expected.equals(e.orderReference())&&attempt.environment().equals(e.environment())
            &&e.amount()!=null&&attempt.providerAmount().compareTo(e.amount())==0&&attempt.providerCurrency().equals(e.currency())
            &&(attempt.captureReference()==null||attempt.captureReference().equals(e.captureReference()))
            &&(!e.status().equals("SUCCESS")||(e.captureReference()!=null&&!e.captureReference().isBlank()&&e.occurredAt()!=null));
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public Verified record(Attempt attempt,PaymentProvider.Evidence e,String kind){
        boolean accepted=matches(attempt,e);
        if(accepted&&e.status().equals("SUCCESS"))accepted=!Boolean.TRUE.equals(jdbc.queryForObject(
            "select exists(select 1 from movie_app.payment_attempts where provider=? and provider_environment=? and provider_reference=? and id<>?)",
            Boolean.class,attempt.provider(),attempt.environment(),e.captureReference(),attempt.id()));
        String eventKey=accepted?e.eventId():"rejected:"+UUID.randomUUID();
        var prior=eventKey==null?List.<Map<String,Object>>of():jdbc.queryForList("select * from movie_app.payment_events where payment_attempt_id=? and provider_event_id=?",attempt.id(),eventKey);
        if(!prior.isEmpty()){
            var old=prior.getFirst();
            boolean same=Objects.equals(old.get("reported_status"),e.status())&&Objects.equals(old.get("reported_reference"),e.captureReference())
                &&Objects.equals(old.get("reported_currency"),e.currency())&&((BigDecimal)old.get("reported_amount")).compareTo(e.amount())==0;
            if(same)return new Verified((UUID)old.get("id"),accepted,e);
            accepted=false;eventKey="rejected-replay:"+UUID.randomUUID();
        }
        String status=e!=null&&Set.of("SUCCESS","FAILED","CANCELLED","PENDING","UNKNOWN").contains(e.status())?e.status():"UNKNOWN";
        UUID event=jdbc.queryForObject("""
            insert into movie_app.payment_events(payment_attempt_id,provider_event_id,event_type,reported_status,verification_status,
                reported_reference,reported_amount,reported_currency,verification_reason,processed_at,provider_occurred_at)
            values(?,?,?,?,?,?,?,?,?,clock_timestamp(),?) returning id
            """,UUID.class,attempt.id(),eventKey,kind,status,accepted?"VERIFIED":"REJECTED",e==null?null:e.captureReference(),
            e==null?null:e.amount(),e==null?null:e.currency(),accepted?"Authenticated provider status matched immutable Attempt":"Provider evidence did not match immutable Attempt",
            e==null||e.occurredAt()==null?null:Timestamp.from(e.occurredAt()));
        return new Verified(event,accepted,e);
    }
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
    public List<UUID> unresolved(UUID after){return jdbc.query("""
        select p.id from movie_app.payment_attempts p where
        (status in ('CREATED','PENDING','UNKNOWN') or exists(select 1 from movie_app.payment_reversals r where r.payment_attempt_id=p.id and r.refund_request_id is null and r.status in ('REQUESTED','PENDING','UNKNOWN')))
        and (cast(? as uuid) is null or p.id>cast(? as uuid)) order by p.id limit 100
        """,(r,n)->r.getObject(1,UUID.class),after,after);}
    public boolean otherUnresolved(UUID booking,UUID except){return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from movie_app.payment_attempts where booking_id=? and id<>? and status in ('CREATED','PENDING','UNKNOWN','SUCCESS'))",Boolean.class,booking,except));}
    @Transactional(propagation=Propagation.MANDATORY)
    public void outcome(Attempt a,String status,boolean timedOut){
        if(a.status().equals("SUCCESS"))return;
        if(Set.of("FAILED","CANCELLED").contains(a.status()))return;
        boolean active=a.active()&&!timedOut&&Set.of("PENDING","UNKNOWN").contains(status);
        jdbc.update("update movie_app.payment_attempts set status=?,is_active=? where id=?",status,active,a.id());
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void captured(Attempt a,Verified verified,UUID cinema){
        if(!verified.accepted()||!"SUCCESS".equals(verified.evidence().status()))throw new IllegalArgumentException("Verified capture required");
        var e=verified.evidence();
        jdbc.update("update movie_app.payment_attempts set status='SUCCESS',is_active=false,provider_order_reference=?,provider_reference=? where id=?",e.orderReference(),e.captureReference(),a.id());
        jdbc.update("""
            insert into movie_app.financial_events(booking_id,cinema_id,kind,payment_attempt_id,payment_event_id,amount_vnd,payment_method,environment,occurred_at,verified_at)
            values(?,?,'COLLECTION',?,?,?,?,?,?,clock_timestamp())
            on conflict (payment_attempt_id) where kind='COLLECTION' do nothing
            """,a.bookingId(),cinema,a.id(),verified.eventId(),a.amount(),a.method(),a.environment(),Timestamp.from(e.occurredAt()));
    }
    public record SystemReversal(UUID id,UUID key,String status,String reference) {}
    public Optional<SystemReversal> reversal(UUID attempt){return jdbc.query("select id,idempotency_key,status,provider_reference from movie_app.payment_reversals where payment_attempt_id=? and refund_request_id is null and operation_type='REFUND'",
        (r,n)->new SystemReversal(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3),r.getString(4)),attempt).stream().findFirst();}
    @Transactional(propagation=Propagation.MANDATORY)
    public void requireReversal(Attempt a){
        jdbc.update("""
            insert into movie_app.payment_reversals(payment_attempt_id,operation_type,reason,amount,currency)
            values(?,'REFUND','Verified capture cannot fulfill original purchase',?,?)
            on conflict(payment_attempt_id,operation_type) where refund_request_id is null do nothing
            """,a.id(),a.providerAmount(),a.providerCurrency());
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public boolean claimReversal(UUID id){return jdbc.update("update movie_app.payment_reversals set status='PENDING',retry_count=retry_count+1 where id=? and status='REQUESTED'",id)==1;}
    @Transactional(propagation=Propagation.MANDATORY)
    public void reversalResult(Attempt a,SystemReversal reversal,PaymentProvider.Reversal result,UUID cinema){
        if(reversal.status().equals("SUCCESS"))return;
        String status=Set.of("SUCCESS","PENDING","UNKNOWN").contains(result.status())?result.status():"UNKNOWN";
        if(status.equals("SUCCESS")&&(result.reference()==null||result.reference().isBlank()||result.occurredAt()==null))status="UNKNOWN";
        if(status.equals("SUCCESS")){
            jdbc.update("""
                update movie_app.payment_reversals set status='SUCCESS',provider_reference=?,verified_at=clock_timestamp(),provider_occurred_at=?,
                    verification_evidence=cast(? as jsonb),last_error=null where id=?
                """,result.reference(),Timestamp.from(result.occurredAt()),json.writeValueAsString(Map.of("provider",a.provider(),"environment",a.environment(),"operation_key",reversal.key(),"reference",result.reference())),reversal.id());
            jdbc.update("""
                insert into movie_app.financial_events(booking_id,cinema_id,kind,payment_attempt_id,reversal_id,amount_vnd,payment_method,environment,occurred_at,verified_at)
                values(?,?,'REFUND',?,?,?,?,?,?,clock_timestamp()) on conflict(reversal_id) do nothing
                """,a.bookingId(),cinema,a.id(),reversal.id(),a.amount(),a.method(),a.environment(),Timestamp.from(result.occurredAt()));
        }else jdbc.update("update movie_app.payment_reversals set status=?,provider_reference=coalesce(provider_reference,?),last_error='Provider reversal requires reconciliation' where id=?",status,result.reference(),reversal.id());
    }
}
