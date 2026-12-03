package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.CustomerRefundRepository;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.CustomerRefundRepository.Request;
import com.se113.movie_ticket_ms.modules.payment.application.CustomerRefundPayments;
import com.se113.movie_ticket_ms.modules.payment.application.PaymentOperations;
import com.se113.movie_ticket_ms.modules.payment.application.PaymentProvider;
import com.se113.movie_ticket_ms.modules.scheduling.application.TicketScreenings;
import com.se113.movie_ticket_ms.modules.venue.application.TicketVenues;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CustomerRefundProcessor {
    private final CustomerRefundRepository requests;
    private final CustomerRefundPayments payments;
    private final BookingPurchases bookings;
    private final TicketScreenings screenings;
    private final TicketVenues venues;
    private final TransactionTemplate transaction;

    public CustomerRefundProcessor(CustomerRefundRepository requests, CustomerRefundPayments payments,
            BookingPurchases bookings, TicketScreenings screenings, TicketVenues venues,
            PlatformTransactionManager manager) {
        this.requests=requests; this.payments=payments; this.bookings=bookings;
        this.screenings=screenings; this.venues=venues; this.transaction=new TransactionTemplate(manager);
    }

    private record Work(PaymentOperations.Attempt capture, CustomerRefundPayments.Operation operation, boolean send) {}

    public Request reconcile(UUID id) {
        var work=transaction.execute(tx -> prepare(id));
        if (work!=null) {
            PaymentProvider.Reversal observation;
            try { observation=payments.observe(work.capture(),work.operation(),work.send()); }
            catch (RuntimeException unavailable) {
                observation=new PaymentProvider.Reversal("UNKNOWN",null,null);
            }
            var result=observation;
            transaction.executeWithoutResult(tx -> complete(id,work.capture(),result));
        }
        return requests.read(id).orElseThrow(SeatHolds.Missing::new);
    }

    private Request locked(UUID id) {
        var request=requests.read(id).orElseThrow(SeatHolds.Missing::new);
        bookings.lock(request.bookingId());
        return requests.read(id).orElseThrow();
    }

    private Work prepare(UUID id) {
        var request=locked(id);
        if (!processable(request)) return null;
        var capture=payments.captured(request.bookingId()).orElse(null);
        if (capture==null || !payments.supported(capture)) {
            requests.status(id,"UNCERTAIN");
            return null;
        }
        var operation=payments.prepare(id,capture);
        if (!capture.id().equals(operation.attemptId())) {
            requests.status(id,"UNCERTAIN");
            return null;
        }
        boolean send=payments.claim(operation);
        if (send) requests.status(id,"PROCESSING");
        return new Work(capture,operation,send);
    }

    private void complete(UUID id, PaymentOperations.Attempt capture, PaymentProvider.Reversal result) {
        var request=locked(id);
        if (!processable(request)) return;
        var operation=payments.operation(id).orElseThrow();
        String state=payments.record(capture,operation,result);
        switch (state) {
            case "SUCCESS" -> {
                var booking=bookings.lock(request.bookingId());
                var cinema=venues.place(screenings.get(booking.showtimeId()).hallId()).cinemaId();
                requests.status(id,"COMPLETED");
                payments.recognize(capture,cinema,request.amount(),operation);
            }
            case "FAILED" -> requests.safelyClose(id,payments.closureEvidence(operation));
            case "PENDING" -> requests.status(id,"PROCESSING");
            default -> requests.status(id,"UNCERTAIN");
        }
    }

    private boolean processable(Request request) {
        return Set.of("APPROVED","PROCESSING","UNCERTAIN").contains(request.status());
    }
}
