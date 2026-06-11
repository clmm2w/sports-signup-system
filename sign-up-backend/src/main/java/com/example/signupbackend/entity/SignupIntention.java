package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class SignupIntention {
    private Long id;
    private Long userId;
    private Long unitId;
    private Long athleteId;
    private Long eventId;
    private Long contestGroupId;
    private String item;
    private String signupType;
    private String participantName;
    private String status;
    private String rejectReason;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private Long convertedSignupId;
    private LocalDateTime convertedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private String unitName;
    private String athleteName;
    private String athleteGender;
    private String athleteIdCard;
    private String athletePhone;
    private String eventName;
    private String contestName;
    private String groupName;
    private Integer projectCode;
    private String reviewerName;
}
