package com.example.signupbackend.utils;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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

    @Test
    void aMinuteWindowCleanupKeepsActiveDailyWindows() {
        Clock clock = mock(Clock.class);
        long start = Clock.fixed(Instant.parse("2026-12-07T00:00:00Z"), ZoneOffset.UTC).millis();
        Duration minute = Duration.ofMinutes(1);
        Duration day = Duration.ofDays(1);
        when(clock.millis()).thenReturn(start);
        RequestRateLimiter limiter = new RequestRateLimiter(clock);
        assertTrue(limiter.tryAcquire("daily", 1, day));
        for (int index = 0; index < 9_999; index++) {
            assertTrue(limiter.tryAcquire("minute-" + index, 1, minute));
        }

        when(clock.millis()).thenReturn(start + minute.toMillis());
        assertTrue(limiter.tryAcquire("cleanup-trigger", 1, minute));
        assertFalse(limiter.tryAcquire("daily", 1, day));
        assertTrue(limiter.tryAcquire("minute-1", 1, minute));

        when(clock.millis()).thenReturn(start + day.toMillis());
        assertTrue(limiter.tryAcquire("daily", 1, day));
    }
}
