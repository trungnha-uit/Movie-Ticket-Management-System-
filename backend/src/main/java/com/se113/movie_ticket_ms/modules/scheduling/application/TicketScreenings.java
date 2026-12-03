package com.se113.movie_ticket_ms.modules.scheduling.application;

import java.time.Instant;
import java.util.UUID;
import java.util.List;
import com.se113.movie_ticket_ms.modules.scheduling.infrastructure.TicketScreeningRepository;
import org.springframework.stereotype.Service;

/** Public Scheduling read contract for confirmed ticket presentation. */
@Service
public class TicketScreenings {
    private final TicketScreeningRepository repository;
    public TicketScreenings(TicketScreeningRepository repository) { this.repository = repository; }
    public record Screening(UUID hallId, Instant startsAt) {}
    public record CheckInShowtime(UUID id, UUID hallId, UUID movieId, Instant startsAt, boolean published) {}
    public CheckInShowtime forCheckIn(UUID id) {
        return repository.forCheckIn(id).orElse(null);
    }
    public List<CheckInShowtime> forCheckIn(List<UUID> halls, Instant from, Instant through) {
        return repository.forCheckIn(halls, from, through);
    }
    public Screening get(UUID id) {
        return repository.get(id);
    }
}
