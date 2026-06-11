package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDate;

@Data
public class UnitJoinAuditRequest {
    private String status;
    private String rejectReason;
    private Long athleteId;
    private Boolean createAthlete;
    private String name;
    private String idCard;
    private String phone;
    private String gender;
    private LocalDate birthdate;
}
