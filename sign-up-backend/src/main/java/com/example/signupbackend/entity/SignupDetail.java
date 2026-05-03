package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class SignupDetail {
    private Long id;
    private Long signupId;
    private Long athleteId;
    private Long contestGroupId;
    private String item;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}