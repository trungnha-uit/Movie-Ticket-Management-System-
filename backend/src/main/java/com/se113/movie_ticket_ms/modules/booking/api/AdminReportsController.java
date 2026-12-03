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

    @GetMapping("/profit/inputs")
    public ResponseEntity<java.util.List<ProfitReports.Input>> inputs(@RequestParam UUID cinemaId, @RequestParam YearMonth month) {
        return noStore(profit.currentInputs(cinemaId, month));
    }

    public record Close(String kind, UUID cinemaId, YearMonth month) {}

    @PostMapping("/close")
    public ResponseEntity<BookingReports.Snapshot> close(@AuthenticationPrincipal AccountIdentity actor,
            @RequestBody Close input) {
        return noStore(reports.close(actorId(actor), input.cinemaId(), input.kind(), input.month()));
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    public ResponseEntity<?> persistenceFailure(org.springframework.dao.DataAccessException failure) {
        if (failure.getMostSpecificCause() instanceof java.sql.SQLException sql) {
            var message = switch (String.valueOf(sql.getSQLState())) {
                case "P1010" -> "Resolve related collections, refunds and reversals before closing.";
                case "P1011" -> "Record all required external inputs before closing.";
                case "P1012", "55P03", "40P01" -> "The reporting period is busy or already closed. Reload and try again.";
                default -> null;
            };
            if (message != null) return unavailable(new IllegalStateException(message));
        }
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore())
            .body(Map.of("message", "Reporting data is temporarily unavailable."));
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
            .body(Map.of("message", java.util.Objects.toString(failure.getMessage(), "Invalid report request.")));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<?> unavailable(IllegalStateException failure) {
        return ResponseEntity.status(409).cacheControl(CacheControl.noStore())
            .body(Map.of("message", java.util.Objects.toString(failure.getMessage(), "Invalid report request.")));
    }
}
