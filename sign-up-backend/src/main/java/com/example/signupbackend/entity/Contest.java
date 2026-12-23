package com.example.signupbackend.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Contest {
    private Long id;
    private Long eventId;
    private Integer projectCode;
    private String name;
    private String agePolicy;
    private Integer maxAthletesPerUnit;
    private Integer maxAthletesPerDelegation;
    private String exclusiveGroup;
    private Boolean allowMultipleItems;
    private Boolean deduplicateByMember;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // A legacy PATCH-like update omits these properties. An explicit null clears the limit.
    @com.fasterxml.jackson.annotation.JsonIgnore
    private transient boolean delegationLimitSpecified;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private transient boolean exclusiveGroupSpecified;

    public void setMaxAthletesPerDelegation(Integer value) {
        maxAthletesPerDelegation = value;
        delegationLimitSpecified = true;
    }

    public void setExclusiveGroup(String value) {
        exclusiveGroup = value;
        exclusiveGroupSpecified = true;
    }
}
