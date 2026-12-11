package com.se113.movie_ticket_ms.modules.payment.application;

import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.util.List;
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
    public record TestFact(Fact source, UUID cinemaId, String environment, String kind, BigDecimal amount, OffsetDateTime recordedAt) {}

    private final NamedParameterJdbcTemplate jdbc;

    public ReportingPayments(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, Fact> actualFacts(Collection<UUID> ids) {
        var facts = new HashMap<UUID, Fact>();
        var sources = java.util.List.copyOf(ids);
        for (int start = 0; start < sources.size(); start += 1000) {
            jdbc.query("""
                select id, booking_id, payment_method, occurred_at, verified_at, evidence_id
                from movie_app.actual_financial_sources where id in (:ids)
                """, Map.of("ids", sources.subList(start, Math.min(start + 1000, sources.size()))), (rs, row) ->
                new Fact(rs.getObject("id", UUID.class), rs.getObject("booking_id", UUID.class),
                    rs.getString("payment_method"), rs.getObject("occurred_at", OffsetDateTime.class),
                    rs.getObject("verified_at", OffsetDateTime.class), rs.getObject("evidence_id", UUID.class)))
                .forEach(fact -> facts.put(fact.id(), fact));
        }
        return facts;
    }

    public List<TestFact> testFacts(OffsetDateTime from, OffsetDateTime end, UUID cinema) {
        var params = new HashMap<String, Object>(Map.of("from", from, "end", end));
        String venue = "";
        if (cinema != null) {
            params.put("cinema", cinema);
            venue = " and cinema_id = :cinema";
        }
        return jdbc.query("""
            select id, booking_id, cinema_id, kind, environment, payment_method, amount_vnd, occurred_at, verified_at, recorded_at,
                coalesce(cash_receipt_id, reversal_id, payment_event_id) as evidence_id
            from movie_app.financial_events
            where environment in ('TEST', 'SANDBOX') and occurred_at >= :from and occurred_at < :end
            """ + venue + " order by occurred_at, id", params,
            (rs, row) -> new TestFact(new Fact(rs.getObject("id", UUID.class), rs.getObject("booking_id", UUID.class),
                rs.getString("payment_method"), rs.getObject("occurred_at", OffsetDateTime.class),
                rs.getObject("verified_at", OffsetDateTime.class), rs.getObject("evidence_id", UUID.class)),
                rs.getObject("cinema_id", UUID.class), rs.getString("environment"), rs.getString("kind"),
                rs.getBigDecimal("amount_vnd"), rs.getObject("recorded_at", OffsetDateTime.class)));
    }
}
