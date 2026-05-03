package com.example.signupbackend.service;

import com.example.signupbackend.entity.SignupCoach;

import java.util.List;

public interface SignupCoachService {
    List<SignupCoach> findBySignupId(Long signupId);
    SignupCoach findById(Long id);
    List<SignupCoach> findAll();
    void createSignupCoach(SignupCoach signupCoach);
    void deleteSignupCoach(Long id);
    void deleteBySignupId(Long signupId);
}