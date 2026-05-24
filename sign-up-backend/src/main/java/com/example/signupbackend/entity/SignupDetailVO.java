package com.example.signupbackend.entity;

import lombok.Data;
import java.time.LocalDateTime;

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
