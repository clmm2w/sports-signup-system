package com.example.signupbackend.entity;

public record BadgeTemplateRef(
        Long versionId,
        String role,
        String objectKey,
        String contentSha256
) {
}
