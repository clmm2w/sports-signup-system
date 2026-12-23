package com.example.signupbackend.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class SignupSubmissionRequest {
    private Long eventId;
    private Long unitId;
    private Long userId;
    private List<Long> coachIds;
    private List<Item> items;
    private Boolean existingDetailsLoaded;
    private Boolean appendExisting;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String expectedDraftHash;
    private Map<String, Object> draftState;

    @Data
    public static class Item {
        private Integer delegationNo;
        private String signupType;
        private String participantName;
        private List<Long> athleteIds;
        private Long contestGroupId;
        private String item;
    }
}
