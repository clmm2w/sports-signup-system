package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.UnitCreateRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.UnitCreateRequestMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.UnitCreateRequestService;
import com.example.signupbackend.utils.UnitNames;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class UnitCreateRequestServiceImpl implements UnitCreateRequestService {
    @Autowired
    private UnitCreateRequestMapper requestMapper;

    @Autowired
    private UnitMapper unitMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private UserUnitBindingMapper bindingMapper;

    @Override
    @Transactional
    public UnitCreateRequest create(UnitCreateRequest request, User currentUser) {
        requireLogin(currentUser);
        if ("athlete".equals(currentUser.getUserType())) {
            throw new IllegalArgumentException("请通过单位管理员注册流程创建单位");
        }
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("请填写单位名称");
        }
        request.setName(UnitNames.normalize(request.getName()));
        if (unitMapper.findByName(request.getName()) != null) {
            throw new IllegalArgumentException("该单位已存在，请直接申请加入");
        }
        if (requestMapper.countPendingByUser(currentUser.getId()) > 0) {
            throw new IllegalArgumentException("已有待审核的新建单位申请，请勿重复提交");
        }
        if (requestMapper.countPendingByUserAndName(currentUser.getId(), request.getName()) > 0) {
            throw new IllegalArgumentException("已有同名新建单位申请待审核");
        }
        request.setUserId(currentUser.getId());
        request.setStatus("approved");
        requestMapper.insert(request);
        Unit unit = new Unit();
        unit.setName(UnitNames.normalize(request.getName()));
        unit.setType(request.getType());
        unit.setContactPerson(request.getContactPerson());
        unit.setContactPhone(request.getContactPhone());
        unit.setArea(request.getArea());
        unit.setAddress(request.getAddress());
        unitMapper.insert(unit);

        request.setRejectReason(null);
        request.setReviewerId(currentUser.getId());
        request.setCreatedUnitId(unit.getId());
        bindApplicantToCreatedUnit(request, currentUser.getId(), LocalDateTime.now(), true);
        requestMapper.updateAudit(request);
        return requestMapper.findById(request.getId());
    }

    @Override
    @Transactional
    public List<UnitCreateRequest> findMyRequests(User currentUser) {
        requireLogin(currentUser);
        List<UnitCreateRequest> requests = requestMapper.findByUserId(currentUser.getId());
        for (UnitCreateRequest request : requests) {
            repairApprovedBinding(request);
        }
        return requests;
    }

    @Override
    public List<UnitCreateRequest> findForAdmin(String status, User currentUser) {
        requireAdmin(currentUser);
        return requestMapper.findByStatus(status);
    }

    @Override
    @Transactional
    public UnitCreateRequest audit(Long id, UnitCreateRequest auditRequest, User currentUser) {
        requireAdmin(currentUser);
        UnitCreateRequest request = requestMapper.findById(id);
        if (request == null) {
            throw new IllegalArgumentException("新建单位申请不存在");
        }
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
        if (unitMapper.findByName(request.getName()) != null) {
            throw new IllegalArgumentException("该单位已存在，不能重复创建");
        }
        Unit unit = new Unit();
        unit.setName(UnitNames.normalize(request.getName()));
        unit.setType(request.getType());
        unit.setContactPerson(request.getContactPerson());
        unit.setContactPhone(request.getContactPhone());
        unit.setArea(request.getArea());
        unit.setAddress(request.getAddress());
        unitMapper.insert(unit);

        request.setStatus("approved");
        request.setRejectReason(null);
        request.setReviewerId(currentUser.getId());
        request.setCreatedUnitId(unit.getId());
        bindApplicantToCreatedUnit(request, currentUser.getId(), LocalDateTime.now(), true);
        requestMapper.updateAudit(request);
        return requestMapper.findById(id);
    }

    private void repairApprovedBinding(UnitCreateRequest request) {
        if (!"approved".equals(request.getStatus()) || request.getCreatedUnitId() == null) {
            return;
        }
        bindApplicantToCreatedUnit(request, request.getReviewerId(), request.getReviewedAt(), false);
    }

    private void bindApplicantToCreatedUnit(UnitCreateRequest request, Long reviewerId, LocalDateTime reviewedAt, boolean switchActiveUnit) {
        if (request.getCreatedUnitId() == null) {
            return;
        }
        if (bindingMapper.findActiveByUserIdAndUnitId(request.getUserId(), request.getCreatedUnitId()) == null) {
            if (switchActiveUnit) {
                bindingMapper.unbindActiveByUserId(request.getUserId(), "创建新单位后自动切换单位");
            }
            UserUnitBinding binding = new UserUnitBinding();
            binding.setUserId(request.getUserId());
            binding.setUnitId(request.getCreatedUnitId());
            binding.setStatus("active");
            binding.setSourceRequestId(request.getId());
            binding.setSourceType("unit_create_request");
            binding.setReviewerId(reviewerId);
            binding.setReviewedAt(reviewedAt == null ? LocalDateTime.now() : reviewedAt);
            bindingMapper.insert(binding);
        }

        User applicant = userMapper.findById(request.getUserId());
        if (applicant != null) {
            userMapper.updateUnitId(request.getUserId(), request.getCreatedUnitId());
            if ("user".equals(applicant.getRole())) {
                userMapper.updateUserType(request.getUserId(), "unit_admin");
            }
        }
    }

    private void requireLogin(User currentUser) {
        if (currentUser == null || currentUser.getId() == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new IllegalArgumentException("请先登录");
        }
    }

    private void requireAdmin(User currentUser) {
        requireLogin(currentUser);
        if (!"admin".equals(currentUser.getRole())) {
            throw new IllegalArgumentException("无权审核新建单位申请");
        }
    }

    private String blankToDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }
}
