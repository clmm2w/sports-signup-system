package com.example.signupbackend.entity;

import lombok.Data;

import java.util.List;

@Data
public class BadgeVerifyVO {
    private Boolean valid;
    private String eventName;
    private String unitName;
    private String delegationName;
    private String name;
    private String role;
    private List<String> projects;
    private String status;
    private String state;
}
