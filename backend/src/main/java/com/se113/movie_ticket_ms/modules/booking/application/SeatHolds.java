package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.CounterBuyer;
import com.se113.movie_ticket_ms.modules.catalog.application.AdminCatalog;
import com.se113.movie_ticket_ms.modules.identity.application.StaffCinema;
import com.se113.movie_ticket_ms.modules.venue.application.TicketVenues;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import org.springframework.security.access.AccessDeniedException;
import com.se113.movie_ticket_ms.modules.scheduling.application.PublicShowtimes;
import com.se113.movie_ticket_ms.modules.scheduling.application.PurchaseScreenings;
import com.se113.movie_ticket_ms.modules.venue.application.ScreeningVenues;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.json.JsonMapper;

@Service
public class SeatHolds {
    public static class Invalid extends RuntimeException {public Invalid(String message){super(message);}}
    public static class Conflict extends RuntimeException {public Conflict(String message){super(message);}}
    public static class Missing extends RuntimeException {}
    public record Selection(UUID showtimeId,List<UUID> seatIds) {}
    public record Result(Hold hold,Instant serverTime) {}
    public record CheckoutSummary(UUID movieId, String movieTitle, String cinema, String hall, Instant startsAt,
                                  List<String> seatLabels, List<CheckoutConcessions.Item> concessionMenu) {}
    public record CheckoutResult(Hold hold, Instant serverTime, CheckoutSummary summary) {}
    public record Seat(UUID id,String code,String row,int column,String state) {}
    public record MapResult(UUID customerId,PublicShowtimes.Screening screening,List<Seat> seats,List<Hold> holds,int maxSeats,Instant serverTime) {}
    private final SeatHoldRepository repository;
    private final PublicShowtimes showtimes;
    private final ScreeningVenues venues;
    private final BookingSettings settings;
    private final PurchaseScreenings purchases;
    private final StaffCinema assignments;
    private final TicketVenues ticketVenues;
    private final AdminCatalog catalog;
    private final TransactionAccess access;
    private final com.se113.movie_ticket_ms.modules.payment.application.PaymentOperations payment;
    private final JsonMapper json = JsonMapper.builder().build();
    public Instant serverTime(){return repository.now();}
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public CheckoutResult read(UUID actor, UUID id) {
        return checkout(actor, id);
    }

    @Transactional
    public CheckoutResult readIntentionally(UUID actor, UUID id) {
        var checkout = checkout(actor, id);
        access.record(actor, id, TransactionAccess.Purpose.DETAIL);
        return checkout;
    }

    private CheckoutResult checkout(UUID actor, UUID id) {
        var hold = repository.owned(actor, id);
        var screening = json.readTree(purchases.definition(hold.showtimeId(), repository.screeningVersion(id)));
        var movieId = UUID.fromString(screening.path("movie_id").asText());
        var hallId = UUID.fromString(screening.path("hall_id").asText());
        var movie = catalog.movies(Set.of(movieId)).get(movieId);
        var place = ticketVenues.place(hallId);
        var labels = venues.seatLabels(hallId);
        var seats = hold.seatIds().stream().map(labels::get)
            .sorted(Comparator.comparing(ScreeningVenues.SeatLabel::row).thenComparingInt(ScreeningVenues.SeatLabel::column))
            .map(ScreeningVenues.SeatLabel::code).toList();
        var startsAt = OffsetDateTime.parse(screening.path("starts_at").asText()).toInstant();
        return new CheckoutResult(hold, repository.now(),
            new CheckoutSummary(movieId, movie.title(), place.cinema(), place.hall(), startsAt, seats, CheckoutConcessions.MENU));
    }
    public SeatHolds(SeatHoldRepository repository,PublicShowtimes showtimes,ScreeningVenues venues,BookingSettings settings,PurchaseScreenings purchases,StaffCinema assignments,TicketVenues ticketVenues,AdminCatalog catalog,TransactionAccess access,com.se113.movie_ticket_ms.modules.payment.application.PaymentOperations payment){
        this.repository=repository;this.showtimes=showtimes;this.venues=venues;this.settings=settings;this.purchases=purchases;this.assignments=assignments;this.ticketVenues=ticketVenues;
        this.catalog = catalog;
        this.access = access;
        this.payment = payment;
    }
    @Transactional
    public Hold confirm(UUID actor,UUID key,Selection input){
        return acquire(actor, key, input, null, true);
    }

    @Transactional
    public CheckoutResult updateConcessions(UUID actor, UUID id, CheckoutConcessions.Update update) {
        var lines = CheckoutConcessions.quote(update);
        var hold = repository.owned(actor, id);
        purchases.gate(hold.showtimeId());
        hold = repository.lock(id);
        if (hold.concessions().stream().map(line -> new CheckoutConcessions.Choice(line.id(), line.quantity())).toList()
                .equals(lines.stream().map(line -> new CheckoutConcessions.Choice(line.id(), line.quantity())).toList())) return checkout(actor, id);
        if (update.revision() != hold.concessionsRevision() || !"HELD".equals(hold.status()) || !hold.deadline().isAfter(repository.now())) {
            throw new Conflict("This Booking changed. Refresh before updating concessions.");
        }
        if (payment.latest(id).isPresent()) throw new Conflict("Concessions are locked after payment starts.");
        repository.updateConcessions(hold, lines);
        return checkout(actor, id);
    }

    @Transactional
    public Hold confirmCounter(UUID actor,UUID key,Selection input,CounterBuyer buyer,boolean transferAvailable) {
        if (buyer == null || buyer.name() == null || buyer.name().isBlank() || buyer.contact() == null || buyer.contact().isBlank()
            || !("CASH".equals(buyer.method()) || "BANK_TRANSFER".equals(buyer.method())))
            throw new Invalid("Enter the walk-in buyer name, contact and payment method.");
        return acquire(actor,key,input,new CounterBuyer(buyer.name().strip(),buyer.contact().strip(),buyer.method()),transferAvailable);
    }

    private Hold acquire(UUID actor,UUID key,Selection input,CounterBuyer buyer,boolean transferAvailable){
        if(key==null||input==null||input.showtimeId()==null||input.seatIds()==null||input.seatIds().isEmpty()||input.seatIds().stream().anyMatch(Objects::isNull)
            ||new HashSet<>(input.seatIds()).size()!=input.seatIds().size())throw new Invalid("Choose distinct physical seats and provide a request ID.");
        UUID cinema = buyer == null ? null : assignments.requireCinema(actor,true);
        repository.requestLock(key);
        var previous=repository.byKey(key);
        if(previous.isPresent()){
            var hold=previous.get();
            boolean owned = buyer == null ? repository.owns(actor,hold.id()) : repository.counter(hold.id())
                .filter(info -> actor.equals(info.staffId()) && cinema.equals(info.cinemaId()) && buyer.equals(info.buyer())).isPresent();
            if(!owned||!hold.showtimeId().equals(input.showtimeId())||!new HashSet<>(hold.seatIds()).equals(new HashSet<>(input.seatIds())))
                throw new Conflict("This request ID already identifies a different selection.");
            return hold;
        }
        if (buyer != null && "BANK_TRANSFER".equals(buyer.method()) && !transferAvailable)
            throw new Conflict("Bank transfer is currently unavailable.");
        purchases.gate(input.showtimeId());
        var cfg=settings.capture();var screening=purchases.lock(input.showtimeId());
        if (buyer == null) {
            if (!"PUBLISHED".equals(screening.status()) || !screening.startsAt().isAfter(repository.now()))
                throw new Conflict("Choose a published upcoming Showtime.");
        } else {
            requireCounterWindow(cinema, screening.hallId(), screening.status(), screening.startsAt());
        }
        if(input.seatIds().size()>cfg.maxSeats())throw new Invalid("Selection exceeds the current seat limit. Refresh availability.");
        var seats=repository.lockSeats(input.showtimeId(),input.seatIds());
        if(seats.size()!=input.seatIds().size())throw new Invalid("A selected seat does not belong to this Showtime's Hall.");
        if(seats.stream().anyMatch(s->!s.state().equals("AVAILABLE")))throw new Conflict("A selected seat is no longer available. Choose again.");
        UUID id=repository.create(actor,input.showtimeId(),input.seatIds(),key,screening.price(),screening.currency(),buyer);
        return repository.find("id=:id",Map.of("id",id)).getFirst();
    }
    void requireCounterWindow(UUID cinema, UUID hall, String status, Instant startsAt) {
        if (!cinema.equals(ticketVenues.place(hall).cinemaId()))
            throw new AccessDeniedException("The Showtime is outside your assigned Cinema.");
        var window = ticketVenues.forHall(hall);
        var now = repository.now();
        if (!"PUBLISHED".equals(status) || now.isBefore(startsAt.minus(window.opensBeforeMinutes(), ChronoUnit.MINUTES))
            || now.isAfter(startsAt.plus(window.closesAfterMinutes(), ChronoUnit.MINUTES)))
            throw new Conflict("Choose a published Showtime within the Cinema check-in window.");
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public MapResult map(UUID actor,UUID showtime){
        var screening=showtimes.details(showtime).screening();
        var holds=repository.active(actor,showtime);
        var owned=new HashSet<UUID>();holds.forEach(h->owned.add(h.id()));
        var labels=venues.seatLabels(screening.hallId());
        var seats=repository.seats(showtime).stream().map(s->{var label=labels.get(s.seatId());
            return new Seat(s.seatId(),label.code(),label.row(),label.column(),owned.contains(s.bookingId())?"SELECTED":s.state());}).toList();
        return new MapResult(actor,screening,seats,holds,settings.current().maxSeats(),repository.now());
    }
}
