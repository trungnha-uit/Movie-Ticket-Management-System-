package com.se113.movie_ticket_ms.modules.booking.infrastructure;

import com.se113.movie_ticket_ms.modules.booking.application.CustomerRefundProcessor;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@org.springframework.context.annotation.Profile("!recovery")
@ConditionalOnProperty(name="payment.reconciliation.enabled",havingValue="true",matchIfMissing=true)
public class CustomerRefundWorker {
    private final CustomerRefundRepository repository;
    private final CustomerRefundProcessor processor;
    private UUID cursor;

    public CustomerRefundWorker(CustomerRefundRepository repository, CustomerRefundProcessor processor) {
        this.repository=repository; this.processor=processor;
    }

    @Scheduled(fixedDelayString="${payment.refunds.interval-ms:15000}",initialDelayString="${payment.refunds.initial-delay-ms:20000}")
    public void sweep() {
        var ids=repository.pending(cursor);
        if (ids.isEmpty()) {
            cursor=null;
            return;
        }
        for (var id : ids) {
            try { processor.reconcile(id); }
            catch (RuntimeException retry) { /* Persisted work remains available for reconciliation. */ }
            cursor=id;
        }
    }
}
