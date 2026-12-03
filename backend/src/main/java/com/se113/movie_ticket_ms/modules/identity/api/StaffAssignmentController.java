package com.se113.movie_ticket_ms.modules.identity.api;

import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.modules.identity.application.StaffCinema;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/staff/{staffId}/cinema")
@PreAuthorize("hasRole('ADMIN')")
public class StaffAssignmentController {
    private final StaffCinema assignments;

    public StaffAssignmentController(StaffCinema assignments) {
        this.assignments = assignments;
    }

    public record Change(UUID cinemaId, Long expectedVersion) {}

    @GetMapping
    public ResponseEntity<?> get(@PathVariable UUID staffId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(assignments.assignment(staffId));
    }

    @PutMapping
    public ResponseEntity<?> put(@PathVariable UUID staffId, @RequestBody Change change, Authentication auth) {
        var admin = ((AccountIdentity) auth.getPrincipal()).accountId();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(assignments.assign(admin, staffId, change.cinemaId(), change.expectedVersion()));
    }
}
