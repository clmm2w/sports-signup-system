package com.example.signupbackend.entity;

import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class SignupDetailVO {
    private Long id;
    private Long signupId;
    private Long eventId;
    private String eventName;
    private Long unitId;
    private String unitName;
    private Long athleteId;
    private String athleteName;
    private String athleteGender;
    private String photoUrl;
    private Long participantId;
    private String signupType;
    private String participantName;
    private String participantNumber;
    private List<ParticipantMemberInfo> members;
    private Long contestGroupId;
    private String contestGroupName;
    private String levelName;
    private String matchTypeName;
    private String item;
    private String levelRange;
    private String status;
    private String athleteNumber;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
