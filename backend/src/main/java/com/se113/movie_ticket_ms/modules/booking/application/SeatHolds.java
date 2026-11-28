package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold;
import com.se113.movie_ticket_ms.modules.scheduling.application.PublicShowtimes;
import com.se113.movie_ticket_ms.modules.venue.application.ScreeningVenues;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class SeatHolds {
    public record Seat(UUID id,String code,String row,int column,String state) {}
    public record MapResult(PublicShowtimes.Screening screening,List<Seat> seats,List<Hold> holds,int maxSeats,Instant serverTime) {}
    private final SeatHoldRepository repository;
    private final PublicShowtimes showtimes;
    private final ScreeningVenues venues;
    private final BookingSettings settings;
    public SeatHolds(SeatHoldRepository repository,PublicShowtimes showtimes,ScreeningVenues venues,BookingSettings settings){
        this.repository=repository;this.showtimes=showtimes;this.venues=venues;this.settings=settings;
    }
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public MapResult map(UUID actor,UUID showtime){
        var screening=showtimes.details(showtime).screening();
        var holds=repository.active(actor,showtime);
        var owned=new HashSet<UUID>();holds.forEach(h->owned.add(h.id()));
        var labels=venues.seatLabels(screening.hallId());
        var seats=repository.seats(showtime).stream().map(s->{var label=labels.get(s.seatId());
            return new Seat(s.seatId(),label.code(),label.row(),label.column(),owned.contains(s.bookingId())?"SELECTED":s.state());}).toList();
        return new MapResult(screening,seats,holds,settings.current().maxSeats(),repository.now());
    }
}
