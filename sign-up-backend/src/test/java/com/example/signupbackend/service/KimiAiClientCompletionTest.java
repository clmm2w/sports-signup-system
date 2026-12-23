package com.example.signupbackend.service;

import com.example.signupbackend.service.KimiAiClient.AiProviderException;
import com.example.signupbackend.service.KimiAiClient.MiniappTool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KimiAiClientCompletionTest {
    private HttpServer server;
    private KimiAiClient client;

    @BeforeEach
    void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        client = new KimiAiClient("test-key", "http://127.0.0.1:" + server.getAddress().getPort(), "kimi-k2.6", 500, 75);
    }

    @AfterEach
    void teardown() {
        server.stop(0);
    }

    @Test
    void stoppingACallReleasesTheWaitEvenIfTheProviderNeverFinishesItsBody() throws Exception {
        var headersSent = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        server.createContext("/chat/completions", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                exchange.sendResponseHeaders(200, 0);
                headersSent.countDown();
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        var signal = new CompletableFuture<Void>();
        var meters = new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
        client.setMeterRegistry(meters);
        try {
            var result = CompletableFuture.runAsync(() ->
                    assertThrows(CancellationException.class, () -> client.builderPlanJson("JSON","{}",3L,signal)));
            assertTrue(headersSent.await(3,TimeUnit.SECONDS));
            signal.complete(null);
            result.get(3, TimeUnit.SECONDS);
            assertEquals(1,meters.get("ai.builder.provider.duration").tags("operation","extract",
                    "outcome","cancelled").timer().count());
            assertThrows(CancellationException.class, () -> client.builderJson("JSON","{}",3L,signal));
        } finally {
            release.countDown();
        }
    }

    @Test
    void distinguishesExhaustedQuotaFromTransientThrottlingWithoutExposingProviderDetails() {
        var response = new AtomicReference<>("""
                {"error":{"type":"exceeded_current_quota_error","message":"private-account-id"}}
                """);
        server.createContext("/chat/completions", exchange -> {
            try (exchange) {
                var body = response.get().getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(429,body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        var quota = assertThrows(AiProviderException.class, () -> client.builderPlanJson("JSON","{}",3L));
        assertEquals("provider_quota_exhausted", quota.getCode());
        assertFalse(quota.getMessage().contains("private-account-id"));
        for (var other : List.of("not json", "{\"error\":{\"type\":\"rate_limit_reached_error\"}}")) {
            response.set(other);
            assertEquals("provider_rate_limited",
                    assertThrows(AiProviderException.class, () -> client.builderJson("JSON","{}",3L)).getCode());
        }
    }

    @Test
    void builderMetersSeparateCacheHitsFromInputAndCountTruncatedCompletions() {
        var response = serveToolResponses(new AtomicReference<>());
        var meters = new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
        client.setMeterRegistry(meters);
        String body = """
                {"choices":[{"finish_reason":"stop","message":{"content":"{}"}}],
                 "usage":{"prompt_tokens":50,"prompt_tokens_details":{"cached_tokens":20},"completion_tokens":15}}
                """;
        response.set(body);
        assertEquals("{}",client.builderPlanJson("JSON","{}",3L));
        assertEquals(30,meters.get("ai.builder.tokens").tag("type","input").counter().count());
        assertEquals(20,meters.get("ai.builder.tokens").tag("type","cached").counter().count());
        assertEquals(15,meters.get("ai.builder.tokens").tag("type","output").counter().count());
        response.set(body.replace("stop","length"));
        assertThrows(KimiAiClient.AiProviderException.class,() -> client.builderJson("JSON","{}",3L));
        assertEquals(1,meters.get("ai.builder.provider.duration").tags("operation","turn",
                "outcome","invalid_builder_response").timer().count());
        assertEquals(1,meters.get("ai.builder.usage.reports").tag("operation","turn").counter().count());
        response.set(body.replace("usage","ignored"));
        assertEquals("{}",client.builderJson("JSON","{}",3L));
        assertEquals(1,meters.get("ai.builder.usage.reports").tag("operation","turn").counter().count());
    }

    @Test
    void readsCompleteJsonWithoutConversationOrAccountIdentifiers() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<JsonNode> payload = new AtomicReference<>();
        server.createContext("/chat/completions", exchange -> {
            try (exchange) {
                payload.set(mapper.readTree(exchange.getRequestBody()));
                byte[] json = """
                        {"choices":[{"message":{"content":"打开赛事详情。"}}],"usage":{"total_tokens":12}}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, json.length);
                exchange.getResponseBody().write(json);
            }
        });
        server.start();

        var result = client.complete("报名帮助", "如何报名？", Duration.ofSeconds(3));

        assertEquals("打开赛事详情。", result.answer());
        assertEquals(12, result.usage().getTotalTokens());
        assertEquals(2, payload.get().path("messages").size());
        assertFalse(payload.get().path("stream").asBoolean());
        assertFalse(payload.get().has("stream_options"));
        assertFalse(payload.get().has("prompt_cache_key"));
        assertFalse(payload.get().has("safety_identifier"));
    }

    @Test
    void selectsReadOnlyToolsOrAbstainsWithoutSendingAccountOrRecordData() {
        AtomicReference<JsonNode> payload = new AtomicReference<>();
        AtomicReference<String> response = serveToolResponses(payload);
        Duration budget = Duration.ofSeconds(3);

        response.set(toolResponse("tool_calls", toolCall("get_unit_signup_roster", "{}")));
        assertEquals(MiniappTool.UNIT_ROSTER, client.selectMiniappTool("本单位有哪些人报名了？", budget));
        JsonNode request = payload.get();
        assertEquals("auto", request.path("tool_choice").asText());
        assertEquals(2, request.path("tools").size());
        for (JsonNode tool : request.path("tools")) {
            assertEquals("function", tool.path("type").asText());
            JsonNode parameters = tool.path("function").path("parameters");
            assertTrue(parameters.path("properties").isObject());
            assertTrue(parameters.path("properties").isEmpty());
            assertTrue(parameters.path("additionalProperties").isBoolean());
            assertFalse(parameters.path("additionalProperties").asBoolean());
        }
        assertEquals(2, request.path("messages").size());
        assertEquals("本单位有哪些人报名了？", request.path("messages").get(1).path("content").asText());
        assertFalse(request.has("prompt_cache_key"));
        assertFalse(request.has("safety_identifier"));
        assertFalse(request.path("stream").asBoolean());

        response.set(toolResponse("tool_calls", toolCall("get_unit_signup_status", "{ }")));
        assertEquals(MiniappTool.UNIT_STATUS, client.selectMiniappTool("本单位审核过了吗？", budget));
        response.set("""
                {"choices":[{"finish_reason":"stop","message":{"content":"无需查询","tool_calls":[]}}]}
                """);
        assertEquals(MiniappTool.OTHER, client.selectMiniappTool("有什么报名条件？", budget));
    }

    @Test
    void rejectsToolArgumentsUnknownFunctionsMultipleCallsAndIncompleteCompletions() {
        AtomicReference<String> response = serveToolResponses(new AtomicReference<>());
        String valid = toolCall("get_unit_signup_roster", "{}");

        for (String invalid : List.of(
                toolResponse("tool_calls", toolCall("get_unit_signup_roster", "{\\\"unitId\\\":7}")),
                toolResponse("tool_calls", toolCall("get_unit_signup_roster", "{}{}")),
                toolResponse("tool_calls", toolCall("get_other_unit_roster", "{}")),
                toolResponse("tool_calls", valid + "," + valid),
                toolResponse("length", valid)
        )) {
            response.set(invalid);
            AiProviderException error = assertThrows(AiProviderException.class,
                    () -> client.selectMiniappTool("本单位有哪些人报名了？", Duration.ofSeconds(3)));
            assertEquals("invalid_tool_selection", error.getCode());
        }
    }

    @Test
    void routesNaturalLanguageThroughPublicToolsAndRejectsModelSuppliedScope() {
        AtomicReference<JsonNode> payload = new AtomicReference<>();
        AtomicReference<String> response = serveToolResponses(payload);
        Duration budget = Duration.ofSeconds(3);
        String question = "有哪些在报名中的赛事";
        response.set(toolResponse("tool_calls", toolCall("list_open_events", "{}")));

        var selection = client.selectMiniappPublicTools(question, budget);

        assertEquals(List.of(KimiAiClient.MiniappPublicTool.LIST_OPEN_EVENTS), selection.tools());
        JsonNode request = payload.get();
        assertEquals(2, request.path("messages").size());
        assertEquals(question, request.path("messages").get(1).path("content").asText());
        assertFalse(request.has("prompt_cache_key"));
        assertFalse(request.has("safety_identifier"));
        assertFalse(request.path("tools").toString().contains("get_unit_signup_roster"));
        response.set(toolResponse("tool_calls", toolCall("get_unit_signup_roster", "{}")));
        assertThrows(AiProviderException.class, () -> client.selectMiniappPublicTools(question, budget));
        response.set(toolResponse("tool_calls", toolCall("list_open_events", "{\\\"eventId\\\":7}")));
        assertThrows(AiProviderException.class, () -> client.selectMiniappPublicTools(question, budget));
        response.set("""
                {"choices":[{"finish_reason":"stop","message":{"content":"模型声称报名成功了"}}]}
                """);
        assertTrue(client.selectMiniappPublicTools(question, budget).tools().isEmpty());
    }

    private AtomicReference<String> serveToolResponses(AtomicReference<JsonNode> payload) {
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> response = new AtomicReference<>();
        server.createContext("/chat/completions", exchange -> {
            try (exchange) {
                payload.set(mapper.readTree(exchange.getRequestBody()));
                byte[] json = response.get().getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, json.length);
                exchange.getResponseBody().write(json);
            }
        });
        server.start();
        return response;
    }

    private String toolCall(String name, String jsonArguments) {
        return """
                {"type":"function","function":{"name":"%s","arguments":"%s"}}
                """.formatted(name, jsonArguments);
    }

    private String toolResponse(String finishReason, String calls) {
        return """
                {"choices":[{"finish_reason":"%s","message":{"tool_calls":[%s]}}]}
                """.formatted(finishReason, calls);
    }

    @Test
    void boundsTheWaitWhenTheProviderStallsAfterHeaders() {
        CountDownLatch firstChunk = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        server.createContext("/chat/completions", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write('{');
                exchange.getResponseBody().flush();
                firstChunk.countDown();
                release.await(8, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();

        try {
            AiProviderException timeout = assertTimeoutPreemptively(Duration.ofSeconds(5),
                    () -> assertThrows(AiProviderException.class,
                            () -> client.complete("报名帮助", "怎样报名？", Duration.ofSeconds(2))));
            assertEquals("timeout", timeout.getCode());
            assertEquals(0L, firstChunk.getCount());
        } finally {
            release.countDown();
        }
    }

    @Test
    void rejectsOversizedProviderBodyEvenWithoutAContentLength() {
        server.createContext("/chat/completions", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write(new byte[17 * 1024]);
            }
        });
        server.start();

        AiProviderException error = assertThrows(AiProviderException.class,
                () -> client.complete("报名帮助", "怎样报名？", Duration.ofSeconds(3)));
        assertEquals("response_too_large", error.getCode());
    }
}
