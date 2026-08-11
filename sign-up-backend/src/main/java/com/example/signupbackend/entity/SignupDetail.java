package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class SignupDetail {
    private Long id;
    private Long signupId;
    private Long athleteId;
    private Long participantId;
    private Integer delegationNo;
    private String delegationName;
    private String signupType;
    private String participantName;
    private String participantNumber;
    private String photoUrl;
    private Long contestGroupId;
    private String item;
    private String athleteNumber;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<ParticipantMemberInfo> members;
}
