package com.example.signupbackend.service;

import com.example.signupbackend.entity.AthleteEventNumber;
import java.util.List;

public interface AthleteEventNumberService {
    AthleteEventNumber findByAthleteAndEvent(Long athleteId, Long eventId);
    List<AthleteEventNumber> findByEventId(Long eventId);
    String getOrCreateNumber(Long athleteId, Long eventId);
    String generateNextNumber(Long eventId);
    void deleteByEventId(Long eventId);
    void deleteByAthleteAndEvent(Long athleteId, Long eventId);
}
