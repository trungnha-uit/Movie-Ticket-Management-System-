package com.se113.movie_ticket_ms.modules.scheduling.application;

import java.util.UUID;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Scheduling contract consumed while Catalog holds the Movie lock.
 * Persistence remains the final guard against concurrent Showtime creation.
 */
@Service
public class MovieSchedules {
    private final JdbcTemplate jdbc;
    public MovieSchedules(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public boolean hasFutureScreenings(UUID movie) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            select exists(select 1 from movie_app.showtimes
              where movie_id=? and starts_at>clock_timestamp() and status<>'REMOVED')
            """, Boolean.class, movie));
    }
    public List<UUID> moviesInHalls(List<UUID> halls) {
        if(halls.isEmpty()) return List.of();
        var named = new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(jdbc);
        return named.query("select distinct movie_id from movie_app.showtimes where hall_id in (:halls) and status<>'REMOVED'",
            java.util.Map.of("halls",halls),(rs,n)->rs.getObject(1,UUID.class));
    }
}
