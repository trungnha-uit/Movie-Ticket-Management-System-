package com.se113.movie_ticket_ms.modules.ticketvalidation.infrastructure;

import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CheckInRepository {
    private final JdbcTemplate jdbc;

    public CheckInRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record CheckIn(UUID requestId, UUID ticketId, String result, int admittedCount,
        Integer remainingAdmissions, Instant processedAt, boolean firstAdmission) {}

    public Instant now() {
        return jdbc.queryForObject("select clock_timestamp()", java.sql.Timestamp.class).toInstant();
    }

    public CheckIn confirm(UUID request, String hash, UUID staff, UUID showtime, int count) {
        return jdbc.queryForObject("select * from movie_app.check_in_ticket(?, ?, ?, ?, ?)", (rs, row) -> {
            String result = rs.getString("result");
            boolean accepted = "ACCEPTED".equals(result);
            return new CheckIn(rs.getObject("request_id", UUID.class),
                accepted ? rs.getObject("ticket_id", UUID.class) : null, result, rs.getInt("admitted_count"),
                rs.getObject("remaining_after", Integer.class), rs.getTimestamp("scanned_at").toInstant(), rs.getBoolean("first_admission"));
        }, request, hash, staff, showtime, count);
    }
}
