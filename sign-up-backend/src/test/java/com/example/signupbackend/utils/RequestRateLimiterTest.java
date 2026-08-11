package com.example.signupbackend.utils;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestRateLimiterTest {
    @Test
    void enforcesLimitPerKeyWithoutAffectingOtherKeys() {
        RequestRateLimiter limiter = new RequestRateLimiter();

        assertTrue(limiter.tryAcquire("user-1:event-11", 2, Duration.ofMinutes(1)));
        assertTrue(limiter.tryAcquire("user-1:event-11", 2, Duration.ofMinutes(1)));
        assertFalse(limiter.tryAcquire("user-1:event-11", 2, Duration.ofMinutes(1)));
        assertTrue(limiter.tryAcquire("user-2:event-11", 2, Duration.ofMinutes(1)));
    }

    @Test
    void rejectsInvalidConfiguration() {
        RequestRateLimiter limiter = new RequestRateLimiter();

        assertFalse(limiter.tryAcquire("", 2, Duration.ofMinutes(1)));
        assertFalse(limiter.tryAcquire("key", 0, Duration.ofMinutes(1)));
        assertFalse(limiter.tryAcquire("key", 1, Duration.ofSeconds(-1)));
    }
}
