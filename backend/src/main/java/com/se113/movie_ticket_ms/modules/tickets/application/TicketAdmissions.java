package com.se113.movie_ticket_ms.modules.tickets.application;

import com.se113.movie_ticket_ms.modules.tickets.infrastructure.TicketAdmissionRepository;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class TicketAdmissions {
    private final TicketAdmissionRepository repository;

    public TicketAdmissions(TicketAdmissionRepository repository) {
        this.repository = repository;
    }

    public record Rights(int purchasedCount, int admittedCount, int refundedCount, int blockedCount,
        int remainingAdmissions, String status) {}
    public record PickupItem(String name, int quantity) {}
    public record AdmissionTicket(UUID ticketId, UUID bookingId, Rights rights, List<PickupItem> pickupItems) {}

    public Optional<Rights> forBooking(UUID booking) {
        return repository.forBooking(booking).map(AdmissionTicket::rights);
    }

    public Optional<AdmissionTicket> forCode(String hash) {
        return repository.forCode(hash);
    }
}
