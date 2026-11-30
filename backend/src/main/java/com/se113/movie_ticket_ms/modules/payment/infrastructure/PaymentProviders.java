package com.se113.movie_ticket_ms.modules.payment.infrastructure;

import com.se113.movie_ticket_ms.modules.payment.application.PaymentProvider;
import java.math.*;
import java.time.Instant;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Provider, environment and conversion are entirely server configured. LIVE is deliberately unsupported. */
@Component
public class PaymentProviders {
    private final Environment config;
    public PaymentProviders(Environment config){this.config=config;}
    String value(String name){return config.getProperty("payment."+name,"");}
    public boolean webhookSecret(String provider,String header){
        String secret=value(provider.equals("SEPAY")?"sepay.webhook-secret":"fake.secret");
        String expected=(provider.equals("SEPAY")?"Apikey ":"Bearer ")+secret;
        return !secret.isBlank()&&header!=null&&java.security.MessageDigest.isEqual(
            expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),header.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    public boolean paypalWebhook(java.util.Map<String,String> headers,String body){
        try{return ((PayPalSandboxProvider)get("PAYPAL","SANDBOX")).verifyWebhook(headers,body,value("paypal.webhook-id"));}
        catch(RuntimeException ex){return false;}
    }
    public List<String> methods(){
        var methods=new ArrayList<String>();
        if(Boolean.parseBoolean(value("fake.enabled"))&&!Arrays.asList(config.getActiveProfiles()).contains("prod"))methods.add("FAKE");
        if(Boolean.parseBoolean(value("sepay.enabled")))methods.add("BANK_TRANSFER");
        if(Boolean.parseBoolean(value("paypal.enabled")))methods.add("CARD");
        return List.copyOf(methods);
    }
    public PaymentProvider.Quote quote(String method,BigDecimal amount,Instant now){
        if(!methods().contains(method))throw new IllegalArgumentException("Payment method unavailable");
        if(method.equals("CARD")){
            var rate=new BigDecimal(value("paypal.usd-per-vnd"));
            var time=Instant.parse(value("paypal.quote-time"));
            String source=value("paypal.quote-source");
            if(rate.signum()<=0||rate.scale()>12||source.isBlank()||time.isAfter(now))throw new IllegalArgumentException("Configure a valid server quote");
            var converted=amount.multiply(rate).setScale(2,RoundingMode.HALF_UP);
            if(converted.signum()<=0)throw new IllegalArgumentException("Provider amount is not representable");
            return new PaymentProvider.Quote("PAYPAL","SANDBOX",method,converted,"USD",rate,source,time);
        }
        return new PaymentProvider.Quote(method.equals("FAKE")?"FAKE":"SEPAY","TEST",method,amount,"VND",BigDecimal.ONE,null,null);
    }
    public PaymentProvider get(String provider,String environment){
        return switch(provider+":"+environment){
            case "FAKE:TEST" -> {
                if(!methods().contains("FAKE"))throw new IllegalArgumentException("Fake provider disabled");
                yield new FakePaymentProvider(value("fake.url"),value("fake.secret"));
            }
            case "SEPAY:TEST" -> new SePayTestProvider(value("sepay.account"),value("sepay.bank"),value("sepay.token"));
            case "PAYPAL:SANDBOX" -> new PayPalSandboxProvider(value("paypal.client-id"),value("paypal.secret"),value("paypal.return-url"));
            default -> throw new IllegalArgumentException("Unsupported provider environment");
        };
    }
}
