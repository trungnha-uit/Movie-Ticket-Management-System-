package com.se113.movie_ticket_ms.modules.booking.infrastructure;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AdminBookingRepository {
    public record Totals(long bookings, BigDecimal revenue) {}
    public record Day(LocalDate date, BigDecimal revenue) {}
    public record Recent(UUID id, UUID customerId, UUID showtimeId, Instant createdAt,
        int seats, BigDecimal amount, String currency, String status, String buyerName) {}
    private final JdbcTemplate jdbc;
    public AdminBookingRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public Instant now() { return jdbc.queryForObject("select clock_timestamp()", Timestamp.class).toInstant(); }
    public long count() { return jdbc.queryForObject("select count(*) from movie_app.bookings", Long.class); }
    public java.util.Map<UUID,Long> capturedVersions(java.util.Collection<UUID> ids){
        var result=new java.util.HashMap<UUID,Long>();
        if(!ids.isEmpty())new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(jdbc).query(
            "select booking_id,version from movie_app.booking_screening_revisions where booking_id in (:ids)",java.util.Map.of("ids",ids),
            (org.springframework.jdbc.core.RowCallbackHandler)rs->result.put(rs.getObject("booking_id",UUID.class),rs.getLong("version")));
        return result;
    }
    public List<Recent> list(int size, long offset) {
        return jdbc.query("""
            select id, customer_id, showtime_id, created_at, seat_count, total_amount, currency, status, buyer_name
            from movie_app.bookings order by created_at desc, id desc limit ? offset ?
            """, (rs, n) -> new Recent(rs.getObject("id", UUID.class), rs.getObject("customer_id", UUID.class),
                rs.getObject("showtime_id", UUID.class), rs.getTimestamp("created_at").toInstant(), rs.getInt("seat_count"),
                rs.getBigDecimal("total_amount"), rs.getString("currency"), rs.getString("status"), rs.getString("buyer_name")), size, offset);
    }
    public Totals totals(Instant start, Instant end) {
        return jdbc.queryForObject("""
            select count(distinct f.booking_id) filter (where r.component='COLLECTION'), coalesce(sum(r.amount_vnd), 0)
            from movie_app.report_allocations r
            join movie_app.actual_financial_sources f on f.id=r.financial_event_id
            where r.report_kind='BM22' and r.effective_on >= ? and r.effective_on < ?
            """, (rs, row) -> new Totals(rs.getLong(1), rs.getBigDecimal(2)), vietnamDate(start), vietnamDate(end));
    }

    public List<Day> revenue(Instant start, Instant end) {
        return jdbc.query("""
            select effective_on, sum(amount_vnd) as revenue
            from movie_app.report_allocations
            where report_kind='BM22' and effective_on >= ? and effective_on < ?
            group by effective_on order by effective_on
            """, (rs, n) -> new Day(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2)),
            vietnamDate(start), vietnamDate(end));
    }

    private static LocalDate vietnamDate(Instant instant) {
        return instant.atZone(com.se113.movie_ticket_ms.modules.booking.application.ReportCalendar.ZONE).toLocalDate();
    }

    public List<Recent> recent(Instant start, Instant end) {
        return jdbc.query("""
            select id, customer_id, showtime_id, created_at, seat_count, total_amount, currency, status, buyer_name
            from movie_app.bookings where created_at >= ? and created_at < ? order by created_at desc, id desc limit 8
            """, (rs, n) -> new Recent(rs.getObject("id", UUID.class), rs.getObject("customer_id", UUID.class),
                rs.getObject("showtime_id", UUID.class), rs.getTimestamp("created_at").toInstant(), rs.getInt("seat_count"),
                rs.getBigDecimal("total_amount"), rs.getString("currency"), rs.getString("status"), rs.getString("buyer_name")),
            Timestamp.from(start), Timestamp.from(end));
    }
}
