package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.AthleteEventNumber;
import com.example.signupbackend.mapper.AthleteEventNumberMapper;
import com.example.signupbackend.service.AthleteEventNumberService;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AthleteEventNumberServiceImpl implements AthleteEventNumberService {
    @Autowired
    private AthleteEventNumberMapper athleteEventNumberMapper;

    @Override
    public AthleteEventNumber findByAthleteAndEvent(Long athleteId, Long eventId) {
        return athleteEventNumberMapper.findByAthleteAndEvent(athleteId, eventId);
    }

    @Override
    public List<AthleteEventNumber> findByEventId(Long eventId) {
        return athleteEventNumberMapper.findByEventId(eventId);
    }

    @Override
    @Transactional
    public String getOrCreateNumber(Long athleteId, Long eventId) {
        AthleteEventNumber existing = athleteEventNumberMapper.findByAthleteAndEvent(athleteId, eventId);
        if (existing != null) {
            return existing.getAthleteNumber();
        }
        String newNumber = generateNextNumber(eventId);
        AthleteEventNumber athleteEventNumber = new AthleteEventNumber();
        athleteEventNumber.setAthleteId(athleteId);
        athleteEventNumber.setEventId(eventId);
        athleteEventNumber.setAthleteNumber(newNumber);
        athleteEventNumberMapper.insertIgnore(athleteEventNumber);
        AthleteEventNumber saved = athleteEventNumberMapper.findByAthleteAndEvent(athleteId, eventId);
        return saved != null ? saved.getAthleteNumber() : newNumber;
    }

    @Override
    public String generateNextNumber(Long eventId) {
        Integer maxNumber = athleteEventNumberMapper.findMaxNumberByEventId(eventId);
        int nextNumber = (maxNumber == null) ? 1 : maxNumber + 1;
        return String.format("%03d", nextNumber);
    }

    @Override
    public void deleteByEventId(Long eventId) {
        athleteEventNumberMapper.deleteByEventId(eventId);
    }

    @Override
    public void deleteByAthleteAndEvent(Long athleteId, Long eventId) {
        athleteEventNumberMapper.deleteByAthleteAndEvent(athleteId, eventId);
    }
}
