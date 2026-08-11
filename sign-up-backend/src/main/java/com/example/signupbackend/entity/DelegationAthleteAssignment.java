package com.example.signupbackend.entity;

import lombok.Data;

@Data
public class DelegationAthleteAssignment {
    private Long signupId;
    private Long athleteId;
    private Integer delegationNo;
}
