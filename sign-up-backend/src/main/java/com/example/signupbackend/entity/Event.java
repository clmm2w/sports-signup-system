package com.example.signupbackend.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class Event {
    private Long id;
    private String registrationMode;
    private Integer maxAthletesPerUnit;
    private Integer maxDelegations;
    private boolean requirePreviousFull;

    // Optional on create/update. Older clients manage these through the delegation-rules endpoint.
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private EventDelegationRulesRequest entryRules;

    public EventEntryPolicy entryPolicy() {
        return new EventEntryPolicy(maxAthletesPerUnit, maxDelegations, requirePreviousFull);
    }

    private String name;
    
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;
    
    private String location;
    private String status;
    private String auditStatus;
    private String rejectReason;
    private Long auditedBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime auditedAt;
    private String host;
    
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime signupStart;
    
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime signupEnd;
    
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime gameStart;
    
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime gameEnd;
    
    private String contact;
    private String coverUrl;
    private Long creatorId;
    private String creatorName;
    private Long organizerId;
    private String organizerNickname;
    
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;
    
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updatedAt;

    private String orderBookPath;

    @JsonIgnore
    private String regulationObjectKey;
    private String regulationFileName;
    private Long regulationFileSize;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime regulationUploadedAt;

    @JsonProperty("hasRegulation")
    public boolean hasRegulation() {
        return regulationObjectKey != null && !regulationObjectKey.isBlank();
    }
}
