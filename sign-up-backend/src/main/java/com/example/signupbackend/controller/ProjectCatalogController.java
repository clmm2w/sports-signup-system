package com.example.signupbackend.controller;

import com.example.signupbackend.entity.ProjectCatalogEntry;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.ProjectCatalogService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/project-catalog")
public class ProjectCatalogController {
    @Autowired
    private ProjectCatalogService projectCatalogService;
    @Autowired
    private AuthUserResolver authUserResolver;

    @GetMapping("/list")
    public Response<List<ProjectCatalogEntry>> list(@RequestHeader(value = "Authorization", required = false) String token) {
        requireAdmin(token);
        return Response.success(projectCatalogService.listAdminCatalog());
    }

    @PostMapping("/create")
    public Response<ProjectCatalogEntry> create(@RequestHeader(value = "Authorization", required = false) String token,
                                                @RequestBody ProjectCatalogEntry item) {
        requireAdmin(token);
        return Response.success(projectCatalogService.create(item));
    }

    @PutMapping("/update")
    public Response<ProjectCatalogEntry> update(@RequestHeader(value = "Authorization", required = false) String token,
                                                @RequestBody ProjectCatalogEntry item) {
        requireAdmin(token);
        return Response.success(projectCatalogService.update(item));
    }

    private User requireAdmin(String token) {
        User currentUser = authUserResolver.resolve(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        if (!"admin".equals(currentUser.getRole())) {
            throw new SecurityException("无权操作项目管理");
        }
        return currentUser;
    }
}
