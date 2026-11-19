package com.se113.movie_ticket_ms.modules.booking.application;

import com.se113.movie_ticket_ms.modules.booking.infrastructure.BookingSettingsRepository;
import java.time.Instant;
import java.time.DateTimeException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public settings contract. Creation callers keep capture() in their outer transaction. */
@Service
public class BookingSettings {
    private final BookingSettingsRepository repository;
    public BookingSettings(BookingSettingsRepository repository) { this.repository = repository; }

    public record Values(int maxSeats, int holdMinutes, int bufferMinutes, int refundMinutes) {
        public Values {
            if (maxSeats < 1 || holdMinutes < 1 || bufferMinutes < 1 || refundMinutes < 1)
                throw new IllegalArgumentException("All four settings must be positive int32 integers.");
        }
    }
    public record Version(long version, int maxSeats, int holdMinutes, int bufferMinutes,
            int refundMinutes, Instant changedAt, UUID changedBy) {}

    @Transactional(readOnly = true)
    public Version current() { return repository.current(false); }

    @Transactional
    public Version capture() { return repository.current(true); }

    @Transactional
    public Version change(UUID admin, long expectedVersion, Values values) {
        if (admin == null || expectedVersion < 1) throw new IllegalArgumentException("An actor and positive version are required.");
        return repository.change(admin, expectedVersion, values);
    }

    /** Finite PostgreSQL timestamptz range, also enforced by SQL arithmetic. */
    public static Instant addMinutes(Instant time, int minutes) {
        if (minutes < 1) throw new IllegalArgumentException("Duration must be a positive int32 integer.");
        try {
            Instant result = time.plusSeconds(Math.multiplyExact((long) minutes, 60));
            if (result.isBefore(Instant.parse("-4712-01-01T00:00:00Z"))
                    || !result.isBefore(Instant.parse("+294277-01-01T00:00:00Z")))
                throw new DateTimeException("Outside PostgreSQL timestamp representation");
            return result;
        } catch (ArithmeticException | DateTimeException ex) {
            throw new IllegalArgumentException("The resulting time cannot be represented.", ex);
        }
    }

    public static class Conflict extends RuntimeException {
        public Conflict() { super("Settings changed. Reload the current version before saving again."); }
    }
}
