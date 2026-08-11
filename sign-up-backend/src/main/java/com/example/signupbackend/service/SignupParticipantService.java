package com.example.signupbackend.service;

import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupParticipant;

import java.util.List;

public interface SignupParticipantService {
    default SignupParticipant getOrCreateParticipant(Long signupId, Long eventId, Long unitId,
                                                     String participantType, String name, List<Long> athleteIds) {
        return getOrCreateParticipant(signupId, eventId, unitId, 1, participantType, name, athleteIds);
    }
    SignupParticipant getOrCreateParticipant(Long signupId, Long eventId, Long unitId, Integer delegationNo,
                                             String participantType, String name, List<Long> athleteIds);
    List<ParticipantMemberInfo> findMemberInfos(Long participantId);
    void deleteIfUnused(Long participantId);
    default void deleteIfUnused(List<Long> participantIds) {
        if (participantIds != null) {
            participantIds.forEach(this::deleteIfUnused);
        }
    }
}
