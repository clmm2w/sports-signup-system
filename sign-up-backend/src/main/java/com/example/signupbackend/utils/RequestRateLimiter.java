package com.example.signupbackend.utils;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class RequestRateLimiter {
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public RequestRateLimiter() {
        this(Clock.systemUTC());
    }

    RequestRateLimiter(Clock clock) {
        this.clock = clock;
    }

    public boolean tryAcquire(String key, int limit, Duration duration) {
        if (key == null || key.isBlank() || limit < 1 || duration == null || duration.isNegative()) {
            return false;
        }
        long now = clock.millis();
        long windowMillis = Math.max(1, duration.toMillis());
        AtomicBoolean allowed = new AtomicBoolean(false);
        windows.compute(key, (ignored, current) -> {
            if (current == null || now >= current.expiresAt()) {
                allowed.set(true);
                return new Window(now + windowMillis, 1);
            }
            if (current.count() >= limit) return current;
            allowed.set(true);
            return new Window(current.expiresAt(), current.count() + 1);
        });
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(entry -> now >= entry.getValue().expiresAt());
        }
        return allowed.get();
    }

    private record Window(long expiresAt, int count) {
    }
}
