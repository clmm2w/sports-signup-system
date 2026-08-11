package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class EventDelegationRule {
    private Long id;
    private Long eventId;
    private Integer delegationNo;
    private Integer maxAthletes;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
