package com.example.signupbackend.entity;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ParticipantMemberRow extends ParticipantMemberInfo {
    private Long participantId;
}
