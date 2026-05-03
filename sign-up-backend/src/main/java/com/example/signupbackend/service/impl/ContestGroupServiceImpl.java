package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.service.ContestGroupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class ContestGroupServiceImpl implements ContestGroupService {
    @Autowired
    private ContestGroupMapper contestGroupMapper;

    @Override
    public List<ContestGroup> findByContestId(Long contestId) {
        return contestGroupMapper.findByContestId(contestId);
    }

    @Override
    public List<ContestGroup> findByEventId(Long eventId) {
        return contestGroupMapper.findByEventId(eventId);
    }

    @Override
    public ContestGroup findById(Long id) {
        return contestGroupMapper.findById(id);
    }

    @Override
    public List<ContestGroup> findAll() {
        return contestGroupMapper.findAll();
    }

    @Override
    public List<ContestGroup> findByConditions(Long eventId, Long contestId, String keyword) {
        return contestGroupMapper.findByConditions(eventId, contestId, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(Long eventId, Long contestId, String keyword, int page, int size) {
        int offset = (page - 1) * size;
        List<ContestGroup> groups = contestGroupMapper.findByConditionsWithPage(eventId, contestId, keyword, offset, size);
        int total = contestGroupMapper.countByConditions(eventId, contestId, keyword);

        Map<String, Object> result = new HashMap<>();
        result.put("list", groups);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void createContestGroup(ContestGroup contestGroup) {
        contestGroupMapper.insert(contestGroup);
    }

    @Override
    public List<ContestGroup> createBatch(List<ContestGroup> contestGroups) {
        for (ContestGroup group : contestGroups) {
            contestGroupMapper.insert(group);
        }
        return contestGroups;
    }

    @Override
    public void updateContestGroup(ContestGroup contestGroup) {
        contestGroupMapper.update(contestGroup);
    }

    @Override
    public void deleteContestGroup(Long id) {
        contestGroupMapper.delete(id);
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        contestGroupMapper.deleteBatch(ids);
    }
}