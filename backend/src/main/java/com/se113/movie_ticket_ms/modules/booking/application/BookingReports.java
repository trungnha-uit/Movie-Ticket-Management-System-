package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.payment.application.ReportingPayments;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingReports {
    public record Allocation(UUID id, UUID cinemaId, UUID financialId, UUID inputId, String component,
                             LocalDate originalMonth, LocalDate recognitionMonth, LocalDate effectiveOn,
                             BigDecimal amountVnd, String adjustmentReason, OffsetDateTime recordedAt) {}
    public record Snapshot(UUID id, UUID cinemaId, LocalDate month, int version, OffsetDateTime cutoff, UUID closedBy, OffsetDateTime closedAt, Map<String, BigDecimal> results) {}
    public record RevenueLine(Allocation allocation, ReportingPayments.Fact source) {}
    public record Revenue(ReportCalendar.Filters filters, BigDecimal gross, BigDecimal refunds,
                          BigDecimal net, long paidOrders, BigDecimal average, List<RevenueLine> lines, List<Snapshot> snapshots) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final ReportCalendar calendar;
    private final ReportingPayments payments;
    private final tools.jackson.databind.json.JsonMapper jsonMapper = tools.jackson.databind.json.JsonMapper.builder()
        .enable(tools.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

    public BookingReports(NamedParameterJdbcTemplate jdbc, ReportCalendar calendar, ReportingPayments payments) {
        this.jdbc = jdbc;
        this.calendar = calendar;
        this.payments = payments;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Revenue revenue(ReportCalendar.Filters filters) {
        calendar.requireDates(filters.from(), filters.through());
        calendar.requireCinema(filters.cinemaId());
        var allocations = allocations("BM22", filters.cinemaId(), filters.from(), filters.through());
        var facts = payments.actualFacts(allocations.stream().map(Allocation::financialId).toList());
        var lines = new ArrayList<RevenueLine>();
        var bookings = new HashSet<UUID>();
        var gross = BigDecimal.ZERO;
        var refunds = BigDecimal.ZERO;
        for (var allocation : allocations) {
            var fact = Objects.requireNonNull(facts.get(allocation.financialId()), "Missing published financial source");
            if (filters.method() != ReportCalendar.Method.ALL && !fact.method().equals(filters.method().name())) continue;
            lines.add(new RevenueLine(allocation, fact));
            if (allocation.component().equals("COLLECTION")) {
                gross = gross.add(allocation.amountVnd());
                bookings.add(fact.bookingId());
            } else {
                refunds = refunds.subtract(allocation.amountVnd());
            }
        }
        var average = bookings.isEmpty() ? BigDecimal.ZERO
            : gross.divide(BigDecimal.valueOf(bookings.size()), 2, RoundingMode.HALF_UP);
        var snapshots = snapshots("BM22", filters.cinemaId(), YearMonth.from(filters.from()).atDay(1), filters.through());
        if (filters.cinemaId() != null && filters.method() == ReportCalendar.Method.ALL && snapshots.size() == 1
                && filters.from().equals(snapshots.getFirst().month())
                && filters.through().equals(YearMonth.from(filters.from()).atEndOfMonth())) {
            var saved = snapshots.getFirst().results();
            return new Revenue(filters, saved.get("gross"), saved.get("refunds"), saved.get("net"),
                saved.get("paid_orders").longValueExact(), saved.get("average_collected_order").setScale(2, RoundingMode.HALF_UP),
                lines, snapshots);
        }
        return new Revenue(filters, gross, refunds, gross.subtract(refunds), bookings.size(), average, lines, snapshots);
    }

    @Transactional
    public Snapshot close(UUID actor, UUID cinema, String kind, YearMonth month) {
        if (cinema == null || month == null || (!"BM22".equals(kind) && !"BM23".equals(kind))
                || !month.isBefore(YearMonth.now(ReportCalendar.ZONE))) {
            throw new IllegalArgumentException("Choose one Cinema, an ended month and a report type.");
        }
        calendar.requireCinema(cinema);
        var monthStart = month.atDay(1);
        calendar.requireDates(month.atEndOfMonth(), month.atEndOfMonth());
        var existing = snapshots(kind, cinema, monthStart, monthStart);
        if (!existing.isEmpty()) return existing.getFirst();
        jdbc.queryForObject("select movie_app.close_report_month(:actor, :cinema, :kind, :month)",
            Map.of("actor", actor, "cinema", cinema, "kind", kind, "month", monthStart), UUID.class);
        return snapshots(kind, cinema, monthStart, monthStart).getFirst();
    }

    List<Snapshot> snapshots(String kind, UUID cinema, LocalDate from, LocalDate through) {
        var params = new HashMap<String, Object>(Map.of("kind", kind, "from", from, "through", through));
        var sql = "select * from movie_app.report_snapshots where report_kind=:kind and month between :from and :through";
        if (cinema != null) {
            params.put("cinema", cinema);
            sql += " and cinema_id=:cinema";
        }
        return jdbc.query(sql + " order by month, cinema_id", params, (rs, row) -> {
            var json = jsonMapper.readTree(rs.getString("results"));
            var results = new LinkedHashMap<String, BigDecimal>();
            json.properties().forEach(entry -> {
                if (entry.getValue().isNumber()) results.put(entry.getKey(), entry.getValue().decimalValue());
            });
            return new Snapshot(rs.getObject("id", UUID.class), rs.getObject("cinema_id", UUID.class),
                rs.getObject("month", LocalDate.class), rs.getInt("version"),
                rs.getObject("cutoff", OffsetDateTime.class), rs.getObject("closed_by", UUID.class),
                rs.getObject("closed_at", OffsetDateTime.class), results);
        });
    }

    void lockPeriods() {
        for (var kind : List.of("BM22", "BM23")) {
            jdbc.query("select pg_advisory_xact_lock(hashtextextended(:key, 0))",
                Map.of("key", "reporting:" + kind), rs -> {});
        }
    }

    List<Allocation> allocations(String kind, UUID cinema, LocalDate from, LocalDate through) {
        var params = new HashMap<String, Object>(Map.of("kind", kind, "from", from, "through", through));
        var statement = """
            select * from movie_app.report_allocations
            where report_kind = :kind and effective_on between :from and :through
            """;
        if (cinema != null) {
            params.put("cinema", cinema);
            statement += " and cinema_id = :cinema";
        }
        return jdbc.query(statement + " order by effective_on, id", params, (rs, row) ->
            new Allocation(rs.getObject("id", UUID.class), rs.getObject("cinema_id", UUID.class),
                rs.getObject("financial_event_id", UUID.class), rs.getObject("external_input_id", UUID.class),
                rs.getString("component"), rs.getObject("original_month", LocalDate.class),
                rs.getObject("recognition_month", LocalDate.class), rs.getObject("effective_on", LocalDate.class),
                rs.getBigDecimal("amount_vnd"), rs.getString("adjustment_reason"),
                rs.getObject("recorded_at", OffsetDateTime.class)));
    }
}
