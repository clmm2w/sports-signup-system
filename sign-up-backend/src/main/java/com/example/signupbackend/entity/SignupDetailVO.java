package com.example.signupbackend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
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
    private Integer delegationNo;
    private String delegationName;
    private boolean delegationEnabled;
    private String signupType;
    private String participantName;
    private String participantNumber;
    private List<ParticipantMemberInfo> members;
    private Long contestGroupId;
    private String contestGroupName;
    private String levelName;
    private Long contestId;
    private String matchTypeName;
    private String item;
    private String levelRange;
    @JsonIgnore
    private String maleItems;
    @JsonIgnore
    private String femaleItems;
    private String status;
    private String athleteNumber;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
