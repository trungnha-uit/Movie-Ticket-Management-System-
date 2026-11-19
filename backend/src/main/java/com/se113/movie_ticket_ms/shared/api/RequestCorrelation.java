package com.se113.movie_ticket_ms.shared.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Technical correlation only; never an actor, idempotency key or authorization claim. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestCorrelation extends OncePerRequestFilter {
    public static String id(HttpServletRequest request) {
        String key = RequestCorrelation.class.getName();
        Object existing = request.getAttribute(key);
        if (existing instanceof String value) return value;
        String value;
        try { value = UUID.fromString(request.getHeader("X-Request-ID")).toString(); }
        catch (IllegalArgumentException | NullPointerException ex) { value = UUID.randomUUID().toString(); }
        request.setAttribute(key, value);
        return value;
    }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/api/v1/");
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("X-Request-ID", id(request));
        chain.doFilter(request, response);
    }
}
