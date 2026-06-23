package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.UnitJoinAuditRequest;
import com.example.signupbackend.entity.UnitJoinRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UnitJoinRequestMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.UnitJoinRequestService;
import com.example.signupbackend.utils.IdCardUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
public class UnitJoinRequestServiceImpl implements UnitJoinRequestService {
    @Autowired
    private UnitJoinRequestMapper requestMapper;

    @Autowired
    private UserUnitBindingMapper bindingMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private UnitMapper unitMapper;

    @Autowired
    private AthleteMapper athleteMapper;

    @Override
    @Transactional
    public UnitJoinRequest create(UnitJoinRequest request, User currentUser) {
        requireUser(currentUser);
        if (!"user".equals(currentUser.getRole())) {
            throw new IllegalArgumentException("当前账号不能申请加入单位");
        }
        if (request == null || request.getUnitId() == null) {
            throw new IllegalArgumentException("请选择单位");
        }
        Unit unit = unitMapper.findById(request.getUnitId());
        if (unit == null) {
            throw new IllegalArgumentException("单位不存在");
        }
        requireText(request.getApplicantName(), "请填写申请人姓名");
        requireText(request.getIdCard(), "请填写证件号");
        requireText(request.getPhone(), "请填写手机号");
        if (bindingMapper.findActiveByUserIdAndUnitId(currentUser.getId(), request.getUnitId()) != null) {
            throw new IllegalArgumentException("当前账号已绑定该单位，不能重复申请");
        }
        if (requestMapper.countPendingByUserAndUnit(currentUser.getId(), request.getUnitId()) > 0) {
            throw new IllegalArgumentException("已有待审核的加入申请");
        }
        request.setUserId(currentUser.getId());
        request.setApplicantName(request.getApplicantName().trim());
        request.setIdCard(request.getIdCard().trim());
        request.setPhone(request.getPhone().trim());
        request.setStatus("pending");
        requestMapper.insert(request);
        return requestMapper.findById(request.getId());
    }

    @Override
    public List<UnitJoinRequest> findMyRequests(User currentUser) {
        requireUser(currentUser);
        return requestMapper.findByUserId(currentUser.getId());
    }

    @Override
    public List<UnitJoinRequest> findByUnit(Long unitId, String status, User currentUser) {
        requireCanAuditUnit(currentUser, unitId);
        return requestMapper.findByUnitId(unitId, status);
    }

    @Override
    @Transactional
    public UnitJoinRequest audit(Long id, UnitJoinAuditRequest auditRequest, User currentUser) {
        requireUser(currentUser);
        UnitJoinRequest request = requestMapper.findById(id);
        if (request == null) {
            throw new IllegalArgumentException("加入申请不存在");
        }
        requireCanAuditUnit(currentUser, request.getUnitId());
        if (!"pending".equals(request.getStatus())) {
            throw new IllegalArgumentException("该申请已处理");
        }
        String status = auditRequest == null ? null : auditRequest.getStatus();
        if ("rejected".equals(status)) {
            request.setStatus("rejected");
            request.setRejectReason(blankToDefault(auditRequest.getRejectReason(), "审核不通过"));
            request.setReviewerId(currentUser.getId());
            requestMapper.updateAudit(request);
            return requestMapper.findById(id);
        }
        if (!"approved".equals(status)) {
            throw new IllegalArgumentException("审核状态不正确");
        }

        Long athleteId = resolveAthleteId(request, auditRequest);

        UserUnitBinding binding = new UserUnitBinding();
        binding.setUserId(request.getUserId());
        binding.setUnitId(request.getUnitId());
        binding.setAthleteId(athleteId);
        binding.setStatus("active");
        binding.setSourceRequestId(request.getId());
        binding.setSourceType("unit_join_request");
        binding.setReviewerId(currentUser.getId());
        binding.setReviewedAt(LocalDateTime.now());
        bindingMapper.insert(binding);
        User applicant = userMapper.findById(request.getUserId());
        if (applicant != null && applicant.getUnitId() == null) {
            userMapper.updateUnitId(request.getUserId(), request.getUnitId());
        }

        request.setStatus("approved");
        request.setRejectReason(null);
        request.setReviewerId(currentUser.getId());
        request.setAthleteId(auditRequest.getAthleteId());
        requestMapper.updateAudit(request);
        return requestMapper.findById(id);
    }

    private Long resolveAthleteId(UnitJoinRequest request, UnitJoinAuditRequest auditRequest) {
        if (auditRequest == null) {
            throw new IllegalArgumentException("审核信息不能为空");
        }
        String idCard = IdCardUtils.normalize(blankToDefault(auditRequest.getIdCard(), request.getIdCard()));
        String idCardError = IdCardUtils.validate(idCard);
        if (!idCardError.isEmpty()) {
            throw new IllegalArgumentException(idCardError);
        }
        Athlete existing = athleteMapper.findByIdCard(idCard);
        if (existing != null) {
            throw new IllegalArgumentException("该身份证号对应的运动员档案已存在，请让学生使用已导入生成的账号登录");
        }
        Athlete athlete = new Athlete();
        athlete.setUnitId(request.getUnitId());
        athlete.setName(blankToDefault(auditRequest.getName(), request.getApplicantName()));
        athlete.setIdCard(idCard);
        athlete.setPhone(blankToDefault(auditRequest.getPhone(), request.getPhone()));
        athlete.setGender(blankToDefault(auditRequest.getGender(), IdCardUtils.gender(idCard)));
        athlete.setBirthdate(auditRequest.getBirthdate() != null ? auditRequest.getBirthdate() : IdCardUtils.birthdate(idCard));
        User applicant = userMapper.findById(request.getUserId());
        if (applicant != null) {
            athlete.setPhotoUrl(applicant.getAvatarUrl());
        }
        requireAthleteFields(athlete);
        athleteMapper.insert(athlete);
        request.setCreatedAthleteId(athlete.getId());
        return athlete.getId();
    }

    private void requireAthleteFields(Athlete athlete) {
        requireText(athlete.getName(), "请填写运动员姓名");
        requireText(athlete.getIdCard(), "请填写运动员证件号");
        requireText(athlete.getPhone(), "请填写运动员手机号");
        requireText(athlete.getGender(), "请填写运动员性别");
        if (athlete.getBirthdate() == null) {
            throw new IllegalArgumentException("请填写运动员出生日期");
        }
    }

    private void requireCanAuditUnit(User user, Long unitId) {
        requireUser(user);
        if ("admin".equals(user.getRole())) {
            return;
        }
        if (isUnitAdmin(user) && Objects.equals(user.getUnitId(), unitId)) {
            return;
        }
        throw new IllegalArgumentException("无权审核该单位申请");
    }

    private boolean isUnitAdmin(User user) {
        return user != null
                && "user".equals(user.getRole())
                && user.getUnitId() != null
                && ("unit_admin".equals(user.getUserType()) || user.getUserType() == null);
    }

    private void requireUser(User currentUser) {
        if (currentUser == null || currentUser.getId() == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new IllegalArgumentException("请先登录");
        }
    }

    private void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
    }

    private String blankToDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }
}
