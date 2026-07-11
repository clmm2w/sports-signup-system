package com.example.signupbackend.controller;

import com.example.signupbackend.entity.DashboardOverviewVO;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.DashboardService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/dashboard")
public class DashboardController {
    private final AuthUserResolver authUserResolver;
    private final DashboardService dashboardService;

    public DashboardController(AuthUserResolver authUserResolver, DashboardService dashboardService) {
        this.authUserResolver = authUserResolver;
        this.dashboardService = dashboardService;
    }

    @GetMapping("/overview")
    public Response<DashboardOverviewVO> getOverview(
            @RequestHeader(value = "Authorization", required = false) String token) {
        User user = authUserResolver.resolve(token);
        if (user == null) {
            return Response.error(401, "请先登录");
        }
        if (!"admin".equals(user.getRole()) && !"organizer".equals(user.getRole())) {
            return Response.error(403, "当前账号无权访问管理总览");
        }
        return Response.success(dashboardService.getOverview(user));
    }
}
