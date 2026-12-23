package com.example.signupbackend.controller;

import com.example.signupbackend.entity.EventStaffMember;
import com.example.signupbackend.entity.EventStaffRole;
import com.example.signupbackend.service.EventStaffService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/event/{eventId}/staff")
public class EventStaffController {
    private final EventStaffService staffService;
    private final AuthUserResolver authUserResolver;

    public EventStaffController(EventStaffService staffService, AuthUserResolver authUserResolver) {
        this.staffService = staffService;
        this.authUserResolver = authUserResolver;
    }

    @GetMapping
    public Response<EventStaffService.Roster> getRoster(@PathVariable Long eventId,
            @RequestHeader(value = "Authorization", required = false) String token) {
        return Response.success(staffService.getRoster(eventId, authUserResolver.resolve(token)));
    }

    @PostMapping("/roles")
    public Response<EventStaffRole> createRole(@PathVariable Long eventId, @RequestBody RoleInput input,
            @RequestHeader(value = "Authorization", required = false) String token) {
        return Response.success(staffService.saveRole(eventId, null, input.name(), authUserResolver.resolve(token)));
    }

    @PutMapping("/roles/{roleId}")
    public Response<EventStaffRole> updateRole(@PathVariable Long eventId, @PathVariable Long roleId,
            @RequestBody RoleInput input, @RequestHeader(value = "Authorization", required = false) String token) {
        return Response.success(staffService.saveRole(eventId, roleId, input.name(), authUserResolver.resolve(token)));
    }

    @DeleteMapping("/roles/{roleId}")
    public Response<Void> deleteRole(@PathVariable Long eventId, @PathVariable Long roleId,
            @RequestHeader(value = "Authorization", required = false) String token) {
        staffService.deleteRole(eventId, roleId, authUserResolver.resolve(token));
        return Response.success();
    }

    @PostMapping("/members")
    public Response<EventStaffMember> createMember(@PathVariable Long eventId,
            @RequestBody EventStaffService.MemberInput input,
            @RequestHeader(value = "Authorization", required = false) String token) {
        return Response.success(staffService.saveMember(eventId, null, input, authUserResolver.resolve(token)));
    }

    @PutMapping("/members/{memberId}")
    public Response<EventStaffMember> updateMember(@PathVariable Long eventId, @PathVariable Long memberId,
            @RequestBody EventStaffService.MemberInput input,
            @RequestHeader(value = "Authorization", required = false) String token) {
        return Response.success(staffService.saveMember(eventId, memberId, input, authUserResolver.resolve(token)));
    }

    @DeleteMapping("/members/{memberId}")
    public Response<Void> deleteMember(@PathVariable Long eventId, @PathVariable Long memberId,
            @RequestHeader(value = "Authorization", required = false) String token) {
        staffService.deleteMember(eventId, memberId, authUserResolver.resolve(token));
        return Response.success();
    }

    @ExceptionHandler(EventStaffService.ConflictException.class)
    public Response<Void> handleConflict(EventStaffService.ConflictException error) {
        return Response.error(409, error.getMessage());
    }

    public record RoleInput(String name) {
    }
}
