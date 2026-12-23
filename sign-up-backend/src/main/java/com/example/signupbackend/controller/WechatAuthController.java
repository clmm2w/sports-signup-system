package com.example.signupbackend.controller;

import com.example.signupbackend.service.impl.WechatAuthService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/user/wechat")
@RequiredArgsConstructor
public class WechatAuthController {
    private final WechatAuthService service;
    private final AuthUserResolver resolver;

    @PostMapping("/login")
    public Response<?> login(@RequestBody Map<String,String> body) {
        return Response.success(service.login(body.get("code")));
    }

    @PostMapping("/phone")
    public Response<?> phone(@RequestBody Map<String,String> body) {
        return Response.success(service.phone(body.get("ticket"), body.get("code")));
    }

    @PostMapping("/bind")
    public Response<?> bind(@RequestBody Map<String,String> body) {
        return Response.success(service.complete(body, false));
    }

    @PostMapping("/register")
    public Response<?> register(@RequestBody Map<String,String> body) {
        return Response.success(service.complete(body, true));
    }

    @PostMapping("/unbind")
    public Response<?> unbind(@RequestHeader("Authorization") String auth, @RequestBody Map<String,String> body) {
        service.unbind(resolver.resolve(auth), body.get("password"));
        return Response.success();
    }
}
