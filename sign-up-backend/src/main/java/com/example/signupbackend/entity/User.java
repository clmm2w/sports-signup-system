package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class User {
    private Long id;
    private String username;
    private String password;
    private String nickname;
    private String realName;
    private String phone;
    private String identityType;
    private String issuingCountry;
    private String idCard;
    private String gender;
    private LocalDate birthdate;
    private String avatarUrl;
    private String role;
    private String userType;
    private Long unitId;
    private Integer enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
