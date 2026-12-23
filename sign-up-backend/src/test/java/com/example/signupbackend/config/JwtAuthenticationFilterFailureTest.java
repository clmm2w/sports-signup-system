package com.example.signupbackend.config;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.utils.JwtUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtAuthenticationFilterFailureTest {
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter();
    private final JwtUtils jwt = mock(JwtUtils.class);
    private final UserMapper users = mock(UserMapper.class);
    private final FilterChain chain = mock(FilterChain.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/signup/list");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach void setup() {
        ReflectionTestUtils.setField(filter, "jwtUtils", jwt);
        ReflectionTestUtils.setField(filter, "userMapper", users);
        request.addHeader("Authorization", "Bearer test");
    }

    @Test void invalidCredentialsReturnUnauthorized() throws Exception {
        when(jwt.parseToken("test")).thenThrow(new MalformedJwtException("invalid"));
        filter.doFilter(request, response, chain);
        assertEquals(401, response.getStatus());
        verifyNoInteractions(users, chain);
    }

    @Test void databaseFailureIsNotReportedAsInvalidCredentials() {
        validClaims();
        when(users.findByUsernameOrPhone("owner")).thenThrow(new IllegalStateException("database unavailable"));
        assertThrows(IllegalStateException.class, () -> filter.doFilter(request, response, chain));
        assertNotEquals(401, response.getStatus());
    }

    @Test void downstreamFailurePropagatesWithoutLoggingUserOut() throws Exception {
        validClaims();
        var user = new User(); user.setEnabled(1);
        when(users.findByUsernameOrPhone("owner")).thenReturn(user);
        doThrow(new IOException("download interrupted")).when(chain).doFilter(request, response);
        assertThrows(IOException.class, () -> filter.doFilter(request, response, chain));
        assertNotEquals(401, response.getStatus());
    }

    private void validClaims() {
        Claims claims = Jwts.claims(); claims.put("username", "owner");
        when(jwt.parseToken("test")).thenReturn(claims);
    }
}
