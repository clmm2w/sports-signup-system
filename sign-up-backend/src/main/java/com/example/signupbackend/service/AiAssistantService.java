package com.example.signupbackend.service;

import com.example.signupbackend.entity.AiAction;
import com.example.signupbackend.entity.AiChatLog;
import com.example.signupbackend.entity.AiChatMessage;
import com.example.signupbackend.entity.AiChatRequest;
import com.example.signupbackend.entity.AiKnowledge;
import com.example.signupbackend.entity.AiUsage;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.AiChatLogMapper;
import com.example.signupbackend.service.AiBusinessContextService.BusinessContext;
import com.example.signupbackend.service.AiKnowledgeService.KnowledgeMatch;
import com.example.signupbackend.service.KimiAiClient.AiProviderException;
import com.example.signupbackend.utils.RequestRateLimiter;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class AiAssistantService {
    private static final Logger log = LoggerFactory.getLogger(AiAssistantService.class);
    static final int MAX_QUESTION_LENGTH = 800;
    private static final int MAX_HISTORY_MESSAGES = 6;
    private static final int DIRECT_ANSWER_SCORE = 12;

    private final AiKnowledgeService knowledgeService;
    private final AiBusinessContextService contextService;
    private final AiSensitiveDataService sensitiveDataService;
    private final KimiAiClient kimiAiClient;
    private final AiChatLogMapper chatLogMapper;
    private final RequestRateLimiter rateLimiter;
    private final int minuteLimit;
    private final int dailyLimit;
    private final boolean directAnswerEnabled;
    private final long streamTimeoutMs;
    private final ExecutorService executor;

    public AiAssistantService(
            AiKnowledgeService knowledgeService,
            AiBusinessContextService contextService,
            AiSensitiveDataService sensitiveDataService,
            KimiAiClient kimiAiClient,
            AiChatLogMapper chatLogMapper,
            RequestRateLimiter rateLimiter,
            @Value("${app.ai.rate-limit-per-minute:12}") int minuteLimit,
            @Value("${app.ai.rate-limit-per-day:100}") int dailyLimit,
            @Value("${app.ai.direct-answer-enabled:true}") boolean directAnswerEnabled,
            @Value("${app.ai.stream-timeout-ms:90000}") long streamTimeoutMs,
            @Value("${app.ai.worker-threads:4}") int workerThreads
    ) {
        this.knowledgeService = knowledgeService;
        this.contextService = contextService;
        this.sensitiveDataService = sensitiveDataService;
        this.kimiAiClient = kimiAiClient;
        this.chatLogMapper = chatLogMapper;
        this.rateLimiter = rateLimiter;
        this.minuteLimit = Math.max(1, minuteLimit);
        this.dailyLimit = Math.max(this.minuteLimit, dailyLimit);
        this.directAnswerEnabled = directAnswerEnabled;
        this.streamTimeoutMs = Math.max(15_000, streamTimeoutMs);
        this.executor = Executors.newFixedThreadPool(
                Math.max(1, Math.min(workerThreads, 12)),
                runnable -> {
                    Thread thread = new Thread(runnable, "ai-assistant-worker");
                    thread.setDaemon(true);
                    return thread;
                }
        );
    }

    public SseEmitter stream(AiChatRequest request, User user) {
        SseEmitter emitter = new SseEmitter(streamTimeoutMs);
        NormalizedRequest normalized;
        try {
            validateUser(user);
            normalized = normalizeRequest(request);
            enforceRateLimit(user);
        } catch (RuntimeException exception) {
            executor.submit(() -> {
                try {
                    send(emitter, "error", Map.of(
                            "message", exception.getMessage() == null ? "AI助手请求失败" : exception.getMessage()
                    ));
                    emitter.complete();
                } catch (RuntimeException sendException) {
                    emitter.completeWithError(sendException);
                }
            });
            return emitter;
        }

        AtomicBoolean cancelled = new AtomicBoolean(false);
        emitter.onCompletion(() -> cancelled.set(true));
        emitter.onTimeout(() -> cancelled.set(true));
        emitter.onError(error -> cancelled.set(true));
        executor.submit(() -> runStreamSafely(normalized, user, emitter, cancelled));
        return emitter;
    }

    public void updateFeedback(Long logId, Boolean resolved, User user) {
        if (logId == null || resolved == null) {
            throw new IllegalArgumentException("反馈参数不完整");
        }
        AiChatLog existing = chatLogMapper.findById(logId);
        if (existing == null) {
            throw new IllegalArgumentException("对话记录不存在");
        }
        boolean admin = "admin".equals(user.getRole());
        if (!admin && !user.getId().equals(existing.getUserId())) {
            throw new SecurityException("无权评价该回答");
        }
        chatLogMapper.updateFeedback(logId, resolved);
    }

    public Map<String, Object> getAdminStats() {
        try {
            Map<String, Object> result = new LinkedHashMap<>();
            Map<String, Object> stats = chatLogMapper.getStats();
            result.put("stats", stats == null ? Map.of() : stats);
            result.put("topUnresolved", chatLogMapper.findTopUnresolved(10));
            result.put("recent", chatLogMapper.findRecent(20));
            result.put("providerConfigured", kimiAiClient.isConfigured());
            return result;
        } catch (DataAccessException exception) {
            throw new IllegalStateException("AI对话记录表不可用，请检查数据库迁移状态", exception);
        }
    }

    public boolean isProviderConfigured() {
        return kimiAiClient.isConfigured();
    }

    // Preparation (knowledge and business context) can fail before the provider loop starts.
    // Always finish the emitter so a failed background task cannot leave the client waiting.
    private void runStreamSafely(
            NormalizedRequest normalized,
            User user,
            SseEmitter emitter,
            AtomicBoolean cancelled
    ) {
        if (cancelled.get()) return;
        try {
            runStream(normalized, user, emitter, cancelled);
        } catch (RuntimeException exception) {
            log.error("AI assistant task failed", exception);
            if (cancelled.get()) return;
            try {
                send(emitter, "error", Map.of("message", "助手暂时不可用，请稍后重试"));
                emitter.complete();
            } catch (RuntimeException sendException) {
                emitter.completeWithError(sendException);
            }
        }
    }

    private void runStream(
            NormalizedRequest normalized,
            User user,
            SseEmitter emitter,
            AtomicBoolean cancelled
    ) {
        long startedAt = System.currentTimeMillis();
        List<KnowledgeMatch> matches = knowledgeService.findRelevant(
                normalized.message(),
                user.getRole(),
                4
        );
        BusinessContext businessContext = contextService.build(normalized.request(), user);
        List<AiAction> actions = buildActions(matches, businessContext, user);
        String answerSource = "fallback";
        String answer = "";
        String errorCode = null;
        AiUsage usage = new AiUsage();
        AtomicBoolean sentAnyDelta = new AtomicBoolean(false);

        try {
            send(emitter, "meta", Map.of(
                    "conversationId", normalized.conversationId(),
                    "sensitiveDataRedacted", normalized.sensitiveDataRedacted()
            ));

            if (shouldAnswerDirectly(matches)) {
                answerSource = "knowledge";
                answer = buildDeterministicAnswer(matches, businessContext, normalized.message());
                sendDelta(emitter, answer, sentAnyDelta);
            } else {
                String prompt = buildSystemPrompt(matches, businessContext);
                KimiAiClient.StreamResult result = kimiAiClient.stream(
                        prompt,
                        normalized.history(),
                        normalized.message(),
                        normalized.conversationId(),
                        user.getId(),
                        delta -> sendDelta(emitter, delta, sentAnyDelta),
                        cancelled::get
                );
                answerSource = "kimi";
                answer = result.answer();
                usage = result.usage();
            }
        } catch (AiProviderException exception) {
            errorCode = exception.getCode();
            if ("cancelled".equals(errorCode)) {
                return;
            }
            if (!sentAnyDelta.get()) {
                answer = buildFallbackAnswer(matches, businessContext, exception.getMessage());
                sendDelta(emitter, answer, sentAnyDelta);
            } else {
                answer = "回答生成中断，请重新提问。";
            }
            answerSource = "fallback";
        } catch (Exception exception) {
            errorCode = "internal_error";
            log.error("AI assistant stream failed", exception);
            if (!sentAnyDelta.get()) {
                answer = buildFallbackAnswer(matches, businessContext, "助手暂时不可用");
                sendDelta(emitter, answer, sentAnyDelta);
            }
            answerSource = "fallback";
        }

        if (cancelled.get()) {
            return;
        }
        long durationMs = System.currentTimeMillis() - startedAt;
        Long logId = saveLog(
                normalized.request(),
                user,
                answer,
                answerSource,
                !matches.isEmpty(),
                usage,
                durationMs,
                errorCode
        );
        Map<String, Object> done = new LinkedHashMap<>();
        done.put("conversationId", normalized.conversationId());
        done.put("logId", logId);
        done.put("source", answerSource);
        done.put("actions", actions);
        done.put("usage", usage);
        done.put("durationMs", durationMs);
        done.put("providerConfigured", kimiAiClient.isConfigured());
        done.put("errorCode", errorCode);
        try {
            send(emitter, "done", done);
            emitter.complete();
        } catch (Exception exception) {
            cancelled.set(true);
        }
    }

    private NormalizedRequest normalizeRequest(AiChatRequest request) {
        if (request == null || request.getMessage() == null || request.getMessage().trim().isEmpty()) {
            throw new IllegalArgumentException("请输入问题");
        }
        String rawMessage = request.getMessage().trim();
        if (rawMessage.length() > MAX_QUESTION_LENGTH) {
            throw new IllegalArgumentException("问题不能超过800个字符");
        }
        AiSensitiveDataService.RedactionResult messageResult = sensitiveDataService.redact(rawMessage);
        String conversationId = normalizeConversationId(request.getConversationId());
        request.setConversationId(conversationId);
        request.setMessage(messageResult.text());
        request.setCurrentPath(normalizePath(request.getCurrentPath()));

        List<AiChatMessage> history = new ArrayList<>();
        List<AiChatMessage> rawHistory = request.getHistory() == null ? List.of() : request.getHistory();
        int start = Math.max(0, rawHistory.size() - MAX_HISTORY_MESSAGES);
        boolean redacted = messageResult.changed();
        for (int i = start; i < rawHistory.size(); i++) {
            AiChatMessage message = rawHistory.get(i);
            if (message == null || message.getContent() == null || message.getContent().isBlank()) {
                continue;
            }
            AiSensitiveDataService.RedactionResult historyResult = sensitiveDataService.redact(
                    truncate(message.getContent().trim(), MAX_QUESTION_LENGTH)
            );
            AiChatMessage clean = new AiChatMessage();
            clean.setRole("assistant".equals(message.getRole()) ? "assistant" : "user");
            clean.setContent(historyResult.text());
            history.add(clean);
            redacted = redacted || historyResult.changed();
        }
        request.setHistory(history);
        return new NormalizedRequest(request, messageResult.text(), conversationId, history, redacted);
    }

    void enforceRateLimit(User user) {
        String userKey = String.valueOf(user.getId());
        if (!rateLimiter.tryAcquire("ai:minute:" + userKey, minuteLimit, Duration.ofMinutes(1))) {
            throw new RateLimitExceeded("提问太频繁，请稍后再试");
        }
        if (!rateLimiter.tryAcquire("ai:day:" + userKey, dailyLimit, Duration.ofDays(1))) {
            throw new RateLimitExceeded("今天的AI助手使用次数已达上限");
        }
    }

    private boolean shouldAnswerDirectly(List<KnowledgeMatch> matches) {
        return directAnswerEnabled
                && !matches.isEmpty()
                && matches.get(0).score() >= DIRECT_ANSWER_SCORE;
    }

    private String buildDeterministicAnswer(
            List<KnowledgeMatch> matches,
            BusinessContext context,
            String question
    ) {
        StringBuilder answer = new StringBuilder();
        if (isDynamicSignupQuestion(question) && !context.deterministicSummary().isBlank()) {
            answer.append(context.deterministicSummary()).append("\n\n");
        }
        if (!matches.isEmpty()) {
            answer.append(matches.get(0).knowledge().getContent());
        }
        return answer.toString().trim();
    }

    private String buildFallbackAnswer(
            List<KnowledgeMatch> matches,
            BusinessContext context,
            String providerMessage
    ) {
        String deterministic = buildDeterministicAnswer(matches, context, "");
        if (!deterministic.isBlank()) {
            return deterministic + "\n\n（" + providerMessage + "，以上为系统知识库提供的操作说明。）";
        }
        return providerMessage + "。你可以尝试询问“在哪里添加运动员”“怎么报名”或“报名后能否修改”。";
    }

    private String buildSystemPrompt(List<KnowledgeMatch> matches, BusinessContext context) {
        StringBuilder knowledge = new StringBuilder();
        for (KnowledgeMatch match : matches) {
            AiKnowledge item = match.knowledge();
            knowledge.append("\n【").append(item.getTitle()).append("】\n")
                    .append(item.getContent()).append("\n");
        }
        if (knowledge.isEmpty()) {
            knowledge.append("\n没有检索到直接相关的帮助条目。无法确认时必须明确说明，并建议用户换一种问法或联系管理员。\n");
        }

        return """
                你是“博越体育赛事报名系统”的操作助手，只回答本系统的使用、赛事、报名、运动员、单位和审核流程问题。

                回答规则：
                1. “实时业务上下文”来自系统数据库，优先级最高，不得与它冲突。
                2. 只能依据实时业务上下文和帮助知识回答，不得编造页面、按钮、权限或规则。
                3. 不要索要或复述密码、API密钥、手机号、证件号码等敏感信息。
                4. 回答使用简洁自然的中文，尽量控制在250字以内；先给结论，再给操作路径。
                5. 不要声称已经替用户执行了报名、修改、删除、审核或撤回操作。
                6. 若问题与本系统无关，礼貌说明这里只提供报名系统帮助。
                7. 不输出JSON，不虚构链接；页面跳转按钮由系统另行提供。

                实时业务上下文：
                %s

                检索到的帮助知识：
                %s
                """.formatted(context.promptText(), knowledge);
    }

    private List<AiAction> buildActions(
            List<KnowledgeMatch> matches,
            BusinessContext context,
            User user
    ) {
        Map<String, AiAction> unique = new LinkedHashMap<>();
        for (AiAction action : context.actions()) {
            unique.put(action.getRoute() + "|" + action.getQuery(), action);
        }
        for (KnowledgeMatch match : matches) {
            AiAction action = knowledgeService.toAction(
                    match.knowledge(),
                    context.event() == null ? null : context.event().getId()
            );
            if (action == null) {
                continue;
            }
            if ("organizer".equals(user.getRole()) && "/admin/signup-audit".equals(action.getRoute())) {
                action.setRoute("/admin/org-signup");
            }
            unique.putIfAbsent(action.getRoute() + "|" + action.getQuery(), action);
        }
        return unique.values().stream().limit(3).toList();
    }

    Long saveLog(
            AiChatRequest request,
            User user,
            String answer,
            String source,
            boolean knowledgeMatched,
            AiUsage usage,
            long durationMs,
            String errorCode
    ) {
        AiChatLog chatLog = new AiChatLog();
        chatLog.setConversationId(request.getConversationId());
        chatLog.setUserId(user.getId());
        chatLog.setUserRole(user.getRole());
        chatLog.setUnitId(user.getUnitId());
        chatLog.setEventId(request.getEventId());
        chatLog.setCurrentPath(request.getCurrentPath());
        chatLog.setQuestion(request.getMessage());
        chatLog.setAnswer(truncate(answer, 5000));
        chatLog.setAnswerSource(source);
        chatLog.setKnowledgeMatched(knowledgeMatched);
        chatLog.setPromptTokens(usage == null ? 0 : usage.getPromptTokens());
        chatLog.setCompletionTokens(usage == null ? 0 : usage.getCompletionTokens());
        chatLog.setTotalTokens(usage == null ? 0 : usage.getTotalTokens());
        chatLog.setDurationMs(durationMs);
        chatLog.setErrorCode(errorCode);
        try {
            chatLogMapper.insert(chatLog);
            return chatLog.getId();
        } catch (DataAccessException exception) {
            log.warn("AI answer was not logged because the AI log table is unavailable");
            return null;
        }
    }

    private void sendDelta(SseEmitter emitter, String delta, AtomicBoolean sentAnyDelta) {
        if (delta == null || delta.isEmpty()) {
            return;
        }
        send(emitter, "delta", Map.of("content", delta));
        sentAnyDelta.set(true);
    }

    private void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException exception) {
            throw new AiProviderException("client_disconnected", "客户端已断开");
        }
    }

    private boolean isDynamicSignupQuestion(String question) {
        String value = question == null ? "" : question.toLowerCase(Locale.ROOT);
        return value.contains("报名")
                || value.contains("修改")
                || value.contains("审核")
                || value.contains("按钮")
                || value.contains("截止")
                || value.contains("确认参加");
    }

    private String normalizeConversationId(String value) {
        if (value == null || !value.matches("[a-zA-Z0-9_-]{8,80}")) {
            return UUID.randomUUID().toString();
        }
        return value;
    }

    private String normalizePath(String path) {
        if (path == null || path.isBlank() || !path.startsWith("/")) {
            return "/";
        }
        return truncate(path.trim(), 200);
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    void validateUser(User user) {
        if (user == null || user.getId() == null || user.getEnabled() == null || user.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public static final class RateLimitExceeded extends IllegalArgumentException {
        RateLimitExceeded(String message) {
            super(message);
        }
    }

    private record NormalizedRequest(
            AiChatRequest request,
            String message,
            String conversationId,
            List<AiChatMessage> history,
            boolean sensitiveDataRedacted
    ) {
    }
}
