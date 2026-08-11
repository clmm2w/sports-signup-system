package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class Athlete {
    private Long id;
    private Long unitId;
    private String name;
    private String identityType;
    private String issuingCountry;
    private String idCard;
    private String phone;
    private String gender;
    private LocalDate birthdate;
    private String photoUrl;
    /** active: 可用档案；removed: 已移出单位，仅保留给历史记录查询。 */
    private String status;
    private LocalDateTime removedAt;
    private String removedReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
