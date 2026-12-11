package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.SeatHolds;
import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.modules.scheduling.application.PublicShowtimes;
import com.se113.movie_ticket_ms.shared.api.ApiErrors;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@PreAuthorize("hasRole('CUSTOMER')")
public class SeatHoldsController {
    private final SeatHolds holds;
    private final com.se113.movie_ticket_ms.modules.booking.application.HoldExpiration expiration;
    public SeatHoldsController(SeatHolds holds,com.se113.movie_ticket_ms.modules.booking.application.HoldExpiration expiration){this.holds=holds;this.expiration=expiration;}
    @PostMapping("/api/v1/bookings/{id}/end")
    public ResponseEntity<?> end(@PathVariable UUID id,Authentication auth){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(expiration.end(((AccountIdentity)auth.getPrincipal()).accountId(),id));
    }
    @PostMapping("/api/v1/bookings/holds")
    public ResponseEntity<?> confirm(@RequestHeader("Idempotency-Key") UUID key,@RequestBody SeatHolds.Selection input,Authentication auth){
        var hold=holds.confirm(((AccountIdentity)auth.getPrincipal()).accountId(),key,input);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SeatHolds.Result(hold,holds.serverTime()));
    }
    @GetMapping("/api/v1/bookings/{id}")
    public ResponseEntity<?> read(@PathVariable UUID id,Authentication auth){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(holds.read(((AccountIdentity)auth.getPrincipal()).accountId(),id));
    }
    @PostMapping("/api/v1/bookings/{id}/detail")
    public ResponseEntity<?> detail(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(holds.readIntentionally(((AccountIdentity) auth.getPrincipal()).accountId(), id));
    }
    @PostMapping("/api/v1/bookings/{id}/concessions")
    public ResponseEntity<?> updateConcessions(@PathVariable UUID id, @RequestBody com.se113.movie_ticket_ms.modules.booking.application.CheckoutConcessions.Update input,
                                               Authentication auth) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(holds.updateConcessions(((AccountIdentity) auth.getPrincipal()).accountId(), id, input));
    }
    @ExceptionHandler(SeatHolds.Invalid.class) ResponseEntity<?> invalid(SeatHolds.Invalid ex,HttpServletRequest request){return ApiErrors.response(400,"INVALID_SELECTION",ex.getMessage(),request);}
    @ExceptionHandler(SeatHolds.Conflict.class) ResponseEntity<?> conflict(SeatHolds.Conflict ex,HttpServletRequest request){return ApiErrors.response(409,"BOOKING_CONFLICT",ex.getMessage(),request);}
    @ExceptionHandler(SeatHolds.Missing.class) ResponseEntity<?> missingBooking(HttpServletRequest request){return ApiErrors.response(404,"BOOKING_NOT_FOUND","Booking not found.",request);}
    @GetMapping("/api/v1/showtimes/{id}/seats")
    public ResponseEntity<?> map(@PathVariable UUID id,Authentication auth){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(holds.map(((AccountIdentity)auth.getPrincipal()).accountId(),id));
    }
    @ExceptionHandler(PublicShowtimes.Missing.class) ResponseEntity<?> missing(HttpServletRequest request){
        return ApiErrors.response(404,"SHOWTIME_NOT_FOUND","Choose a published upcoming screening.",request);
    }
    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
        org.springframework.web.bind.MissingRequestHeaderException.class,org.springframework.http.converter.HttpMessageNotReadableException.class})
    ResponseEntity<?> invalid(HttpServletRequest request){return ApiErrors.response(400,"INVALID_BOOKING","Check the Showtime or Booking ID.",request);}
    @ExceptionHandler(org.springframework.dao.CannotAcquireLockException.class)
    ResponseEntity<?> busy(HttpServletRequest request){return ApiErrors.response(503,"BOOKING_BUSY","Booking is busy. Retry using the same request ID.",request);}
}
