package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.venue.application.VenueManagement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ReportCalendar {
    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public enum Method { ALL, CASH, BANK_TRANSFER, CARD }
    public record Filters(LocalDate from, LocalDate through, UUID cinemaId, Method method) {}
    public record Options(LocalDate firstOpening, String openingSource, LocalDate today,
                          List<VenueManagement.Cinema> cinemas, List<Method> methods) {}

    private final VenueManagement venues;
    private final LocalDate firstOpening;
    private final String openingSource;

    public ReportCalendar(VenueManagement venues,
                          @Value("${reporting.first-opening:}") String opening,
                          @Value("${reporting.opening-source:}") String source) {
        this.venues = venues;
        this.openingSource = source.strip();
        this.firstOpening = opening.isBlank() || openingSource.isEmpty() ? null : LocalDate.parse(opening.strip());
    }

    public Options options() {
        return new Options(firstOpening, openingSource, LocalDate.now(ZONE), venues.cinemas(null), List.of(Method.values()));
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

