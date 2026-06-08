package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.service.ContestGroupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class ContestGroupServiceImpl implements ContestGroupService {
    @Autowired
    private ContestGroupMapper contestGroupMapper;
    @Autowired
    private SignupDetailMapper signupDetailMapper;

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
        if (contestGroup == null || contestGroup.getId() == null) {
            throw new IllegalArgumentException("组别信息不完整");
        }
        if (signupDetailMapper.countByContestGroupId(contestGroup.getId()) > 0) {
            throw new IllegalArgumentException("该组别已有报名数据，不能修改");
        }
        contestGroupMapper.update(contestGroup);
    }

    @Override
    public void deleteContestGroup(Long id) {
        if (signupDetailMapper.countByContestGroupId(id) > 0) {
            throw new IllegalArgumentException("该组别已有报名数据，不能删除");
        }
        contestGroupMapper.delete(id);
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        for (Long id : ids) {
            if (signupDetailMapper.countByContestGroupId(id) > 0) {
                throw new IllegalArgumentException("存在已有报名数据的组别，不能批量删除");
            }
        }
        contestGroupMapper.deleteBatch(ids);
    }
}
