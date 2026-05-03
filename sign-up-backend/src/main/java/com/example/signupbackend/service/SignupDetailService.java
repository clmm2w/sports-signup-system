package com.example.signupbackend.service;

import com.example.signupbackend.entity.SignupDetail;

import java.util.List;

public interface SignupDetailService {
    List<SignupDetail> findBySignupId(Long signupId);
    SignupDetail findById(Long id);
    List<SignupDetail> findAll();
    void createSignupDetail(SignupDetail signupDetail);
    void updateSignupDetail(SignupDetail signupDetail);
    void deleteSignupDetail(Long id);
    void deleteBatch(List<Long> ids);
}