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
    public SeatHoldsController(SeatHolds holds){this.holds=holds;}
    @PostMapping("/api/v1/bookings/holds")
    public ResponseEntity<?> confirm(@RequestHeader("Idempotency-Key") UUID key,@RequestBody SeatHolds.Selection input,Authentication auth){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(holds.confirm(((AccountIdentity)auth.getPrincipal()).accountId(),key,input));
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
    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    ResponseEntity<?> invalid(HttpServletRequest request){return ApiErrors.response(400,"INVALID_BOOKING","Check the Showtime or Booking ID.",request);}
}
