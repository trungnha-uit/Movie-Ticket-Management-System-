package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.BookingPayments;
import com.se113.movie_ticket_ms.modules.booking.application.CounterSales;
import com.se113.movie_ticket_ms.modules.booking.application.SeatHolds;
import com.se113.movie_ticket_ms.modules.booking.application.StaffPurchaseStatus;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository.CounterBuyer;
import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.modules.scheduling.application.PublicShowtimes;
import com.se113.movie_ticket_ms.modules.tickets.application.TicketIssuance;
import com.se113.movie_ticket_ms.shared.api.ApiErrors;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/staff")
@PreAuthorize("hasRole('CINEMA_STAFF')")
public class CounterSalesController {
    private final CounterSales sales;
    private final BookingPayments payments;
    private final StaffPurchaseStatus purchaseStatus;

    public CounterSalesController(CounterSales sales, BookingPayments payments, StaffPurchaseStatus purchaseStatus) {
        this.sales = sales;
        this.payments = payments;
        this.purchaseStatus = purchaseStatus;
    }

    public record Buyer(String name, String contact) {}
    public record Selection(UUID showtimeId, List<UUID> seatIds, Buyer buyer, String method) {}

    @GetMapping("/showtimes/{id}/counter-seats")
    public ResponseEntity<?> seats(Authentication auth, @PathVariable UUID id) {
        return ok(sales.seats(staff(auth),id));
    }

    @GetMapping("/bookings")
    public ResponseEntity<?> list(Authentication auth, @RequestParam(defaultValue = "0") int page) {
        return ok(sales.list(staff(auth),page));
    }

    @PostMapping("/bookings")
    public ResponseEntity<?> create(Authentication auth, @RequestBody Selection input,
            @RequestHeader("Idempotency-Key") UUID key) {
        var buyer = input.buyer();
        return ok(sales.create(staff(auth),key,new SeatHolds.Selection(input.showtimeId(),input.seatIds()),
            buyer == null ? null : new CounterBuyer(buyer.name(),buyer.contact(),input.method())));
    }

    @GetMapping("/bookings/{id}")
    public ResponseEntity<?> read(Authentication auth, @PathVariable UUID id) {
        return ok(sales.read(staff(auth),id));
    }

    @GetMapping("/bookings/{id}/purchase-status")
    public ResponseEntity<?> purchaseStatus(Authentication auth, @PathVariable UUID id) {
        return ok(purchaseStatus.read(staff(auth), id));
    }

    @PostMapping("/bookings/{id}/end")
    public ResponseEntity<?> end(Authentication auth, @PathVariable UUID id) {
        return ok(sales.end(staff(auth),id));
    }

    @PostMapping("/bookings/{id}/cash-receipt")
    public ResponseEntity<?> collect(Authentication auth, @PathVariable UUID id, @RequestHeader("Idempotency-Key") UUID key) {
        return ok(sales.collect(staff(auth),id,key));
    }

    @GetMapping("/bookings/{id}/ticket")
    public ResponseEntity<?> ticket(Authentication auth, @PathVariable UUID id) {
        return ok(sales.printable(staff(auth),id));
    }

    @PostMapping("/bookings/{id}/ticket")
    public ResponseEntity<?> exportTicket(Authentication auth, @PathVariable UUID id) {
        return ok(sales.exportTicket(staff(auth), id));
    }

    @PostMapping("/bookings/{id}/payment-attempts")
    public ResponseEntity<?> start(Authentication auth, @PathVariable UUID id, @RequestHeader("Idempotency-Key") UUID key) {
        return ok(payments.counterStart(staff(auth),id,key));
    }

    @GetMapping("/bookings/{id}/payment-attempts/latest")
    public ResponseEntity<?> latest(Authentication auth, @PathVariable UUID id) {
        return ok(new BookingPaymentsController.Latest(payments.counterLatest(staff(auth),id)));
    }

    @PostMapping("/bookings/{id}/payment-attempts/refresh")
    public ResponseEntity<?> refresh(Authentication auth, @PathVariable UUID id) {
        return ok(new BookingPaymentsController.Latest(payments.counterRefresh(staff(auth),id)));
    }

    private static UUID staff(Authentication auth) {
        return ((AccountIdentity) auth.getPrincipal()).accountId();
    }

    private static ResponseEntity<?> ok(Object body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @ExceptionHandler(SeatHolds.Invalid.class)
    ResponseEntity<?> invalid(SeatHolds.Invalid failure, HttpServletRequest request) {
        return ApiErrors.response(400,"INVALID_COUNTER_SELECTION",failure.getMessage(),request);
    }

    @ExceptionHandler(SeatHolds.Conflict.class)
    ResponseEntity<?> conflict(SeatHolds.Conflict failure, HttpServletRequest request) {
        return ApiErrors.response(409,"COUNTER_CONFLICT",failure.getMessage(),request);
    }

    @ExceptionHandler({SeatHolds.Missing.class, PublicShowtimes.Missing.class})
    ResponseEntity<?> missing(HttpServletRequest request) {
        return ApiErrors.response(404,"COUNTER_NOT_FOUND","No matching Counter Booking or Showtime.",request);
    }

    @ExceptionHandler(TicketIssuance.Unavailable.class)
    ResponseEntity<?> issuance(HttpServletRequest request) {
        return ApiErrors.response(503,"TICKET_UNAVAILABLE","Ticket issuance is unavailable. Keep this Booking and check its status.",request);
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<?> data(DataAccessException failure, HttpServletRequest request) {
        String message = failure.getMostSpecificCause().getMessage();
        if (message != null && (message.contains("Counter creation is outside Cinema check-in window")
                || message.contains("Cash receipt requires assigned Staff")))
            return ApiErrors.response(409,"COUNTER_CONFLICT","The Showtime or hold is no longer eligible.",request);
        if (failure instanceof org.springframework.dao.CannotAcquireLockException)
            return ApiErrors.response(503,"COUNTER_BUSY","Booking is busy. Retry using the same request ID.",request);
        throw failure;
    }
}
