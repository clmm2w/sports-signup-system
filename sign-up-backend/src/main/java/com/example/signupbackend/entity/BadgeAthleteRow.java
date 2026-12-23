package com.example.signupbackend.entity;

import lombok.Data;

@Data
public class BadgeAthleteRow {
    private Long signupId;
    private Long unitId;
    private String unitName;
    private Integer delegationNo;
    private Boolean delegationEnabled;
    private Long personId;
    private String name;
    private String photoUrl;
    private String item;
    private String groupName;
    private String groupGender;
    private String signupType;
    private String contestName;
    private Integer projectCode;
}
