package com.se113.movie_ticket_ms.modules.booking.infrastructure;

import com.se113.movie_ticket_ms.modules.booking.application.BookingPayments;
import com.se113.movie_ticket_ms.modules.payment.application.PaymentOperations;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Each result has its own transaction; restart/replay cannot create a second purchase. */
@Component
@org.springframework.context.annotation.Profile("!recovery")
@ConditionalOnProperty(name="payment.reconciliation.enabled",havingValue="true",matchIfMissing=true)
public class PaymentReconciliationWorker {
    private final PaymentOperations operations;
    private final BookingPayments payments;
    private UUID cursor;
    public PaymentReconciliationWorker(PaymentOperations operations,BookingPayments payments){this.operations=operations;this.payments=payments;}
    @Scheduled(fixedDelayString="${payment.reconciliation.interval-ms:10000}",initialDelayString="${payment.reconciliation.initial-delay-ms:15000}")
    public void sweep(){
        var ids=operations.unresolved(cursor);if(ids.isEmpty()){cursor=null;ids=operations.unresolved(null);}
        for(UUID id:ids){try{payments.reconcile(id);}catch(RuntimeException ex){/* Durable work remains eligible next sweep. Do not log sensitive provider data. */}cursor=id;}
    }
}
