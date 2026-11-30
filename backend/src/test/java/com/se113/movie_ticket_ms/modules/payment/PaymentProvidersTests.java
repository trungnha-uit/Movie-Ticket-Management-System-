package com.se113.movie_ticket_ms.modules.payment;

import com.se113.movie_ticket_ms.modules.payment.infrastructure.*;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class PaymentProvidersTests {
    @Test void sepayCodePreservesFullUuidInExactly25UppercaseBase36Characters() throws Exception {
        var ids=new java.util.ArrayList<java.util.UUID>(java.util.List.of(new java.util.UUID(0,0),new java.util.UUID(-1,-1)));
        for(int n=0;n<100;n++)ids.add(java.util.UUID.randomUUID());
        var codes=new java.util.HashSet<String>();
        for(var id:ids){
            var order=new com.se113.movie_ticket_ms.modules.payment.application.PaymentProvider.Order(id,java.util.UUID.randomUUID(),java.util.UUID.randomUUID(),BigDecimal.TEN,"VND",null,null,Instant.now());
            String code=SePayTestProvider.code(order);
            assertTrue(code.matches("MT[0-9A-Z]{25}"));assertEquals(27,code.length());assertTrue(codes.add(code));
            assertEquals(new java.math.BigInteger(id.toString().replace("-",""),16),new java.math.BigInteger(code.substring(2),36));
            var checkout=new SePayTestProvider("fixture-account","ACB","fixture-token").create(order);
            assertEquals(code,checkout.orderReference());assertTrue(checkout.qrUrl().contains("des="+code));
        }
        String sampleFile=System.getProperty("sepay.code.sample");
        if(sampleFile!=null){
            var id=java.util.UUID.randomUUID();var order=new com.se113.movie_ticket_ms.modules.payment.application.PaymentProvider.Order(id,java.util.UUID.randomUUID(),java.util.UUID.randomUUID(),new BigDecimal("10000"),"VND",null,null,Instant.now());
            var path=java.nio.file.Path.of(sampleFile);java.nio.file.Files.createDirectories(path.getParent());
            java.nio.file.Files.writeString(path,tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(java.util.Map.of("attemptId",id,"code",SePayTestProvider.code(order))));
        }
    }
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
