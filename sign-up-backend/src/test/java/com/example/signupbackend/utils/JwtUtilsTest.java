package com.example.signupbackend.utils;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilsTest {
    private static final byte[] KEY = "test-only-32-byte-jwt-signing-key!".getBytes(StandardCharsets.UTF_8);
    private static final String ENCODED_KEY = Base64.getEncoder().encodeToString(KEY);

    @Test
    void roundTripsClaimsWithConfiguredKey() {
        JwtUtils jwt = new JwtUtils(ENCODED_KEY);
        String token = jwt.generateToken("athlete", "user");

        assertTrue(jwt.validateToken(token));
        assertEquals("athlete", jwt.parseToken(token).get("username"));
        assertEquals("user", jwt.parseToken(token).get("role"));
    }

    @Test
    void refusesMissingMalformedAndShortSigningKeys() {
        assertThrows(IllegalStateException.class, () -> new JwtUtils(null));
        assertThrows(IllegalStateException.class, () -> new JwtUtils(" "));
        assertThrows(IllegalStateException.class, () -> new JwtUtils("not-a-base64-key"));
        assertThrows(IllegalStateException.class,
                () -> new JwtUtils(Base64.getEncoder().encodeToString(new byte[31])));
    }

    @Test
    void rejectsTokensSignedByAnotherKeyAndTheFormerPublicKey() {
        JwtUtils jwt = new JwtUtils(ENCODED_KEY);
        String otherKey = Base64.getEncoder().encodeToString(
                "another-32-byte-test-signing-key!".getBytes(StandardCharsets.UTF_8));
        String foreignToken = new JwtUtils(otherKey).generateToken("admin", "admin");
        String legacyToken = Jwts.builder().claim("username", "admin")
                .signWith(SignatureAlgorithm.HS256, "your-secret-key").compact();

        assertFalse(jwt.validateToken(foreignToken));
        assertFalse(jwt.validateToken(legacyToken));
        assertThrows(RuntimeException.class, () -> jwt.parseToken(foreignToken));
    }

    @Test
    void rejectsExpiredAndTamperedTokens() {
        JwtUtils jwt = new JwtUtils(ENCODED_KEY);
        String expiredToken = Jwts.builder().claim("username", "athlete")
                .setExpiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(SignatureAlgorithm.HS256, KEY).compact();
        String token = jwt.generateToken("athlete", "user");
        String[] parts = token.split("\\.");
        String changedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"username\":\"admin\",\"role\":\"admin\"}".getBytes(StandardCharsets.UTF_8));
        String tamperedToken = parts[0] + "." + changedPayload + "." + parts[2];

        assertFalse(jwt.validateToken(expiredToken));
        assertFalse(jwt.validateToken(tamperedToken));
        assertThrows(RuntimeException.class, () -> jwt.parseToken(expiredToken));
        assertThrows(RuntimeException.class, () -> jwt.parseToken(tamperedToken));
    }
}
