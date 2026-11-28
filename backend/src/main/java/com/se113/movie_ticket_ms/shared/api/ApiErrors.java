package com.se113.movie_ticket_ms.shared.api;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.*;

/** Common HTTP envelope only; each module owns its business error codes. */
public final class ApiErrors {
    private ApiErrors() {}
    public static ResponseEntity<?> response(int status,String code,String message,HttpServletRequest request) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(
            Map.of("code",code,"message",message,"requestId",RequestCorrelation.id(request)));
    }
}
