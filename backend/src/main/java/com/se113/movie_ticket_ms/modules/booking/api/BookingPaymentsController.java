package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.*;
import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.modules.payment.infrastructure.PaymentProviders;
import com.se113.movie_ticket_ms.modules.tickets.application.TicketIssuance;
import com.se113.movie_ticket_ms.shared.api.ApiErrors;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@PreAuthorize("hasRole('CUSTOMER')")
public class BookingPaymentsController {
    private final BookingPayments payments;
    private final PaymentProviders providers;
    public BookingPaymentsController(BookingPayments payments,PaymentProviders providers){this.payments=payments;this.providers=providers;}
    public record Start(String method, int concessionsRevision) {}
    public record Latest(com.se113.movie_ticket_ms.modules.payment.application.PaymentOperations.Attempt attempt) {}
    @GetMapping("/api/v1/payment-methods") public ResponseEntity<?> methods(){return ok(Map.of("methods",providers.methods()));}
    @PostMapping("/api/v1/bookings/{id}/payment-attempts")
    public ResponseEntity<?> start(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID key,@RequestBody Start input,Authentication auth){
        return ok(payments.start(((AccountIdentity)auth.getPrincipal()).accountId(),id,key,input.method(),input.concessionsRevision()));
    }
    @GetMapping("/api/v1/bookings/{id}/payment-attempts/latest")
    public ResponseEntity<?> read(@PathVariable UUID id,Authentication auth){return ok(new Latest(payments.read(((AccountIdentity)auth.getPrincipal()).accountId(),id)));}
    @PostMapping("/api/v1/bookings/{id}/payment-attempts/refresh")
    public ResponseEntity<?> refresh(@PathVariable UUID id,Authentication auth){return ok(new Latest(payments.refresh(((AccountIdentity)auth.getPrincipal()).accountId(),id)));}
    private ResponseEntity<?> ok(Object body){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);}
    @ExceptionHandler(SeatHolds.Missing.class) ResponseEntity<?> missing(HttpServletRequest r){return ApiErrors.response(404,"BOOKING_NOT_FOUND","Booking not found.",r);}
    @ExceptionHandler(SeatHolds.Conflict.class) ResponseEntity<?> conflict(SeatHolds.Conflict e,HttpServletRequest r){return ApiErrors.response(409,"PAYMENT_CONFLICT",e.getMessage(),r);}
    @ExceptionHandler(TicketIssuance.Unavailable.class)
    ResponseEntity<?> ticketUnavailable(HttpServletRequest request) {
        return ApiErrors.response(503, "PAYMENT_RECONCILIATION_PENDING",
            "Ticket issuance is temporarily unavailable. Keep this Booking and check payment status again before making another payment.", request);
    }
    @ExceptionHandler({IllegalArgumentException.class,SeatHolds.Invalid.class,org.springframework.web.bind.MissingRequestHeaderException.class,
        org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,org.springframework.http.converter.HttpMessageNotReadableException.class})
    ResponseEntity<?> invalid(HttpServletRequest r){return ApiErrors.response(400,"INVALID_PAYMENT","Choose an available method and valid Booking/request IDs.",r);}
}
