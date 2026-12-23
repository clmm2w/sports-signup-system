package com.example.signupbackend.controller;

import com.example.signupbackend.entity.SignupCoach;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import com.example.signupbackend.service.SignupCoachService;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;

@RestController
@RequestMapping("/signup-coach")
public class SignupCoachController {
    @Autowired
    private SignupCoachService signupCoachService;

    @Autowired private SignupService signupService;
    @Autowired private EventService eventService;
    @Autowired private AuthUserResolver authUserResolver;

    @GetMapping("/list")
    public Response<List<SignupCoach>> getSignupCoachList(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam(required = false) Long signupId) {
        User user = requireReader(token);
        if (signupId != null) {
            requireReadableSignup(user, signupId);
            return Response.success(signupCoachService.findBySignupId(signupId));
        }
        if (!ResourceAccessPolicy.isAdmin(user)) throw new SecurityException("请选择具体报名查看教练信息");
        return Response.success(signupCoachService.findAll());
    }

    @GetMapping("/detail/{id}")
    public Response<SignupCoach> getSignupCoach(@RequestHeader(value = "Authorization", required = false) String token,
                                                @PathVariable Long id) {
        User user = requireReader(token);
        SignupCoach coach = signupCoachService.findById(id);
        if (coach == null) throw new IllegalArgumentException("报名教练记录不存在");
        requireReadableSignup(user, coach.getSignupId());
        return Response.success(coach);
    }

    @PostMapping("/create")
    public Response<?> createSignupCoach() {
        return Response.error(410, "该接口已停用，请使用 /signup/save-full 一次性提交完整报名");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteSignupCoach(@PathVariable Long id) {
        return Response.error(410, "该接口已停用，请使用 /signup/save-full 统一提交完整报名");
    }

    @DeleteMapping("/delete-by-signup/{signupId}")
    public Response<?> deleteBySignupId(@PathVariable Long signupId) {
        return Response.error(410, "该接口已停用，请使用 /signup/save-full 统一提交完整报名");
    }
    private User requireReader(String token) {
        User user = authUserResolver.resolve(token);
        ResourceAccessPolicy.requireSignupReader(user);
        return user;
    }

    private void requireReadableSignup(User user, Long id) {
        Signup signup = id == null ? null : signupService.getSignupById(id);
        if (!ResourceAccessPolicy.canReadSignup(user, signup, eventService::findById))
            throw new SecurityException("无权查看该报名教练信息");
    }
}
