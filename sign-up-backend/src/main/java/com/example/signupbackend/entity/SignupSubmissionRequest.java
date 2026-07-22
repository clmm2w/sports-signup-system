package com.example.signupbackend.entity;

import lombok.Data;

import java.util.List;

@Data
public class SignupSubmissionRequest {
    private Long eventId;
    private Long unitId;
    private Long userId;
    private List<Long> coachIds;
    private List<Item> items;
    private Boolean existingDetailsLoaded;

    @Data
    public static class Item {
        private String signupType;
        private String participantName;
        private List<Long> athleteIds;
        private Long contestGroupId;
        private String item;
    }
}
