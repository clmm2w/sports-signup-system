package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Contest {
    private Long id;
    private Long eventId;
    private Integer projectCode;
    private String name;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
