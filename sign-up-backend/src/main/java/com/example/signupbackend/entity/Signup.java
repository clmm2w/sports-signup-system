package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Signup {
    private Long id;
    private Long eventId;
    private Long unitId;
    private Long userId;
    private String status;
    private String rejectReason;
    private Long auditedBy;
    private LocalDateTime auditedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
