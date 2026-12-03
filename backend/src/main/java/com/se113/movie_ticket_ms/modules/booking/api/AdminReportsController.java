package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.ReportCalendar;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/reports")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReportsController {
    private final ReportCalendar calendar;

    public AdminReportsController(ReportCalendar calendar) {
        this.calendar = calendar;
    }

    @GetMapping("/options")
    public ResponseEntity<ReportCalendar.Options> options() {
        return noStore(calendar.options());
    }

    private static <T> ResponseEntity<T> noStore(T result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> invalid(IllegalArgumentException failure) {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
            .body(Map.of("message", failure.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<?> unavailable(IllegalStateException failure) {
        return ResponseEntity.status(409).cacheControl(CacheControl.noStore())
            .body(Map.of("message", failure.getMessage()));
    }
}

