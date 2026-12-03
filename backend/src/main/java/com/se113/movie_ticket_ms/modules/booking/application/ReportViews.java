package com.se113.movie_ticket_ms.modules.booking.application;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportViews {
    private static final int MAX_VIEWS = 32;
    private static final int LIFETIME_SECONDS = 900;

    public record View<T>(UUID id, int version, Instant cutoff, T report) {}
    record Saved(UUID actor, View<?> view, Map<UUID, String> cinemaNames, Instant expiresAt) {}

    private final BookingReports revenue;
    private final ProfitReports profit;
    private final ReportCalendar calendar;
    private final JdbcTemplate jdbc;
    private final Map<UUID, Saved> views = new LinkedHashMap<>();

    public ReportViews(BookingReports revenue, ProfitReports profit, ReportCalendar calendar, JdbcTemplate jdbc) {
        this.revenue = revenue;
        this.profit = profit;
        this.calendar = calendar;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public View<BookingReports.Revenue> revenue(UUID actor, ReportCalendar.Filters filters) {
        var cutoff = cutoff();
        return remember(actor, cutoff, revenue.revenue(filters));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public View<ProfitReports.Profit> profit(UUID actor, UUID cinema, YearMonth month) {
        var cutoff = cutoff();
        return remember(actor, cutoff, profit.profit(cinema, month));
    }

    private Instant cutoff() {
        return jdbc.queryForObject("select transaction_timestamp()",
            (rs, index) -> rs.getObject(1, OffsetDateTime.class).toInstant());
    }

    private <T> View<T> remember(UUID actor, Instant cutoff, T report) {
        var view = new View<>(UUID.randomUUID(), 1, cutoff, report);
        var cinemaNames = new LinkedHashMap<UUID, String>();
        calendar.options().cinemas().forEach(cinema -> cinemaNames.put(cinema.id(), cinema.name()));
        synchronized (views) {
            var now = Instant.now();
            views.values().removeIf(entry -> !entry.expiresAt().isAfter(now));
            if (views.size() >= MAX_VIEWS) views.remove(views.keySet().iterator().next());
            views.put(view.id(), new Saved(actor, view, Map.copyOf(cinemaNames), now.plusSeconds(LIFETIME_SECONDS)));
        }
        return view;
    }

    Saved retrieve(UUID actor, UUID id) {
        synchronized (views) {
            var saved = views.get(id);
            if (saved == null || !saved.actor().equals(actor) || !saved.expiresAt().isAfter(Instant.now())) {
                throw new IllegalStateException("This report view is unavailable. Run the report again before exporting.");
            }
            return saved;
        }
    }
}
