package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.BookingSettings;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Public selection guidance; not a hold, quote or permission to purchase. */
@RestController
@RequestMapping("/api/v1/booking/settings")
public class BookingPolicyController {
    private final BookingSettings settings;
    public BookingPolicyController(BookingSettings settings) { this.settings = settings; }
    public record SelectionPolicy(long version, int maxSeats) {}
    @GetMapping
    public ResponseEntity<SelectionPolicy> current() {
        var version = settings.current();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(new SelectionPolicy(version.version(), version.maxSeats()));
    }
}
