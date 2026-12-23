package com.example.signupbackend.config;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Measures the HTTP request, including authorization and early rejection. */
@Component
@Order(0)
public class MiniappAiRequestMetricsFilter extends OncePerRequestFilter {
    private final MeterRegistry metrics;

    public MiniappAiRequestMetricsFilter(MeterRegistry metrics) {
        this.metrics = metrics;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String entry = "POST".equals(request.getMethod()) ? switch (request.getRequestURI()) {
            case "/api/ai/miniapp/public-chat" -> "public";
            case "/api/ai/miniapp/chat" -> "authenticated";
            default -> null;
        } : null;
        if (entry == null) {
            chain.doFilter(request, response);
            return;
        }
        Timer.Sample timer = Timer.start(metrics);
        String status = "500";
        try {
            chain.doFilter(request, response);
            status = Integer.toString(response.getStatus());
        } finally {
            timer.stop(Timer.builder("ai.miniapp.http.duration")
                    .tags("entry", entry, "status", status)
                    .publishPercentileHistogram()
                    .register(metrics));
        }
    }
}
