package com.se113.movie_ticket_ms.modules.payment.infrastructure;

import com.se113.movie_ticket_ms.modules.payment.application.PaymentProvider;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import tools.jackson.databind.JsonNode;

/** Hosted Sandbox approval collects payment details at PayPal. No PAN/CVV reaches the application. */
public final class PayPalSandboxProvider implements PaymentProvider {
    private static final String BASE="https://api-m.sandbox.paypal.com";
    private final String client,secret,returnUrl;
    private final ProviderHttp http=new ProviderHttp();
    public PayPalSandboxProvider(String client,String secret,String returnUrl){
        var uri=java.net.URI.create(returnUrl);
        if(client.isBlank()||secret.isBlank()||!"https".equals(uri.getScheme())||uri.getHost()==null)throw new IllegalArgumentException("Configure PayPal Sandbox credentials and HTTPS return URL");
        this.client=client;this.secret=secret;this.returnUrl=returnUrl;
    }
    public Capabilities capabilities(){return new Capabilities(true,false,true,true);}
    public boolean verifyWebhook(Map<String,String> headers,String body,String webhookId){
        if(webhookId.isBlank())return false;
        var verification=new HashMap<String,Object>();
        for(String key:List.of("auth_algo","cert_url","transmission_id","transmission_sig","transmission_time")){
            String value=headers.get("paypal-"+key.replace('_','-'));if(value==null)return false;verification.put(key,value);
        }
        verification.put("webhook_id",webhookId);verification.put("webhook_event",ProviderHttp.JSON.readTree(body));
        return "SUCCESS".equals(call("POST","/v1/notifications/verify-webhook-signature",verification,UUID.randomUUID().toString()).path("verification_status").asText());
    }
    private JsonNode call(String method,String path,Object body,String key){
        var token=http.call("POST",BASE+"/v1/oauth2/token",Map.of("Authorization","Basic "+Base64.getEncoder().encodeToString((client+":"+secret).getBytes(StandardCharsets.UTF_8)),"Content-Type","application/x-www-form-urlencoded"),"grant_type=client_credentials").path("access_token").asText();
        return http.call(method,BASE+path,Map.of("Authorization","Bearer "+token,"Content-Type","application/json","PayPal-Request-Id",key),body);
    }
    public Checkout create(Order o){
        var response=call("POST","/v2/checkout/orders",Map.of("intent","CAPTURE","purchase_units",List.of(Map.of(
            "reference_id",o.attemptId().toString(),"custom_id",o.bookingId().toString(),"invoice_id",o.attemptId().toString(),
            "amount",Map.of("currency_code",o.currency(),"value",o.amount().toPlainString()))),
            "payment_source",Map.of("paypal",Map.of("experience_context",Map.of("return_url",returnUrl,"cancel_url",returnUrl,"user_action","PAY_NOW")))),o.key().toString());
        String link=null;
        for(var item:response.path("links"))if(Set.of("payer-action","approve").contains(item.path("rel").asText()))link=item.path("href").asText();
        if(link==null||!link.startsWith("https://www.sandbox.paypal.com/"))throw new ProviderHttp.Uncertain();
        return new Checkout(response.path("id").asText(),link,null);
    }
    public Evidence query(Order o){
        if(o.orderReference()==null)throw new ProviderHttp.Uncertain();
        var response=call("GET","/v2/checkout/orders/"+safe(o.orderReference()),null,o.key().toString());
        if(response.path("status").asText().equals("APPROVED")){
            // Same persisted Attempt key for every capture retry, never a fresh money operation.
            response=call("POST","/v2/checkout/orders/"+safe(o.orderReference())+"/capture",Map.of(),o.key().toString());
        }
        var units=response.path("purchase_units");
        if(units.size()!=1)throw new ProviderHttp.Uncertain();
        var unit=units.get(0);
        if(!o.attemptId().toString().equals(unit.path("reference_id").asText())||!o.bookingId().toString().equals(unit.path("custom_id").asText())
            ||!o.attemptId().toString().equals(unit.path("invoice_id").asText())||!o.orderReference().equals(response.path("id").asText()))throw new ProviderHttp.Uncertain();
        var captures=unit.path("payments").path("captures");
        if(captures.size()==0)return new Evidence(null,o.attemptId(),o.bookingId(),o.orderReference(),null,o.amount(),o.currency(),"SANDBOX","PENDING",null);
        if(captures.size()!=1)throw new ProviderHttp.Uncertain();
        var capture=captures.get(0);
        String status=switch(capture.path("status").asText()){
            case "COMPLETED"->"SUCCESS";case "DECLINED","FAILED"->"FAILED";case "PENDING"->"PENDING";default->"UNKNOWN";};
        var amount=capture.path("amount");
        return new Evidence("capture:"+capture.path("id").asText()+":"+status,o.attemptId(),o.bookingId(),o.orderReference(),capture.path("id").asText(),
            new BigDecimal(amount.path("value").asText()),amount.path("currency_code").asText(),"SANDBOX",status,
            status.equals("SUCCESS")?Instant.parse(capture.path("create_time").asText()):null);
    }
    private static String safe(String id){if(!id.matches("[A-Za-z0-9-]+"))throw new ProviderHttp.Uncertain();return id;}
    public Reversal refund(Order o,UUID key){
        var r=call("POST","/v2/payments/captures/"+safe(o.captureReference())+"/refund",Map.of("amount",Map.of("value",o.amount().toPlainString(),"currency_code",o.currency())),key.toString());
        return reversal(r,o);
    }
    public Reversal queryRefund(Order o,String reference){return reversal(call("GET","/v2/payments/refunds/"+safe(reference),null,o.key().toString()),o);}
    @Override
    public Reversal refundCustomer(Order order, UUID key) {
        var capture = safe(order.captureReference());
        var body = Map.of("amount", Map.of("value",order.amount().toPlainString(),"currency_code",order.currency()),
            "invoice_id",key.toString());
        return customerReversal(call("POST","/v2/payments/captures/"+capture+"/refund",body,key.toString()), order, key);
    }

    @Override
    public Reversal queryCustomerRefund(Order order, String reference) {
        var response = call("GET","/v2/payments/refunds/"+safe(reference),null,order.key().toString());
        if (!reference.equals(response.path("id").asText())) throw new ProviderHttp.Uncertain();
        return customerReversal(response, order, order.key());
    }

    private Reversal customerReversal(JsonNode response, Order order, UUID key) {
        boolean captureMatches = false;
        for (var link : response.path("links")) {
            if ("up".equals(link.path("rel").asText())) {
                var uri = java.net.URI.create(link.path("href").asText());
                captureMatches |= ("/v2/payments/captures/" + safe(order.captureReference())).equals(uri.getPath());
            }
        }
        if (!captureMatches || !key.toString().equals(response.path("invoice_id").asText()))
            throw new ProviderHttp.Uncertain();
        var result = reversal(response, order);
        if ("SUCCESS".equals(result.status()) && response.path("update_time").isTextual())
            return new Reversal("SUCCESS",result.reference(),Instant.parse(response.path("update_time").asText()));
        return result;
    }

    private Reversal reversal(JsonNode r,Order o){
        if(new BigDecimal(r.path("amount").path("value").asText()).compareTo(o.amount())!=0||!o.currency().equals(r.path("amount").path("currency_code").asText()))throw new ProviderHttp.Uncertain();
        String state=r.path("status").asText();
        return new Reversal(state.equals("COMPLETED")?"SUCCESS":state.equals("PENDING")?"PENDING":"UNKNOWN",r.path("id").asText(),
            state.equals("COMPLETED")?Instant.parse(r.path("create_time").asText()):null);
    }
}
