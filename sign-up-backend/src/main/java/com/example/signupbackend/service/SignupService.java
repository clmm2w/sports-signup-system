package com.example.signupbackend.service;

import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupFullInfoVO;

import java.util.List;
import java.util.Map;

public interface SignupService {
    void createSignup(Signup signup);
    void updateSignup(Signup signup);
    void updateStatus(Long id, String status);
    Signup getSignupById(Long id);
    List<Signup> getSignupsByEventId(Long eventId);
    List<Signup> getSignupsByUnitId(Long unitId);
    List<Signup> getSignupsByUserId(Long userId);
    List<Signup> findAll();
    List<Signup> findByConditions(Long eventId, Long unitId, String status);
    List<Signup> findByEventCreatorId(Long creatorId);
    Map<String, Object> findByConditionsWithPage(Long eventId, Long unitId, String status, int page, int size);
    void deleteSignup(Long id);
    
    void deleteBatch(List<Long> ids);
    
    void deleteByUnitId(Long unitId);
    void approveBatch(List<Long> ids);
    void rejectBatch(List<Long> ids);
    
    List<SignupFullInfoVO> getFullInfosByEventId(Long eventId);
}
