package com.se113.movie_ticket_ms.shared.api;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryReadOnlyTests {
    @ParameterizedTest
    @CsvSource({
        "POST,/api/v1/bookings/holds",
        "POST,/api/v1/bookings/example/payment-attempts",
        "POST,/api/v1/payments/webhooks/sepay",
        "POST,/api/v1/staff/bookings/example/admission",
        "POST,/api/v1/admin/refund-requests/example/decision",
        "POST,/api/v1/identity/register",
        "DELETE,/api/v1/admin/showtimes/example",
        "GET,/login/oauth2/code/google",
        "GET,/oauth2/authorization/google"
    })
    void blocksRecoveryChangesBeforeHandlers(String method, String path) throws Exception {
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        var request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        new RecoveryReadOnly().doFilter(request, response, chain);
        assertNull(chain.getRequest());
        assertEquals(503, response.getStatus());
        assertTrue(response.getContentAsString().contains("RECOVERY_READ_ONLY"));
    }

    @ParameterizedTest
    @CsvSource({
        "GET,/api/v1/health",
        "GET,/api/v1/admin/bookings",
        "POST,/api/v1/identity/login",
        "POST,/api/v1/identity/logout"
    })
    void forwardsReadsAndLocalSessionActionsToExistingSecurity(String method, String path) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        var chain = new MockFilterChain();
        new RecoveryReadOnly().doFilter(request, new MockHttpServletResponse(), chain);
        assertSame(request, chain.getRequest());
    }
}
