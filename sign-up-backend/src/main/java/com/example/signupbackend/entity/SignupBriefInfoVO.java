package com.example.signupbackend.entity;

import lombok.Data;

@Data
public class SignupBriefInfoVO {
    private String unitName;
    private String signupType;
    private String gender;
    private String participantName;
    private String memberNames;
    private String memberGenders;
    private Integer projectCode;
    private String participantNumber;
    private String groupName;
    private String level;
}
