package com.example.signupbackend.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SportsMeetIntegrationFilterTest {
    @Test void onlyPublicViewsAndServiceEndpointsBypassUserLogin() throws Exception {
        var filter=new JwtAuthenticationFilter();
        for(String path:new String[]{"/api/event/7/sports-meet/public/schedule","/api/event/7/sports-meet/public/results","/api/integration/sports-meet/claim","/api/integration/sports-meet/inspect","/api/integration/sports-meet/confirm","/api/integration/sports-meet/abort"}) {
            var request=new MockHttpServletRequest(path.contains("/public/")?"GET":"POST",path);
            var response=new MockHttpServletResponse();var chain=mock(FilterChain.class);
            filter.doFilter(request,response,chain);verify(chain).doFilter(request,response);
        }
        for(String path:new String[]{"/api/event/7/sports-meet/integration", "/api/event/7/sports-meet/public/schedule/extra", "/api/integration/sports-meet/claim/extra"}) {
            var request=new MockHttpServletRequest("GET",path);var response=new MockHttpServletResponse();var chain=mock(FilterChain.class);
            filter.doFilter(request,response,chain);verifyNoInteractions(chain);assertEquals(401,response.getStatus());
        }
    }
}
