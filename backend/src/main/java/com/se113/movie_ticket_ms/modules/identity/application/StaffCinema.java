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

    public UUID requireCinema(UUID staffId, boolean lock) {
        return assignedCinema(staffId, lock)
            .orElseThrow(() -> new org.springframework.security.access.AccessDeniedException("No Cinema is assigned."));
    }

    public StaffCinemaRepository.Assignment assignment(UUID staffId) {
        if (!repository.isStaff(staffId, false)) throw new IdentityException(404, "STAFF_NOT_FOUND", "Cinema Staff not found.");
        return repository.assignment(staffId);
    }

    @org.springframework.transaction.annotation.Transactional
    public StaffCinemaRepository.Assignment assign(UUID admin, UUID staffId, UUID cinemaId, Long expectedVersion) {
        if (cinemaId == null || expectedVersion == null || expectedVersion < 0)
            throw new IdentityException(400, "INVALID_ASSIGNMENT", "Choose a Cinema and refresh the assignment before saving.");
        if (!repository.isStaff(staffId, true)) throw new IdentityException(404, "STAFF_NOT_FOUND", "Cinema Staff not found.");
        var current = repository.assignment(staffId);
        if (current.version() != expectedVersion)
            throw new IdentityException(409, "STALE_ASSIGNMENT", "The assignment changed. Reload before saving.");
        if (cinemaId.equals(current.cinemaId())) return current;
        try {
            repository.assign(staffId, cinemaId, admin, current.cinemaId() == null);
        } catch (org.springframework.dao.DataIntegrityViolationException invalid) {
            throw new IdentityException(400, "INVALID_ASSIGNMENT", "Choose an existing Cinema.");
        }
        return repository.assignment(staffId);
    }
}
