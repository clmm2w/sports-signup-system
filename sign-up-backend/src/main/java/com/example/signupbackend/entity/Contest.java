package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Contest {
    private Long id;
    private Long eventId;
    private String name;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}