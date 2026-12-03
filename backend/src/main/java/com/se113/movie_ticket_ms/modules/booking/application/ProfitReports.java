package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.payment.application.ReportingPayments;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfitReports {
    private static final List<String> REQUIRED = List.of("B", "D", "E", "G1", "G2", "G3", "G4");

    public record Input(UUID id, UUID cinemaId, String sourceKey, int revision, String component, BigDecimal amountVnd,
                        LocalDate occurredOn, String reference, UUID recordedBy, OffsetDateTime recordedAt) {}
    public record Change(String sourceKey, int expectedRevision, String component, BigDecimal amountVnd,
                         LocalDate occurredOn, String reference) {}
    public record Profit(UUID cinemaId, YearMonth month, Map<String, BigDecimal> totals, List<String> missing,
                         List<Input> history, List<BookingReports.Allocation> allocations,
                         Map<UUID, ReportingPayments.Fact> financialSources, List<BookingReports.Snapshot> snapshots) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final BookingReports reports;
    private final ReportCalendar calendar;
    private final ReportingPayments payments;

    public ProfitReports(NamedParameterJdbcTemplate jdbc, BookingReports reports, ReportCalendar calendar,
                         ReportingPayments payments) {
        this.jdbc = jdbc;
        this.reports = reports;
        this.calendar = calendar;
        this.payments = payments;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Profit profit(UUID cinema, YearMonth month) {
        requireMonth(cinema, month);
        var scope = cinema == null ? calendar.options().cinemas().stream().map(item -> item.id()).toList() : List.of(cinema);
        var allocations = reports.allocations("BM23", cinema, month.atDay(1), month.atEndOfMonth());
        var history = scope.isEmpty() ? List.<Input>of() : inputs("""
            cinema_id in (:scope) and ((occurred_on between :from and :through)
                or id in (select external_input_id from movie_app.report_allocations
                    where report_kind = 'BM23' and cinema_id in (:scope) and recognition_month = :from))
            and not exists (select 1 from movie_app.report_snapshots snap
                where snap.report_kind = 'BM23' and snap.month = :from
                  and snap.cinema_id = external_report_inputs.cinema_id and snap.cutoff < external_report_inputs.recorded_at)
            """, Map.of("scope", scope, "from", month.atDay(1), "through", month.atEndOfMonth()));
        var missing = REQUIRED.stream().filter(component -> scope.isEmpty() || scope.stream().anyMatch(venue ->
            history.stream().noneMatch(input -> input.cinemaId().equals(venue) && input.component().equals(component)
                && YearMonth.from(input.occurredOn()).equals(month)))).toList();
        var totals = new LinkedHashMap<String, BigDecimal>();
        totals.put("A", BigDecimal.ZERO);
        REQUIRED.stream().filter(component -> !missing.contains(component))
            .forEach(component -> totals.put(component, BigDecimal.ZERO));
        allocations.forEach(line -> totals.computeIfPresent(line.component(), (key, value) -> value.add(line.amountVnd())));
        if (totals.containsKey("B")) totals.put("C", totals.get("A").add(totals.get("B")));
        if (totals.keySet().containsAll(List.of("C", "D", "E"))) {
            totals.put("F", totals.get("C").subtract(totals.get("D")).subtract(totals.get("E")));
        }
        var overhead = List.of("G1", "G2", "G3", "G4");
        if (totals.keySet().containsAll(overhead)) totals.put("G", overhead.stream().map(totals::get).reduce(BigDecimal.ZERO, BigDecimal::add));
        if (totals.keySet().containsAll(List.of("F", "G"))) totals.put("I", totals.get("F").subtract(totals.get("G")));
        var snapshots = reports.snapshots("BM23", cinema, month.atDay(1), month.atDay(1));
        if (cinema != null && !snapshots.isEmpty()) {
            totals.putAll(snapshots.getFirst().results());
        }
        return new Profit(cinema, month, totals, missing, history, allocations,
            payments.actualFacts(allocations.stream().map(BookingReports.Allocation::financialId).filter(Objects::nonNull).toList()),
            snapshots);
    }

    @Transactional(readOnly = true)
    public List<Input> currentInputs(UUID cinema, YearMonth month) {
        if (cinema == null) throw new IllegalArgumentException("Choose a Cinema.");
        requireMonth(cinema, month);
        return inputs("cinema_id = :cinema and occurred_on between :from and :through",
            Map.of("cinema", cinema, "from", month.atDay(1), "through", month.atEndOfMonth()));
    }

    @Transactional
    public Input save(UUID actor, UUID cinema, Change change) {
        if (cinema == null || change.occurredOn() == null) throw new IllegalArgumentException("Provide the source date.");
        requireMonth(cinema, YearMonth.from(change.occurredOn()));
        calendar.requireDates(change.occurredOn(), change.occurredOn());
        var key = requiredText(change.sourceKey(), 120, "source key");
        var reference = requiredText(change.reference(), 500, "source reference");
        var amount = change.amountVnd();
        if ((change.component() == null || !REQUIRED.contains(change.component())) || amount == null || amount.stripTrailingZeros().scale() > 2
                || amount.abs().compareTo(new BigDecimal("1000000000000")) >= 0
                || (!"B".equals(change.component()) && amount.signum() < 0)
                || change.expectedRevision() < 0) {
            throw new IllegalArgumentException("Choose a valid input and VND amount. Costs must be nonnegative.");
        }

        reports.lockPeriods();
        var prior = inputs("cinema_id = :cinema and source_key = :key",
            Map.of("cinema", cinema, "key", key)).stream().findFirst().orElse(null);
        int revision = prior == null ? 0 : prior.revision();
        if (prior != null && (!prior.component().equals(change.component()) || !prior.occurredOn().equals(change.occurredOn()))) {
            throw new IllegalStateException("A source key retains its original component and date.");
        }
        if (prior != null && prior.amountVnd().compareTo(amount) == 0 && prior.reference().equals(reference)
                && (revision == change.expectedRevision()
                    || ((long) revision == 1L + change.expectedRevision() && prior.recordedBy().equals(actor)))) return prior;
        if (revision != change.expectedRevision()) throw new IllegalStateException("The input changed. Reload its latest revision.");
        var params = new HashMap<String, Object>(Map.of(
            "cinema", cinema, "key", key, "revision", revision + 1, "component", change.component(), "amount", amount,
            "date", change.occurredOn(), "reference", reference, "actor", actor));
        params.put("prior", prior == null ? null : prior.id());
        var id = jdbc.queryForObject("""
            insert into movie_app.external_report_inputs
                (cinema_id, source_key, revision, supersedes_id, component, amount_vnd, occurred_on, source_reference, recorded_by)
            values (:cinema, :key, :revision, cast(:prior as uuid), :component, :amount, :date, :reference, :actor)
            returning id
            """, params, UUID.class);
        return inputs("id = :id", Map.of("id", id)).getFirst();
    }

    void requireMonth(UUID cinema, YearMonth month) {
        if (month == null || !month.isBefore(YearMonth.now(ReportCalendar.ZONE))) {
            throw new IllegalArgumentException("Choose an existing Cinema and an ended month.");
        }
        calendar.requireCinema(cinema);
        calendar.requireDates(month.atEndOfMonth(), month.atEndOfMonth());
    }

    private List<Input> inputs(String predicate, Map<String, ?> params) {
        return jdbc.query("select * from movie_app.external_report_inputs where " + predicate
            + " order by revision desc, id", params, (rs, row) ->
            new Input(rs.getObject("id", UUID.class), rs.getObject("cinema_id", UUID.class), rs.getString("source_key"), rs.getInt("revision"),
                rs.getString("component"), rs.getBigDecimal("amount_vnd"), rs.getObject("occurred_on", LocalDate.class),
                rs.getString("source_reference"), rs.getObject("recorded_by", UUID.class),
                rs.getObject("recorded_at", OffsetDateTime.class)));
    }

    private static String requiredText(String text, int max, String name) {
        if (text == null || text.isBlank() || text.strip().length() > max) {
            throw new IllegalArgumentException("Provide a " + name + " of up to " + max + " characters.");
        }
        return text.strip();
    }
}
