package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.AdminBookingRepository;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.AdminBookingRepository.Day;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.AdminBookingRepository.Totals;
import com.se113.movie_ticket_ms.modules.catalog.application.AdminCatalog;
import com.se113.movie_ticket_ms.modules.identity.application.AdminAccounts;
import com.se113.movie_ticket_ms.modules.scheduling.application.AdminScreenings;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import com.se113.movie_ticket_ms.modules.tickets.application.ReportingAdmissions;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Booking reporting composes module-owned read contracts; it never mutates business state. */
@Service
public class AdminDashboard {
    private final AdminBookingRepository bookings;
    private final AdminAccounts accounts;
    private final AdminCatalog catalog;
    private final AdminScreenings screenings;
    private final ReportingAdmissions admissions;
    private final BookingReports reports;
    public AdminDashboard(AdminBookingRepository bookings, AdminAccounts accounts, AdminCatalog catalog, AdminScreenings screenings,
                          ReportingAdmissions admissions, BookingReports reports) {
        this.admissions = admissions;
        this.reports = reports;
        this.bookings = bookings; this.accounts = accounts; this.catalog = catalog; this.screenings = screenings;
    }
    public record Recent(UUID id, String customer, String movie, Instant createdAt, int seats,
        BigDecimal amount, String currency, String status) {}
    public record Popular(UUID id, String title, String poster, String genre, long admissions) {}
    public record Genre(String name, long admissions) {}
    private record Period(Totals totals, List<Day> revenue) {}
    public record Overview(Instant generatedAt, LocalDate from, LocalDate through, long users, long activeMovies,
        Totals current, Totals previous, List<Day> revenue, List<Day> previousRevenue,
        List<Recent> recentBookings, List<Popular> topMovies, List<Genre> genres) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Overview overview(int days) {
        if (days != 7 && days != 30 && days != 90) throw new IllegalArgumentException("Choose 7, 30 or 90 days.");
        var now = bookings.now();
        var today = now.atZone(ReportCalendar.ZONE).toLocalDate();
        var first = today.minusDays(days - 1);
        var start = first.atStartOfDay(ReportCalendar.ZONE).toInstant();
        var end = today.plusDays(1).atStartOfDay(ReportCalendar.ZONE).toInstant();
        var previousStart = first.minusDays(days).atStartOfDay(ReportCalendar.ZONE).toInstant();
        var recent = bookings.recent(start, end);
        var admissionsByMovie = admissions.byMovie(start, end);
        Set<UUID> showtimeIds = new HashSet<>();
        recent.forEach(row -> showtimeIds.add(row.showtimeId()));
        var movieIds = screenings.movieIds(showtimeIds);
        Set<UUID> allMovies = new HashSet<>(movieIds.values());
        allMovies.addAll(admissionsByMovie.keySet());
        var movies = catalog.movies(allMovies);
        var names = accounts.names(recent.stream().map(row -> row.customerId()).filter(Objects::nonNull).distinct().toList());
        var popular = admissionsByMovie.entrySet().stream().filter(entry -> movies.containsKey(entry.getKey()))
            .map(entry -> {
                var movie = movies.get(entry.getKey());
                return new Popular(movie.id(), movie.title(), movie.poster(), movie.genre(), entry.getValue());
            }).sorted(Comparator.comparingLong(Popular::admissions).reversed().thenComparing(Popular::title)).toList();
        Map<String, Long> genres = new TreeMap<>();
        popular.forEach(movie -> genres.merge(movie.genre(), movie.admissions(), Long::sum));
        var rows = recent.stream().map(row -> new Recent(row.id(), row.customerId() == null ? row.buyerName() : names.getOrDefault(row.customerId(), "Customer"),
            Optional.ofNullable(movies.get(movieIds.get(row.showtimeId()))).map(AdminCatalog.Movie::title).orElse("Movie"),
            row.createdAt(), row.seats(), row.amount(), row.currency(), row.status())).toList();
        var current = period(start, end);
        var previous = period(previousStart, start);
        return new Overview(now, first, today, accounts.count(), catalog.activeCount(), current.totals(),
            previous.totals(), current.revenue(), previous.revenue(), rows,
            popular.stream().limit(5).toList(), genres.entrySet().stream().map(e -> new Genre(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingLong(Genre::admissions).reversed().thenComparing(Genre::name)).toList());
    }

    private Period period(Instant start, Instant end) {
        var from = start.atZone(ReportCalendar.ZONE).toLocalDate();
        var through = end.atZone(ReportCalendar.ZONE).toLocalDate().minusDays(1);
        return reports.localRevenue(from, through).map(report -> {
            Map<LocalDate, BigDecimal> daily = new TreeMap<>();
            report.lines().forEach(line -> daily.merge(line.allocation().effectiveOn(), line.allocation().amountVnd(), BigDecimal::add));
            var days = daily.entrySet().stream().map(entry -> new Day(entry.getKey(), entry.getValue())).toList();
            return new Period(new Totals(report.paidOrders(), report.net()), days);
        }).orElseGet(() -> new Period(bookings.totals(start, end), bookings.revenue(start, end)));
    }
}
