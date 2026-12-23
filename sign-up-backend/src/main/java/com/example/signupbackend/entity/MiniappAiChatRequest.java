package com.example.signupbackend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.util.List;

@Data
public class MiniappAiChatRequest {
    private String message;
    private Long eventId;
    private String scene;
    private Integer step;
    private String issue;
    private Long signupId;
    private String conversationId;
    private EligibilitySelection eligibilitySelection;

    @JsonIgnore
    private boolean modelRouting;

    @JsonIgnore
    private List<AiChatMessage> history;

    public record EligibilitySelection(List<Long> athleteIds, Long projectId, Long groupId, String itemName,
                                       String signupType, Integer delegationNo) {}
}
