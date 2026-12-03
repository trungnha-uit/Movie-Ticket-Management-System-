package com.se113.movie_ticket_ms.modules.identity.application;

import com.se113.movie_ticket_ms.modules.identity.infrastructure.StaffCinemaRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class StaffCinema {
    private final StaffCinemaRepository repository;

    public StaffCinema(StaffCinemaRepository repository) {
        this.repository = repository;
    }

    /** Call in the check-in transaction to keep the current assignment stable. */
    public Optional<UUID> assignedCinema(UUID staffId, boolean lock) {
        return repository.assignedCinema(staffId, lock);
    }
}
