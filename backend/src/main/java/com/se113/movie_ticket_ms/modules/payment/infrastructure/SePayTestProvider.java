package com.se113.movie_ticket_ms.modules.payment.infrastructure;

import com.se113.movie_ticket_ms.modules.payment.application.PaymentProvider;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Bank-transfer observation, not a bank transfer/refund API. Only Test Mode tokens/endpoints. */
public final class SePayTestProvider implements PaymentProvider {
    private final String account,bank,token;
    private final ProviderHttp http=new ProviderHttp();
    public SePayTestProvider(String account,String bank,String token){
        if(account.isBlank()||bank.isBlank()||token.isBlank())throw new IllegalArgumentException("Configure SePay Test Mode");
        this.account=account;this.bank=bank;this.token=token;
    }
    public Capabilities capabilities(){return new Capabilities(true,false,false,false);}
    private static String encode(String text){return URLEncoder.encode(text,StandardCharsets.UTF_8);}
    public static String code(Order o){
        // Unsigned 128-bit UUID in base36 needs at most 25 symbols. Preserve every bit; never truncate.
        String suffix=new java.math.BigInteger(o.attemptId().toString().replace("-",""),16).toString(36).toUpperCase(Locale.ROOT);
        return "MT"+"0".repeat(25-suffix.length())+suffix;
    }
    public Checkout create(Order o){
        return new Checkout(code(o),null,"https://qr.sepay.vn/img?acc="+encode(account)+"&bank="+encode(bank)+
            "&amount="+o.amount().toPlainString()+"&des="+code(o));
    }
    public Evidence query(Order o){
        String expectedCode=o.orderReference()==null?code(o):o.orderReference();
        String from=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Ho_Chi_Minh")).format(o.createdAt());
        // Exhaust all pages before reporting absence. Bounded work returns UNKNOWN on overflow or rate limiting.
        for(int page=1;page<=20;page++){
            var response=http.call("GET","https://userapi-sandbox.sepay.vn/v2/transactions?transaction_date_from="+
                encode(from)+"&per_page=100&page="+page,Map.of("Authorization","Bearer "+token),null);
            var rows=response.path("data");
            if(!rows.isArray())throw new ProviderHttp.Uncertain();
            for(var row:rows){
                if(account.equals(row.path("account_number").asText())&&expectedCode.equals(row.path("code").asText())
                        &&new BigDecimal(row.path("amount_in").asText("0")).signum()>0){
                    var occurred=LocalDateTime.parse(row.path("transaction_date").asText(),DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                        .atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();
                    return new Evidence("sepay:"+row.path("id").asText(),o.attemptId(),o.bookingId(),expectedCode,
                        row.path("reference_number").asText(),new BigDecimal(row.path("amount_in").asText()),"VND","TEST","SUCCESS",occurred);
                }
            }
            if(rows.size()<100)return new Evidence(null,o.attemptId(),o.bookingId(),expectedCode,null,o.amount(),o.currency(),"TEST","PENDING",null);
        }
        throw new ProviderHttp.Uncertain();
    }
}
