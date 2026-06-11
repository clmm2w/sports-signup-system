package com.example.signupbackend.controller;

import com.example.signupbackend.entity.UnitJoinAuditRequest;
import com.example.signupbackend.entity.UnitJoinRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.UnitJoinRequestService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/unit-join-request")
public class UnitJoinRequestController {
    @Autowired
    private UnitJoinRequestService unitJoinRequestService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @PostMapping("/create")
    public Response<UnitJoinRequest> create(@RequestHeader(value = "Authorization", required = false) String token,
                                            @RequestBody UnitJoinRequest request) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitJoinRequestService.create(request, currentUser));
    }

    @GetMapping("/my")
    public Response<List<UnitJoinRequest>> getMyRequests(@RequestHeader(value = "Authorization", required = false) String token) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitJoinRequestService.findMyRequests(currentUser));
    }

    @GetMapping("/unit/{unitId}")
    public Response<List<UnitJoinRequest>> getUnitRequests(@RequestHeader(value = "Authorization", required = false) String token,
                                                           @PathVariable Long unitId,
                                                           @RequestParam(required = false) String status) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitJoinRequestService.findByUnit(unitId, status, currentUser));
    }

    @PutMapping("/{id}/audit")
    public Response<UnitJoinRequest> audit(@RequestHeader(value = "Authorization", required = false) String token,
                                           @PathVariable Long id,
                                           @RequestBody UnitJoinAuditRequest request) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitJoinRequestService.audit(id, request, currentUser));
    }
}
