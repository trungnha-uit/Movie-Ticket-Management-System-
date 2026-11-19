package com.se113.movie_ticket_ms.modules.identity;

import com.se113.movie_ticket_ms.modules.identity.infrastructure.GoogleAuthorizationRequests;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class GoogleReturnNavigationTests {
    @Test void settingsIsCanonicalAndCanRetainQuery() {
        assertEquals("/admin/settings", GoogleAuthorizationRequests.safeReturnTo("/admin/settings"));
        assertEquals("/admin/settings?from=login", GoogleAuthorizationRequests.safeReturnTo("/admin/settings?from=login"));
    }
    @ParameterizedTest @ValueSource(strings = {"https://evil.example/admin/settings", "//evil.example/admin/settings", "/setting", "/admin/settings#fragment", "/admin/settings/../users", "/admin/settings\\evil"})
    void unsafeOrUnapprovedRoutesStayRejected(String path) {
        assertEquals("/", GoogleAuthorizationRequests.safeReturnTo(path));
    }
}
