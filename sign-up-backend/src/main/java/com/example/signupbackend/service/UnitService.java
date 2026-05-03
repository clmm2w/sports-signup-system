package com.example.signupbackend.service;

import com.example.signupbackend.entity.Unit;

import java.util.List;
import java.util.Map;

public interface UnitService {
    List<Unit> findAll();
    Unit findById(Long id);
    List<Unit> findByConditions(String type, String area, String keyword);
    Map<String, Object> findByConditionsWithPage(String type, String area, String keyword, int page, int size);
    void createUnit(Unit unit);
    void updateUnit(Unit unit);
    void deleteUnit(Long id);
    void deleteBatch(List<Long> ids);
}
