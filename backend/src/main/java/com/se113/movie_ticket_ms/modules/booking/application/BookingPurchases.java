package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository;
import com.se113.movie_ticket_ms.modules.scheduling.application.PurchaseScreenings;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Narrow Booking write contract. Call within the workflow transaction, before Attempt locks. */
@Service
@Transactional(propagation=Propagation.MANDATORY)
public class BookingPurchases {
    private final SeatHoldRepository repository;
    private final PurchaseScreenings screenings;
    public BookingPurchases(SeatHoldRepository repository,PurchaseScreenings screenings){this.repository=repository;this.screenings=screenings;}
    public SeatHoldRepository.Hold lock(UUID id){
        var rows=repository.find("id=:id",Map.of("id",id));
        if(rows.isEmpty())throw new SeatHolds.Missing();
        screenings.gate(rows.getFirst().showtimeId());return repository.lock(id);
    }
    public SeatHoldRepository.Hold owned(UUID actor,UUID id){
        repository.owned(actor,id);return lock(id);
    }
    public java.time.Instant now(){return repository.now();}
    public void end(SeatHoldRepository.Hold hold,String status){repository.end(hold,status);}
    public record Purchase(UUID customerId,long version,String buyerName,String buyerContact,UUID counterCinemaId) {}
    @Transactional(readOnly = true, propagation = Propagation.SUPPORTS)
    public SeatHoldRepository.CounterDetails counterDetails(UUID cinema, UUID booking) {
        return repository.counter(booking).filter(info -> cinema.equals(info.cinemaId()))
            .orElseThrow(SeatHolds.Missing::new);
    }
    public Purchase reference(UUID id){return repository.reference(id);}
    public String screening(UUID id){var h=repository.lock(id);return screenings.definition(h.showtimeId(),reference(id).version());}
    public boolean confirmCash(SeatHoldRepository.Hold hold, java.time.Instant collectedAt) {
        return confirm(hold, collectedAt);
    }

    public boolean confirm(SeatHoldRepository.Hold hold) {
        return confirm(hold, null);
    }

    private boolean confirm(com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold hold, java.time.Instant collectedAt){
        if(!Set.of("HELD","EXPIRED","CANCELLED").contains(hold.status())||!screenings.matches(hold.showtimeId(),reference(hold.id()).version()))return false;
        boolean live=hold.status().equals("HELD")&&hold.deadline().isAfter(collectedAt == null ? now() : collectedAt);
        if(collectedAt!=null&&!live)return false;
        if(hold.status().equals("HELD")&&!live)repository.end(hold,"EXPIRED");
        var seats=repository.lockSeats(hold.showtimeId(),hold.seatIds());
        if(seats.size()!=hold.seatIds().size()||seats.stream().anyMatch(s->live?(!"HELD".equals(s.state())||!hold.id().equals(s.bookingId())):!"AVAILABLE".equals(s.state())))return false;
        repository.confirm(hold);return true;
    }
    public void resolution(com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.Hold hold,String status){repository.resolution(hold,status);}
}
