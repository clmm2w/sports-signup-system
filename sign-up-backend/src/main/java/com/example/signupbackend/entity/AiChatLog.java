package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiChatLog {
    private Long id;
    private String conversationId;
    private Long userId;
    private String userRole;
    private Long unitId;
    private Long eventId;
    private String currentPath;
    private String question;
    private String answer;
    private String answerSource;
    private Boolean knowledgeMatched;
    private Boolean feedbackResolved;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private Long durationMs;
    private String errorCode;
    private LocalDateTime createdAt;
}
