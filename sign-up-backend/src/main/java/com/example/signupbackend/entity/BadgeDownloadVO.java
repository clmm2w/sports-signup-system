package com.example.signupbackend.entity;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class BadgeDownloadVO {
    private String url;
    private LocalDateTime expiresAt;
}
