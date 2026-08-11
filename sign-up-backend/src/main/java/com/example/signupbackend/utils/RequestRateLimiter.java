package com.example.signupbackend.utils;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class RequestRateLimiter {
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public boolean tryAcquire(String key, int limit, Duration duration) {
        if (key == null || key.isBlank() || limit < 1 || duration == null || duration.isNegative()) {
            return false;
        }
        long now = System.currentTimeMillis();
        long windowMillis = Math.max(1, duration.toMillis());
        AtomicBoolean allowed = new AtomicBoolean(false);
        windows.compute(key, (ignored, current) -> {
            if (current == null || now - current.startedAt() >= windowMillis) {
                allowed.set(true);
                return new Window(now, 1);
            }
            int nextCount = current.count() + 1;
            allowed.set(nextCount <= limit);
            return new Window(current.startedAt(), nextCount);
        });
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(entry -> now - entry.getValue().startedAt() >= windowMillis);
        }
        return allowed.get();
    }

    private record Window(long startedAt, int count) {
    }
}
