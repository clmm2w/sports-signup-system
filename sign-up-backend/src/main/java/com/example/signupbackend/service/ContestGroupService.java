package com.example.signupbackend.service;

import com.example.signupbackend.entity.ContestGroup;

import java.util.List;
import java.util.Map;

public interface ContestGroupService {
    List<ContestGroup> findByContestId(Long contestId);
    List<ContestGroup> findByEventId(Long eventId);
    ContestGroup findById(Long id);
    List<ContestGroup> findAll();
    List<ContestGroup> findByConditions(Long eventId, Long contestId, String keyword);
    Map<String, Object> findByConditionsWithPage(Long eventId, Long contestId, String keyword, int page, int size);
    void createContestGroup(ContestGroup contestGroup);
    List<ContestGroup> createBatch(List<ContestGroup> contestGroups);
    void updateContestGroup(ContestGroup contestGroup);
    void deleteContestGroup(Long id);
    void deleteBatch(List<Long> ids);
}