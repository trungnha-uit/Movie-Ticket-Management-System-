package com.se113.movie_ticket_ms.modules.catalog.application;

import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Catalog contract: Scheduling never reads Catalog tables itself. */
@Service
public class ScreeningMovies {
    public record Movie(UUID id,String title,int durationMinutes,String status) {}
    private final NamedParameterJdbcTemplate jdbc;
    public ScreeningMovies(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public Map<UUID,Movie> read(Collection<UUID> ids,boolean lock) {
        var result=new LinkedHashMap<UUID,Movie>();
        if(!ids.isEmpty())jdbc.query("select id,title,duration_minutes,status from movie_app.movies where id in (:ids) order by id"+(lock?" for update":""),
            Map.of("ids",ids),(org.springframework.jdbc.core.RowCallbackHandler)rs->{UUID id=rs.getObject("id",UUID.class);result.put(id,new Movie(id,rs.getString("title"),rs.getInt("duration_minutes"),rs.getString("status")));});
        return result;
    }
}
