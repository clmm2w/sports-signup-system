package com.example.signupbackend.entity;

import lombok.Data;

@Data
public class SignupIntentionAuditRequest {
    private String status;
    private String rejectReason;
}
