package com.se113.movie_ticket_ms.shared.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Isolated recovery can validate reads while post-cutoff evidence is reconciled. */
@Component
@Profile("recovery")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RecoveryReadOnly extends OncePerRequestFilter {
    private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    private static final Set<String> SESSION_ACTIONS = Set.of("/api/v1/identity/login", "/api/v1/identity/logout");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getServletPath();
        boolean oauth = path.startsWith("/oauth2/") || path.startsWith("/login/oauth2/");
        boolean safeMethod = READ_METHODS.contains(request.getMethod())
            || ("POST".equals(request.getMethod()) && SESSION_ACTIONS.contains(path));
        if (safeMethod && !oauth) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("""
            {"code":"RECOVERY_READ_ONLY","message":"Changes are paused during recovery verification."}
            """);
    }
}
