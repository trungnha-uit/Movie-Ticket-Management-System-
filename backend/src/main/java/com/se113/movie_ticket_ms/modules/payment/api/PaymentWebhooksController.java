package com.se113.movie_ticket_ms.modules.payment.api;

import com.se113.movie_ticket_ms.modules.booking.application.BookingPayments;
import com.se113.movie_ticket_ms.modules.payment.application.PaymentOperations;
import com.se113.movie_ticket_ms.modules.payment.infrastructure.PaymentProviders;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

/** Webhooks are authenticated hints. Settlement always re-queries the configured provider. */
@RestController
public class PaymentWebhooksController {
    private final PaymentProviders providers;
    private final PaymentOperations operations;
    private final BookingPayments payments;
    public PaymentWebhooksController(PaymentProviders providers,PaymentOperations operations,BookingPayments payments){this.providers=providers;this.operations=operations;this.payments=payments;}
    @PostMapping("/api/v1/payments/webhooks/{provider}")
    public ResponseEntity<?> webhook(@PathVariable String provider,@RequestBody String body,HttpServletRequest request){
        String name=provider.toUpperCase(Locale.ROOT);
        var headers=new HashMap<String,String>();Collections.list(request.getHeaderNames()).forEach(h->headers.put(h.toLowerCase(Locale.ROOT),request.getHeader(h)));
        boolean authenticated=switch(name){
            case "FAKE","SEPAY"->providers.webhookSecret(name,request.getHeader("Authorization"));
            case "PAYPAL"->providers.paypalWebhook(headers,body);
            default->false;};
        if(!authenticated)return ResponseEntity.status(401).body(Map.of("success",false));
        try{
            var node=JsonMapper.builder().build().readTree(body);PaymentOperations.Attempt attempt;
            if(name.equals("FAKE"))attempt=operations.get(UUID.fromString(node.path("attemptId").asText()));
            else if(name.equals("SEPAY"))attempt=operations.byOrder("SEPAY","TEST",node.path("code").asText()).orElse(null);
            else{
                var resource=node.path("resource");String order=resource.path("supplementary_data").path("related_ids").path("order_id").asText();
                if(order.isBlank())order=resource.path("id").asText();
                attempt=operations.byOrder("PAYPAL","SANDBOX",order).orElse(null);
            }
            if(attempt!=null&&attempt.provider().equals(name))payments.reconcile(attempt.id());
            return ResponseEntity.ok(Map.of("success",true));
        }catch(IllegalArgumentException ex){return ResponseEntity.badRequest().body(Map.of("success",false));}
    }
}
