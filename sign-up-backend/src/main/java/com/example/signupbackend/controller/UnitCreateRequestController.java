package com.example.signupbackend.controller;

import com.example.signupbackend.entity.UnitCreateRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.UnitCreateRequestService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/unit-create-request")
public class UnitCreateRequestController {
    @Autowired
    private UnitCreateRequestService unitCreateRequestService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @PostMapping("/create")
    public Response<UnitCreateRequest> create(@RequestHeader(value = "Authorization", required = false) String token,
                                              @RequestBody UnitCreateRequest request) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitCreateRequestService.create(request, currentUser));
    }

    @GetMapping("/my")
    public Response<List<UnitCreateRequest>> getMyRequests(@RequestHeader(value = "Authorization", required = false) String token) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitCreateRequestService.findMyRequests(currentUser));
    }

    @GetMapping("/list")
    public Response<List<UnitCreateRequest>> getList(@RequestHeader(value = "Authorization", required = false) String token,
                                                     @RequestParam(required = false) String status) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitCreateRequestService.findForAdmin(status, currentUser));
    }

    @PutMapping("/{id}/audit")
    public Response<UnitCreateRequest> audit(@RequestHeader(value = "Authorization", required = false) String token,
                                             @PathVariable Long id,
                                             @RequestBody UnitCreateRequest request) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(unitCreateRequestService.audit(id, request, currentUser));
    }
}
