package com.se113.movie_ticket_ms.modules.scheduling.api;

import com.se113.movie_ticket_ms.modules.scheduling.application.Showtimes;
import com.se113.movie_ticket_ms.modules.booking.application.ScreeningInventory;
import com.se113.movie_ticket_ms.shared.api.ApiErrors;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/v1/admin/showtimes")
@PreAuthorize("hasRole('ADMIN')")
public class AdminShowtimesController {
    private final Showtimes showtimes;
    public AdminShowtimesController(Showtimes showtimes){this.showtimes=showtimes;}
    @GetMapping public ResponseEntity<Showtimes.Page> list(@RequestParam(required=false) UUID locationId,@RequestParam(required=false) UUID cinemaId,
        @RequestParam(required=false) UUID movieId,@RequestParam(required=false) LocalDate on,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(showtimes.list(locationId,cinemaId,movieId,on,page,size));
    }
    @PostMapping public ResponseEntity<Showtimes.Showtime> create(@RequestBody Showtimes.Input input){return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(showtimes.create(input));}
    @PutMapping("/{id}") public ResponseEntity<Showtimes.Showtime> edit(@PathVariable UUID id,@RequestBody Showtimes.Input input){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(showtimes.edit(id,input));}
    @PostMapping("/{id}/remove") public ResponseEntity<Showtimes.Showtime> remove(@PathVariable UUID id,@RequestBody Showtimes.VersionInput input){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(showtimes.remove(id,input));}
    @ExceptionHandler(Showtimes.Missing.class) public ResponseEntity<?> missing(HttpServletRequest request){return ApiErrors.response(404,"SHOWTIME_NOT_FOUND","Showtime, Movie or Hall not found.",request);}
    @ExceptionHandler({Showtimes.Invalid.class,HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class})
    public ResponseEntity<?> invalid(Exception ex,HttpServletRequest request){return ApiErrors.response(400,"INVALID_SHOWTIME",ex instanceof Showtimes.Invalid?ex.getMessage():"Check hierarchy, price, version and start time including UTC offset.",request);}
    @ExceptionHandler({Showtimes.Conflict.class,ScreeningInventory.PurchaseConflict.class,DataAccessException.class})
    public ResponseEntity<?> conflict(Exception ex,HttpServletRequest request){return ApiErrors.response(409,"SHOWTIME_CONFLICT",ex instanceof DataAccessException?"Schedule, captured buffer or existing purchases conflict with this change. Refresh and check the Hall schedule.":ex.getMessage(),request);}
    @ExceptionHandler(Showtimes.Overlap.class)
    public ResponseEntity<?> overlap(Showtimes.Overlap ex,HttpServletRequest request){
        return ResponseEntity.status(409).cacheControl(CacheControl.noStore()).body(java.util.Map.of("code","SCHEDULE_CONFLICT","message",ex.getMessage(),"requestId",com.se113.movie_ticket_ms.shared.api.RequestCorrelation.id(request),"conflicts",ex.conflicts()));
    }
}
