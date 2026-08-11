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
import com.example.signupbackend.utils.IdentityDocumentUtils;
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
        if (!"user".equals(currentUser.getRole())
                || "unit_admin".equals(currentUser.getUserType())
                || "unit_applicant".equals(currentUser.getUserType())) {
            throw new IllegalArgumentException("只有运动员账号可以申请加入单位");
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
        IdentityDocumentUtils.IdentityDocument accountIdentity = accountIdentity(currentUser);
        IdentityDocumentUtils.IdentityDocument requestedIdentity = IdentityDocumentUtils.normalizeAndValidateManual(
                accountIdentity.type(), accountIdentity.country(), request.getIdCard());
        if (!accountIdentity.number().equals(requestedIdentity.number())) {
            throw new IllegalArgumentException("加入申请的证件号必须与当前账号一致");
        }
        if (bindingMapper.findActiveByUserIdAndUnitId(currentUser.getId(), request.getUnitId()) != null) {
            throw new IllegalArgumentException("当前账号已绑定该单位，不能重复申请");
        }
        if (requestMapper.findPendingIdByUserAndUnitForUpdate(currentUser.getId(), request.getUnitId()) != null) {
            throw new IllegalArgumentException("已有待审核的加入申请");
        }
        request.setUserId(currentUser.getId());
        request.setApplicantName(request.getApplicantName().trim());
        request.setIdCard(accountIdentity.number());
        request.setPhone(blankToDefault(currentUser.getPhone(), request.getPhone()));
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
            int rejected = requestMapper.rejectPending(
                    request.getId(),
                    currentUser.getId(),
                    blankToDefault(auditRequest.getRejectReason(), "审核不通过")
            );
            if (rejected == 0) {
                throw new IllegalArgumentException("该申请已被其他审核操作处理");
            }
            return requestMapper.findById(id);
        }
        if (!"approved".equals(status)) {
            throw new IllegalArgumentException("审核状态不正确");
        }
        if (requestMapper.claimPendingForApproval(request.getId(), currentUser.getId()) == 0) {
            throw new IllegalArgumentException("该申请已被其他审核操作处理");
        }
        if (bindingMapper.findActiveByUserIdAndUnitIdForUpdate(request.getUserId(), request.getUnitId()) != null) {
            throw new IllegalArgumentException("申请账号已绑定当前单位");
        }

        Long athleteId = resolveAthleteId(request, auditRequest);
        if (bindingMapper.findActiveByAthleteIdForUpdate(athleteId) != null) {
            throw new IllegalArgumentException("该运动员档案已被其他账号认领");
        }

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
        request.setAthleteId(athleteId);
        requestMapper.updateAudit(request);
        return requestMapper.findById(id);
    }

    private Long resolveAthleteId(UnitJoinRequest request, UnitJoinAuditRequest auditRequest) {
        if (auditRequest == null) {
            throw new IllegalArgumentException("审核信息不能为空");
        }
        User applicant = userMapper.findById(request.getUserId());
        if (applicant == null) {
            throw new IllegalArgumentException("申请账号不存在");
        }
        IdentityDocumentUtils.IdentityDocument accountIdentity = accountIdentity(applicant);
        String auditIdCard = blankToDefault(auditRequest.getIdCard(), request.getIdCard());
        IdentityDocumentUtils.IdentityDocument auditIdentity = IdentityDocumentUtils.normalizeAndValidateManual(
                accountIdentity.type(), accountIdentity.country(), auditIdCard);
        if (!accountIdentity.number().equals(auditIdentity.number())) {
            throw new IllegalArgumentException("申请证件号与申请账号不一致，请使用运动员本人账号申请");
        }
        String idCard = accountIdentity.number();
        Athlete existing = athleteMapper.findByUnitIdAndIdCardForUpdate(request.getUnitId(), idCard);
        if (existing != null) {
            if (!sameIdentity(existing, accountIdentity)) {
                throw new IllegalArgumentException("单位已有同证件号档案，但证件类型或签发地区不一致，请联系单位管理员核验");
            }
            if (!sameName(existing.getName(), request.getApplicantName())) {
                throw new IllegalArgumentException("单位已有同证件号档案，但姓名不一致，请先人工核验后再审核");
            }
            if ("removed".equals(existing.getStatus())) {
                athleteMapper.reactivate(existing.getId());
            }
            return existing.getId();
        }
        Athlete athlete = new Athlete();
        athlete.setUnitId(request.getUnitId());
        athlete.setName(blankToDefault(auditRequest.getName(), request.getApplicantName()));
        athlete.setIdentityType(accountIdentity.type());
        athlete.setIssuingCountry(accountIdentity.country());
        athlete.setIdCard(idCard);
        athlete.setPhone(blankToDefault(auditRequest.getPhone(), request.getPhone()));
        athlete.setGender(blankToDefault(auditRequest.getGender(), IdCardUtils.gender(idCard)));
        athlete.setBirthdate(auditRequest.getBirthdate() != null ? auditRequest.getBirthdate() : IdCardUtils.birthdate(idCard));
        athlete.setPhotoUrl(applicant.getAvatarUrl());
        requireAthleteFields(athlete);
        athleteMapper.insert(athlete);
        request.setCreatedAthleteId(athlete.getId());
        return athlete.getId();
    }

    private IdentityDocumentUtils.IdentityDocument accountIdentity(User user) {
        if (user == null || user.getIdCard() == null || user.getIdCard().isBlank()) {
            throw new IllegalArgumentException("当前账号未完成实名信息，无法申请加入单位");
        }
        String type = IdentityDocumentUtils.normalizeType(user.getIdentityType());
        if (type.isEmpty() || IdentityDocumentUtils.LEGACY_UNKNOWN.equals(type)) {
            type = IdentityDocumentUtils.inferSupportedType(user.getIdCard());
        }
        String country = IdentityDocumentUtils.normalizeCountry(user.getIssuingCountry());
        return IdentityDocumentUtils.normalizeAndValidateManual(type, country, user.getIdCard());
    }

    private boolean sameIdentity(Athlete athlete, IdentityDocumentUtils.IdentityDocument accountIdentity) {
        return athlete != null
                && Objects.equals(athlete.getIdCard(), accountIdentity.number())
                && Objects.equals(IdentityDocumentUtils.normalizeType(athlete.getIdentityType()), accountIdentity.type())
                && Objects.equals(IdentityDocumentUtils.normalizeCountry(athlete.getIssuingCountry()), accountIdentity.country());
    }

    private boolean sameName(String athleteName, String applicantName) {
        return Objects.equals(
                athleteName == null ? "" : athleteName.trim(),
                applicantName == null ? "" : applicantName.trim()
        );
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
