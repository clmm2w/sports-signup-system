package com.example.signupbackend.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Emits one compact record for slow/error requests. Micrometer/Actuator owns
 * aggregate latency metrics; this filter keeps enough request-level context
 * to diagnose an individual spike without logging request bodies or tokens.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PerformanceLoggingFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger("performance.requests");

    private final long slowRequestNanos;
    private final boolean logAllRequests;

    public PerformanceLoggingFilter(
            @Value("${app.performance.slow-request-ms:500}") long slowRequestMs,
            @Value("${app.performance.log-all-requests:false}") boolean logAllRequests) {
        this.slowRequestNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(1, slowRequestMs));
        this.logAllRequests = logAllRequests;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        long startedAt = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long elapsedNanos = System.nanoTime() - startedAt;
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(elapsedNanos);
            int status = response.getStatus();
            if (status >= 500 || elapsedNanos >= slowRequestNanos) {
                log.warn("slow_request method={} path={} status={} duration_ms={}",
                        request.getMethod(), request.getRequestURI(), status, elapsedMs);
            } else if (logAllRequests) {
                log.info("request method={} path={} status={} duration_ms={}",
                        request.getMethod(), request.getRequestURI(), status, elapsedMs);
            }
        }
    }
}
