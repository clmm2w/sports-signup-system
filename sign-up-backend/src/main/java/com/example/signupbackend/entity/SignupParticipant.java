package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class SignupParticipant {
    private Long id;
    private Long eventId;
    private Long unitId;
    private Long signupId;
    private Integer delegationNo;
    private String participantType;
    private String name;
    private String rosterKey;
    private String participantNumber;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private List<ParticipantMemberInfo> members;
}
