package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.CustomerRefundRepository;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.CustomerRefundRepository.Request;
import com.se113.movie_ticket_ms.modules.payment.application.CustomerRefundPayments;
import com.se113.movie_ticket_ms.modules.payment.application.PaymentOperations;
import com.se113.movie_ticket_ms.modules.scheduling.application.TicketScreenings;
import com.se113.movie_ticket_ms.modules.venue.application.TicketVenues;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerRefundProcessor {
    private static final Set<String> APPROVED_STATES = Set.of("APPROVED", "PROCESSING", "UNCERTAIN");
    private final CustomerRefundRepository requests;
    private final CustomerRefundPayments payments;
    private final BookingPurchases bookings;
    private final TicketScreenings screenings;
    private final TicketVenues venues;

    public CustomerRefundProcessor(CustomerRefundRepository requests, CustomerRefundPayments payments,
            BookingPurchases bookings, TicketScreenings screenings, TicketVenues venues) {
        this.requests=requests; this.payments=payments; this.bookings=bookings;
        this.screenings=screenings; this.venues=venues;
    }

    public record ManualQuote(BigDecimal amount, String currency) {}

    @Transactional(readOnly = true)
    public ManualQuote quote(UUID id) {
        var request = read(id);
        var capture = refundableCapture(request);
        return new ManualQuote(payments.quote(id, capture.id()), capture.providerCurrency());
    }

    @Transactional
    public Request confirm(UUID actor, UUID id, UUID key, Long expectedVersion, String reference, Instant occurredAt) {
        if (key == null || expectedVersion == null || reference == null || reference.isBlank()
                || reference.strip().length() > 200 || occurredAt == null) {
            throw new SeatHolds.Invalid("Enter the transfer reference and time.");
        }
        var booking = bookings.lock(read(id).bookingId());
        var request = read(id);
        String transferReference = reference.strip();
        if ("COMPLETED".equals(request.status()) && payments.matchesManual(id, actor, key, transferReference, occurredAt)) return request;
        if (expectedVersion != request.version()) throw new SeatHolds.Conflict("The request changed. Reload before confirming.");
        var capture = refundableCapture(request);
        if (occurredAt.isBefore(request.requestedAt()) || occurredAt.isAfter(bookings.now())) {
            throw new SeatHolds.Invalid("Choose a transfer time between the request and now.");
        }
        var cinema = venues.place(screenings.get(booking.showtimeId()).hallId()).cinemaId();
        var reversal = payments.recordManual(id, capture, actor, key, transferReference, occurredAt);
        requests.status(id, "COMPLETED");
        payments.recognize(capture, cinema, request.amount(), reversal);
        return read(id);
    }

    private Request read(UUID id) {
        return requests.read(id).orElseThrow(SeatHolds.Missing::new);
    }

    private PaymentOperations.Attempt refundableCapture(Request request) {
        if (!APPROVED_STATES.contains(request.status())) throw new SeatHolds.Conflict("Approve this request before confirming the transfer.");
        if (payments.operation(request.id()).isPresent()) {
            throw new SeatHolds.Conflict("A legacy provider operation exists. Reconcile its original transfer before recording any manual refund.");
        }
        return payments.captured(request.bookingId()).orElseThrow(() -> new SeatHolds.Conflict("A verified payment is required."));
    }
}
