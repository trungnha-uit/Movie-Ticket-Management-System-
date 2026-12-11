package com.se113.movie_ticket_ms.modules.ticketvalidation.application;

import com.se113.movie_ticket_ms.modules.booking.application.CustomerBookings;
import com.se113.movie_ticket_ms.modules.catalog.application.ScreeningMovies;
import com.se113.movie_ticket_ms.modules.identity.application.StaffCinema;
import com.se113.movie_ticket_ms.modules.scheduling.application.TicketScreenings;
import com.se113.movie_ticket_ms.modules.scheduling.application.TicketScreenings.CheckInShowtime;
import com.se113.movie_ticket_ms.modules.ticketvalidation.infrastructure.CheckInRepository;
import com.se113.movie_ticket_ms.modules.ticketvalidation.infrastructure.CheckInRepository.CheckIn;
import com.se113.movie_ticket_ms.modules.tickets.application.TicketAdmissions;
import com.se113.movie_ticket_ms.modules.tickets.application.TicketAdmissions.Rights;
import com.se113.movie_ticket_ms.modules.venue.application.TicketVenues;
import com.se113.movie_ticket_ms.modules.venue.application.TicketVenues.AdmissionWindow;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
public class StaffCheckIn {
    private final StaffCinema assignments;
    private final TicketScreenings screenings;
    private final TicketVenues venues;
    private final CustomerBookings bookings;
    private final TicketAdmissions tickets;
    private final ScreeningMovies movies;
    private final com.se113.movie_ticket_ms.modules.tickets.application.IssuedTickets issued;
    private final CheckInRepository audit;

    public StaffCheckIn(StaffCinema assignments, TicketScreenings screenings, TicketVenues venues,
            CustomerBookings bookings, TicketAdmissions tickets, ScreeningMovies movies, CheckInRepository audit,
            com.se113.movie_ticket_ms.modules.tickets.application.IssuedTickets issued) {
        this.assignments = assignments;
        this.screenings = screenings;
        this.venues = venues;
        this.bookings = bookings;
        this.tickets = tickets;
        this.movies = movies;
        this.audit = audit;
        this.issued = issued;
    }

    public record Showtime(UUID id, String movie, String hall, Instant startsAt, Instant opensAt, Instant closesAt) {}
    public record Dashboard(String cinema, Instant serverTime, List<Showtime> showtimes) {}
    public record Preview(UUID ticketId, UUID showtimeId, String result, Rights rights,
        Instant opensAt, Instant closesAt, Instant observedAt) {}
    public record OnlineReceipt(UUID requestId, UUID ticketId, String result, int admittedCount,
        Integer remainingAdmissions, Instant processedAt, List<TicketAdmissions.PickupItem> pickupItems) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Dashboard dashboard(UUID staff) {
        var assignment = assignments.assignedCinema(staff, false);
        var now = audit.now();
        if (assignment.isEmpty()) return new Dashboard(null, now, List.of());
        var cinema = venues.forCinema(assignment.get());
        var window = cinema.window();
        var from = now.minus(window.closesAfterMinutes(), ChronoUnit.MINUTES);
        var through = now.plus(Math.max(24 * 60, window.opensBeforeMinutes()), ChronoUnit.MINUTES);
        var available = screenings.forCheckIn(cinema.hallIds(), from, through);
        var titles = movies.read(available.stream().map(CheckInShowtime::movieId).distinct().toList(), false);
        var showtimes = available.stream().map(s -> new Showtime(s.id(), titles.get(s.movieId()).title(),
            venues.place(s.hallId()).hall(), s.startsAt(), opens(s, window), closes(s, window))).toList();
        return new Dashboard(cinema.name(), now, showtimes);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Preview preview(UUID staff, UUID showtime, String token) {
        var selection = scopedShowtime(staff, showtime, false);
        var window = venues.forHall(selection.hallId());
        var opensAt = opens(selection, window);
        var closesAt = closes(selection, window);
        var ticket = tickets.forCode(hash(token)).orElse(null);
        var purchasedShowtime = ticket == null ? null : bookings.confirmedOnlineShowtime(ticket.bookingId()).orElse(null);
        var now = audit.now();

        if (purchasedShowtime == null) return new Preview(null, showtime, "INVALID_QR", null, opensAt, closesAt, now);
        if (!showtime.equals(purchasedShowtime)) return new Preview(null, showtime, "WRONG_SHOWTIME", null, opensAt, closesAt, now);
        var rights = ticket.rights();
        String result = switch (rights.status()) {
            case "USED" -> "FULLY_USED";
            case "REFUNDED", "AWAITING_REFUND" -> rights.status();
            default -> now.isBefore(opensAt) ? "CHECK_IN_TOO_EARLY"
                : now.isAfter(closesAt) ? "CHECK_IN_TOO_LATE" : rights.status();
        };
        return new Preview(ticket.ticketId(), showtime, selection.published() ? result : "INVALID_SHOWTIME", rights, opensAt, closesAt, now);
    }

    @Transactional
    public OnlineReceipt confirm(UUID staff, UUID showtime, String token, UUID request, int count) {
        scopedShowtime(staff, showtime, true);
        var hash = hash(token);
        // G7 accepts online purchases. Booking confirmation is backed by deferred payment evidence constraints.
        var ticket = tickets.forCode(hash).orElse(null);
        if (ticket != null && bookings.confirmedOnlineShowtime(ticket.bookingId()).isEmpty())
            throw new ResponseStatusException(NOT_FOUND, "No paid online Ticket matches this QR.");
        var receipt = confirmAudited(staff, showtime, hash, request, count);
        var pickup = receipt.firstAdmission() && ticket != null ? ticket.pickupItems() : List.<TicketAdmissions.PickupItem>of();
        return new OnlineReceipt(receipt.requestId(), receipt.ticketId(), receipt.result(), receipt.admittedCount(),
            receipt.remainingAdmissions(), receipt.processedAt(), pickup);
    }

    private CheckIn confirmAudited(UUID staff, UUID showtime, String hash, UUID request, int count) {
        try {
            return audit.confirm(request, hash, staff, showtime, count);
        } catch (DataAccessException ex) {
            if (ex.getMostSpecificCause().getMessage().contains("Check-in key payload conflict"))
                throw new ResponseStatusException(CONFLICT, "The request ID was already used with another check-in.", ex);
            throw ex;
        }
    }

    @Transactional
    public CheckIn confirmCounter(UUID staff, UUID booking, UUID request) {
        UUID cinema = assignments.requireCinema(staff, true);
        var purchase = bookings.paidCounter(booking, cinema)
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Paid Counter Booking not found."));
        var hash = issued.hash(booking)
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Paid Counter Ticket not found."));
        return confirmAudited(staff, purchase.showtimeId(), hash, request, purchase.seatCount());
    }

    private CheckInShowtime scopedShowtime(UUID staff, UUID showtime, boolean lock) {
        var cinema = assignments.assignedCinema(staff, lock)
            .orElseThrow(() -> new AccessDeniedException("No Cinema is assigned."));
        var screening = screenings.forCheckIn(showtime);
        if (screening == null) throw new ResponseStatusException(NOT_FOUND, "Showtime not found.");
        if (!cinema.equals(venues.place(screening.hallId()).cinemaId()))
            throw new AccessDeniedException("Showtime outside assigned Cinema.");
        return screening;
    }

    private static Instant opens(CheckInShowtime selection, AdmissionWindow window) {
        return selection.startsAt().minus(window.opensBeforeMinutes(), ChronoUnit.MINUTES);
    }

    private static Instant closes(CheckInShowtime selection, AdmissionWindow window) {
        return selection.startsAt().plus(window.closesAfterMinutes(), ChronoUnit.MINUTES);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
