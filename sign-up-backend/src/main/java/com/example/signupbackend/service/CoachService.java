package com.example.signupbackend.service;

import com.example.signupbackend.entity.Coach;
import java.util.List;
import java.util.Map;

public interface CoachService {
    List<Coach> findByUnitId(Long unitId);
    List<Coach> findByUnitIdAndRole(Long unitId, String role);
    Coach findById(Long id);
    List<Coach> findAll();
    List<Coach> findByConditions(Long unitId, String role, String keyword);
    Map<String, Object> findByConditionsWithPage(Long unitId, String role, String keyword, int page, int size);
    Coach createCoach(Coach coach);
    void updateCoach(Coach coach);
    void deleteCoach(Long id);

    void deleteBatch(List<Long> ids);

    void deleteByUnitId(Long unitId);
}
