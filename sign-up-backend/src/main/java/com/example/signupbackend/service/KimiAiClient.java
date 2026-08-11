package com.example.signupbackend.service;

import com.example.signupbackend.entity.AiChatMessage;
import com.example.signupbackend.entity.AiUsage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@Service
public class KimiAiClient {
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final int maxCompletionTokens;
    private final Duration requestTimeout;

    public KimiAiClient(
            @Value("${app.ai.api-key:}") String apiKey,
            @Value("${app.ai.base-url:https://api.moonshot.cn/v1}") String baseUrl,
            @Value("${app.ai.model:kimi-k2.5}") String model,
            @Value("${app.ai.max-completion-tokens:500}") int maxCompletionTokens,
            @Value("${app.ai.request-timeout-seconds:75}") int requestTimeoutSeconds
    ) {
        this.objectMapper = new ObjectMapper();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.baseUrl = stripTrailingSlash(baseUrl);
        this.model = model == null || model.isBlank() ? "kimi-k2.5" : model.trim();
        this.maxCompletionTokens = Math.max(128, Math.min(maxCompletionTokens, 1200));
        this.requestTimeout = Duration.ofSeconds(Math.max(10, Math.min(requestTimeoutSeconds, 120)));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(8))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    public StreamResult stream(
            String systemPrompt,
            List<AiChatMessage> history,
            String userMessage,
            String conversationId,
            Long userId,
            Consumer<String> onDelta,
            BooleanSupplier cancelled
    ) {
        if (!isConfigured()) {
            throw new AiProviderException("not_configured", "AI服务尚未配置");
        }
        try {
            Map<String, Object> payload = buildPayload(
                    systemPrompt,
                    history,
                    userMessage,
                    conversationId,
                    userId
            );
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/chat/completions"))
                    .timeout(requestTimeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<InputStream> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream()
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                try (InputStream body = response.body()) {
                    body.readNBytes(2048);
                }
                throw providerStatusException(response.statusCode());
            }

            StringBuilder fullAnswer = new StringBuilder();
            AiUsage usage = new AiUsage();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    response.body(),
                    StandardCharsets.UTF_8
            ))) {
                String line;
                while (!cancelled.getAsBoolean() && (line = reader.readLine()) != null) {
                    if (!line.startsWith("data:")) {
                        continue;
                    }
                    String data = line.substring(5).trim();
                    if (data.isEmpty() || "[DONE]".equals(data)) {
                        continue;
                    }
                    JsonNode chunk = objectMapper.readTree(data);
                    JsonNode choices = chunk.path("choices");
                    if (choices.isArray() && !choices.isEmpty()) {
                        JsonNode contentNode = choices.get(0).path("delta").path("content");
                        if (contentNode.isTextual() && !contentNode.asText().isEmpty()) {
                            String content = contentNode.asText();
                            fullAnswer.append(content);
                            onDelta.accept(content);
                        }
                    }
                    JsonNode usageNode = chunk.path("usage");
                    if (usageNode.isObject()) {
                        usage.setPromptTokens(usageNode.path("prompt_tokens").asInt(0));
                        usage.setCompletionTokens(usageNode.path("completion_tokens").asInt(0));
                        usage.setTotalTokens(usageNode.path("total_tokens").asInt(0));
                    }
                }
            }
            if (cancelled.getAsBoolean()) {
                throw new AiProviderException("cancelled", "用户已停止生成");
            }
            if (fullAnswer.isEmpty()) {
                throw new AiProviderException("empty_response", "AI服务没有返回有效内容");
            }
            return new StreamResult(fullAnswer.toString(), usage);
        } catch (AiProviderException exception) {
            throw exception;
        } catch (java.net.http.HttpTimeoutException exception) {
            throw new AiProviderException("timeout", "AI回答超时，请稍后重试");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AiProviderException("interrupted", "AI回答被中断");
        } catch (Exception exception) {
            throw new AiProviderException("provider_unavailable", "AI服务暂时不可用");
        }
    }

    private Map<String, Object> buildPayload(
            String systemPrompt,
            List<AiChatMessage> history,
            String userMessage,
            String conversationId,
            Long userId
    ) {
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(message("system", systemPrompt));
        if (history != null) {
            for (AiChatMessage item : history) {
                if (item == null || item.getContent() == null || item.getContent().isBlank()) {
                    continue;
                }
                String role = "assistant".equals(item.getRole()) ? "assistant" : "user";
                messages.add(message(role, item.getContent()));
            }
        }
        messages.add(message("user", userMessage));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("messages", messages);
        payload.put("stream", true);
        payload.put("stream_options", Map.of("include_usage", true));
        payload.put("max_completion_tokens", maxCompletionTokens);
        if (model.startsWith("kimi-k2.")) {
            payload.put("thinking", Map.of("type", "disabled"));
        }
        if (conversationId != null && !conversationId.isBlank()) {
            payload.put("prompt_cache_key", conversationId);
        }
        if (userId != null) {
            payload.put("safety_identifier", hashUserId(userId));
        }
        return payload;
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", role);
        message.put("content", content);
        return message;
    }

    private AiProviderException providerStatusException(int status) {
        return switch (status) {
            case 400 -> new AiProviderException("invalid_request", "AI请求格式不受当前模型支持");
            case 401, 403 -> new AiProviderException("authentication_failed", "AI服务认证失败");
            case 429 -> new AiProviderException("provider_rate_limited", "AI服务请求较多，请稍后再试");
            default -> new AiProviderException("provider_http_" + status, "AI服务暂时不可用");
        };
    }

    private String hashUserId(Long userId) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] result = digest.digest(("sports-signup-ai:" + userId).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(result);
        } catch (Exception exception) {
            return "sports-signup-user";
        }
    }

    private String stripTrailingSlash(String value) {
        String normalized = value == null ? "" : value.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.isBlank() ? "https://api.moonshot.cn/v1" : normalized;
    }

    public record StreamResult(String answer, AiUsage usage) {
    }

    public static class AiProviderException extends RuntimeException {
        private final String code;

        public AiProviderException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String getCode() {
            return code;
        }
    }
}
