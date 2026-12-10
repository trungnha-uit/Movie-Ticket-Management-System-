package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.CounterBuyer;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold;
import com.se113.movie_ticket_ms.modules.identity.application.StaffCinema;
import com.se113.movie_ticket_ms.modules.payment.application.CashReceipts;
import com.se113.movie_ticket_ms.modules.scheduling.application.PurchaseScreenings;
import com.se113.movie_ticket_ms.modules.tickets.application.IssuedTickets;
import com.se113.movie_ticket_ms.modules.venue.application.ScreeningVenues;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CounterSales {
    private final SeatHoldRepository repository;
    private final SeatHolds holds;
    private final BookingPurchases purchases;
    private final BookingPayments payments;
    private final HoldExpiration expiration;
    private final StaffCinema assignments;
    private final PurchaseScreenings screenings;
    private final ScreeningVenues venues;
    private final BookingSettings settings;
    private final CashReceipts cash;
    private final IssuedTickets tickets;
    private final TransactionAccess access;

    public CounterSales(SeatHoldRepository repository, SeatHolds holds, BookingPurchases purchases,
            BookingPayments payments, HoldExpiration expiration, StaffCinema assignments, PurchaseScreenings screenings,
            ScreeningVenues venues, BookingSettings settings, CashReceipts cash, IssuedTickets tickets, TransactionAccess access) {
        this.repository = repository;
        this.holds = holds;
        this.purchases = purchases;
        this.payments = payments;
        this.expiration = expiration;
        this.assignments = assignments;
        this.screenings = screenings;
        this.venues = venues;
        this.settings = settings;
        this.cash = cash;
        this.tickets = tickets;
        this.access = access;
    }

    public record SeatMap(UUID showtimeId, List<SeatHolds.Seat> seats, int maxSeats,
        String price, String currency, boolean bankTransferAvailable) {}
    public record Sale(Hold hold, CounterBuyer buyer, Instant serverTime) {}
    public record Page(List<Sale> items, boolean hasMore) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SeatMap seats(UUID staff, UUID showtime) {
        UUID cinema = assignments.requireCinema(staff, false);
        var screening = screenings.read(showtime);
        holds.requireCounterWindow(cinema, screening.hallId(), screening.status(), screening.startsAt());
        var labels = venues.seatLabels(screening.hallId());
        var seats = repository.seats(showtime).stream().map(allocation -> {
            var label = labels.get(allocation.seatId());
            return new SeatHolds.Seat(allocation.seatId(), label.code(), label.row(), label.column(), allocation.state());
        }).toList();
        return new SeatMap(showtime, seats, settings.current().maxSeats(), screening.price().toPlainString(),
            screening.currency(), payments.counterTransferAvailable());
    }

    @Transactional
    public Sale create(UUID staff, UUID key, SeatHolds.Selection selection, CounterBuyer buyer) {
        var hold = holds.confirmCounter(staff, key, selection, buyer, payments.counterTransferAvailable());
        return summary(assignments.requireCinema(staff, false), hold);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(UUID staff, int page) {
        if (page < 0) throw new SeatHolds.Invalid("Choose a valid page.");
        UUID cinema = assignments.requireCinema(staff, false);
        var bookings = repository.counterPage(cinema, page);
        return new Page(bookings.stream().limit(25).map(hold -> summary(cinema, hold)).toList(), bookings.size() > 25);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Sale read(UUID staff, UUID booking) {
        UUID cinema = assignments.requireCinema(staff, false);
        purchases.counterDetails(cinema, booking);
        return summary(cinema, repository.find("id=:id", Map.of("id", booking)).getFirst());
    }

    private Sale summary(UUID cinema, Hold hold) {
        return new Sale(hold, purchases.counterDetails(cinema, hold.id()).buyer(), repository.now());
    }

    @Transactional
    public SeatHolds.Result end(UUID staff, UUID booking) {
        UUID cinema = assignments.requireCinema(staff, true);
        purchases.counterDetails(cinema, booking);
        return expiration.endLocked(purchases.lock(booking));
    }

    @Transactional
    public CashReceipts.Receipt collect(UUID staff, UUID booking, UUID key) {
        UUID cinema = assignments.requireCinema(staff, true);
        if (!"CASH".equals(purchases.counterDetails(cinema, booking).buyer().method()))
            throw new SeatHolds.Conflict("This Booking requires verified bank transfer.");
        var previous = cash.byKey(key);
        if (previous.isPresent()) {
            var receipt = previous.get();
            if (!staff.equals(receipt.staffId()) || !booking.equals(receipt.bookingId()))
                throw new SeatHolds.Conflict("This request ID identifies another cash receipt.");
            return receipt;
        }
        var hold = purchases.lock(booking);
        if (!"HELD".equals(hold.status()) || !hold.deadline().isAfter(purchases.now()))
            throw new SeatHolds.Conflict("This hold is no longer payable. Check the Booking before collecting cash.");
        var receipt = cash.collect(booking, staff, key, new BigDecimal(hold.total()), hold.currency(), cinema);
        if (!purchases.confirmCash(hold, receipt.collectedAt()))
            throw new SeatHolds.Conflict("The captured purchase can no longer be fulfilled.");
        payments.issue(hold);
        return receipt;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssuedTickets.Printable printable(UUID staff, UUID booking) {
        UUID cinema = assignments.requireCinema(staff, false);
        return printableAtCinema(cinema, booking);
    }

    @Transactional
    public IssuedTickets.Printable exportTicket(UUID staff, UUID booking) {
        var ticket = printableAtCinema(assignments.requireCinema(staff, true), booking);
        access.record(staff, booking, TransactionAccess.Purpose.DETAIL_EXPORT);
        return ticket;
    }

    private IssuedTickets.Printable printableAtCinema(UUID cinema, UUID booking) {
        purchases.counterDetails(cinema, booking);
        var hold = repository.find("id=:id", Map.of("id",booking)).getFirst();
        if (!"CONFIRMED".equals(hold.status())) throw new SeatHolds.Missing();
        return tickets.printable(booking).orElseThrow(SeatHolds.Missing::new);
    }
}
