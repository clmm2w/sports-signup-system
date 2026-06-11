package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class UnitCreateRequest {
    private Long id;
    private Long userId;
    private String name;
    private String type;
    private String contactPerson;
    private String contactPhone;
    private String area;
    private String address;
    private String status;
    private String rejectReason;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private Long createdUnitId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private String username;
    private String nickname;
    private String reviewerName;
}
