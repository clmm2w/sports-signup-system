package com.example.signupbackend.service;

import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.User;

import java.util.List;

public interface EventUnitParticipationService {
    EventUnitParticipation confirm(Long eventId, Long unitId, User currentUser);
    EventUnitParticipation cancel(Long id, String reason, User currentUser);
    List<EventUnitParticipation> findMyUnitParticipations(User currentUser);
    List<EventUnitParticipation> findByEvent(Long eventId, User currentUser);
}
