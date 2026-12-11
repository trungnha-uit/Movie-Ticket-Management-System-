package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.payment.application.*;
import com.se113.movie_ticket_ms.modules.payment.infrastructure.PaymentProviders;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Workflow composition. Provider calls never hold local locks/connections. */
@Service
public class BookingPayments {
    private final BookingPurchases purchases;
    private final PaymentOperations payments;
    private final PaymentProviders providers;
    private final TransactionTemplate tx;
    private final com.se113.movie_ticket_ms.modules.identity.application.StaffCinema assignments;
    private final com.se113.movie_ticket_ms.modules.tickets.application.TicketIssuance tickets;
    private final com.se113.movie_ticket_ms.modules.identity.application.AdminAccounts accounts;
    private final com.se113.movie_ticket_ms.modules.catalog.application.AdminCatalog catalog;
    private final com.se113.movie_ticket_ms.modules.venue.application.TicketVenues venues;
    private final com.se113.movie_ticket_ms.modules.venue.application.ScreeningVenues seatLabels;
    public BookingPayments(BookingPurchases purchases,PaymentOperations payments,PaymentProviders providers,PlatformTransactionManager manager,
            com.se113.movie_ticket_ms.modules.tickets.application.TicketIssuance tickets,
            com.se113.movie_ticket_ms.modules.identity.application.AdminAccounts accounts,
            com.se113.movie_ticket_ms.modules.catalog.application.AdminCatalog catalog,
            com.se113.movie_ticket_ms.modules.venue.application.TicketVenues venues,
            com.se113.movie_ticket_ms.modules.venue.application.ScreeningVenues seatLabels,
            com.se113.movie_ticket_ms.modules.identity.application.StaffCinema assignments){
        this.purchases=purchases;this.payments=payments;this.providers=providers;this.tx=new TransactionTemplate(manager);
        this.tickets=tickets;this.accounts=accounts;this.catalog=catalog;this.venues=venues;this.seatLabels=seatLabels;this.assignments=assignments;
    }
    public PaymentOperations.Attempt read(UUID actor,UUID booking){return tx.execute(s->{purchases.owned(actor,booking);return payments.latest(booking).orElse(null);});}
    public PaymentOperations.Attempt refresh(UUID actor,UUID booking){
        var attempt=read(actor,booking);if(attempt!=null)reconcile(attempt.id());return read(actor,booking);
    }
    public void reconcile(UUID id){
        var attempt=payments.get(id);
        if(attempt.status().equals("SUCCESS")){resolveReversal(id);return;}
        if(attempt.dispatchStartedAt()==null){dispatch(attempt);attempt=payments.get(id);}
        final var queried=attempt;
        PaymentProvider.Evidence evidence;
        try{
            var provider=providers.get(attempt.provider(),attempt.environment());
            evidence=provider.query(attempt.order());
            boolean expired=Boolean.TRUE.equals(tx.execute(s->{var h=purchases.lock(queried.bookingId());return !h.deadline().isAfter(purchases.now());}));
            if(expired&&evidence.status().equals("PENDING")&&provider.capabilities().cancel()&&payments.matches(attempt,evidence)){
                // Query first; cancellation reuses the original persisted order, never requests a refund before capture.
                evidence=provider.cancel(attempt.order());
            }
        }
        catch(RuntimeException ex){tx.executeWithoutResult(s->{purchases.lock(queried.bookingId());payments.uncertain(id);});return;}
        var result=evidence;
        tx.executeWithoutResult(s->{
            var hold=purchases.lock(queried.bookingId());var current=payments.get(id);
            var verified=payments.record(current,result,"STATUS_QUERY");
            if(!verified.accepted())return;
            if(!result.status().equals("SUCCESS")){
                if(current.status().equals("SUCCESS")||Set.of("FAILED","CANCELLED").contains(current.status()))return;
                boolean expired=!hold.deadline().isAfter(purchases.now());
                boolean timeout=expired&&result.status().equals("PENDING");
                payments.outcome(current,result.status(),timeout);
                if(hold.status().equals("HELD")&&!payments.otherUnresolved(hold.id(),current.id())&&
                        (result.status().equals("CANCELLED")||(expired&&Set.of("PENDING","FAILED").contains(result.status()))))
                    purchases.end(hold,result.status().equals("CANCELLED")?"CANCELLED":"EXPIRED");
                return;
            }
            if(current.status().equals("SUCCESS"))return;
            payments.captured(current,verified,cinema(hold));
            if(purchases.confirm(hold))issue(hold);
            else{
                purchases.resolution(hold,"REVERSAL_PENDING");payments.requireReversal(payments.get(id));
            }
        });
        resolveReversal(id);
    }
    private void resolveReversal(UUID id){
        var a=payments.get(id);var pending=payments.reversal(id);
        if(pending.isEmpty()||pending.get().status().equals("SUCCESS"))return;
        var reversal=pending.get();PaymentProvider.Reversal result;
        boolean claimed=Boolean.TRUE.equals(tx.execute(s->{purchases.lock(a.bookingId());return payments.claimReversal(reversal.id());}));
        try{
            var provider=providers.get(a.provider(),a.environment());
            if(!provider.capabilities().refund())result=new PaymentProvider.Reversal("UNKNOWN",null,null);
            else if(claimed)result=provider.refund(a.order(),reversal.key());
            else if(provider.capabilities().queryRefund()&&(reversal.reference()!=null||a.provider().equals("FAKE")))
                result=provider.queryRefund(a.order(),reversal.reference()==null?reversal.key().toString():reversal.reference());
            else result=new PaymentProvider.Reversal("UNKNOWN",reversal.reference(),null);
        }catch(RuntimeException ex){result=new PaymentProvider.Reversal("UNKNOWN",reversal.reference(),null);}
        var outcome=result;
        tx.executeWithoutResult(s->{
            var hold=purchases.lock(a.bookingId());var current=payments.reversal(id).orElseThrow();
            payments.reversalResult(a,current,outcome,cinema(hold));
            if(payments.reversal(id).orElseThrow().status().equals("SUCCESS")&&hold.status().equals("REVERSAL_PENDING"))purchases.resolution(hold,"REVERSED");
        });
    }
    private UUID cinema(com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold hold){
        var counterCinema = purchases.reference(hold.id()).counterCinemaId();
        if (counterCinema != null) return counterCinema;
        var screening=tools.jackson.databind.json.JsonMapper.builder().build().readTree(purchases.screening(hold.id()));
        return venues.place(UUID.fromString(screening.path("hall_id").asText())).cinemaId();
    }
    UUID issue(com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold hold){
        var json=tools.jackson.databind.json.JsonMapper.builder().build();
        var screening=json.readTree(purchases.screening(hold.id()));
        UUID movie=UUID.fromString(screening.path("movie_id").asText()),hall=UUID.fromString(screening.path("hall_id").asText());
        var film=catalog.movies(Set.of(movie)).get(movie);var place=venues.place(hall);var labels=seatLabels.seatLabels(hall);
        var snapshot=new LinkedHashMap<String,Object>();snapshot.put("movie",film.title());snapshot.put("movie_id",movie);
        snapshot.put("cinema",place.cinema());snapshot.put("cinema_id",place.cinemaId());snapshot.put("hall",place.hall());
        snapshot.put("showtime",screening);snapshot.put("seats",hold.seatIds().stream().map(id->labels.get(id).code()).toList());
        snapshot.put("booking_id",hold.id());snapshot.put("price",new BigDecimal(hold.total()));snapshot.put("currency",hold.currency());
        if (!hold.concessions().isEmpty()) snapshot.put("concessions", hold.concessions());
        var reference = purchases.reference(hold.id());
        if (reference.customerId() == null) {
            snapshot.put("channel","COUNTER");
            if (reference.buyerContact() != null) snapshot.put("buyer_contact",reference.buyerContact());
            return tickets.issue(hold.id(),reference.buyerName(),json.writeValueAsString(snapshot));
        }
        var customer=reference.customerId();String name=accounts.names(Set.of(customer)).get(customer);
        return tickets.issue(hold.id(),name,json.writeValueAsString(snapshot));
    }
    public PaymentOperations.Attempt start(UUID actor,UUID booking,UUID key,String method){
        return start(actor, booking, key, method, 0);
    }

    public PaymentOperations.Attempt start(UUID actor, UUID booking, UUID key, String method, int concessionsRevision) {
        return start(booking, key, method, concessionsRevision, () -> purchases.owned(actor,booking));
    }

    public boolean counterTransferAvailable() {
        return counterTransferMethod() != null;
    }

    private String counterTransferMethod() {
        var methods = providers.methods();
        if (methods.contains("BANK_TRANSFER")) return "BANK_TRANSFER";
        return methods.contains("FAKE") ? "FAKE" : null;
    }

    private com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold authorizeTransfer(UUID staff, UUID booking) {
        var cinema = assignments.requireCinema(staff, true);
        if (!"BANK_TRANSFER".equals(purchases.counterDetails(cinema, booking).buyer().method()))
            throw new SeatHolds.Conflict("This Booking uses cash.");
        return purchases.lock(booking);
    }

    public PaymentOperations.Attempt counterStart(UUID staff, UUID booking, UUID key) {
        return start(booking, key, counterTransferMethod(), 0, () -> authorizeTransfer(staff, booking));
    }

    public PaymentOperations.Attempt counterLatest(UUID staff, UUID booking) {
        return tx.execute(s -> {
            authorizeTransfer(staff, booking);
            return payments.latest(booking).orElse(null);
        });
    }

    public PaymentOperations.Attempt counterRefresh(UUID staff, UUID booking) {
        var attempt = counterLatest(staff, booking);
        if (attempt != null) reconcile(attempt.id());
        return counterLatest(staff, booking);
    }

    private PaymentOperations.Attempt start(UUID booking, UUID key, String method, int concessionsRevision,
            java.util.function.Supplier<com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold> authorized) {
        if(key==null||method==null)throw new SeatHolds.Invalid("Choose a payment method and request ID.");
        var attempt=tx.execute(s->{
            payments.requestLock(key);
            var hold=authorized.get();
            var replay=payments.byKey(key);
            if(replay.isPresent()){
                if(!replay.get().bookingId().equals(booking)||!replay.get().method().equals(method))throw new SeatHolds.Conflict("Request ID identifies another payment.");
                return replay.get();
            }
            if (hold.concessionsRevision() != concessionsRevision) throw new SeatHolds.Conflict("The Booking total changed. Refresh before paying.");
            var active=payments.active(booking);if(active.isPresent())return active.get();
            if(!hold.status().equals("HELD")||!hold.deadline().isAfter(purchases.now()))throw new SeatHolds.Conflict("Original hold is no longer payable.");
            var quote=providers.quote(method,new BigDecimal(hold.total()),purchases.now());
            return payments.create(booking,key,new BigDecimal(hold.total()),hold.currency(),quote);
        });
        dispatch(attempt);
        return payments.get(attempt.id());
    }
    private void dispatch(PaymentOperations.Attempt attempt){
        boolean claimed=Boolean.TRUE.equals(tx.execute(s->{purchases.lock(attempt.bookingId());return payments.claim(attempt.id());}));
        if(!claimed)return;
        try{
            var checkout=providers.get(attempt.provider(),attempt.environment()).create(attempt.order());
            tx.executeWithoutResult(s->{purchases.lock(attempt.bookingId());payments.checkout(attempt.id(),checkout);});
        }catch(RuntimeException ex){tx.executeWithoutResult(s->{purchases.lock(attempt.bookingId());payments.uncertain(attempt.id());});}
    }
}
