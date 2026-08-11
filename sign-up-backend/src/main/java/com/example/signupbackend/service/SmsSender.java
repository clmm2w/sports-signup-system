package com.example.signupbackend.service;

public interface SmsSender {
    void sendVerificationCode(String phone, String purpose, String code);
}
