package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class SignupParticipantMember {
    private Long id;
    private Long participantId;
    private Long athleteId;
    private Integer memberOrder;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
