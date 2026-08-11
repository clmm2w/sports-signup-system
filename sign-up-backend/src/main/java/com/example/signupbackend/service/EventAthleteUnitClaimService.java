package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;

import java.util.List;

public interface EventAthleteUnitClaimService {
    void claim(Long eventId, Long unitId, List<Athlete> athletes);
    void releaseIfUnused(Long eventId, Long unitId, List<Athlete> athletes);
}
