package com.example.signupbackend.controller;

import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeExportTaskVO;
import com.example.signupbackend.entity.BadgeDownloadVO;
import com.example.signupbackend.entity.BadgeVerifyVO;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.BadgeExportService;
import com.example.signupbackend.service.BadgeExportTaskService;
import com.example.signupbackend.service.BadgeTemplateGuideService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/badges")
public class BadgeExportController {
    @Autowired
    private BadgeExportService badgeExportService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @Autowired
    private BadgeExportTaskService badgeExportTaskService;

    @Autowired
    private BadgeTemplateGuideService badgeTemplateGuideService;

    @GetMapping("/template-kit")
    public ResponseEntity<byte[]> downloadTemplateKit(
            @RequestHeader(value = "Authorization", required = false) String token) {
        try {
            User currentUser = authUserResolver.resolve(token);
            if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1
                    || (!"admin".equals(currentUser.getRole()) && !"organizer".equals(currentUser.getRole()))) {
                return textResponse(HttpStatus.FORBIDDEN, "无权下载名牌模板设计指引");
            }
            String fileName = URLEncoder.encode("名牌模板设计指引.zip", StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, "application/zip")
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"badge-template-kit.zip\"; filename*=UTF-8''" + fileName)
                    .body(badgeTemplateGuideService.createKit());
        } catch (Exception e) {
            return textResponse(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
        }
    }

    @PostMapping("/exports")
    public Response<BadgeExportTaskVO> createExport(@RequestHeader(value = "Authorization", required = false) String token,
                                                    @RequestBody BadgeExportRequest request) {
        try {
            User currentUser = authUserResolver.resolve(token);
            return Response.success(badgeExportTaskService.create(request, currentUser));
        } catch (SecurityException e) {
            return Response.error(403, e.getMessage());
        } catch (IllegalArgumentException e) {
            return Response.error(400, e.getMessage());
        } catch (Exception e) {
            return Response.error(500, e.getMessage());
        }
    }

    @GetMapping("/exports/{taskId}")
    public Response<BadgeExportTaskVO> getExport(@RequestHeader(value = "Authorization", required = false) String token,
                                                 @PathVariable String taskId) {
        try {
            return Response.success(badgeExportTaskService.find(taskId, authUserResolver.resolve(token)));
        } catch (SecurityException e) {
            return Response.error(403, e.getMessage());
        } catch (IllegalArgumentException e) {
            return Response.error(404, e.getMessage());
        } catch (Exception e) {
            return Response.error(500, e.getMessage());
        }
    }

    @GetMapping("/exports")
    public Response<List<BadgeExportTaskVO>> listExports(@RequestHeader(value = "Authorization", required = false) String token,
                                                         @RequestParam Long eventId) {
        try {
            return Response.success(badgeExportTaskService.findRecent(eventId, authUserResolver.resolve(token)));
        } catch (SecurityException e) {
            return Response.error(403, e.getMessage());
        } catch (Exception e) {
            return Response.error(500, e.getMessage());
        }
    }

    @GetMapping("/exports/{taskId}/download-url")
    public Response<BadgeDownloadVO> getDownloadUrl(@RequestHeader(value = "Authorization", required = false) String token,
                                                     @PathVariable String taskId) {
        try {
            return Response.success(badgeExportTaskService.createDownload(taskId, authUserResolver.resolve(token)));
        } catch (SecurityException e) {
            return Response.error(403, e.getMessage());
        } catch (IllegalArgumentException e) {
            return Response.error(404, e.getMessage());
        } catch (Exception e) {
            return Response.error(409, e.getMessage());
        }
    }

    @GetMapping("/exports/{taskId}/file")
    public void streamExport(@RequestHeader(value = "Authorization", required = false) String token,
                             @PathVariable String taskId,
                             HttpServletResponse response) throws IOException {
        try {
            User currentUser = authUserResolver.resolve(token);
            response.setContentType("application/zip");
            response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
            badgeExportTaskService.streamDownload(taskId, currentUser, response.getOutputStream(), fileName -> {
                String encodedFileName = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
                response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=badges.zip; filename*=UTF-8''" + encodedFileName);
            });
        } catch (SecurityException denied) {
            response.sendError(HttpStatus.FORBIDDEN.value(), denied.getMessage());
        } catch (IllegalArgumentException missing) {
            response.sendError(HttpStatus.NOT_FOUND.value(), missing.getMessage());
        } catch (IllegalStateException unavailable) {
            response.sendError(HttpStatus.CONFLICT.value(), unavailable.getMessage());
        }
    }

    @PostMapping("/export")
    public ResponseEntity<byte[]> exportBadges(@RequestHeader(value = "Authorization", required = false) String token,
                                               @RequestBody BadgeExportRequest request) {
        try {
            User currentUser = authUserResolver.resolve(token);
            BadgeExportService.ExportFile file = badgeExportService.exportBadges(request, currentUser);
            String encodedFileName = URLEncoder.encode(file.filename(), StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, file.contentType())
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + encodedFileName + "\"; filename*=UTF-8''" + encodedFileName)
                    .body(file.content());
        } catch (SecurityException e) {
            return textResponse(HttpStatus.FORBIDDEN, e.getMessage());
        } catch (IllegalArgumentException e) {
            return textResponse(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            return textResponse(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
        }
    }

    @GetMapping("/verify")
    public Response<BadgeVerifyVO> verify(@RequestParam String token) {
        return Response.success(badgeExportService.verify(token));
    }

    private ResponseEntity<byte[]> textResponse(HttpStatus status, String message) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                .body((message == null || message.isBlank() ? "操作失败" : message).getBytes(StandardCharsets.UTF_8));
    }
}
