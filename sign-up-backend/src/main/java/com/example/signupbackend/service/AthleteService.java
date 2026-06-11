package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import java.util.List;
import java.util.Map;

public interface AthleteService {
    List<Athlete> findByUnitId(Long unitId);
    Athlete findById(Long id);
    List<Athlete> findAll();
    List<Athlete> findByConditions(Long unitId, String gender, String keyword);
    Map<String, Object> findByConditionsWithPage(Long unitId, String gender, String keyword, int page, int size);
    Athlete createAthlete(Athlete athlete);
    Athlete updateAthlete(Athlete athlete);
    void deleteAthlete(Long id);
    void deleteBatch(List<Long> ids);
    void deleteByUnitId(Long unitId);
    void batchCreate(List<Athlete> athletes);
}
