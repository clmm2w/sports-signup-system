package com.example.signupbackend.service;

import com.example.signupbackend.entity.SignupIntention;
import com.example.signupbackend.entity.SignupIntentionAuditRequest;
import com.example.signupbackend.entity.User;

import java.util.List;

public interface SignupIntentionService {
    SignupIntention create(SignupIntention intention, User currentUser);
    List<SignupIntention> findMyIntentions(User currentUser);
    List<SignupIntention> findByUnit(Long unitId, Long eventId, String status, User currentUser);
    List<SignupIntention> findEligibleAthletes(Long eventId, Long unitId, User currentUser);
    SignupIntention audit(Long id, SignupIntentionAuditRequest auditRequest, User currentUser);
}
