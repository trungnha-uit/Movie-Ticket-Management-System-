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
    public BookingPayments(BookingPurchases purchases,PaymentOperations payments,PaymentProviders providers,PlatformTransactionManager manager){
        this.purchases=purchases;this.payments=payments;this.providers=providers;this.tx=new TransactionTemplate(manager);
    }
    public PaymentOperations.Attempt read(UUID actor,UUID booking){return tx.execute(s->{purchases.owned(actor,booking);return payments.latest(booking).orElse(null);});}
    public PaymentOperations.Attempt refresh(UUID actor,UUID booking){
        var attempt=read(actor,booking);if(attempt!=null)reconcile(attempt.id());return read(actor,booking);
    }
    public void reconcile(UUID id){
        var attempt=payments.get(id);
        PaymentProvider.Evidence evidence;
        try{evidence=providers.get(attempt.provider(),attempt.environment()).query(attempt.order());}
        catch(RuntimeException ex){tx.executeWithoutResult(s->{purchases.lock(attempt.bookingId());payments.uncertain(id);});return;}
        var result=evidence;
        tx.executeWithoutResult(s->{purchases.lock(attempt.bookingId());payments.record(payments.get(id),result,"STATUS_QUERY");});
    }
    public PaymentOperations.Attempt start(UUID actor,UUID booking,UUID key,String method){
        if(key==null||method==null)throw new SeatHolds.Invalid("Choose a payment method and request ID.");
        var attempt=tx.execute(s->{
            payments.requestLock(key);
            var hold=purchases.owned(actor,booking);
            var replay=payments.byKey(key);
            if(replay.isPresent()){
                if(!replay.get().bookingId().equals(booking)||!replay.get().method().equals(method))throw new SeatHolds.Conflict("Request ID identifies another payment.");
                return replay.get();
            }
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
