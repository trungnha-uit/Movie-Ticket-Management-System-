package com.se113.movie_ticket_ms.modules.identity.infrastructure;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StaffCinemaRepository {
    private final JdbcTemplate jdbc;

    public StaffCinemaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> assignedCinema(UUID staffId, boolean lock) {
        String sql = "select cinema_id from movie_app.staff_cinema_assignments where staff_id = ?";
        return jdbc.query(sql + (lock ? " for share" : ""),
            (rs, row) -> rs.getObject("cinema_id", UUID.class), staffId).stream().findFirst();
    }
}
