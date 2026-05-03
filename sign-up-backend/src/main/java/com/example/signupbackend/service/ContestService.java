package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;

import java.util.List;
import java.util.Map;

public interface ContestService {
    List<Contest> findByEventId(Long eventId);
    Contest findById(Long id);
    List<Contest> findAll();
    List<Contest> findByConditions(Long eventId, String keyword);
    Map<String, Object> findByConditionsWithPage(Long eventId, String keyword, int page, int size);
    void createContest(Contest contest);
    List<Contest> createBatch(List<Contest> contests);
    void updateContest(Contest contest);
    void deleteContest(Long id);
    void deleteBatch(List<Long> ids);
}