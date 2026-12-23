package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Coach;
import com.example.signupbackend.mapper.CoachMapper;
import com.example.signupbackend.service.CoachService;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class CoachServiceImpl implements CoachService {
    @Autowired
    private CoachMapper coachMapper;

    @Override
    public List<Coach> findByUnitId(Long unitId) {
        return coachMapper.findByUnitId(unitId);
    }

    @Override
    public List<Coach> findByUnitIdAndRole(Long unitId, String role) {
        return coachMapper.findByUnitIdAndRole(unitId, role);
    }

    @Override
    public Coach findById(Long id) {
        return coachMapper.findById(id);
    }

    @Override
    public List<Coach> findAll() {
        return coachMapper.findAll();
    }

    @Override
    public List<Coach> findByConditions(Long unitId, String role, String keyword) {
        return coachMapper.findByConditions(unitId, role, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(Long unitId, String role, String keyword, int page, int size) {
        page = Math.max(1, page);
        size = Math.max(1, Math.min(size, 100));
        int offset = (page - 1) * size;
        List<Coach> coaches = coachMapper.findByConditionsWithPage(unitId, role, keyword, offset, size);
        int total = coachMapper.countByConditions(unitId, role, keyword);

        Map<String, Object> result = new HashMap<>();
        result.put("list", coaches);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public Coach createCoach(Coach coach) {
        coachMapper.insert(coach);
        return coach;
    }

    @Override
    public void updateCoach(Coach coach) {
        Coach stored = coach == null || coach.getId() == null ? null : coachMapper.findById(coach.getId());
        if (stored == null) throw new IllegalArgumentException("教练/工作人员不存在");
        if (!java.util.Objects.equals(stored.getUnitId(), coach.getUnitId()))
            throw new IllegalArgumentException("不能将教练/工作人员移动到其他单位");
        coachMapper.update(coach);
    }

    @Override
    public void deleteCoach(Long id) {
        coachMapper.delete(id);
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        coachMapper.deleteBatch(ids);
    }
    
    @Override
    public void deleteByUnitId(Long unitId) {
        coachMapper.deleteByUnitId(unitId);
    }
}
