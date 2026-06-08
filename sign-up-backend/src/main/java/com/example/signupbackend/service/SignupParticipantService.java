package com.example.signupbackend.service;

import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupParticipant;

import java.util.List;

public interface SignupParticipantService {
    SignupParticipant getOrCreateParticipant(Long signupId, Long eventId, Long unitId, String participantType, String name, List<Long> athleteIds);
    List<ParticipantMemberInfo> findMemberInfos(Long participantId);
    void deleteIfUnused(Long participantId);
}
