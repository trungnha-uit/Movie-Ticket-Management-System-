package com.se113.movie_ticket_ms.modules.catalog.api;

import com.se113.movie_ticket_ms.modules.catalog.application.AdminMovies;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestController
@RequestMapping("/api/v1/admin/movies")
@PreAuthorize("hasRole('ADMIN')")
public class AdminMoviesController {
    private final AdminMovies movies;
    public AdminMoviesController(AdminMovies movies) { this.movies = movies; }

    @GetMapping
    public ResponseEntity<AdminMovies.Page> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size, @RequestParam(defaultValue = "") String q) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(movies.list(page, size, q));
    }
    @PostMapping
    public ResponseEntity<AdminMovies.Movie> create(@RequestBody AdminMovies.Create input) {
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(movies.create(input));
    }
    @PutMapping("/{id}")
    public ResponseEntity<AdminMovies.Movie> edit(@PathVariable UUID id, @RequestBody AdminMovies.Create input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(movies.edit(id, input));
    }
    @PostMapping("/{id}/archive")
    public ResponseEntity<AdminMovies.Movie> archive(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(movies.archive(id));
    }
    @ExceptionHandler(AdminMovies.MissingMovie.class)
    public ResponseEntity<?> missing() {
        return ResponseEntity.status(404).body(Map.of("code", "MOVIE_NOT_FOUND", "message", "Movie not found."));
    }
    @ExceptionHandler({AdminMovies.InvalidMovie.class, HttpMessageNotReadableException.class})
    public ResponseEntity<?> invalid(Exception ex) {
        String message = ex instanceof AdminMovies.InvalidMovie ? ex.getMessage() : "Check the submitted movie information and date.";
        return ResponseEntity.badRequest().body(Map.of("code", "INVALID_MOVIE", "message", message));
    }
    @ExceptionHandler({DataAccessException.class, AdminMovies.MovieConflict.class})
    public ResponseEntity<?> conflict() {
        return ResponseEntity.status(409).body(Map.of("code", "MOVIE_CONFLICT", "message", "Movie change conflicts with its slug, future schedule or existing purchases. Check screenings and try again."));
    }
}
