package com.example.signupbackend.entity;

import lombok.Data;

@Data
public class EventStaffMember {
    private Long id;
    private String name;
    private Long roleId;
    private String roleName;
    private String photoUrl;
}
