package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class EventUnitParticipation {
    private Long id;
    private Long eventId;
    private Long unitId;
    private String status;
    private Long confirmedBy;
    private LocalDateTime confirmedAt;
    private Long cancelledBy;
    private LocalDateTime cancelledAt;
    private String cancelReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private String eventName;
    private String unitName;
    private String unitArea;
    private String unitType;
    private String confirmedByName;
    private String cancelledByName;
}
