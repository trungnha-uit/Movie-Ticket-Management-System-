package com.se113.movie_ticket_ms.modules.booking.application;

import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ArchiveLookup {
    private final JdbcTemplate jdbc;

    public ArchiveLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Index(UUID bookingId, String state) {}
    public record Request(UUID id, UUID bookingId, Instant requestedAt, Instant dueAt, Instant fulfilledAt) {}

    @Transactional(readOnly = true)
    public Index index(UUID booking) {
        return jdbc.query("""
            select case when a.state='VERIFIED' and
                t.last_business_activity_at is distinct from (p.manifest->>'lastBusinessActivityAt')::timestamptz
                then 'PRIMARY' else coalesce(a.state, 'PRIMARY') end
            from movie_app.bookings b
            left join movie_app.transaction_retention t on t.booking_id=b.id
            left join movie_app.transaction_archive_index a on a.booking_id=b.id
            left join movie_app.archive_packages p on p.id=a.package_id where b.id=?
            """, (rs, row) -> new Index(booking, rs.getString(1)), booking).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking reference not found."));
    }

    @Transactional
    public Request request(UUID actor, UUID booking, UUID key) {
        var indexed = index(booking);
        if (!"VERIFIED".equals(indexed.state()) && !"ARCHIVED".equals(indexed.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Verified archive details are not available.");
        }
        jdbc.update("""
            insert into movie_app.archive_retrieval_requests(id, booking_id, requested_by)
            values (?, ?, ?) on conflict (id) do nothing
            """, key, booking, actor);
        return jdbc.query("""
            select id, booking_id, requested_at, due_at, fulfilled_at
            from movie_app.archive_retrieval_requests where id=? and booking_id=? and requested_by=?
            """, (rs, row) -> {
                var fulfilled = rs.getTimestamp("fulfilled_at");
                return new Request(key, booking, rs.getTimestamp("requested_at").toInstant(),
                    rs.getTimestamp("due_at").toInstant(), fulfilled == null ? null : fulfilled.toInstant());
            }, key, booking, actor).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "This request ID belongs to another retrieval."));
    }
}
