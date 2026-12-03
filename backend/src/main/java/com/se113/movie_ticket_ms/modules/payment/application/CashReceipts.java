package com.se113.movie_ticket_ms.modules.payment.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CashReceipts {
    private final JdbcTemplate jdbc;
    private final String environment;

    public CashReceipts(JdbcTemplate jdbc, Environment configuration) {
        this.jdbc = jdbc;
        this.environment = configuration.acceptsProfiles(Profiles.of("prod")) ? "LIVE" : "TEST";
    }

    public record Receipt(UUID id, UUID bookingId, UUID staffId, UUID requestId,
        BigDecimal amount, String currency, Instant collectedAt) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Receipt> byKey(UUID key) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?::text,8246))", Object.class, key.toString());
        return jdbc.query("""
            select * from movie_app.cash_receipts where request_id=?
            """, this::receipt, key).stream().findFirst();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Receipt collect(UUID booking, UUID staff, UUID key, BigDecimal amount, String currency, UUID cinema) {
        var receipt = jdbc.queryForObject("""
            insert into movie_app.cash_receipts(booking_id,staff_id,request_id,amount,currency,environment)
            values(?,?,?,?,?,?) returning *
            """, this::receipt, booking, staff, key, amount, currency, environment);
        jdbc.update("""
            insert into movie_app.financial_events(booking_id,cinema_id,kind,cash_receipt_id,amount_vnd,
                payment_method,environment,occurred_at,verified_at)
            values(?,?,'COLLECTION',?,?,'CASH',?,?,?)
            """, booking, cinema, receipt.id(), amount, environment,
            java.sql.Timestamp.from(receipt.collectedAt()), java.sql.Timestamp.from(receipt.collectedAt()));
        return receipt;
    }

    private Receipt receipt(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Receipt(rs.getObject("id",UUID.class),rs.getObject("booking_id",UUID.class),
            rs.getObject("staff_id",UUID.class),rs.getObject("request_id",UUID.class),
            rs.getBigDecimal("amount"),rs.getString("currency"),rs.getTimestamp("collected_at").toInstant());
    }
}
