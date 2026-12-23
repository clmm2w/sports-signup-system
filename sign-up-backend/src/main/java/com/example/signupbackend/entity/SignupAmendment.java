package com.example.signupbackend.entity;

import java.time.LocalDateTime;
import java.util.List;

public final class SignupAmendment {
    private SignupAmendment() {}

    public record View(Signup signup, List<SignupDetail> details, List<SignupCoach> coachLinks, Draft draft) {}
    public record Draft(SignupSubmissionRequest payload, long baseRevision, long draftRevision, LocalDateTime updatedAt) {}
    public record DraftWrite(Long baseRevision, Long draftRevision, SignupSubmissionRequest payload) {}
    public record Submit(Long baseRevision, Long draftRevision, String requestId, SignupSubmissionRequest payload) {}
    public record Summary(Long eventId, String kind, Long signupId, Long baseRevision, LocalDateTime updatedAt, boolean stale) {}

    public record StoredDraft(long baseRevision, long draftRevision, String payloadJson, LocalDateTime updatedAt) {}
    public record Receipt(long baseRevision, String payloadHash) {}
}
