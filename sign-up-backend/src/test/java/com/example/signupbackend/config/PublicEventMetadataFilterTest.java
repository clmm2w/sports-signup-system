package com.example.signupbackend.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PublicEventMetadataFilterTest {
    @Test void onlyExactCodeReadIsPublic() throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/event/128/miniprogram-code");
        var response = new MockHttpServletResponse();
        var chain = mock(FilterChain.class);
        new JwtAuthenticationFilter().doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        assertUnauthorized("POST", "/api/event/128/miniprogram-code");
        assertUnauthorized("GET", "/api/event/128/miniprogram-code/extra");
        assertUnauthorized("GET", "/api/event/abc/miniprogram-code");
    }

    @Test void anonymousVisitorCanReadExactDelegationMetadata() throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/event/7/delegation-rules");
        var response = new MockHttpServletResponse();
        var chain = mock(FilterChain.class);
        new JwtAuthenticationFilter().doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        assertEquals(200, response.getStatus());
    }

    @Test void metadataMutationAndUnrelatedPathsStillRequireLogin() throws Exception {
        for (String method : new String[]{"PUT", "POST", "DELETE"}) {
            assertUnauthorized(method, "/api/event/7/delegation-rules");
        }
        assertUnauthorized("GET", "/api/event/7/delegation-rules/extra");
        assertUnauthorized("GET", "/api/event/not-an-id/delegation-rules");
        assertUnauthorized("GET", "/api/event/7/sports-meet/integration");
    }

    private void assertUnauthorized(String method, String path) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        var response = new MockHttpServletResponse();
        var chain = mock(FilterChain.class);
        new JwtAuthenticationFilter().doFilter(request, response, chain);
        assertEquals(401, response.getStatus());
        verifyNoInteractions(chain);
    }
}
