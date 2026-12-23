package com.example.signupbackend.entity;

import lombok.Data;

import java.util.List;

@Data
public class BadgeExportRequest {
    private Long eventId;
    private List<Long> signupIds;
    private List<String> roles;
    private Long eventStaffRoleId;
}
