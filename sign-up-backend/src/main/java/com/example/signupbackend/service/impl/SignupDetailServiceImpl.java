package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.SignupDetail;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.service.SignupDetailService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SignupDetailServiceImpl implements SignupDetailService {
    @Autowired
    private SignupDetailMapper signupDetailMapper;

    @Override
    public List<SignupDetail> findBySignupId(Long signupId) {
        return signupDetailMapper.findBySignupId(signupId);
    }

    @Override
    public SignupDetail findById(Long id) {
        return signupDetailMapper.findById(id);
    }

    @Override
    public List<SignupDetail> findAll() {
        return signupDetailMapper.findAll();
    }

    @Override
    public void createSignupDetail(SignupDetail signupDetail) {
        signupDetailMapper.insert(signupDetail);
    }

    @Override
    public void updateSignupDetail(SignupDetail signupDetail) {
        signupDetailMapper.update(signupDetail);
    }

    @Override
    public void deleteSignupDetail(Long id) {
        signupDetailMapper.delete(id);
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        signupDetailMapper.deleteBatch(ids);
    }
}