package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class SignupCoach {
    private Long id;
    private Long signupId;
    private Long coachId;
    private LocalDateTime createdAt;
}