package com.example.signupbackend.controller;

import com.example.signupbackend.entity.SignupIntention;
import com.example.signupbackend.entity.SignupIntentionAuditRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.SignupIntentionService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/signup-intention")
public class SignupIntentionController {
    @Autowired
    private SignupIntentionService signupIntentionService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @Value("${app.signup.intention-enabled:false}")
    private boolean signupIntentionEnabled;

    @PostMapping("/create")
    public Response<SignupIntention> create(@RequestHeader(value = "Authorization", required = false) String token,
                                            @RequestBody SignupIntention intention) {
        if (!signupIntentionEnabled) return Response.error(410, "报名意向已暂停，请由单位管理员统一报名");
        User currentUser = authUserResolver.resolve(token);
        return Response.success(signupIntentionService.create(intention, currentUser));
    }

    @GetMapping("/my")
    public Response<List<SignupIntention>> getMyIntentions(@RequestHeader(value = "Authorization", required = false) String token) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(signupIntentionService.findMyIntentions(currentUser));
    }

    @GetMapping("/unit/{unitId}")
    public Response<List<SignupIntention>> getUnitIntentions(@RequestHeader(value = "Authorization", required = false) String token,
                                                             @PathVariable Long unitId,
                                                             @RequestParam(required = false) Long eventId,
                                                             @RequestParam(required = false) String status) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(signupIntentionService.findByUnit(unitId, eventId, status, currentUser));
    }

    @GetMapping("/eligible-athletes")
    public Response<List<SignupIntention>> getEligibleAthletes(@RequestHeader(value = "Authorization", required = false) String token,
                                                               @RequestParam Long eventId,
                                                               @RequestParam Long unitId) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(signupIntentionService.findEligibleAthletes(eventId, unitId, currentUser));
    }

    @PutMapping("/{id}/audit")
    public Response<SignupIntention> audit(@RequestHeader(value = "Authorization", required = false) String token,
                                           @PathVariable Long id,
                                           @RequestBody SignupIntentionAuditRequest request) {
        if (!signupIntentionEnabled) return Response.error(410, "报名意向审核已暂停");
        User currentUser = authUserResolver.resolve(token);
        return Response.success(signupIntentionService.audit(id, request, currentUser));
    }

}
