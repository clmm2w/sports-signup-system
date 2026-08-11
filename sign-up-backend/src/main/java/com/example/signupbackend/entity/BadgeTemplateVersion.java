package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class BadgeTemplateVersion {
    private Long id;
    private Long eventId;
    private String role;
    private Integer version;
    private String objectKey;
    private String originalFileName;
    private Long fileSize;
    private Integer sourceWidth;
    private Integer sourceHeight;
    private String contentSha256;
    private Long uploadedBy;
    private String uploaderName;
    private LocalDateTime uploadedAt;
}
