package com.se113.movie_ticket_ms.modules.identity.api;

import com.se113.movie_ticket_ms.modules.identity.application.IdentityException;
import com.se113.movie_ticket_ms.modules.identity.application.IdentityMail;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import com.se113.movie_ticket_ms.shared.api.RequestCorrelation;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {IdentityController.class, AdminUsersController.class, StaffAssignmentController.class, EmailChangeController.class})
public class IdentityErrors {
    @ExceptionHandler(IdentityException.class)
    ResponseEntity<?> identity(IdentityException ex, HttpServletRequest request) {
        var response = ResponseEntity.status(ex.status());
        if (ex.status() == 429) response.header("Retry-After", "60");
        return response.body(Map.of("code", ex.code(), "message", ex.getMessage(), "requestId", RequestCorrelation.id(request)));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
        org.springframework.web.bind.MissingRequestHeaderException.class,
        org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<?> invalid(Exception ex, HttpServletRequest request) {
        return ResponseEntity.badRequest().body(Map.of("code", "INVALID_INPUT", "message", "Check the submitted information.", "requestId", RequestCorrelation.id(request)));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<?> conflict(HttpServletRequest request) {
        return ResponseEntity.status(409).body(Map.of("code", "IDENTITY_CONFLICT", "message", "This identity is already registered or linked.", "requestId", RequestCorrelation.id(request)));
    }

    @ExceptionHandler(IdentityMail.DeliveryUnavailable.class)
    ResponseEntity<?> mail(HttpServletRequest request) {
        return ResponseEntity.status(503).body(Map.of("code", "EMAIL_UNAVAILABLE", "message", "Email delivery is unavailable. Please try again later.", "requestId", RequestCorrelation.id(request)));
    }
}
