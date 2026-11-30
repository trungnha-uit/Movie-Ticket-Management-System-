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
}
