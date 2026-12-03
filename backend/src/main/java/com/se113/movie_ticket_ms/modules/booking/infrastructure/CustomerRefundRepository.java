package com.se113.movie_ticket_ms.modules.booking.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CustomerRefundRepository {
    private final JdbcTemplate jdbc;

    public CustomerRefundRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Request(UUID id, UUID bookingId, UUID customerId, String reason, BigDecimal amount, String currency,
        String status, List<UUID> seatIds, Instant requestedAt, UUID decidedBy, Instant decidedAt,
        String decisionReason, Instant completedAt, long version) {}
    public record Candidate(UUID id, BigDecimal unitPrice) {}

    private static final String PROJECTION = """
        select q.*, array(select s.seat_id from movie_app.refund_request_seats s
                where s.refund_request_id=q.id order by s.seat_id) seat_ids,
            (select max(a.id) from movie_app.refund_decision_audit a where a.refund_request_id=q.id) version
        from movie_app.refund_requests q
        """;

    public UUID create(UUID customer, UUID booking, UUID key, List<UUID> seats, String reason) {
        return jdbc.queryForObject("select movie_app.request_customer_refund(?,?,?,cast(? as uuid[]),?)",
            UUID.class,customer,booking,key,"{"+String.join(",",seats.stream().map(UUID::toString).toList())+"}",reason);
    }

    public Optional<Request> read(UUID request) {
        return jdbc.query(PROJECTION + " where q.id=?",this::map,request).stream().findFirst();
    }

    public Optional<Request> byDecisionKey(UUID key) {
        return jdbc.query(PROJECTION + " where q.decision_request_id=?",this::map,key).stream().findFirst();
    }

    public long submittedVersion(UUID request) {
        return jdbc.queryForObject("select min(id) from movie_app.refund_decision_audit where refund_request_id=?",
            Long.class,request);
    }

    public void lockDecisionKey(UUID key) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?::text,962))",Object.class,key.toString());
    }

    public List<Request> list(UUID customer, String status, int page) {
        if (customer != null)
            return jdbc.query(PROJECTION + " where q.customer_id=? order by q.requested_at desc,q.id desc limit 26 offset ?",
                this::map,customer,25L*page);
        if (status == null)
            return jdbc.query(PROJECTION + " order by q.requested_at desc,q.id desc limit 26 offset ?",this::map,25L*page);
        return jdbc.query(PROJECTION + " where q.status=? order by q.requested_at desc,q.id desc limit 26 offset ?",
            this::map,status,25L*page);
    }

    public List<Candidate> candidates(UUID booking) {
        return jdbc.query("""
            select seat_id,unit_price from movie_app.booking_seats bs where booking_id=?
            and not exists(select 1 from movie_app.refund_request_seats rs where rs.booking_id=bs.booking_id
                and rs.seat_id=bs.seat_id and rs.rights_state in ('BLOCKED','REFUNDED'))
            order by seat_id
            """,(rs,row)->new Candidate(rs.getObject(1,UUID.class),rs.getBigDecimal(2)),booking);
    }

    public void decide(UUID request, UUID admin, UUID key, String state, String reason) {
        jdbc.update("""
            update movie_app.refund_requests set status=?, decided_by=?, decision_request_id=?,decision_reason=?
            where id=?
            """,state,admin,key,reason,request);
    }

    public void status(UUID request, String state) {
        jdbc.update("update movie_app.refund_requests set status=? where id=? and status<>?",state,request,state);
    }

    public void safelyClose(UUID request, String evidence) {
        jdbc.update("""
            update movie_app.refund_requests set status='CLOSED_FAILED',closure_reason='Provider confirmed final failure',
                safe_closure_evidence=cast(? as jsonb) where id=?
            """,evidence,request);
    }

    public List<UUID> pending(UUID after) {
        return jdbc.query("""
            select id from movie_app.refund_requests where status in ('APPROVED','PROCESSING','UNCERTAIN')
            and (cast(? as uuid) is null or id>?) order by id limit 25
            """,(rs,row)->rs.getObject(1,UUID.class),after,after);
    }

    private Request map(ResultSet rs, int row) throws SQLException {
        return new Request(rs.getObject("id",UUID.class),rs.getObject("booking_id",UUID.class),
            rs.getObject("customer_id",UUID.class),rs.getString("reason"),rs.getBigDecimal("amount"),
            rs.getString("currency"),rs.getString("status"),Arrays.asList((UUID[])rs.getArray("seat_ids").getArray()),
            instant(rs,"requested_at"),rs.getObject("decided_by",UUID.class),instant(rs,"decided_at"),
            rs.getString("decision_reason"),instant(rs,"completed_at"),rs.getLong("version"));
    }

    private static Instant instant(ResultSet rs,String column) throws SQLException {
        var stamp=rs.getTimestamp(column);
        return stamp==null?null:stamp.toInstant();
    }
}
