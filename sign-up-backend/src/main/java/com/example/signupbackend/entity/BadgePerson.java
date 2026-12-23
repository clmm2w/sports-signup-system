package com.example.signupbackend.entity;

public record BadgePerson(
        String role,
        String name,
        String unitName,
        String delegationName,
        String groupText,
        String photoUrl,
        Long signupId,
        String personKey,
        String verifyUrl,
        String customRoleLabel
) {
    public BadgePerson(String role, String name, String unitName, String delegationName, String groupText,
                       String photoUrl, Long signupId, String personKey, String verifyUrl) {
        this(role, name, unitName, delegationName, groupText, photoUrl, signupId, personKey, verifyUrl, null);
    }

    public BadgePerson(String role, String name, String unitName, String groupText,
                       String photoUrl, Long signupId, String personKey, String verifyUrl) {
        this(role, name, unitName, "", groupText, photoUrl, signupId, personKey, verifyUrl);
    }
}
