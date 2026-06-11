package com.example.signupbackend.service;

import com.example.signupbackend.entity.UnitJoinAuditRequest;
import com.example.signupbackend.entity.UnitJoinRequest;
import com.example.signupbackend.entity.User;

import java.util.List;

public interface UnitJoinRequestService {
    UnitJoinRequest create(UnitJoinRequest request, User currentUser);
    List<UnitJoinRequest> findMyRequests(User currentUser);
    List<UnitJoinRequest> findByUnit(Long unitId, String status, User currentUser);
    UnitJoinRequest audit(Long id, UnitJoinAuditRequest auditRequest, User currentUser);
}
