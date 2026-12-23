package com.example.signupbackend.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class User {
    private Long id;
    private String username;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;
    private String nickname;
    private String realName;
    private String phone;
    private String identityType;
    private String issuingCountry;
    private String idCard;
    private String gender;
    private LocalDate birthdate;
    private String avatarUrl;
    private String role;
    private String userType;
    private Long unitId;
    private Integer enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // 仅用于个人资料更新响应，不落库。
    private Integer releasedBindingCount;
    private Boolean reLoginRequired;
}
