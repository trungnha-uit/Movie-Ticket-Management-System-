package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold;
import com.se113.movie_ticket_ms.modules.scheduling.application.PublicShowtimes;
import com.se113.movie_ticket_ms.modules.scheduling.application.PurchaseScreenings;
import com.se113.movie_ticket_ms.modules.venue.application.ScreeningVenues;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class SeatHolds {
    public static class Invalid extends RuntimeException {public Invalid(String message){super(message);}}
    public static class Conflict extends RuntimeException {public Conflict(String message){super(message);}}
    public static class Missing extends RuntimeException {}
    public record Selection(UUID showtimeId,List<UUID> seatIds) {}
    public record Result(Hold hold,Instant serverTime) {}
    public record Seat(UUID id,String code,String row,int column,String state) {}
    public record MapResult(UUID customerId,PublicShowtimes.Screening screening,List<Seat> seats,List<Hold> holds,int maxSeats,Instant serverTime) {}
    private final SeatHoldRepository repository;
    private final PublicShowtimes showtimes;
    private final ScreeningVenues venues;
    private final BookingSettings settings;
    private final PurchaseScreenings purchases;
    public Instant serverTime(){return repository.now();}
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Result read(UUID actor,UUID id){
        if(!repository.owns(actor,id))throw new Missing();
        return new Result(repository.find("id=:id",Map.of("id",id)).getFirst(),repository.now());
    }
    public SeatHolds(SeatHoldRepository repository,PublicShowtimes showtimes,ScreeningVenues venues,BookingSettings settings,PurchaseScreenings purchases){
        this.repository=repository;this.showtimes=showtimes;this.venues=venues;this.settings=settings;this.purchases=purchases;
    }
    @Transactional
    public Hold confirm(UUID actor,UUID key,Selection input){
        if(key==null||input==null||input.showtimeId()==null||input.seatIds()==null||input.seatIds().isEmpty()||input.seatIds().stream().anyMatch(Objects::isNull)
            ||new HashSet<>(input.seatIds()).size()!=input.seatIds().size())throw new Invalid("Choose distinct physical seats and provide a request ID.");
        repository.requestLock(key);
        var previous=repository.byKey(key);
        if(previous.isPresent()){
            var hold=previous.get();
            if(!repository.owns(actor,hold.id())||!hold.showtimeId().equals(input.showtimeId())||!new HashSet<>(hold.seatIds()).equals(new HashSet<>(input.seatIds())))
                throw new Conflict("This request ID already identifies a different selection.");
            return hold;
        }
        purchases.gate(input.showtimeId());
        var cfg=settings.capture();var screening=purchases.lock(input.showtimeId());
        if(!"PUBLISHED".equals(screening.status())||!screening.startsAt().isAfter(repository.now()))throw new Conflict("Choose a published upcoming Showtime.");
        if(input.seatIds().size()>cfg.maxSeats())throw new Invalid("Selection exceeds the current seat limit. Refresh availability.");
        var seats=repository.lockSeats(input.showtimeId(),input.seatIds());
        if(seats.size()!=input.seatIds().size())throw new Invalid("A selected seat does not belong to this Showtime's Hall.");
        if(seats.stream().anyMatch(s->!s.state().equals("AVAILABLE")))throw new Conflict("A selected seat is no longer available. Choose again.");
        UUID id=repository.create(actor,input.showtimeId(),input.seatIds(),key,screening.price(),screening.currency());
        return repository.find("id=:id",Map.of("id",id)).getFirst();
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
