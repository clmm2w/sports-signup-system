package com.example.signupbackend.entity;

import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class BatchAuditRequest {
    private List<Long> ids;
    private String reason;
    private Map<Long, Long> expectedRevisions;
}
