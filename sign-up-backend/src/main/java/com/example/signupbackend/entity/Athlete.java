package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class Athlete {
    private Long id;
    private Long unitId;
    private String name;
    private String identityType;
    private String issuingCountry;
    private String idCard;
    private String phone;
    private String gender;
    private LocalDate birthdate;
    private String photoUrl;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
