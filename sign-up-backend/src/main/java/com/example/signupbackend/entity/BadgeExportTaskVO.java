package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class BadgeExportTaskVO {
    private String id;
    private Long eventId;
    private String status;
    private String stage;
    private Integer progress;
    private Integer totalBadges;
    private Integer completedBadges;
    private Integer skippedPhotoCount;
    private String fileName;
    private Long fileSize;
    private String errorMessage;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
}
