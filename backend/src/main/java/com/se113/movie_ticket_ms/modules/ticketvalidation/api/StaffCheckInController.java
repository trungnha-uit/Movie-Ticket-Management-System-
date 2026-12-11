package com.se113.movie_ticket_ms.modules.ticketvalidation.api;

import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.modules.ticketvalidation.application.StaffCheckIn;
import com.se113.movie_ticket_ms.modules.ticketvalidation.infrastructure.CheckInRepository.CheckIn;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping("/api/v1/staff")
@PreAuthorize("hasRole('CINEMA_STAFF')")
public class StaffCheckInController {
    private final StaffCheckIn checkIn;

    public StaffCheckInController(StaffCheckIn checkIn) {
        this.checkIn = checkIn;
    }

    public record Scan(UUID showtimeId, String qrToken) {}
    public record Confirm(UUID showtimeId, String qrToken, JsonNode count) {}

    @GetMapping("/showtimes")
    public ResponseEntity<StaffCheckIn.Dashboard> dashboard(Authentication auth) {
        return noStore(checkIn.dashboard(staffId(auth)));
    }

    @PostMapping("/check-ins/preview")
    public ResponseEntity<StaffCheckIn.Preview> preview(Authentication auth, @RequestBody Scan scan) {
        return noStore(checkIn.preview(staffId(auth), scan.showtimeId(), code(scan.showtimeId(), scan.qrToken())));
    }

    @PostMapping("/check-ins")
    public ResponseEntity<StaffCheckIn.OnlineReceipt> confirm(Authentication auth, @RequestBody Confirm confirm,
            @RequestHeader("Idempotency-Key") UUID requestId) {
        var count = confirm.count();
        if (count == null || !count.isIntegralNumber() || !count.canConvertToInt() || count.intValue() < 1)
            throw new ResponseStatusException(BAD_REQUEST, "Enter a positive whole number of admissions.");
        return noStore(checkIn.confirm(staffId(auth), confirm.showtimeId(), code(confirm.showtimeId(), confirm.qrToken()),
            requestId, count.intValue()));
    }

    @PostMapping("/bookings/{booking}/admission")
    public ResponseEntity<CheckIn> admitCounter(Authentication auth, @PathVariable UUID booking,
            @RequestHeader("Idempotency-Key") UUID requestId) {
        return noStore(checkIn.confirmCounter(staffId(auth), booking, requestId));
    }

    private static UUID staffId(Authentication auth) {
        return ((AccountIdentity) auth.getPrincipal()).accountId();
    }

    private static String code(UUID showtime, String token) {
        if (showtime == null || token == null || token.isBlank() || token.length() > 512)
            throw new ResponseStatusException(BAD_REQUEST, "Select a Showtime and enter a QR code.");
        return token.strip();
    }

    private static <T> ResponseEntity<T> noStore(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
