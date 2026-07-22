package com.example.signupbackend.entity;

public record BadgePerson(
        String role,
        String name,
        String unitName,
        String groupText,
        String photoUrl,
        Long signupId,
        String personKey,
        String verifyUrl
) {
}
