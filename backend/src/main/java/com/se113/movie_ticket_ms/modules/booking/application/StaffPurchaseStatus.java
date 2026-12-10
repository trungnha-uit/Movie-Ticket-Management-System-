package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository;
import com.se113.movie_ticket_ms.modules.identity.application.StaffCinema;
import com.se113.movie_ticket_ms.modules.payment.application.PaymentOperations;
import com.se113.movie_ticket_ms.modules.scheduling.application.PurchaseScreenings;
import com.se113.movie_ticket_ms.modules.tickets.application.IssuedTickets;
import com.se113.movie_ticket_ms.modules.venue.application.TicketVenues;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class StaffPurchaseStatus {
    private final SeatHoldRepository bookings;
    private final StaffCinema assignments;
    private final PurchaseScreenings screenings;
    private final TicketVenues venues;
    private final PaymentOperations payments;
    private final IssuedTickets tickets;
    private final JsonMapper json = JsonMapper.builder().build();

    public StaffPurchaseStatus(SeatHoldRepository bookings, StaffCinema assignments, PurchaseScreenings screenings,
            TicketVenues venues, PaymentOperations payments, IssuedTickets tickets) {
        this.bookings = bookings;
        this.assignments = assignments;
        this.screenings = screenings;
        this.venues = venues;
        this.payments = payments;
        this.tickets = tickets;
    }

    public record Status(UUID bookingId, String bookingStatus, boolean collectionRecorded, boolean ticketIssued) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Status read(UUID staff, UUID booking) {
        UUID cinema = assignments.requireCinema(staff, false);
        var hold = bookings.find("id=:id", Map.of("id", booking)).stream().findFirst().orElseThrow(SeatHolds.Missing::new);
        var screening = json.readTree(screenings.definition(hold.showtimeId(), bookings.screeningVersion(booking)));
        var hall = UUID.fromString(screening.path("hall_id").asText());
        if (!cinema.equals(venues.place(hall).cinemaId())) throw new SeatHolds.Missing();
        return new Status(hold.id(), hold.status(), payments.hasVerifiedCollection(booking), tickets.exists(booking));
    }
}
