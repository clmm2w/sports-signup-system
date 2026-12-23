package com.example.signupbackend.controller;

import com.example.signupbackend.entity.BadgePreviewCandidateVO;
import com.example.signupbackend.entity.BadgeTemplateStatusVO;
import com.example.signupbackend.entity.BadgeTemplateVersion;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.BadgeTemplateService;
import com.example.signupbackend.service.impl.BadgeExportServiceImpl;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/event/{eventId}/badge-templates")
public class BadgeTemplateController {
    private final BadgeTemplateService templateService;
    private final BadgeExportServiceImpl badgeExportService;
    private final AuthUserResolver authUserResolver;

    public BadgeTemplateController(BadgeTemplateService templateService,
                                   BadgeExportServiceImpl badgeExportService,
                                   AuthUserResolver authUserResolver) {
        this.templateService = templateService;
        this.badgeExportService = badgeExportService;
        this.authUserResolver = authUserResolver;
    }

    @GetMapping
    public Response<List<BadgeTemplateStatusVO>> list(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long eventId) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(badgeExportService.templateStatuses(eventId, currentUser));
    }

    @PostMapping("/defaults")
    public Response<Void> applyDefaults(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long eventId) {
        templateService.applyDefaults(eventId, authUserResolver.resolve(token));
        return Response.success();
    }

    @PostMapping("/{role}")
    public Response<BadgeTemplateVersion> upload(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long eventId,
            @PathVariable String role,
            @RequestParam("file") MultipartFile file) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(templateService.upload(eventId, role, file, currentUser));
    }

    @GetMapping("/{role}/candidates")
    public Response<List<BadgePreviewCandidateVO>> candidates(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long eventId,
            @PathVariable String role,
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(
                badgeExportService.previewCandidates(eventId, role, keyword, page, pageSize, currentUser)
        );
    }

    @GetMapping("/{role}/preview")
    public ResponseEntity<byte[]> preview(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long eventId,
            @PathVariable String role,
            @RequestParam(required = false) String personKey) {
        User currentUser = authUserResolver.resolve(token);
        byte[] image = badgeExportService.previewBadge(eventId, role, personKey, currentUser);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(0, TimeUnit.SECONDS).noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"badge-preview.png\"")
                .body(image);
    }
}
