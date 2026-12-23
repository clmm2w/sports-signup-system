package com.example.signupbackend.controller;

import com.example.signupbackend.entity.AiChatRequest;
import com.example.signupbackend.entity.AiFeedbackRequest;
import com.example.signupbackend.entity.AiKnowledge;
import com.example.signupbackend.entity.MiniappAiAnswer;
import com.example.signupbackend.entity.MiniappAiChatRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.AiAssistantService;
import com.example.signupbackend.service.AiKnowledgeService;
import com.example.signupbackend.service.MiniappAiAssistantService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.RequestRateLimiter;
import com.example.signupbackend.utils.Response;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/ai")
public class AiAssistantController {
    private final AiAssistantService assistantService;
    private final MiniappAiAssistantService miniappAssistantService;
    private final AiKnowledgeService knowledgeService;
    private final AuthUserResolver authUserResolver;
    private final RequestRateLimiter requestRateLimiter;

    public AiAssistantController(
            AiAssistantService assistantService,
            MiniappAiAssistantService miniappAssistantService,
            AiKnowledgeService knowledgeService,
            AuthUserResolver authUserResolver,
            RequestRateLimiter requestRateLimiter
    ) {
        this.assistantService = assistantService;
        this.miniappAssistantService = miniappAssistantService;
        this.knowledgeService = knowledgeService;
        this.authUserResolver = authUserResolver;
        this.requestRateLimiter = requestRateLimiter;
    }

    @PostMapping("/miniapp/public-chat")
    public Response<MiniappAiAnswer> miniappPublicChat(
            HttpServletRequest httpRequest,
            @RequestBody(required = false) MiniappAiChatRequest request
    ) {
        String rateKey = "miniapp-ai-public:" + httpRequest.getRemoteAddr();
        if (!requestRateLimiter.tryAcquire(rateKey, 40, Duration.ofMinutes(1))) {
            return Response.error(429, "请求较多，请稍后重试");
        }
        try {
            if (request != null) request.setModelRouting("1".equals(httpRequest.getHeader("X-Miniapp-Ai-Routing")));
            return Response.success(miniappAssistantService.publicChat(request));
        } catch (DataAccessException unavailable) {
            return Response.error(503, "暂时无法读取赛事信息，请稍后重试");
        }
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestBody AiChatRequest request
    ) {
        return assistantService.stream(request, requireUser(token));
    }

    @PostMapping("/miniapp/chat")
    public Response<MiniappAiAnswer> miniappChat(
            HttpServletRequest httpRequest,
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestBody(required = false) MiniappAiChatRequest request
    ) {
        try {
            if (request != null) request.setModelRouting("1".equals(httpRequest.getHeader("X-Miniapp-Ai-Routing")));
            return Response.success(miniappAssistantService.chat(request, requireUser(token)));
        } catch (AiAssistantService.RateLimitExceeded limit) {
            return Response.error(429, limit.getMessage());
        } catch (DataAccessException unavailable) {
            return Response.error(503, "暂时无法读取报名信息，请稍后重试");
        }
    }

    @PutMapping("/logs/{id}/feedback")
    public Response<?> updateFeedback(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long id,
            @RequestBody AiFeedbackRequest request
    ) {
        assistantService.updateFeedback(id, request == null ? null : request.getResolved(), requireUser(token));
        return Response.success("感谢反馈");
    }

    @GetMapping("/status")
    public Response<Map<String, Object>> getStatus(
            @RequestHeader(value = "Authorization", required = false) String token
    ) {
        requireUser(token);
        return Response.success(Map.of("providerConfigured", assistantService.isProviderConfigured()));
    }

    @GetMapping("/admin/knowledge")
    public Response<List<AiKnowledge>> getKnowledge(
            @RequestHeader(value = "Authorization", required = false) String token
    ) {
        requireAdmin(token);
        return Response.success(knowledgeService.findAllForAdmin());
    }

    @PostMapping("/admin/knowledge")
    public Response<AiKnowledge> createKnowledge(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestBody AiKnowledge knowledge
    ) {
        requireAdmin(token);
        return Response.success(knowledgeService.create(knowledge));
    }

    @PutMapping("/admin/knowledge/{id}")
    public Response<AiKnowledge> updateKnowledge(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long id,
            @RequestBody AiKnowledge knowledge
    ) {
        requireAdmin(token);
        return Response.success(knowledgeService.update(id, knowledge));
    }

    @DeleteMapping("/admin/knowledge/{id}")
    public Response<?> deleteKnowledge(
            @RequestHeader(value = "Authorization", required = false) String token,
            @PathVariable Long id
    ) {
        requireAdmin(token);
        knowledgeService.delete(id);
        return Response.success("知识条目已删除");
    }

    @GetMapping("/admin/stats")
    public Response<Map<String, Object>> getStats(
            @RequestHeader(value = "Authorization", required = false) String token
    ) {
        requireAdmin(token);
        return Response.success(assistantService.getAdminStats());
    }

    private User requireUser(String token) {
        User user = authUserResolver.resolve(token);
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
        return user;
    }

    private User requireAdmin(String token) {
        User user = requireUser(token);
        if (!"admin".equals(user.getRole())) {
            throw new SecurityException("仅系统管理员可以维护AI知识库");
        }
        return user;
    }
}
