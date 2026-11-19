package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.BookingSettings;
import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.shared.api.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.Set;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/admin/settings")
@PreAuthorize("hasRole('ADMIN')")
public class BookingSettingsController {
    private final BookingSettings settings;
    public BookingSettingsController(BookingSettings settings) { this.settings = settings; }

    @GetMapping
    public ResponseEntity<BookingSettings.Version> current() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(settings.current());
    }

    @PutMapping
    public ResponseEntity<BookingSettings.Version> change(@AuthenticationPrincipal AccountIdentity actor,
            @RequestBody JsonNode input) {
        var keys = Set.of("expectedVersion", "maxSeats", "holdMinutes", "bufferMinutes", "refundMinutes");
        if (!input.isObject() || input.size() != keys.size()
                || !keys.stream().allMatch(input::has)) throw new IllegalArgumentException();
        var version = input.get("expectedVersion");
        if (!version.isIntegralNumber() || !version.canConvertToLong() || version.longValue() < 1)
            throw new IllegalArgumentException();
        if (actor == null) throw new org.springframework.security.access.AccessDeniedException("Application principal required");
        var values = new BookingSettings.Values(integer(input, "maxSeats"), integer(input, "holdMinutes"),
            integer(input, "bufferMinutes"), integer(input, "refundMinutes"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(settings.change(actor.accountId(), version.longValue(), values));
    }

    private static int integer(JsonNode input, String name) {
        var value = input.get(name);
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < 1)
            throw new IllegalArgumentException();
        return value.intValue();
    }

    @ExceptionHandler(BookingSettings.Conflict.class)
    ResponseEntity<?> conflict(BookingSettings.Conflict ex, HttpServletRequest request) {
        return ResponseEntity.status(409).cacheControl(CacheControl.noStore())
            .body(Map.of("code", "SETTINGS_CONFLICT", "message", ex.getMessage(), "requestId", RequestCorrelation.id(request)));
    }

    @ExceptionHandler({IllegalArgumentException.class, org.springframework.http.converter.HttpMessageNotReadableException.class})
    ResponseEntity<?> invalid(HttpServletRequest request) {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(Map.of("code", "INVALID_SETTINGS",
            "message", "Submit all four positive whole-number settings (1–2147483647) and the current version.", "requestId", RequestCorrelation.id(request)));
    }

    @ExceptionHandler({org.springframework.dao.DataAccessResourceFailureException.class, org.springframework.dao.TransientDataAccessException.class})
    ResponseEntity<?> unavailable(HttpServletRequest request) {
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).body(Map.of("code", "SETTINGS_UNAVAILABLE",
            "message", "Settings are temporarily unavailable. Reload the current settings before trying again.", "requestId", RequestCorrelation.id(request)));
    }
}
