package com.example.signupbackend.entity;

import lombok.Data;

@Data
public class BadgeAthleteRow {
    private Long signupId;
    private Long unitId;
    private String unitName;
    private Long personId;
    private String name;
    private String photoUrl;
    private String item;
    private String groupName;
}
