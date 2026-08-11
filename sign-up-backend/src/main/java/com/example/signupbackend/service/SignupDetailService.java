package com.example.signupbackend.service;

import com.example.signupbackend.entity.SignupDetail;
import com.example.signupbackend.entity.SignupDetailPageResult;
import com.example.signupbackend.entity.SignupDetailVO;

import java.util.List;

public interface SignupDetailService {
    List<SignupDetail> findBySignupId(Long signupId);
    SignupDetail findById(Long id);
    List<SignupDetail> findAll();
    List<SignupDetailVO> findFullList();
    SignupDetailPageResult findPage(Long eventId, String unitName, Long contestId, String gender,
                                    int page, int size, Long organizerId);
    SignupDetailPageResult findGroupedList(Long eventId, String unitName, Long contestId, String gender,
                                           int page, int size, boolean includeStats, Long organizerId);
    void createSignupDetail(SignupDetail signupDetail);
    void updateSignupDetail(SignupDetail signupDetail);
    void deleteSignupDetail(Long id);
    void deleteBatch(List<Long> ids);
}
