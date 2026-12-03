package com.se113.movie_ticket_ms.modules.tickets.application;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;

/** Accepted, actual attendance, grouped by the purchased screening's Movie. */
@Service
public class ReportingAdmissions {
    private final JdbcTemplate jdbc;

    public ReportingAdmissions(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, Long> byMovie(Instant start, Instant end) {
        var counts = new LinkedHashMap<UUID, Long>();
        jdbc.query("""
            select movie_id, sum(admitted_count) as admissions
            from movie_app.actual_movie_admissions
            where scanned_at >= ? and scanned_at < ?
            group by movie_id
            """, (RowCallbackHandler) row -> counts.put(row.getObject("movie_id", UUID.class), row.getLong("admissions")),
            Timestamp.from(start), Timestamp.from(end));
        return counts;
    }
}
