package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class SmsVerificationCode {
    private Long id;
    private String phone;
    private String purpose;
    private String codeHash;
    private String status;
    private Integer attemptCount;
    private LocalDateTime expiresAt;
    private LocalDateTime sentAt;
    private LocalDateTime usedAt;
    private LocalDateTime createdAt;
}
