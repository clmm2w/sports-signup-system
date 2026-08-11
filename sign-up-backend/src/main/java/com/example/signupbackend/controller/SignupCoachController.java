package com.example.signupbackend.controller;

import com.example.signupbackend.entity.SignupCoach;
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

    @GetMapping("/list")
    public Response<List<SignupCoach>> getSignupCoachList(@RequestParam(required = false) Long signupId) {
        List<SignupCoach> coaches;
        if (signupId != null) {
            coaches = signupCoachService.findBySignupId(signupId);
        } else {
            coaches = signupCoachService.findAll();
        }
        return Response.success(coaches);
    }

    @GetMapping("/detail/{id}")
    public Response<SignupCoach> getSignupCoach(@PathVariable Long id) {
        SignupCoach coach = signupCoachService.findById(id);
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
}
