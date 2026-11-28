package com.se113.movie_ticket_ms.modules.catalog.api;

import com.se113.movie_ticket_ms.modules.catalog.application.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class PublicCatalogController {
    private final PublicCatalog catalog;
    public PublicCatalogController(PublicCatalog catalog) { this.catalog = catalog; }
    @GetMapping("/movies")
    public ResponseEntity<AdminMovies.Page> list(@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size, @RequestParam(defaultValue="") String search,
            @RequestParam(defaultValue="") String genre, @RequestParam(required=false) UUID locationId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(catalog.list(page,size,search,genre,locationId));
    }
    @GetMapping("/movies/{id}")
    public ResponseEntity<AdminMovies.Movie> details(@PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(catalog.details(id));
    }
    @GetMapping("/genres")
    public List<AdminMovies.Genre> genres() { return catalog.genres(); }
    @ExceptionHandler(AdminMovies.MissingMovie.class)
    public ResponseEntity<?> missing() { return ResponseEntity.status(404).body(Map.of("code","MOVIE_NOT_FOUND","message","Movie not found.")); }
    @ExceptionHandler(AdminMovies.InvalidMovie.class)
    public ResponseEntity<?> invalid(Exception ex) { return ResponseEntity.badRequest().body(Map.of("code","INVALID_CATALOG_QUERY","message",ex.getMessage())); }
}
