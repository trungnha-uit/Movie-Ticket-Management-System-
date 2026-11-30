package com.se113.movie_ticket_ms.modules.payment.infrastructure;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Bounded transport. Never propagate response bodies, credentials or card data into errors. */
final class ProviderHttp {
    static final JsonMapper JSON = JsonMapper.builder().build();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    JsonNode call(String method, String url, Map<String,String> headers, Object body) {
        try {
            var uri=URI.create(url);
            if (!"https".equals(uri.getScheme()) && !("http".equals(uri.getScheme()) &&
                    java.util.Set.of("127.0.0.1","localhost").contains(uri.getHost()))) throw new IllegalArgumentException();
            var request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15));
            headers.forEach(request::header);
            request.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(
                body instanceof String text?text:JSON.writeValueAsString(body)));
            var response=client.send(request.build(),HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()<200||response.statusCode()>=300)throw new IllegalStateException();
            return JSON.readTree(response.body());
        }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new Uncertain();}
        catch(Exception ex){throw new Uncertain();}
    }
    static class Uncertain extends RuntimeException { Uncertain(){super("Provider outcome requires reconciliation");} }
}
