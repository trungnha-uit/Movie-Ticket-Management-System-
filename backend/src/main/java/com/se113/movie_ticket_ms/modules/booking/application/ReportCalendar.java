package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.venue.application.VenueManagement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

@Service
public class ReportCalendar {
    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public enum Method { ALL, CASH, BANK_TRANSFER, CARD }
    public record Filters(LocalDate from, LocalDate through, UUID cinemaId, Method method, boolean includeTestPayments) {
        public Filters(LocalDate from, LocalDate through, UUID cinemaId, Method method) {
            this(from, through, cinemaId, method, false);
        }
    }
    public record Options(LocalDate firstOpening, String openingSource, LocalDate today,
                          List<VenueManagement.Cinema> cinemas, List<Method> methods, boolean testPayments) {}

    private final VenueManagement venues;
    private final LocalDate firstOpening;
    private final String openingSource;
    private final boolean testPayments;

    public ReportCalendar(VenueManagement venues,
                          @Value("${reporting.first-opening:}") String opening,
                          @Value("${reporting.opening-source:}") String source, Environment environment) {
        this.venues = venues;
        this.openingSource = source.strip();
        this.firstOpening = opening.isBlank() || openingSource.isEmpty() ? null : LocalDate.parse(opening.strip());
        this.testPayments = environment.acceptsProfiles(Profiles.of("local & !prod"));
    }

    public Options options() {
        return new Options(firstOpening, openingSource, LocalDate.now(ZONE), venues.cinemas(null), List.of(Method.values()), testPayments);
    }

    public boolean allowsTestPayments() { return testPayments; }

    public void requireTestDates(LocalDate from, LocalDate through) {
        if (!testPayments) throw new IllegalArgumentException("Test payments are available in local development.");
        if (from.isAfter(through) || through.isAfter(LocalDate.now(ZONE))) {
            throw new IllegalArgumentException("Choose an ordered date range through today in Vietnam.");
        }
    }

    public void requireDates(LocalDate from, LocalDate through) {
        if (firstOpening == null) throw new IllegalStateException("The first Cinema opening date and its source must be configured.");
        if (from == null || through == null || from.isAfter(through) || from.isBefore(firstOpening)
                || through.isAfter(LocalDate.now(ZONE))) {
            throw new IllegalArgumentException("Choose an ordered date range from the first Cinema opening through today in Vietnam.");
        }
    }

    public void requireCinema(UUID cinema) {
        if (cinema != null && venues.cinemas(null).stream().noneMatch(item -> item.id().equals(cinema))) {
            throw new IllegalArgumentException("Choose an existing Cinema.");
        }
    }
}
