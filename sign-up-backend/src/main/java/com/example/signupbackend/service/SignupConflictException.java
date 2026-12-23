package com.example.signupbackend.service;

public class SignupConflictException extends RuntimeException {
    public SignupConflictException(String message) {
        super(message);
    }
}
