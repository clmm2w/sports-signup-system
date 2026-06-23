package com.example.signupbackend.entity;

import lombok.Data;

@Data
public class ParticipantMemberInfo {
    private Long athleteId;
    private String name;
    private String gender;
    private String idCard;
    private String phone;
    private String photoUrl;
    private Integer memberOrder;
}
