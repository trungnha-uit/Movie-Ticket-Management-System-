package com.se113.movie_ticket_ms.modules.catalog.infrastructure;

import com.se113.movie_ticket_ms.modules.catalog.application.AdminMovies;
import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PublicCatalogRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public PublicCatalogRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static final String FILTER = """
        where m.status='ACTIVE' and position(:q in lower(m.title || ' ' || m.slug))>0
        and (:genre='' or exists(select 1 from movie_app.movie_genres mg join movie_app.genres g on g.id=mg.genre_id
          where mg.movie_id=m.id and (g.slug=:genre or lower(g.name)=lower(:genre))))
        """;
    public AdminMovies.Page list(int page, int size, String search, String genre,List<UUID> movies) {
        if(movies!=null && movies.isEmpty()) return new AdminMovies.Page(List.of(),0,page,size);
        var params = new HashMap<String,Object>(Map.of("q", search, "genre", genre, "size", size, "offset", (long)page*size));
        String filter=FILTER;
        if(movies!=null) { filter+=" and m.id in (:movies)";params.put("movies",movies); }
        long total = jdbc.queryForObject("select count(*) from movie_app.movies m " + filter, params, Long.class);
        var items = jdbc.query(AdminMovieRepository.SELECT + filter + " order by lower(m.title),m.id limit :size offset :offset", params, AdminMovieRepository.MOVIE);
        return new AdminMovies.Page(items,total,page,size);
    }
    public Optional<AdminMovies.Movie> details(String id) {
        if (id.length()>200) return Optional.empty();
        return jdbc.query(AdminMovieRepository.SELECT + " where m.status='ACTIVE' and (m.id::text=:id or m.slug=:id)", Map.of("id",id), AdminMovieRepository.MOVIE).stream().findFirst();
    }
    public List<AdminMovies.Genre> genres() {
        return jdbc.query("""
            select g.name,g.slug from movie_app.genres g where exists
            (select 1 from movie_app.movie_genres mg join movie_app.movies m on m.id=mg.movie_id where mg.genre_id=g.id and m.status='ACTIVE')
            order by lower(g.name),g.id
            """, Map.of(), (rs,n) -> new AdminMovies.Genre(rs.getString(1),rs.getString(2)));
    }
}
