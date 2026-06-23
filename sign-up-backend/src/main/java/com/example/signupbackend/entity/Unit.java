package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Unit {
    private Long id;
    private String name;
    private String area;
    private String type;
    private String contactPerson;
    private String contactPhone;
    private String address;
    private String logoUrl;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
