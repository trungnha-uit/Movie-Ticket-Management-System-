package com.se113.movie_ticket_ms.modules.payment.infrastructure;

import com.se113.movie_ticket_ms.modules.payment.application.PaymentProvider;
import java.util.*;

/** An isolated external fixture, so restarting the application does not forget provider operations. */
public final class FakePaymentProvider implements PaymentProvider {
    private final String base, secret;
    private final ProviderHttp http=new ProviderHttp();
    public FakePaymentProvider(String base,String secret){
        if(!base.matches("http://(127\\.0\\.0\\.1|localhost):[0-9]+"))throw new IllegalArgumentException("Fake provider must be loopback");
        if(secret.isBlank())throw new IllegalArgumentException("Configure fake provider authentication");
        this.base=base;this.secret=secret;
    }
    private tools.jackson.databind.JsonNode call(String method,String path,Object body){
        return http.call(method,base+path,Map.of("Authorization","Bearer "+secret,"Content-Type","application/json"),body);
    }
    public Capabilities capabilities(){return new Capabilities(true,true,true,true);}
    public Checkout create(Order order){return ProviderHttp.JSON.convertValue(call("POST","/orders",order),Checkout.class);}
    public Evidence query(Order order){return ProviderHttp.JSON.convertValue(call("GET","/orders/"+order.attemptId(),null),Evidence.class);}
    public Evidence cancel(Order order){return ProviderHttp.JSON.convertValue(call("POST","/orders/"+order.attemptId()+"/cancel",order),Evidence.class);}
    public Reversal refund(Order order,UUID key){return reversal(order,key.toString(),call("POST","/refunds/"+key,order));}
    public Reversal queryRefund(Order order,String reference){return reversal(order,reference,call("GET","/refunds/"+reference,null));}
    private Reversal reversal(Order order,String reference,tools.jackson.databind.JsonNode result){
        if(new java.math.BigDecimal(result.path("amount").asText()).compareTo(order.amount())!=0||!order.currency().equals(result.path("currency").asText()))throw new ProviderHttp.Uncertain();
        if (!reference.equals(result.path("reference").asText())) throw new ProviderHttp.Uncertain();
        String status = result.path("status").asText();
        boolean safelyFailed = "FAILED".equals(status) && result.path("no_money_returned").asBoolean(false)
            && result.path("no_operation_can_succeed").asBoolean(false);
        return new Reversal(status, reference, result.path("occurredAt").isTextual() ?
            java.time.Instant.parse(result.path("occurredAt").asText()) : null, safelyFailed);
    }
}
