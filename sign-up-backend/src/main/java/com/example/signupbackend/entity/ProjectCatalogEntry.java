package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ProjectCatalogEntry {
    private Integer code;
    private String name;
    private String signupType;
    private Boolean referenced;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
