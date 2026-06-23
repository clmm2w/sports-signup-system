package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class UserUnitBinding {
    private Long id;
    private Long userId;
    private Long unitId;
    private Long athleteId;
    private String status;
    private Long sourceRequestId;
    private String sourceType;
    private String unbindReason;
    private String rejectedReason;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private String unitName;
    private String athleteName;
    private String athleteGender;
    private String athleteIdCard;
    private String athletePhone;
    private String athletePhotoUrl;
}
