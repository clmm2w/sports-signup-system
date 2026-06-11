package com.example.signupbackend.config;

import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(IllegalArgumentException.class)
    public Response<?> handleIllegalArgumentException(IllegalArgumentException e) {
        return Response.error(400, e.getMessage());
    }

    @ExceptionHandler(SecurityException.class)
    public Response<?> handleSecurityException(SecurityException e) {
        return Response.error(403, e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public Response<?> handleException(Exception e) {
        e.printStackTrace();
        return Response.error(e.getMessage());
    }
}
