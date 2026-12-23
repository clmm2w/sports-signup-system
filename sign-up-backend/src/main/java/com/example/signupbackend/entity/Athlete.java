package com.example.signupbackend.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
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
    @JsonFormat(pattern = "yyyy-MM-dd")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalDate signupBirthdate;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String signupBirthdateEventName;
    private String photoUrl;
    /** active: 可用档案；removed: 已移出单位，仅保留给历史记录查询。 */
    private String status;
    private LocalDateTime removedAt;
    private String removedReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
