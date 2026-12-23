package com.example.signupbackend.entity;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class SignupDraftSnapshot {
    private SignupSubmissionRequest payload;
    private LocalDateTime updatedAt;
    private boolean changed;
    private String contentHash;
}
