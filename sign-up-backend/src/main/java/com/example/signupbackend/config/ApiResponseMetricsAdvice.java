package com.example.signupbackend.config;

import com.example.signupbackend.entity.MiniappAiAnswer;
import com.example.signupbackend.utils.Response;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * The API keeps its business status in Response.code while retaining HTTP 200
 * for compatibility. Record that code separately so dashboards do not mistake
 * authorization, validation, or server failures for successful requests.
 */
@RestControllerAdvice
public class ApiResponseMetricsAdvice implements ResponseBodyAdvice<Object> {
    private static final String MINIAPP_AI_VERSION = "2";
    private final MeterRegistry meterRegistry;

    public ApiResponseMetricsAdvice(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    public boolean supports(MethodParameter returnType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  org.springframework.http.server.ServerHttpRequest request,
                                  org.springframework.http.server.ServerHttpResponse response) {
        if (body instanceof Response<?> apiResponse) {
            meterRegistry.counter(
                    "sports.api.responses",
                    "code", Integer.toString(apiResponse.getCode())
            ).increment();
            recordMiniappChat(apiResponse, request.getURI().getPath(), response);
        }
        return body;
    }

    private void recordMiniappChat(Response<?> apiResponse, String path,
                                   org.springframework.http.server.ServerHttpResponse response) {
        String entry = switch (path) {
            case "/api/ai/miniapp/public-chat" -> "public";
            case "/api/ai/miniapp/chat" -> "authenticated";
            default -> null;
        };
        if (entry == null) return;
        response.getHeaders().set("X-Miniapp-Ai-Version", MINIAPP_AI_VERSION);
        MiniappAiAnswer answer = apiResponse.getData() instanceof MiniappAiAnswer value ? value : null;
        String outcome = switch (apiResponse.getCode()) {
            case 200 -> answer == null ? "empty_response" : answer.upstreamUnavailable() ? "upstream_unavailable" : "answered";
            case 400 -> "invalid_request";
            case 401, 403 -> "denied";
            case 429 -> "rate_limited";
            case 503 -> "data_unavailable";
            default -> "other_error";
        };
        meterRegistry.counter("ai.miniapp.responses", "entry", entry, "outcome", outcome).increment();
        if (answer != null && answer.contextExpired()) {
            meterRegistry.counter("ai.miniapp.context.expired", "entry", entry).increment();
        }
    }
}
