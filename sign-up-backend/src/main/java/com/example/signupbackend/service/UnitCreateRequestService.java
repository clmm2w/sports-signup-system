package com.example.signupbackend.service;

import com.example.signupbackend.entity.UnitCreateRequest;
import com.example.signupbackend.entity.User;

import java.util.List;

public interface UnitCreateRequestService {
    UnitCreateRequest create(UnitCreateRequest request, User currentUser);
    List<UnitCreateRequest> findMyRequests(User currentUser);
    List<UnitCreateRequest> findForAdmin(String status, User currentUser);
    UnitCreateRequest audit(Long id, UnitCreateRequest auditRequest, User currentUser);
}
