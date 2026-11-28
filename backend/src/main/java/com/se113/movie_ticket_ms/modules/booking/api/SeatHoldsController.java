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
