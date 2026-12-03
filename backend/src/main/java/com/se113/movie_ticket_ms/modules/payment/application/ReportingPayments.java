package com.se113.movie_ticket_ms.modules.payment.application;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Immutable verified money evidence for report allocations. */
@Service
public class ReportingPayments {
    public record Fact(UUID id, UUID bookingId, String method, OffsetDateTime occurredAt,
                       OffsetDateTime verifiedAt, UUID evidenceId) {}

    private final NamedParameterJdbcTemplate jdbc;

    public ReportingPayments(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, Fact> actualFacts(Collection<UUID> ids) {
        var facts = new HashMap<UUID, Fact>();
        var sources = java.util.List.copyOf(ids);
        for (int start = 0; start < sources.size(); start += 1000) {
            jdbc.query("""
                select id, booking_id, payment_method, occurred_at, verified_at,
                       coalesce(cash_receipt_id, reversal_id, payment_event_id) evidence_id
                from movie_app.financial_events
                where id in (:ids) and environment = 'LIVE' and payment_method <> 'FAKE'
                """, Map.of("ids", sources.subList(start, Math.min(start + 1000, sources.size()))), (rs, row) ->
                new Fact(rs.getObject("id", UUID.class), rs.getObject("booking_id", UUID.class),
                    rs.getString("payment_method"), rs.getObject("occurred_at", OffsetDateTime.class),
                    rs.getObject("verified_at", OffsetDateTime.class), rs.getObject("evidence_id", UUID.class)))
                .forEach(fact -> facts.put(fact.id(), fact));
        }
        return facts;
    }
}

