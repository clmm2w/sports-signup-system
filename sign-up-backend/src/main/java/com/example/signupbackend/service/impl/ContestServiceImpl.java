package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.service.ContestService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class ContestServiceImpl implements ContestService {
    @Autowired
    private ContestMapper contestMapper;
    @Autowired
    private ContestGroupMapper contestGroupMapper;

    @Override
    public List<Contest> findByEventId(Long eventId) {
        return contestMapper.findByEventId(eventId);
    }

    @Override
    public Contest findById(Long id) {
        return contestMapper.findById(id);
    }

    @Override
    public List<Contest> findAll() {
        return contestMapper.findAll();
    }

    @Override
    public List<Contest> findByConditions(Long eventId, String keyword) {
        return contestMapper.findByConditions(eventId, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(Long eventId, String keyword, int page, int size) {
        int offset = (page - 1) * size;
        List<Contest> contests = contestMapper.findByConditionsWithPage(eventId, keyword, offset, size);
        int total = contestMapper.countByConditions(eventId, keyword);

        Map<String, Object> result = new HashMap<>();
        result.put("list", contests);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void createContest(Contest contest) {
        contestMapper.insert(contest);
    }

    @Override
    public List<Contest> createBatch(List<Contest> contests) {
        for (Contest contest : contests) {
            contestMapper.insert(contest);
        }
        return contests;
    }

    @Override
    public void updateContest(Contest contest) {
        contestMapper.update(contest);
    }

    @Override
    @Transactional
    public void deleteContest(Long id) {
        contestGroupMapper.deleteByContestId(id);
        contestMapper.delete(id);
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        for (Long id : ids) {
            contestGroupMapper.deleteByContestId(id);
        }
        contestMapper.deleteBatch(ids);
    }
}