package com.example.signupbackend.entity;

import lombok.Data;

@Data
public class BadgeVerifyVO {
    private Boolean valid;
    private String eventName;
    private String unitName;
    private String name;
    private String role;
    private String status;
}
