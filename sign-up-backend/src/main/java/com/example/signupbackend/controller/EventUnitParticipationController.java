package com.example.signupbackend.controller;

import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventUnitParticipationService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/event-unit-participation")
public class EventUnitParticipationController {
    @Autowired
    private EventUnitParticipationService participationService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @PostMapping("/confirm")
    public Response<EventUnitParticipation> confirm(@RequestHeader(value = "Authorization", required = false) String token,
                                                    @RequestBody Map<String, Long> request) {
        User currentUser = authUserResolver.resolve(token);
        Long eventId = request == null ? null : request.get("eventId");
        Long unitId = request == null ? null : request.get("unitId");
        return Response.success(participationService.confirm(eventId, unitId, currentUser));
    }

    @PutMapping("/{id}/cancel")
    public Response<EventUnitParticipation> cancel(@RequestHeader(value = "Authorization", required = false) String token,
                                                   @PathVariable Long id) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(participationService.cancel(id, currentUser));
    }

    @GetMapping("/my-unit")
    public Response<List<EventUnitParticipation>> myUnit(@RequestHeader(value = "Authorization", required = false) String token) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(participationService.findMyUnitParticipations(currentUser));
    }

    @GetMapping("/event/{eventId}")
    public Response<List<EventUnitParticipation>> byEvent(@RequestHeader(value = "Authorization", required = false) String token,
                                                          @PathVariable Long eventId) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(participationService.findByEvent(eventId, currentUser));
    }
}
