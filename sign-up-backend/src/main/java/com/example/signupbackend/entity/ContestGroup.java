package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ContestGroup {
    private Long id;
    private Long contestId;
    private Long eventId;
    private String name;
    private String years;
    private String maleItems;
    private String femaleItems;
    private Integer maxMaleTeamsPerUnit;
    private Integer maxFemaleTeamsPerUnit;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
