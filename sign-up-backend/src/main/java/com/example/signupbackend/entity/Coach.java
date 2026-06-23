package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Coach {
    private Long id;
    private Long unitId;
    private String name;
    private String phone;
    private String idNumber;
    private String role;
    private String photoUrl;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
