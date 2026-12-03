package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.ReportCalendar;
import com.se113.movie_ticket_ms.modules.booking.application.BookingReports;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/reports")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReportsController {
    private final ReportCalendar calendar;

    private final BookingReports reports;

    public AdminReportsController(ReportCalendar calendar, BookingReports reports) {
        this.reports = reports;
        this.calendar = calendar;
    }

    @GetMapping("/options")
    public ResponseEntity<ReportCalendar.Options> options() {
        return noStore(calendar.options());
    }

    @GetMapping("/revenue")
    public ResponseEntity<BookingReports.Revenue> revenue(@RequestParam LocalDate from,
            @RequestParam LocalDate through, @RequestParam(required = false) UUID cinemaId,
            @RequestParam(defaultValue = "ALL") ReportCalendar.Method method) {
        return noStore(reports.revenue(new ReportCalendar.Filters(from, through, cinemaId, method)));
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


