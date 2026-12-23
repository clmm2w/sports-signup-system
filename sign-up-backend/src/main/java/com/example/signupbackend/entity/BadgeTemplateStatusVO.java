package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class BadgeTemplateStatusVO {
    private String role;
    private String roleLabel;
    private Integer participantCount;
    private Boolean configured;
    private boolean defaultTemplate;
    private Long versionId;
    private Integer version;
    private String fileName;
    private Long fileSize;
    private Integer sourceWidth;
    private Integer sourceHeight;
    private String uploaderName;
    private LocalDateTime uploadedAt;
}
