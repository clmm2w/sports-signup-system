package com.example.signupbackend.entity;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record MiniappAiAnswer(String answer, List<Action> actions, Long logId, String conversationId,
                             @JsonInclude(JsonInclude.Include.NON_NULL) MiniappAiRoster roster,
                             @JsonInclude(JsonInclude.Include.NON_EMPTY) List<EventOption> eventOptions,
                             @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean resumeAfterEventChoice,
                             @JsonInclude(JsonInclude.Include.NON_NULL) Long contextEventId,
                             @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Suggestion> suggestions,
                             @JsonInclude(JsonInclude.Include.ALWAYS) boolean privateContent,
                             @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean contextExpired,
                             @JsonInclude(JsonInclude.Include.NON_NULL) Long contextSignupId,
                             @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean upstreamUnavailable,
                             @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean eligibilityFollowup) {
    public MiniappAiAnswer(String answer, List<Action> actions, Long logId, String conversationId,
                          MiniappAiRoster roster, List<EventOption> eventOptions, boolean resumeAfterEventChoice,
                          Long contextEventId, List<Suggestion> suggestions, boolean privateContent,
                          boolean contextExpired, Long contextSignupId, boolean upstreamUnavailable) {
        this(answer, actions, logId, conversationId, roster, eventOptions, resumeAfterEventChoice, contextEventId,
                suggestions, privateContent, contextExpired, contextSignupId, upstreamUnavailable, false);
    }
    public MiniappAiAnswer(String answer, List<Action> actions, Long logId, String conversationId,
                          MiniappAiRoster roster, List<EventOption> eventOptions, boolean resumeAfterEventChoice,
                          Long contextEventId, List<Suggestion> suggestions) {
        this(answer, actions, logId, conversationId, roster, eventOptions, resumeAfterEventChoice,
                contextEventId, suggestions, false, false, null, false);
    }

    public MiniappAiAnswer(String answer, List<Action> actions, Long logId, String conversationId,
                          MiniappAiRoster roster, List<EventOption> eventOptions, boolean resumeAfterEventChoice,
                          Long contextEventId, List<Suggestion> suggestions, boolean privateContent,
                          boolean contextExpired, Long contextSignupId) {
        this(answer, actions, logId, conversationId, roster, eventOptions, resumeAfterEventChoice,
                contextEventId, suggestions, privateContent, contextExpired, contextSignupId, false);
    }
    public record Action(String type, Long eventId, Long signupId) {
    }

    public record EventOption(Long eventId, String name, String location, String gameStart) {
    }

    public record Suggestion(String label, String question) {
    }
}
