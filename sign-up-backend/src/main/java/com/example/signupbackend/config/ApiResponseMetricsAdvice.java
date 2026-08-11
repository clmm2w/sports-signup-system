package com.example.signupbackend.config;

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
        }
        return body;
    }
}
