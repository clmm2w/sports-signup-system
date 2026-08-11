package com.example.signupbackend.entity;

import lombok.Data;

import java.util.List;

@Data
public class BatchAuditRequest {
    private List<Long> ids;
    private String reason;
}
