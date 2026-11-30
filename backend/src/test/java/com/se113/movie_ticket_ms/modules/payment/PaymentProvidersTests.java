package com.se113.movie_ticket_ms.modules.payment;

import com.se113.movie_ticket_ms.modules.payment.infrastructure.*;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class PaymentProvidersTests {
    @Test void environmentAndQuoteAreServerControlled(){
        var env=new MockEnvironment();var providers=new PaymentProviders(env);
        assertTrue(providers.methods().isEmpty());
        assertThrows(IllegalArgumentException.class,()->providers.get("PAYPAL","LIVE"));
        env.setProperty("payment.fake.enabled","true");assertTrue(providers.methods().contains("FAKE"));
        env.setActiveProfiles("prod");assertFalse(providers.methods().contains("FAKE"));
        env.setProperty("payment.paypal.enabled","true");env.setProperty("payment.paypal.usd-per-vnd","0.00004");
        env.setProperty("payment.paypal.quote-source","fixture");env.setProperty("payment.paypal.quote-time","2026-11-01T00:00:00Z");
        var q=providers.quote("CARD",new BigDecimal("250000"),Instant.parse("2026-11-30T00:00:00Z"));
        assertEquals(new BigDecimal("10.00"),q.amount());assertEquals("SANDBOX",q.environment());assertEquals("USD",q.currency());
        assertFalse(new SePayTestProvider("test-account","test-bank","test-token").capabilities().refund());
        assertThrows(IllegalArgumentException.class,()->new FakePaymentProvider("https://example.test","secret"));
    }
}
