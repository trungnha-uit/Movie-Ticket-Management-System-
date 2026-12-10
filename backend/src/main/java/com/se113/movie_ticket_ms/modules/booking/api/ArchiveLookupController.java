package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.ArchiveLookup;
import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/bookings/{bookingId}")
@PreAuthorize("hasRole('ADMIN')")
public class ArchiveLookupController {
    private final ArchiveLookup archives;

    public ArchiveLookupController(ArchiveLookup archives) {
        this.archives = archives;
    }

    @GetMapping("/archive-index")
    public ResponseEntity<ArchiveLookup.Index> index(@PathVariable UUID bookingId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(archives.index(bookingId));
    }

    @PostMapping("/archive-retrieval")
    public ResponseEntity<ArchiveLookup.Request> request(@PathVariable UUID bookingId,
            @RequestHeader("Idempotency-Key") UUID key, Authentication authentication) {
        UUID actor = ((AccountIdentity) authentication.getPrincipal()).accountId();
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
            .body(archives.request(actor, bookingId, key));
    }
}
