package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.CustomerRefundRepository;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.CustomerRefundRepository.Request;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository;
import com.se113.movie_ticket_ms.modules.payment.application.CustomerRefundPayments;
import com.se113.movie_ticket_ms.modules.scheduling.application.TicketScreenings;
import com.se113.movie_ticket_ms.modules.tickets.application.TicketAdmissions;
import com.se113.movie_ticket_ms.modules.venue.application.ScreeningVenues;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerRefunds {
    private final CustomerRefundRepository requests;
    private final SeatHoldRepository bookings;
    private final BookingPurchases purchases;
    private final TicketAdmissions tickets;
    private final TicketScreenings screenings;
    private final ScreeningVenues venues;
    private final CustomerRefundPayments payments;

    public CustomerRefunds(CustomerRefundRepository requests, SeatHoldRepository bookings, BookingPurchases purchases,
            TicketAdmissions tickets, TicketScreenings screenings, ScreeningVenues venues, CustomerRefundPayments payments) {
        this.requests=requests; this.bookings=bookings; this.purchases=purchases; this.tickets=tickets;
        this.screenings=screenings; this.venues=venues; this.payments=payments;
    }

    public record Seat(UUID id, String label, BigDecimal amount) {}
    public record Options(Instant cutoff, Instant serverTime, boolean eligible, List<Seat> seats,
        BigDecimal concessionRefund, int unrefundedSeats) {}
    public record Page(List<Request> items, boolean hasMore) {}

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Options options(UUID customer, UUID booking) {
        var hold=bookings.owned(customer,booking);
        var show=screenings.get(hold.showtimeId());
        var cutoff=show.startsAt().minus(hold.refundMinutes(),ChronoUnit.MINUTES);
        var now=bookings.now();
        var rights = tickets.forBooking(booking).orElse(null);
        boolean eligible="CONFIRMED".equals(hold.status()) && now.isBefore(cutoff)
            && rights != null && rights.admittedCount() == 0
            && payments.captured(booking).isPresent();
        if (!eligible) return new Options(cutoff,now,false,List.of(), BigDecimal.ZERO, 0);
        var labels=venues.seatLabels(show.hallId());
        var seats=requests.candidates(booking).stream().map(seat->
            new Seat(seat.id(),labels.get(seat.id()).code(),seat.unitPrice())).toList();
        var concessions = hold.concessions().stream().map(item -> item.price().multiply(BigDecimal.valueOf(item.quantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Options(cutoff,now,!seats.isEmpty(),seats, concessions, rights.purchasedCount() - rights.refundedCount());
    }

    @Transactional
    public Request request(UUID customer, UUID booking, UUID key, List<UUID> seats, String reason) {
        bookings.owned(customer,booking);
        if (key==null || reason==null || reason.isBlank() || seats==null || seats.isEmpty()
            || seats.stream().anyMatch(Objects::isNull) || new HashSet<>(seats).size()!=seats.size())
            throw new SeatHolds.Invalid("Select distinct purchased seats and enter a reason.");
        UUID id=requests.create(customer,booking,key,seats,reason.strip());
        var receipt=requests.read(id).orElseThrow();
        if ("PENDING_REVIEW".equals(receipt.status())) {
            var capture=payments.captured(booking).orElseThrow(()->new SeatHolds.Conflict("A verified refundable capture is required."));
            var quote=payments.quote(id,capture.id());
            if (quote==null || quote.signum()<=0)
                throw new SeatHolds.Conflict("The selected amount is below the provider's smallest refundable unit.");
        }
        return receipt;
    }

    @Transactional(readOnly=true)
    public Page mine(UUID customer,int page) { return list(customer,null,page); }

    @Transactional(readOnly=true)
    public Page admin(String status,int page) { return list(null,status,page); }

    private Page list(UUID customer,String status,int page) {
        if (page<0 || (status!=null && !Set.of("PENDING_REVIEW","APPROVED","PROCESSING","UNCERTAIN","COMPLETED","REJECTED","CLOSED_FAILED").contains(status)))
            throw new SeatHolds.Invalid("Choose a valid status and page.");
        var rows=requests.list(customer,status,page);
        return new Page(rows.stream().limit(25).toList(),rows.size()>25);
    }

    @Transactional
    public Request decide(UUID admin, UUID id, UUID key, String decision, String reason, Long version) {
        if (key==null || version==null || reason==null || reason.isBlank()
            || !("APPROVE".equals(decision) || "REJECT".equals(decision)))
            throw new SeatHolds.Invalid("Choose a decision and enter the reason.");
        requests.lockDecisionKey(key);
        var current=requests.read(id).orElseThrow(SeatHolds.Missing::new);
        purchases.lock(current.bookingId());
        var replay=requests.byDecisionKey(key);
        if (replay.isPresent()) {
            var item=replay.get();
            boolean wasRejected="REJECTED".equals(item.status());
            if (!item.id().equals(id) || version!=requests.submittedVersion(id) || !admin.equals(item.decidedBy()) || !reason.strip().equals(item.decisionReason())
                || wasRejected!="REJECT".equals(decision)) throw new SeatHolds.Conflict("This key already identifies another decision.");
            return item;
        }
        current=requests.read(id).orElseThrow();
        if (version!=current.version() || !"PENDING_REVIEW".equals(current.status()))
            throw new SeatHolds.Conflict("The refund request changed. Reload it before reviewing.");
        if ("APPROVE".equals(decision)) {
            var capture=payments.captured(current.bookingId()).orElseThrow(()->new SeatHolds.Conflict("A verified refundable capture is required."));
            var quote=payments.quote(id,capture.id());
            if (quote==null || quote.signum()<=0)
                throw new SeatHolds.Conflict("The selected amount is below the provider's smallest refundable unit.");
        }
        requests.decide(id,admin,key,"APPROVE".equals(decision)?"APPROVED":"REJECTED",reason.strip());
        return requests.read(id).orElseThrow();
    }
}
