package com.example.signupbackend.controller;

import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventUnitParticipationService;
import com.example.signupbackend.service.IncompleteSignupUnitExportService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/event-unit-participation")
public class EventUnitParticipationController {
    @Autowired
    private EventUnitParticipationService participationService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @Autowired
    private IncompleteSignupUnitExportService incompleteSignupUnitExportService;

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
                                                   @PathVariable Long id,
                                                   @RequestBody(required = false) Map<String, String> request) {
        User currentUser = authUserResolver.resolve(token);
        return Response.success(participationService.cancel(
                id,
                request == null ? null : request.get("reason"),
                currentUser
        ));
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

    @GetMapping("/event/{eventId}/incomplete-signup/export")
    public ResponseEntity<byte[]> exportIncompleteSignupUnits(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long eventId) {
        User currentUser = authUserResolver.resolve(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            return exportError(HttpStatus.UNAUTHORIZED, "请先登录");
        }

        try {
            IncompleteSignupUnitExportService.ExportFile file =
                    incompleteSignupUnitExportService.generate(eventId, currentUser);
            String encodedFileName = URLEncoder.encode(file.filename(), StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, file.contentType())
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + encodedFileName + "\"; filename*=UTF-8''" + encodedFileName)
                    .contentLength(file.content().length)
                    .body(file.content());
        } catch (SecurityException e) {
            return exportError(HttpStatus.FORBIDDEN, e.getMessage());
        } catch (IllegalArgumentException e) {
            return exportError(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            return exportError(HttpStatus.INTERNAL_SERVER_ERROR, "生成未完成报名单位名单失败");
        }
    }

    private ResponseEntity<byte[]> exportError(HttpStatus status, String message) {
        return ResponseEntity.status(status)
                .contentType(MediaType.parseMediaType("text/plain;charset=UTF-8"))
                .body(message.getBytes(StandardCharsets.UTF_8));
    }
}
