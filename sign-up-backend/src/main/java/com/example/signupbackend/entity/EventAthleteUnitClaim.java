package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class EventAthleteUnitClaim {
    private Long id;
    private Long eventId;
    private String identityKey;
    private Long unitId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
