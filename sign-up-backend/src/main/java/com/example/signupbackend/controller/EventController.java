package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventBriefInfoVO;
import com.example.signupbackend.entity.EventDelegationRulesRequest;
import com.example.signupbackend.entity.EventDelegationRulesVO;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventDelegationRuleService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.EventRegulationStorageService;
import com.example.signupbackend.service.BadgeTemplateService;
import com.example.signupbackend.service.OrderBookService;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.service.WeighInSheetExportService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.RequestRateLimiter;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.time.Duration;

@RestController
@RequestMapping("/event")
public class EventController {
    @Autowired private EventReadAccess readAccess;
    @Autowired
    private EventService eventService;
    
    @Autowired
    private UserService userService;

    @Autowired
    private AuthUserResolver authUserResolver;

    @Autowired
    private RequestRateLimiter requestRateLimiter;

    @Autowired
    private OrderBookService orderBookService;

    @Autowired
    private WeighInSheetExportService weighInSheetExportService;

    @Autowired
    private EventRegulationStorageService eventRegulationStorageService;

    @Autowired
    private EventDelegationRuleService eventDelegationRuleService;

    @Autowired
    private BadgeTemplateService badgeTemplateService;

    @Value("${app.upload.path}")
    private String uploadPath;

    @Value("${app.external-api-token:}")
    private String externalApiToken;

    @GetMapping("/list")
    public Response<List<Event>> getEventList() {
        return Response.success(eventService.findApproved().stream().map(this::publicEvent).toList());
    }

    // Do not modify the shared approved-events cache or disclose internal review and file fields.
    private Event publicEvent(Event event) {
        Event copy = new Event();
        org.springframework.beans.BeanUtils.copyProperties(event,copy,"creatorName","creatorId","organizerId",
                "auditedBy","auditedAt","rejectReason","orderBookPath","entryRules");
        return copy;
    }

    @GetMapping("/list/all")
    public Response<List<Event>> getAllEventList() {
        requireAdmin(null);
        List<Event> events = eventService.findAll();
        return Response.success(events);
    }

    @GetMapping("/my-events")
    public Response<List<Event>> getMyEvents(@RequestHeader(value = "Authorization", required = false) String token) {
        User user = authUserResolver.resolve(token);
        if (user != null) {
            return Response.success(eventService.findByOrganizerId(user.getId()));
        }
        return Response.success(List.of());
    }

    @Value("${app.arrangement-login:false}")
    private boolean arrangementLogin;

    public record OrganizerLogin(Long id, String username) {}

    @GetMapping("/organizer/directory")
    public Response<List<OrganizerLogin>> organizerDirectory(@RequestHeader(value = "X-Api-Token", required = false) String token) {
        if (!arrangementLogin || !isValidExternalApiToken(token)) return Response.error(401, "无效接口Token");
        return Response.success(userService.findOrganizers().stream()
                .filter(u -> Integer.valueOf(1).equals(u.getEnabled()) && u.getUsername() != null && !u.getUsername().isBlank())
                .map(u -> new OrganizerLogin(u.getId(), u.getUsername())).toList());
    }

    @GetMapping("/organizer/linked-events")
    public Response<List<EventBriefInfoVO>> linkedEvents(@RequestHeader(value = "X-Api-Token", required = false) String token,
                                                        @RequestParam Long id) {
        if (!arrangementLogin || !isValidExternalApiToken(token)) return Response.error(401, "无效接口Token");
        User user = userService.findById(id);
        if (user == null || !"organizer".equals(user.getRole()) || !Integer.valueOf(1).equals(user.getEnabled()))
            return Response.error(403, "编排账号不可用");
        return Response.success(eventService.findActiveApprovedByOrganizerId(id));
    }

    @PostMapping("/organizer/verify")
    public Response<Long> verifyOrganizer(@RequestHeader(value = "X-Api-Token", required = false) String token,
                                          @RequestBody java.util.Map<String, String> credentials) {
        if (!arrangementLogin || !isValidExternalApiToken(token)) return Response.error(401, "无效接口Token");
        String account = credentials.get("username");
        String password = credentials.get("password");
        if (account == null || account.isBlank() || password == null || password.isBlank())
            return Response.error(403, "账号或密码错误");
        User user = userService.findByUsernameOrPhone(account);
        if (user == null || !"organizer".equals(user.getRole()) || !Integer.valueOf(1).equals(user.getEnabled())
                || !account.equals(user.getUsername())
                || !requestRateLimiter.tryAcquire("arrangement-login:" + user.getId(), 15, Duration.ofMinutes(1))
                || !com.example.signupbackend.utils.PasswordHashes.matches(password, user.getPassword()))
            return Response.error(403, "账号或密码错误");
        return Response.success(user.getId());
    }

    @GetMapping("/organizer/active-approved")
    public Response<List<EventBriefInfoVO>> getActiveApprovedEventsByOrganizerAccount(@RequestHeader(value = "X-Api-Token", required = false) String apiToken,
                                                                                      @RequestParam String account) {
        if (!isValidExternalApiToken(apiToken)) {
            return Response.error(401, "无效接口Token");
        }
        List<EventBriefInfoVO> events = eventService.findActiveApprovedByOrganizerAccount(account);
        return Response.success(events);
    }
    
    @GetMapping("/organizers")
    public Response<List<OrganizerOption>> getOrganizers() {
        requireAdmin(null);
        return Response.success(userService.findOrganizers().stream().map(u -> new OrganizerOption(
                u.getId(),u.getNickname() == null || u.getNickname().isBlank() ? "编排员 " + u.getId() : u.getNickname(),
                u.getEnabled())).toList());
    }

    public record OrganizerOption(Long id, String nickname, Integer enabled) {}

    @GetMapping("/list/page")
    public Response<Map<String, Object>> getEventListWithPage(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String auditStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        requireAdmin(null);
        Map<String, Object> result = eventService.findByConditionsWithPage(status, auditStatus, keyword, page, size);
        return Response.success(result);
    }

    @GetMapping("/detail/{id}")
    public Response<Event> getEventDetail(@PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String token) {
        Event event = eventService.findById(id);
        readAccess.require(token,event);
        return Response.success("approved".equals(event.getAuditStatus()) ? publicEvent(event) : event);
    }

    @GetMapping("/{id}/delegation-rules")
    public Response<EventDelegationRulesVO> getDelegationRules(@PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String token) {
        readAccess.require(token,id);
        return Response.success(eventDelegationRuleService.findByEventId(id));
    }

    @PutMapping("/{id}/delegation-rules")
    public Response<EventDelegationRulesVO> updateDelegationRules(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long id,
            @RequestBody(required = false) EventDelegationRulesRequest request) {
        requireManageableEvent(token, id);
        return Response.success(eventDelegationRuleService.replaceRules(
                id, request == null ? List.of() : request.getRules(), request == null ? null : request.getPolicy()));
    }

    @PostMapping("/create")
    public Response<?> createEvent(@RequestBody Event event, @RequestHeader(value = "Authorization", required = false) String token) {
        User currentUser = requireEventManager(token);
        event.setCreatorId(currentUser.getId());
        event.setCreatorName(currentUser.getNickname() != null ? currentUser.getNickname() : currentUser.getUsername());
        if ("organizer".equals(currentUser.getRole())) {
            event.setOrganizerId(currentUser.getId());
        }
        Long eventId = eventService.createEvent(event);
        return Response.success(Map.of("id", eventId));
    }

    @PutMapping("/update")
    public Response<?> updateEvent(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody Event event) {
        Event existing = requireManageableEvent(token, event == null ? null : event.getId());
        User currentUser = authUserResolver.resolve(token);
        if (!"admin".equals(currentUser.getRole())) {
            if (!"pending".equals(existing.getAuditStatus())
                    && !"rejected".equals(existing.getAuditStatus())) {
                return Response.error(403, "赛事已通过审核，编排方不可编辑");
            }
            // 被驳回的赛事保存后视为重新提交，但保留上次驳回原因直至审核通过。
            event.setAuditStatus("pending");
            event.setOrganizerId(existing.getOrganizerId());
        }
        eventService.updateEvent(event);
        return Response.success("更新成功");
    }

    @PutMapping("/update-status/{id}")
    public Response<?> updateStatus(@RequestHeader(value = "Authorization", required = false) String token,
                                    @PathVariable Long id,
                                    @RequestBody Map<String, String> request) {
        requireManageableEvent(token, id);
        String status = request.get("status");
        eventService.updateStatus(id, status);
        return Response.success("状态更新成功");
    }

    @PutMapping("/audit/{id}")
    public Response<?> auditEvent(@RequestHeader(value = "Authorization", required = false) String token,
                                  @PathVariable Long id,
                                  @RequestBody Map<String, String> request) {
        User auditor = requireAdmin(token);
        String auditStatus = request.get("auditStatus");
        eventService.updateAuditStatus(id, auditStatus, request.get("reason"), auditor.getId());
        return Response.success("审核操作成功");
    }

    @DeleteMapping("/delete/{id}")
    public Response<?> deleteEvent(@RequestHeader(value = "Authorization", required = false) String token,
                                   @PathVariable Long id) {
        requireManageableEvent(token, id);
        eventService.deleteEvent(id);
        badgeTemplateService.retireEvent(id);
        return Response.success("删除成功");
    }

    @DeleteMapping("/delete-batch")
    public Response<?> deleteBatch(@RequestHeader(value = "Authorization", required = false) String token,
                                   @RequestBody List<Long> ids) {
        if (ids != null) {
            for (Long id : ids) {
                requireManageableEvent(token, id);
            }
        }
        eventService.deleteBatch(ids);
        if (ids != null) {
            ids.forEach(badgeTemplateService::retireEvent);
        }
        return Response.success("批量删除成功");
    }

    @PostMapping("/{id}/order-book")
    public Response<?> uploadOrderBook(@RequestHeader(value = "Authorization", required = false) String token,
                                       @PathVariable Long id,
                                       @RequestParam("file") MultipartFile file) {
        requireManageableEvent(token, id);
        if (file.isEmpty()) {
            return Response.error("请选择文件");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null ||
            (!originalFilename.toLowerCase().endsWith(".pdf") &&
             !originalFilename.toLowerCase().endsWith(".doc") &&
             !originalFilename.toLowerCase().endsWith(".docx"))) {
            return Response.error("只支持PDF和Word文件");
        }

        try {
            Event event = eventService.findById(id);
            if (event == null) {
                return Response.error("赛事不存在");
            }

            Path uploadDir = Paths.get(uploadPath).toAbsolutePath().normalize();
            if (!Files.exists(uploadDir)) {
                Files.createDirectories(uploadDir);
            }

            if (event.getOrderBookPath() != null && !event.getOrderBookPath().isEmpty()) {
                Path oldFile = Paths.get(event.getOrderBookPath()).toAbsolutePath().normalize();
                Files.deleteIfExists(oldFile);
            }

            String extension = "";
            int dotIndex = originalFilename.lastIndexOf('.');
            if (dotIndex > 0) {
                extension = originalFilename.substring(dotIndex);
            }
            String newFileName = id + "_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8) + extension;
            Path targetLocation = uploadDir.resolve(newFileName);
            Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);

            eventService.updateOrderBookPath(id, targetLocation.toString());
            return Response.success("上传成功");
        } catch (IOException e) {
            return Response.error("上传失败: " + e.getMessage());
        }
    }

    @GetMapping("/{id}/order-book")
    public void downloadOrderBook(@PathVariable Long id, HttpServletResponse response,
                                  @RequestHeader(value = "Authorization", required = false) String token) {
        Event event = eventService.findById(id);
        if (event == null || event.getOrderBookPath() == null || event.getOrderBookPath().isEmpty()) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        readAccess.require(token,event);
        try {
            Path filePath = Paths.get(event.getOrderBookPath()).toAbsolutePath().normalize();
            if (!Files.exists(filePath)) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return;
            }

            String fileName = filePath.getFileName().toString();
            
            String contentType = Files.probeContentType(filePath);
            if (contentType == null) {
                contentType = "application/octet-stream";
            }
            response.setContentType(contentType);
            response.setContentLengthLong(Files.size(filePath));
            
            String encodedFileName = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20");
            response.setHeader("Content-Disposition", "attachment; filename=\"" + encodedFileName + "\"; filename*=UTF-8''" + encodedFileName);

            Files.copy(filePath, response.getOutputStream());
            response.flushBuffer();
        } catch (IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/{id}/order-book/export")
    public ResponseEntity<byte[]> exportGeneratedOrderBook(
                                                           @RequestHeader(value = "Authorization", required = false) String token,
                                                           @PathVariable Long id,
                                                           @RequestParam(defaultValue = "docx") String format) {
        try {
            requireManageableEvent(token, id);
            User currentUser = authUserResolver.resolve(token);
            String limiterKey = "order-book:" + currentUser.getId() + ":" + id;
            if (!requestRateLimiter.tryAcquire(limiterKey, 6, Duration.ofMinutes(1))) {
                return ResponseEntity.status(429)
                        .header(HttpHeaders.RETRY_AFTER, "60")
                        .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                        .body("导出请求过于频繁，请一分钟后重试".getBytes(StandardCharsets.UTF_8));
            }
            OrderBookService.ExportFile file = orderBookService.generateOrderBook(id, format);
            String encodedFileName = URLEncoder.encode(file.filename(), StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, file.contentType())
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + encodedFileName + "\"; filename*=UTF-8''" + encodedFileName)
                    .contentLength(file.content().length)
                    .body(file.content());
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                    .body(e.getMessage().getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                    .body(e.getMessage().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                    .body(("生成秩序册失败: " + e.getMessage()).getBytes(StandardCharsets.UTF_8));
        }
    }

    @GetMapping("/{id}/weigh-in-sheet")
    public ResponseEntity<byte[]> exportWeighInSheet(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long id) {
        try {
            requireManageableEvent(token, id);
            User currentUser = authUserResolver.resolve(token);
            String limiterKey = "weigh-in-sheet:" + currentUser.getId() + ":" + id;
            if (!requestRateLimiter.tryAcquire(limiterKey, 6, Duration.ofMinutes(1))) {
                return ResponseEntity.status(429)
                        .header(HttpHeaders.RETRY_AFTER, "60")
                        .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                        .body("导出请求过于频繁，请一分钟后重试".getBytes(StandardCharsets.UTF_8));
            }
            WeighInSheetExportService.ExportFile file = weighInSheetExportService.generate(id);
            String encodedFileName = URLEncoder.encode(file.filename(), StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, file.contentType())
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + encodedFileName + "\"; filename*=UTF-8''" + encodedFileName)
                    .contentLength(file.content().length)
                    .body(file.content());
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                    .body(e.getMessage().getBytes(StandardCharsets.UTF_8));
        } catch (WeighInSheetExportService.InvalidDataException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                    .body(e.getMessage().getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                    .body(e.getMessage().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                    .body(("生成称重表失败: " + e.getMessage()).getBytes(StandardCharsets.UTF_8));
        }
    }

    @DeleteMapping("/{id}/order-book")
    public Response<?> deleteOrderBook(@RequestHeader(value = "Authorization", required = false) String token,
                                       @PathVariable Long id) {
        requireManageableEvent(token, id);
        Event event = eventService.findById(id);
        if (event == null) {
            return Response.error("赛事不存在");
        }

        if (event.getOrderBookPath() == null || event.getOrderBookPath().isEmpty()) {
            return Response.error("该赛事暂无秩序册可删除");
        }

        try {
            Path filePath = Paths.get(event.getOrderBookPath()).toAbsolutePath().normalize();
            Files.deleteIfExists(filePath);
            eventService.updateOrderBookPath(id, null);
            return Response.success("删除成功");
        } catch (IOException e) {
            return Response.error("删除失败: " + e.getMessage());
        }
    }

    @PostMapping("/{id}/regulation")
    public Response<Event> uploadRegulation(@RequestHeader(value = "Authorization", required = false) String token,
                                            @PathVariable Long id,
                                            @RequestParam("file") MultipartFile file) {
        Event existing = requireManageableEvent(token, id);
        EventRegulationStorageService.StoredRegulation stored = eventRegulationStorageService.upload(id, file);
        try {
            eventService.updateRegulation(id, stored.objectKey(), stored.fileName(), stored.fileSize());
        } catch (RuntimeException e) {
            eventRegulationStorageService.deleteQuietly(stored.objectKey());
            throw e;
        }
        eventRegulationStorageService.deleteQuietly(existing.getRegulationObjectKey());
        return Response.success(eventService.findById(id));
    }

    @GetMapping("/{id}/regulation")
    public void previewRegulation(@RequestHeader(value = "Authorization", required = false) String token,
                                  @PathVariable Long id,
                                  HttpServletResponse response) {
        Event event = eventService.findById(id);
        if (event == null || !event.hasRegulation()) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        if (!"approved".equals(event.getAuditStatus())) {
            User currentUser = authUserResolver.resolve(token);
            if (!canManageEvent(currentUser, event)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
        }

        String fileName = event.getRegulationFileName() == null ? "event-regulation.pdf" : event.getRegulationFileName();
        String extension = eventRegulationStorageService.extensionForFileName(fileName);
        response.setContentType(eventRegulationStorageService.contentTypeForFileName(fileName));
        if (event.getRegulationFileSize() != null) {
            response.setContentLengthLong(event.getRegulationFileSize());
        }
        String encodedFileName = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                "inline; filename=\"event-regulation" + extension + "\"; filename*=UTF-8''" + encodedFileName);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        try {
            eventRegulationStorageService.writeTo(event.getRegulationObjectKey(), response.getOutputStream());
            response.flushBuffer();
        } catch (Exception e) {
            if (!response.isCommitted()) {
                response.reset();
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
    }

    @DeleteMapping("/{id}/regulation")
    public Response<?> deleteRegulation(@RequestHeader(value = "Authorization", required = false) String token,
                                        @PathVariable Long id) {
        Event event = requireManageableEvent(token, id);
        if (!event.hasRegulation()) {
            return Response.error(404, "该赛事暂无赛事规程");
        }
        eventService.clearRegulation(id);
        eventRegulationStorageService.deleteQuietly(event.getRegulationObjectKey());
        return Response.success("赛事规程已删除");
    }

    private boolean isValidExternalApiToken(String apiToken) {
        return externalApiToken != null && !externalApiToken.isBlank()
                && apiToken != null && !apiToken.isBlank()
                && java.security.MessageDigest.isEqual(externalApiToken.getBytes(StandardCharsets.UTF_8),
                        apiToken.getBytes(StandardCharsets.UTF_8));
    }

    private User requireLogin(String token) {
        User currentUser = authUserResolver.resolve(token);
        if (currentUser == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        return currentUser;
    }

    private User requireAdmin(String token) {
        User currentUser = requireLogin(token);
        if (!"admin".equals(currentUser.getRole())) {
            throw new SecurityException("无权审核赛事");
        }
        return currentUser;
    }

    private User requireEventManager(String token) {
        User currentUser = requireLogin(token);
        if (!"admin".equals(currentUser.getRole()) && !"organizer".equals(currentUser.getRole())) {
            throw new SecurityException("无权操作赛事管理");
        }
        return currentUser;
    }

    private Event requireManageableEvent(String token, Long eventId) {
        if (eventId == null) {
            throw new IllegalArgumentException("赛事ID不能为空");
        }
        User currentUser = requireEventManager(token);
        Event event = eventService.findById(eventId);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        if (canManageEvent(currentUser, event)) {
            return event;
        }
        throw new SecurityException("无权操作该赛事");
    }

    private boolean canManageEvent(User currentUser, Event event) {
        if (currentUser == null || event == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            return false;
        }
        if ("admin".equals(currentUser.getRole())) {
            return true;
        }
        return "organizer".equals(currentUser.getRole())
                && (Objects.equals(event.getOrganizerId(), currentUser.getId())
                || Objects.equals(event.getCreatorId(), currentUser.getId()));
    }
}
