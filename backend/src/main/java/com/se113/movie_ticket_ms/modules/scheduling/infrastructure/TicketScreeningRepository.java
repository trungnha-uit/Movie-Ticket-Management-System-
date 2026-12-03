package com.se113.movie_ticket_ms.modules.scheduling.infrastructure;

import com.se113.movie_ticket_ms.modules.scheduling.application.TicketScreenings.Screening;
import com.se113.movie_ticket_ms.modules.scheduling.application.TicketScreenings.CheckInShowtime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TicketScreeningRepository {
    private final JdbcTemplate jdbc;
    public TicketScreeningRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public Screening get(UUID id) {
        return jdbc.queryForObject("select hall_id, starts_at from movie_app.showtimes where id = ?",
            (rs, n) -> new Screening(rs.getObject("hall_id", UUID.class), rs.getTimestamp("starts_at").toInstant()), id);
    }

    public Optional<CheckInShowtime> forCheckIn(UUID id) {
        return jdbc.query("select id, hall_id, movie_id, starts_at, status from movie_app.showtimes where id = ?",
            this::checkInShowtime, id).stream().findFirst();
    }

    public List<CheckInShowtime> forCheckIn(List<UUID> halls, Instant from, Instant through) {
        if (halls.isEmpty()) return List.of();
        return new NamedParameterJdbcTemplate(jdbc).query("""
            select id, hall_id, movie_id, starts_at, status from movie_app.showtimes
            where hall_id in (:halls) and status = 'PUBLISHED' and starts_at between :from and :through
            order by starts_at, id
            """, Map.of("halls", halls, "from", Timestamp.from(from), "through", Timestamp.from(through)),
            this::checkInShowtime);
    }

    private CheckInShowtime checkInShowtime(ResultSet rs, int row) throws SQLException {
        return new CheckInShowtime(rs.getObject("id", UUID.class), rs.getObject("hall_id", UUID.class),
            rs.getObject("movie_id", UUID.class), rs.getTimestamp("starts_at").toInstant(), "PUBLISHED".equals(rs.getString("status")));
    }
}
