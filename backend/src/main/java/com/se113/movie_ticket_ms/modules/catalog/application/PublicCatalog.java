package com.se113.movie_ticket_ms.modules.catalog.application;

import com.se113.movie_ticket_ms.modules.catalog.infrastructure.PublicCatalogRepository;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class PublicCatalog {
    private final PublicCatalogRepository repository;
    public PublicCatalog(PublicCatalogRepository repository) { this.repository = repository; }
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public AdminMovies.Page list(int page, int size, String search, String genre) {
        if (page<0 || size<1 || size>100 || search.length()>200 || genre.length()>80)
            throw new AdminMovies.InvalidMovie("Choose a valid page, size (1-100), search and genre.");
        return repository.list(page, size, search.strip().toLowerCase(Locale.ROOT), genre.strip());
    }
    public AdminMovies.Movie details(String id) {
        return repository.details(id).orElseThrow(AdminMovies.MissingMovie::new);
    }
    public List<AdminMovies.Genre> genres() { return repository.genres(); }
}
