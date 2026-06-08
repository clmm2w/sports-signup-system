package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ContestGroupItem {
    private Long id;
    private Long contestGroupId;
    private Long eventId;
    private Long contestId;
    private String signupType;
    private String genderScope;
    private String itemName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
