package com.se113.movie_ticket_ms.modules.catalog.application;

import com.se113.movie_ticket_ms.modules.catalog.infrastructure.PublicCatalogRepository;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class PublicCatalog {
    private final PublicCatalogRepository repository;
    private final com.se113.movie_ticket_ms.modules.scheduling.application.MovieSchedules schedules;
    private final com.se113.movie_ticket_ms.modules.venue.application.VenueManagement venues;
    public PublicCatalog(PublicCatalogRepository repository,
            com.se113.movie_ticket_ms.modules.scheduling.application.MovieSchedules schedules,
            com.se113.movie_ticket_ms.modules.venue.application.VenueManagement venues) {
        this.repository = repository; this.schedules=schedules; this.venues=venues;
    }
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public AdminMovies.Page list(int page, int size, String search, String genre, UUID location) {
        if (page<0 || size<1 || size>100 || search.length()>200 || genre.length()>80)
            throw new AdminMovies.InvalidMovie("Choose a valid page, size (1-100), search and genre.");
        List<UUID> movies=location==null?null:schedules.moviesInHalls(venues.hallsAtLocation(location));
        return repository.list(page, size, search.strip().toLowerCase(Locale.ROOT), genre.strip(),movies);
    }
    public AdminMovies.Movie details(String id) {
        return repository.details(id).orElseThrow(AdminMovies.MissingMovie::new);
    }
    public List<AdminMovies.Genre> genres() { return repository.genres(); }
}
