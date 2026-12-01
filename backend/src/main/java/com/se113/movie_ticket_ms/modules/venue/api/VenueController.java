package com.se113.movie_ticket_ms.modules.venue.api;

import com.se113.movie_ticket_ms.modules.venue.application.VenueManagement;
import com.se113.movie_ticket_ms.modules.venue.application.VenueManagement.*;
import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
import com.se113.movie_ticket_ms.shared.api.ApiErrors;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class VenueController {
    private final VenueManagement venues;
    public VenueController(VenueManagement venues) { this.venues=venues; }
    @ModelAttribute public void noStore(jakarta.servlet.http.HttpServletResponse response) { response.setHeader("Cache-Control","no-store"); }
    @GetMapping("/locations") public List<Location> locations() { return venues.locations(); }
    @GetMapping("/cinemas") public List<Cinema> cinemas(@RequestParam(required=false) UUID locationId) { return venues.cinemas(locationId); }
    @GetMapping("/cinemas/{id}/halls") public List<Hall> halls(@PathVariable UUID id) { return venues.halls(id); }
    @GetMapping("/admin/venues") @PreAuthorize("hasRole('ADMIN')") public Snapshot snapshot() { return venues.snapshot(); }
    @GetMapping("/admin/layouts") @PreAuthorize("hasRole('ADMIN')") public List<Layout> layouts() { return venues.layouts(); }
    @PostMapping("/admin/layouts") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasRole('ADMIN')")
    public Layout createLayout(@RequestBody CreateLayoutInput input) { return venues.createLayout(input); }
    @PostMapping("/admin/locations") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasRole('ADMIN')")
    public Location createLocation(@RequestBody LocationInput input) { return venues.saveLocation(null,input); }
    @PutMapping("/admin/locations/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Location editLocation(@PathVariable UUID id,@RequestBody LocationInput input) { return venues.saveLocation(id,input); }
    @PostMapping("/admin/cinemas") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasRole('ADMIN')")
    public Cinema createCinema(@RequestBody CinemaInput input) { return venues.saveCinema(null,input); }
    @PutMapping("/admin/cinemas/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Cinema editCinema(@PathVariable UUID id,@RequestBody CinemaInput input) { return venues.saveCinema(id,input); }
    @PostMapping("/admin/halls") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasRole('ADMIN')")
    public Hall createHall(@RequestBody HallInput input) { return venues.createHall(input); }
    @PutMapping("/admin/halls/{id}/layout") @PreAuthorize("hasRole('ADMIN')")
    public Hall assign(@PathVariable UUID id,@RequestBody LayoutInput input) { return venues.assign(id,input); }
    public record HallName(UUID cinemaId,String name) {}
    @PutMapping("/admin/halls/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Hall rename(@PathVariable UUID id,@RequestBody HallName input) { return venues.renameHall(id,input.cinemaId(),input.name()); }
    @ExceptionHandler({Invalid.class,HttpMessageNotReadableException.class,org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ResponseEntity<?> invalid(Exception ex,HttpServletRequest request) { return ApiErrors.response(400,"INVALID_VENUE",ex instanceof Invalid?ex.getMessage():"Check all required venue fields.",request); }
    @ExceptionHandler(Missing.class) public ResponseEntity<?> missing(HttpServletRequest request) { return ApiErrors.response(404,"VENUE_NOT_FOUND","Venue or layout not found.",request); }
    @ExceptionHandler({Conflict.class,DataAccessException.class})
    public ResponseEntity<?> conflict(Exception ex,HttpServletRequest request) { return ApiErrors.response(409,"VENUE_CONFLICT",ex instanceof Conflict?ex.getMessage():"Venue change conflicts with an existing name, hierarchy or permanently locked layout.",request); }
}
