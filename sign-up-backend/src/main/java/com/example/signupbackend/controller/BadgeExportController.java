package com.example.signupbackend.controller;

import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeVerifyVO;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.BadgeExportService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/badges")
public class BadgeExportController {
    @Autowired
    private BadgeExportService badgeExportService;

    @Autowired
    private AuthUserResolver authUserResolver;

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
