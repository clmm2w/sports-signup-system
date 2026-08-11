package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class UnitJoinRequest {
    private Long id;
    private Long userId;
    private Long unitId;
    private String applicantName;
    private String idCard;
    private String phone;
    private String gender;
    private LocalDate birthdate;
    private String status;
    private String rejectReason;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private Long athleteId;
    private Long createdAthleteId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private String unitName;
    private String username;
    private String nickname;
    private String reviewerName;
    private String athleteName;
    private Long matchedAthleteId;
    private String matchedAthleteName;
    private String matchedAthleteIdentityType;
    private String matchedAthleteIssuingCountry;
}
