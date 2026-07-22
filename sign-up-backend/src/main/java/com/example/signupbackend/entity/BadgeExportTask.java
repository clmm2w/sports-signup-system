package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class BadgeExportTask {
    private String id;
    private Long eventId;
    private Long creatorUserId;
    private String requestJson;
    private String snapshotJson;
    private String contentHash;
    private String activeKey;
    private String status;
    private String stage;
    private Integer progress;
    private Integer totalBadges;
    private Integer completedBadges;
    private Integer skippedPhotoCount;
    private String objectKey;
    private String fileName;
    private Long fileSize;
    private String errorMessage;
    private LocalDateTime expiresAt;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
