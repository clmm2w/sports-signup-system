package com.example.signupbackend.service;

import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupAmendment;
import com.example.signupbackend.entity.SignupBriefInfoVO;
import com.example.signupbackend.entity.SignupDraftSnapshot;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.entity.SignupSubmissionRequest;
import com.example.signupbackend.entity.User;

import java.util.List;
import java.util.Map;

public interface SignupService {
    void createSignup(Signup signup);
    Signup saveFullSignup(SignupSubmissionRequest request, User currentUser);
    SignupDraftSnapshot saveDraftSignup(SignupSubmissionRequest request, User currentUser);
    SignupDraftSnapshot getDraftSignup(Long eventId, Long unitId, User currentUser);
    void deleteDraftSignup(Long eventId, Long unitId, User currentUser);
    SignupAmendment.View getAmendment(Long id, User currentUser);
    SignupAmendment.Draft saveAmendment(Long id, SignupAmendment.DraftWrite request, User currentUser);
    Signup resubmitAmendment(Long id, SignupAmendment.Submit request, User currentUser);
    List<SignupAmendment.Summary> getDraftSummaries(Long eventId, User currentUser);
    Signup appendOrCreateFullSignup(SignupSubmissionRequest request, User currentUser);
    Signup startEditSignup(Long id);
    void updateSignup(Signup signup);
    void updateStatus(Long id, String status);
    void updateStatus(Long id, String status, Long expectedRevision);
    void auditStatus(Long id, String status, String rejectReason, Long auditedBy);
    void auditStatus(Long id, String status, String rejectReason, Long auditedBy, Long expectedRevision);
    Signup getSignupById(Long id);
    List<Signup> getSignupsByEventId(Long eventId);
    List<Signup> getSignupsByUnitId(Long unitId);
    List<Signup> getSignupsByUserId(Long userId);
    List<Signup> findAll();
    List<Signup> findByConditions(Long eventId, Long unitId, String status);
    List<Signup> findByEventOrganizerId(Long organizerId);
    Map<String, Object> findByConditionsWithPage(Long eventId, Long unitId, String status, int page, int size);
    Map<String, Object> findScopedPage(Long eventId, Long unitId, String status, int page, int size, Long organizerId);
    void withdrawSignup(Long id);
    void deleteSignup(Long id);
    
    void deleteBatch(List<Long> ids);
    
    void deleteByUnitId(Long unitId);
    void approveBatch(List<Long> ids, Long auditedBy);
    void approveBatch(List<Long> ids, Long auditedBy, Map<Long, Long> expectedRevisions);
    void rejectBatch(List<Long> ids, String rejectReason, Long auditedBy);
    void rejectBatch(List<Long> ids, String rejectReason, Long auditedBy, Map<Long, Long> expectedRevisions);
    
    List<SignupFullInfoVO> getFullInfosByEventId(Long eventId);
    SignupFullInfoVO getFullInfoBySignupId(Long signupId);
    List<SignupBriefInfoVO> getBriefInfosByEventId(Long eventId);
}
