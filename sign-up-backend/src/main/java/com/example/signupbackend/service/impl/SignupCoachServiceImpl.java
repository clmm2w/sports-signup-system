package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.SignupCoach;
import com.example.signupbackend.mapper.SignupCoachMapper;
import com.example.signupbackend.service.SignupCoachService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SignupCoachServiceImpl implements SignupCoachService {
    @Autowired
    private SignupCoachMapper signupCoachMapper;

    @Override
    public List<SignupCoach> findBySignupId(Long signupId) {
        return signupCoachMapper.findBySignupId(signupId);
    }

    @Override
    public SignupCoach findById(Long id) {
        return signupCoachMapper.findById(id);
    }

    @Override
    public List<SignupCoach> findAll() {
        return signupCoachMapper.findAll();
    }

    @Override
    public void createSignupCoach(SignupCoach signupCoach) {
        signupCoachMapper.insert(signupCoach);
    }

    @Override
    public void deleteSignupCoach(Long id) {
        signupCoachMapper.delete(id);
    }

    @Override
    public void deleteBySignupId(Long signupId) {
        signupCoachMapper.deleteBySignupId(signupId);
    }
}