package com.example.signupbackend.config;

import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(Exception.class)
    public Response<?> handleException(Exception e) {
        e.printStackTrace();
        return Response.error(e.getMessage());
    }
}