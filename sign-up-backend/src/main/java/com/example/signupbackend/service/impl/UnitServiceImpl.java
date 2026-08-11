package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.CoachMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitJoinRequestMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.UnitService;
import com.example.signupbackend.utils.UnitNames;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class UnitServiceImpl implements UnitService {
    @Autowired
    private UnitMapper unitMapper;

    @Autowired
    private SignupMapper signupMapper;

    @Autowired
    private UserUnitBindingMapper userUnitBindingMapper;

    @Autowired
    private AthleteMapper athleteMapper;

    @Autowired
    private CoachMapper coachMapper;

    @Autowired
    private UnitJoinRequestMapper unitJoinRequestMapper;

    @Autowired
    private UserMapper userMapper;

    @Override
    public List<Unit> findAll() {
        return unitMapper.findAll();
    }

    @Override
    public Unit findById(Long id) {
        return unitMapper.findById(id);
    }

    @Override
    public List<Unit> findByConditions(String type, String area, String keyword) {
        return unitMapper.findByConditions(type, area, keyword);
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(String type, String area, String keyword, int page, int size) {
        page = Math.max(1, page);
        size = Math.max(1, Math.min(size, 100));
        int offset = (page - 1) * size;
        List<Unit> units = unitMapper.findByConditionsWithPage(type, area, keyword, offset, size);
        int total = unitMapper.countByConditions(type, area, keyword);

        Map<String, Object> result = new HashMap<>();
        result.put("list", units);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public void createUnit(Unit unit) {
        normalizeUnitName(unit);
        unitMapper.insert(unit);
    }

    @Override
    public void updateUnit(Unit unit) {
        normalizeUnitName(unit);
        unitMapper.update(unit);
    }

    @Override
    @Transactional
    public void deleteUnit(Long id) {
        requireEmptyUnitForDeletion(id);
        unitMapper.delete(id);
    }

    @Override
    @Transactional
    public void deleteBatch(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (Long id : ids) {
            requireEmptyUnitForDeletion(id);
        }
        unitMapper.deleteBatch(ids);
    }

    private void requireEmptyUnitForDeletion(Long unitId) {
        if (unitId == null) {
            throw new IllegalArgumentException("单位不存在");
        }
        boolean hasBusinessData = athleteMapper.countAllByUnitId(unitId) > 0
                || coachMapper.countByUnitId(unitId) > 0
                || signupMapper.countByUnitId(unitId) > 0
                || userUnitBindingMapper.countByUnitId(unitId) > 0
                || unitJoinRequestMapper.countByUnitId(unitId) > 0
                || userMapper.countByUnitId(unitId) > 0;
        if (hasBusinessData) {
            throw new IllegalArgumentException("单位仍有关联业务数据，不能物理删除；请保留单位以保护运动员档案和历史记录");
        }
    }

    private void normalizeUnitName(Unit unit) {
        if (unit == null) {
            throw new IllegalArgumentException("单位信息不能为空");
        }
        unit.setName(UnitNames.normalize(unit.getName()));
        if (unit.getName() == null) {
            throw new IllegalArgumentException("请填写单位名称");
        }
    }

}
