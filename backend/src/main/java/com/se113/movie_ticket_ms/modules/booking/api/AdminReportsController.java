package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.ReportCalendar;
import com.se113.movie_ticket_ms.modules.booking.application.BookingReports;
import com.se113.movie_ticket_ms.modules.booking.application.ProfitReports;
import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import java.time.LocalDate;
import java.time.YearMonth;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
    private final ProfitReports profit;

    public AdminReportsController(ReportCalendar calendar, BookingReports reports, ProfitReports profit) {
        this.profit = profit;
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

    @GetMapping("/profit")
    public ResponseEntity<ProfitReports.Profit> profit(@RequestParam(required = false) UUID cinemaId, @RequestParam YearMonth month) {
        return noStore(profit.profit(cinemaId, month));
    }

    @PutMapping("/profit/inputs")
    public ResponseEntity<ProfitReports.Input> input(@AuthenticationPrincipal AccountIdentity actor,
            @RequestParam UUID cinemaId, @RequestBody ProfitReports.Change input) {
        return noStore(profit.save(actorId(actor), cinemaId, input));
    }

    private static UUID actorId(AccountIdentity actor) {
        if (actor == null) throw new org.springframework.security.access.AccessDeniedException("Application principal required");
        return actor.accountId();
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
