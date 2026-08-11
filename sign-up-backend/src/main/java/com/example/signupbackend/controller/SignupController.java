package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.BatchAuditRequest;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupBriefInfoVO;
import com.example.signupbackend.entity.SignupDraftSnapshot;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.entity.SignupSubmissionRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.SignupRosterExportService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/signup")
public class SignupController {
    private static final Set<String> ROSTER_EXPORTABLE_STATUSES = Set.of("pending", "approved", "rejected");

    @Autowired
    private SignupService signupService;

    @Autowired
    private SignupRosterExportService signupRosterExportService;

    @Autowired
    private EventService eventService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @Value("${app.external-api-token:m3zxjey6i2ya45kf-token}")
    private String externalApiToken;

    @PostMapping("/create")
    public Response<?> createSignup() {
        return Response.error(410, "该接口已停用，请使用 /signup/save-full 一次性提交完整报名");
    }

    @PostMapping("/save-full")
    public Response<Signup> saveFullSignup(@RequestHeader(value = "Authorization", required = false) String token,
                                           @RequestBody SignupSubmissionRequest request) {
        User currentUser = resolveCurrentUser(token);
        if (currentUser == null) {
            return Response.error(401, "请先登录");
        }
        if (currentUser.getEnabled() != null && currentUser.getEnabled() != 1) {
            return Response.error(403, "账号已被禁用");
        }

        Signup signup = signupService.saveFullSignup(request, currentUser);
        return Response.success(signup);
    }

    @PostMapping("/draft")
    public Response<SignupDraftSnapshot> saveDraftSignup(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestBody SignupSubmissionRequest request) {
        User currentUser = resolveCurrentUser(token);
        if (currentUser == null) {
            return Response.error(401, "请先登录");
        }
        if (currentUser.getEnabled() != null && currentUser.getEnabled() != 1) {
            return Response.error(403, "账号已被禁用");
        }

        return Response.success(signupService.saveDraftSignup(request, currentUser));
    }

    @GetMapping("/draft")
    public Response<SignupDraftSnapshot> getDraftSignup(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam Long eventId,
            @RequestParam Long unitId) {
        User currentUser = resolveCurrentUser(token);
        if (currentUser == null) {
            return Response.error(401, "请先登录");
        }
        return Response.success(signupService.getDraftSignup(eventId, unitId, currentUser));
    }

    @DeleteMapping("/draft")
    public Response<?> deleteDraftSignup(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam Long eventId,
            @RequestParam Long unitId) {
        User currentUser = resolveCurrentUser(token);
        if (currentUser == null) {
            return Response.error(401, "请先登录");
        }
        signupService.deleteDraftSignup(eventId, unitId, currentUser);
        return Response.success("草稿已清除");
    }

    @PutMapping("/update")
    public Response<?> updateSignup() {
        return Response.error(410, "该接口已停用，请使用 /signup/save-full 统一提交，或使用审核接口变更状态");
    }

    @GetMapping("/detail/{id}")
    public Response<Signup> getSignupDetail(@PathVariable Long id) {
        Signup signup = signupService.getSignupById(id);
        return Response.success(signup);
    }

    @GetMapping("/event/{eventId}")
    public Response<List<Signup>> getSignupsByEventId(@PathVariable Long eventId) {
        List<Signup> signups = signupService.getSignupsByEventId(eventId);
        return Response.success(signups);
    }

    @GetMapping("/unit/{unitId}")
    public Response<List<Signup>> getSignupsByUnitId(@PathVariable Long unitId) {
        List<Signup> signups = signupService.getSignupsByUnitId(unitId);
        return Response.success(signups);
    }

    @GetMapping("/user/{userId}")
    public Response<List<Signup>> getSignupsByUserId(@PathVariable Long userId) {
        List<Signup> signups = signupService.getSignupsByUserId(userId);
        return Response.success(signups);
    }

    @GetMapping("/list")
    public Response<List<Signup>> getSignupList() {
        List<Signup> signups = signupService.findAll();
        return Response.success(signups);
    }

    @GetMapping("/my-signups")
    public Response<List<Signup>> getMySignups(@RequestHeader(value = "Authorization", required = false) String token) {
        User user = resolveCurrentUser(token);
        if (user != null) {
            return Response.success(signupService.findByEventOrganizerId(user.getId()));
        }
        return Response.success(List.of());
    }

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getSignupListWithPage(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = signupService.findByConditionsWithPage(eventId, unitId, status, page, size);
        return Response.success(result);
    }

    @PutMapping("/update-status/{id}")
    public Response<?> updateStatus(@RequestHeader(value = "Authorization", required = false) String token,
                                    @PathVariable Long id,
                                    @RequestBody Map<String, String> request) {
        if (!isBackoffice(resolveCurrentUser(token))) {
            return Response.error(403, "无权限");
        }
        String status = request.get("status");
        signupService.updateStatus(id, status);
        return Response.success("状态更新成功");
    }

    @PutMapping("/withdraw/{id}")
    public Response<?> withdrawSignup(@RequestHeader(value = "Authorization", required = false) String token,
                                      @PathVariable Long id) {
        User currentUser = resolveCurrentUser(token);
        Signup signup = signupService.getSignupById(id);
        if (!canWithdrawSignup(currentUser, signup)) {
            return Response.error(403, "无权限");
        }
        signupService.withdrawSignup(id);
        return Response.success("撤回成功");
    }

    @PutMapping("/start-edit/{id}")
    public Response<Signup> startEditSignup(@RequestHeader(value = "Authorization", required = false) String token,
                                            @PathVariable Long id) {
        User currentUser = resolveCurrentUser(token);
        Signup signup = signupService.getSignupById(id);
        if (!canStartEditSignup(currentUser, signup)) {
            return Response.error(403, "无权限");
        }
        Signup updated = signupService.startEditSignup(id);
        return Response.success(updated);
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteSignup(@RequestHeader(value = "Authorization", required = false) String token,
                                    @PathVariable Long id) {
        User currentUser = resolveCurrentUser(token);
        Signup signup = signupService.getSignupById(id);
        if (!canDeleteSignup(currentUser, signup)) {
            return Response.error(403, "无权限");
        }
        signupService.deleteSignup(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        if (!isBackoffice(resolveCurrentUser(token))) {
            return Response.error(403, "无权限");
        }
        signupService.deleteBatch(ids);
        return Response.success("批量删除成功");
    }

    @PutMapping("/approve-batch")
    public Response<?> approveBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                    @RequestBody List<Long> ids) {
        User auditor = resolveCurrentUser(token);
        if (!canAuditSignups(auditor, ids)) {
            return Response.error(403, "无权限");
        }
        signupService.approveBatch(ids, auditor.getId());
        return Response.success("批量审核通过成功");
    }

    @PutMapping("/reject-batch")
    public Response<?> rejectBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody BatchAuditRequest request) {
        User auditor = resolveCurrentUser(token);
        List<Long> ids = request == null ? List.of() : request.getIds();
        if (!canAuditSignups(auditor, ids)) {
            return Response.error(403, "无权限");
        }
        signupService.rejectBatch(
                ids,
                request == null ? null : request.getReason(),
                auditor.getId()
        );
        return Response.success("批量审核拒绝成功");
    }

    @PutMapping("/audit/{id}")
    public Response<?> auditSignup(@RequestHeader(value = "Authorization", required = false) String token,
                                   @PathVariable Long id,
                                   @RequestBody Map<String, String> request) {
        User auditor = resolveCurrentUser(token);
        Signup signup = signupService.getSignupById(id);
        if (!canAuditSignup(auditor, signup)) {
            return Response.error(403, "无权限");
        }
        String status = request.get("status");
        signupService.auditStatus(id, status, request.get("reason"), auditor.getId());
        return Response.success("审核成功");
    }

    @GetMapping("/{signupId}/roster/export")
    public ResponseEntity<byte[]> exportSignupRoster(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long signupId) {
        User currentUser = resolveCurrentUser(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            return rosterError(HttpStatus.UNAUTHORIZED, "请先登录");
        }

        Signup signup = signupService.getSignupById(signupId);
        if (signup == null) {
            return rosterError(HttpStatus.NOT_FOUND, "报名记录不存在");
        }
        if (!canExportSignupRoster(currentUser, signup)) {
            return rosterError(HttpStatus.FORBIDDEN, "无权导出该报名名单");
        }
        if (!ROSTER_EXPORTABLE_STATUSES.contains(signup.getStatus())) {
            return rosterError(HttpStatus.CONFLICT, "当前报名状态不可导出名单");
        }

        try {
            SignupRosterExportService.ExportFile file = signupRosterExportService.generateRoster(signupId);
            String encodedFileName = URLEncoder.encode(file.filename(), StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, file.contentType())
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + encodedFileName + "\"; filename*=UTF-8''" + encodedFileName)
                    .contentLength(file.content().length)
                    .body(file.content());
        } catch (IllegalArgumentException e) {
            return rosterError(HttpStatus.NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            return rosterError(HttpStatus.INTERNAL_SERVER_ERROR, "生成报名名单失败：" + e.getMessage());
        }
    }
    
    @GetMapping("/full-info/{eventId}")
    public Response<List<SignupFullInfoVO>> getFullInfosByEventId(@RequestHeader(value = "Authorization", required = false) String token,
                                                                   @PathVariable Long eventId) {
        User currentUser = resolveCurrentUser(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            return Response.error(401, "请先登录");
        }

        Event event = eventService.findById(eventId);
        if (event == null) {
            return Response.error(404, "赛事不存在");
        }

        List<SignupFullInfoVO> infos = signupService.getFullInfosByEventId(eventId);
        if ("admin".equals(currentUser.getRole())) {
            return Response.success(infos);
        }
        if ("organizer".equals(currentUser.getRole())) {
            if (Objects.equals(event.getOrganizerId(), currentUser.getId()) || Objects.equals(event.getCreatorId(), currentUser.getId())) {
                return Response.success(infos);
            }
            return Response.error(403, "无权查看该赛事报名信息");
        }
        if (isUnitAdmin(currentUser)) {
            List<SignupFullInfoVO> scopedInfos = infos.stream()
                    .filter(info -> Objects.equals(info.getUnitId(), currentUser.getUnitId()))
                    .toList();
            return Response.success(scopedInfos);
        }
        return Response.error(403, "无权限");
    }

    @GetMapping("/full-info/signup/{signupId}")
    public Response<SignupFullInfoVO> getFullInfoBySignupId(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long signupId) {
        User currentUser = resolveCurrentUser(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            return Response.error(401, "请先登录");
        }

        SignupFullInfoVO info = signupService.getFullInfoBySignupId(signupId);
        if (info == null) {
            return Response.error(404, "报名记录不存在");
        }
        if ("admin".equals(currentUser.getRole())) {
            return Response.success(info);
        }
        if (isUnitAdmin(currentUser) && Objects.equals(info.getUnitId(), currentUser.getUnitId())) {
            return Response.success(info);
        }
        if ("organizer".equals(currentUser.getRole())) {
            Event event = eventService.findById(info.getEventId());
            if (event != null && (Objects.equals(event.getOrganizerId(), currentUser.getId())
                    || Objects.equals(event.getCreatorId(), currentUser.getId()))) {
                return Response.success(info);
            }
        }
        return Response.error(403, "无权查看该报名信息");
    }

    @GetMapping("/brief-info/{eventId}")
    public Response<List<SignupBriefInfoVO>> getBriefInfosByEventId(@RequestHeader(value = "X-Api-Token", required = false) String apiToken,
                                                                     @PathVariable Long eventId) {
        if (!isValidExternalApiToken(apiToken)) {
            return Response.error(401, "无效接口Token");
        }
        List<SignupBriefInfoVO> infos = signupService.getBriefInfosByEventId(eventId);
        return Response.success(infos);
    }

    private User resolveCurrentUser(String token) {
        return authUserResolver.resolve(token);
    }

    private ResponseEntity<byte[]> rosterError(HttpStatus status, String message) {
        return ResponseEntity.status(status)
                .contentType(MediaType.parseMediaType("text/plain;charset=UTF-8"))
                .body(message.getBytes(StandardCharsets.UTF_8));
    }

    private boolean isBackoffice(User user) {
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1) {
            return false;
        }
        return "admin".equals(user.getRole()) || "organizer".equals(user.getRole());
    }

    private boolean canAuditSignups(User user, List<Long> ids) {
        if (!isBackoffice(user)) {
            return false;
        }
        if ("admin".equals(user.getRole())) {
            return true;
        }
        if (ids == null) {
            return false;
        }
        return ids.stream()
                .filter(Objects::nonNull)
                .distinct()
                .map(signupService::getSignupById)
                .allMatch(signup -> canAuditSignup(user, signup));
    }

    private boolean canAuditSignup(User user, Signup signup) {
        if (!isBackoffice(user) || signup == null) {
            return false;
        }
        if ("admin".equals(user.getRole())) {
            return true;
        }
        if (signup.getEventId() == null) {
            return false;
        }
        Event event = eventService.findById(signup.getEventId());
        return event != null && (Objects.equals(event.getOrganizerId(), user.getId())
                || Objects.equals(event.getCreatorId(), user.getId()));
    }

    private boolean canDeleteSignup(User user, Signup signup) {
        return signup != null && isBackoffice(user);
    }

    private boolean canWithdrawSignup(User user, Signup signup) {
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1 || signup == null) {
            return false;
        }
        return isBackoffice(user) || (isUnitAdmin(user) && Objects.equals(user.getUnitId(), signup.getUnitId()));
    }

    private boolean canStartEditSignup(User user, Signup signup) {
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1 || signup == null) {
            return false;
        }
        return isUnitAdmin(user) && Objects.equals(user.getUnitId(), signup.getUnitId());
    }

    private boolean canExportSignupRoster(User user, Signup signup) {
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1 || signup == null) {
            return false;
        }
        if (isUnitAdmin(user)) {
            return Objects.equals(user.getUnitId(), signup.getUnitId());
        }
        if ("admin".equals(user.getRole())) {
            return true;
        }
        if (!"organizer".equals(user.getRole()) || signup.getEventId() == null) {
            return false;
        }

        Event event = eventService.findById(signup.getEventId());
        return event != null && (Objects.equals(event.getOrganizerId(), user.getId())
                || Objects.equals(event.getCreatorId(), user.getId()));
    }

    private boolean isUnitAdmin(User user) {
        return user != null
                && "user".equals(user.getRole())
                && user.getUnitId() != null
                && (user.getUserType() == null || "unit_admin".equals(user.getUserType()));
    }

    private boolean isValidExternalApiToken(String apiToken) {
        return externalApiToken != null && externalApiToken.equals(apiToken);
    }
}
