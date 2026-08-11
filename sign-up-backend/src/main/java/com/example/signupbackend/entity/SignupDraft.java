package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class SignupDraft {
    private Long id;
    private Long eventId;
    private Long unitId;
    private Long userId;
    private String payloadJson;
    private String contentHash;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
