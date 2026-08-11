package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiKnowledge {
    private Long id;
    private String sourceKey;
    private String category;
    private String title;
    private String keywords;
    private String content;
    private String roles;
    private String actionLabel;
    private String actionRoute;
    private String actionQueryJson;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
