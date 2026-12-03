package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository;
import com.se113.movie_ticket_ms.modules.payment.application.HoldPaymentSafety;
import com.se113.movie_ticket_ms.modules.scheduling.application.PurchaseScreenings;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HoldExpiration {
    private final SeatHoldRepository repository;
    private final PurchaseScreenings screenings;
    private final HoldPaymentSafety payment;
    public HoldExpiration(SeatHoldRepository repository,PurchaseScreenings screenings,HoldPaymentSafety payment){this.repository=repository;this.screenings=screenings;this.payment=payment;}
    @Transactional
    public boolean expire(UUID id){
        var rows=repository.find("id=:id",Map.of("id",id));if(rows.isEmpty())return false;
        screenings.gate(rows.getFirst().showtimeId());
        var hold=repository.lock(id);
        if(!"HELD".equals(hold.status())||hold.deadline().isAfter(repository.now())||!payment.canRelease(id))return false;
        repository.end(hold,"EXPIRED");return true;
    }
    @Transactional
    public SeatHolds.Result end(UUID actor,UUID id){
        var before=repository.owned(actor,id);screenings.gate(before.showtimeId());var hold=repository.lock(id);
        return endLocked(hold);
    }

    SeatHolds.Result endLocked(SeatHoldRepository.Hold hold) {
        if("HELD".equals(hold.status())){
            if(!payment.canRelease(hold.id()))throw new SeatHolds.Conflict("Payment requires reconciliation. Refresh this Booking; seats remain protected.");
            repository.end(hold,hold.deadline().isAfter(repository.now())?"CANCELLED":"EXPIRED");
        } else if(!List.of("CANCELLED","EXPIRED").contains(hold.status()))throw new SeatHolds.Conflict("This purchase cannot be ended as an unpaid hold.");
        return new SeatHolds.Result(repository.lock(hold.id()),repository.now());
    }
}
