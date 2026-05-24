package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AthleteEventNumber {
    private Long id;
    private Long athleteId;
    private Long eventId;
    private String athleteNumber;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
