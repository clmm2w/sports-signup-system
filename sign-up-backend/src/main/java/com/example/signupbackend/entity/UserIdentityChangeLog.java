package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class UserIdentityChangeLog {
    private Long id;
    private Long userId;
    private String oldIdentityType;
    private String oldIssuingCountry;
    private String oldIdCard;
    private String newIdentityType;
    private String newIssuingCountry;
    private String newIdCard;
    private Integer releasedBindingCount;
    private String reason;
    private LocalDateTime createdAt;
}
