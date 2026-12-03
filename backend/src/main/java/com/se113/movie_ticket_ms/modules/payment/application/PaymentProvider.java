package com.se113.movie_ticket_ms.modules.payment.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** External operations run only after their local intent has committed. */
public interface PaymentProvider {
    record Capabilities(boolean query, boolean cancel, boolean refund, boolean queryRefund) {}
    record Quote(String provider, String environment, String method, BigDecimal amount,
                 String currency, BigDecimal rate, String source, Instant quotedAt) {}
    record Order(UUID attemptId, UUID bookingId, UUID key, BigDecimal amount, String currency,
                 String orderReference, String captureReference, Instant createdAt) {}
    record Checkout(String orderReference, String redirectUrl, String qrUrl, String qrPayload) {
        public Checkout(String orderReference,String redirectUrl,String qrUrl){this(orderReference,redirectUrl,qrUrl,null);}
    }
    record Evidence(String eventId, UUID attemptId, UUID bookingId, String orderReference,
                    String captureReference, BigDecimal amount, String currency,
                    String environment, String status, Instant occurredAt) {}
    record Reversal(String status, String reference, Instant occurredAt, boolean verifiedNoRefund) {
        public Reversal(String status, String reference, Instant occurredAt) { this(status, reference, occurredAt, false); }
    }
    Capabilities capabilities();
    Checkout create(Order order);
    Evidence query(Order order);
    default Evidence cancel(Order order) { throw new UnsupportedOperationException("Provider cannot cancel this payment"); }
    default Reversal refund(Order order, UUID key) { throw new UnsupportedOperationException("Provider refund capability unavailable"); }
    default Reversal refundCustomer(Order order, UUID key) { return refund(order, key); }
    default Reversal queryCustomerRefund(Order order, String reference) { return queryRefund(order, reference); }
    default Reversal queryRefund(Order order, String reference) { return new Reversal("UNKNOWN", reference, null); }
}
