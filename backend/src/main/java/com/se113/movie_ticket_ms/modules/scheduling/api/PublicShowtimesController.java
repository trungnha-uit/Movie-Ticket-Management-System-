package com.se113.movie_ticket_ms.modules.scheduling.api;

import com.se113.movie_ticket_ms.modules.scheduling.application.PublicShowtimes;
import com.se113.movie_ticket_ms.shared.api.ApiErrors;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/showtimes")
public class PublicShowtimesController {
    private final PublicShowtimes showtimes;
    public PublicShowtimesController(PublicShowtimes showtimes){this.showtimes=showtimes;}
    @GetMapping public ResponseEntity<PublicShowtimes.Page> list(@RequestParam UUID movieId,
        @RequestParam(required=false) UUID locationId,@RequestParam(required=false) UUID cinemaId,
        @RequestParam(required=false) LocalDate on,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(showtimes.list(movieId,locationId,cinemaId,on,page,size));
    }
    @GetMapping("/{id}") public ResponseEntity<PublicShowtimes.Detail> details(@PathVariable UUID id){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(showtimes.details(id));
    }
    @ExceptionHandler(PublicShowtimes.Missing.class) ResponseEntity<?> missing(HttpServletRequest request){return ApiErrors.response(404,"SHOWTIME_NOT_FOUND","Published upcoming screening not found.",request);}
    @ExceptionHandler({PublicShowtimes.Invalid.class,org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,org.springframework.web.bind.MissingServletRequestParameterException.class})
    ResponseEntity<?> invalid(HttpServletRequest request){return ApiErrors.response(400,"INVALID_SHOWTIME_QUERY","Check Movie, Location, Cinema, Vietnam date, page and size (1-100).",request);}
}
