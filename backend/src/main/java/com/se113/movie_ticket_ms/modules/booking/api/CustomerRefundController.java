package com.se113.movie_ticket_ms.modules.booking.api;

import com.se113.movie_ticket_ms.modules.booking.application.CustomerRefundProcessor;
import com.se113.movie_ticket_ms.modules.booking.application.CustomerRefunds;
import com.se113.movie_ticket_ms.modules.booking.application.SeatHolds;
import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.shared.api.ApiErrors;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class CustomerRefundController {
    private final CustomerRefunds refunds;
    private final CustomerRefundProcessor processor;

    public CustomerRefundController(CustomerRefunds refunds, CustomerRefundProcessor processor) {
        this.refunds=refunds; this.processor=processor;
    }

    public record Submit(List<UUID> seatIds, String reason) {}
    public record Decision(String decision, String reason, Long expectedVersion) {}
    public record ManualConfirmation(String reference, Instant occurredAt, Long expectedVersion) {}

    @GetMapping("/bookings/{booking}/refund-options")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<?> options(@PathVariable UUID booking, Authentication actor) {
        return ok(refunds.options(id(actor),booking));
    }

    @PostMapping("/bookings/{booking}/refund-requests")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<?> submit(@PathVariable UUID booking, @RequestHeader("Idempotency-Key") UUID key,
            @RequestBody Submit submit, Authentication actor) {
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore())
            .body(refunds.request(id(actor),booking,key,submit.seatIds(),submit.reason()));
    }

    @GetMapping("/refund-requests")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<?> mine(Authentication actor, @RequestParam(defaultValue="0") int page) {
        return ok(refunds.mine(id(actor),page));
    }

    @GetMapping("/admin/refund-requests")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> admin(@RequestParam(required=false) String status, @RequestParam(defaultValue="0") int page) {
        return ok(refunds.admin(status,page));
    }

    @PostMapping("/admin/refund-requests/{request}/decision")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> decision(@PathVariable UUID request, @RequestHeader("Idempotency-Key") UUID key,
            @RequestBody Decision decision, Authentication actor) {
        return ok(refunds.decide(id(actor),request,key,decision.decision(),decision.reason(),decision.expectedVersion()));
    }

    @GetMapping("/admin/refund-requests/{request}/manual-quote")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> manualQuote(@PathVariable UUID request) {
        return ok(processor.quote(request));
    }

    @PostMapping("/admin/refund-requests/{request}/confirm-manual")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> confirmManual(@PathVariable UUID request, @RequestHeader("Idempotency-Key") UUID key,
            @RequestBody ManualConfirmation input, Authentication actor) {
        return ok(processor.confirm(id(actor), request, key, input.expectedVersion(), input.reference(), input.occurredAt()));
    }

    private static UUID id(Authentication auth) { return ((AccountIdentity)auth.getPrincipal()).accountId(); }
    private static ResponseEntity<?> ok(Object value) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value); }

    @ExceptionHandler(SeatHolds.Invalid.class)
    ResponseEntity<?> invalid(SeatHolds.Invalid failure, HttpServletRequest request) {
        return ApiErrors.response(400,"INVALID_REFUND_REQUEST",failure.getMessage(),request);
    }

    @ExceptionHandler(SeatHolds.Missing.class)
    ResponseEntity<?> missing(HttpServletRequest request) {
        return ApiErrors.response(404,"REFUND_NOT_FOUND","Booking or refund request not found.",request);
    }

    @ExceptionHandler(SeatHolds.Conflict.class)
    ResponseEntity<?> conflict(SeatHolds.Conflict failure, HttpServletRequest request) {
        return ApiErrors.response(409,"REFUND_CONFLICT",failure.getMessage(),request);
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<?> data(DataAccessException failure, HttpServletRequest request) {
        String reason=failure.getMostSpecificCause().getMessage();
        if (failure.getMostSpecificCause() instanceof java.sql.SQLException duplicate && "23505".equals(duplicate.getSQLState())
            && reason!=null && (reason.contains("one_manual_refund_per_transfer") || reason.contains("payment_reversals_idempotency_key_key")))
            return ApiErrors.response(409,"REFUND_CONFIRMATION_CONFLICT","This transfer reference or confirmation key has already been recorded.",request);
        if (reason!=null && reason.contains("Select distinct purchased seats"))
            return ApiErrors.response(400,"INVALID_REFUND_SELECTION","Choose distinct seats from this purchase.",request);
        if (reason!=null && reason.contains("Refund request key reused"))
            return ApiErrors.response(409,"REFUND_KEY_CONFLICT","This request key already identifies a different refund.",request);
        if (failure.getMostSpecificCause() instanceof java.sql.SQLException sql && "P1013".equals(sql.getSQLState()))
            return ApiErrors.response(409,"REFUND_WAIT_FOR_REVIEW","Wait for ongoing refunds before requesting the last seats and concessions.",request);
        if (reason!=null && (reason.contains("Refund requires owned captured online purchase")
                || reason.contains("refund_seat_one_claim") || reason.contains("Refund completed and reserved budget")))
            return ApiErrors.response(409,"REFUND_INELIGIBLE","The request is outside the cutoff or the seats are no longer eligible.",request);
        return ApiErrors.response(503,"REFUND_SERVICE_UNAVAILABLE","The request could not be confirmed. Reload or retry the same operation.",request);
    }
}
