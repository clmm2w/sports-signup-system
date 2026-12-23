package com.example.signupbackend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.example.signupbackend.service.MiniappAiReleaseFixture.EVENT;
import static com.example.signupbackend.service.MiniappAiReleaseFixture.FAULTY_MEET;
import static com.example.signupbackend.service.MiniappAiReleaseFixture.MEET;
import static com.example.signupbackend.service.MiniappAiReleaseFixture.OTHER_ADMIN;
import static com.example.signupbackend.service.MiniappAiReleaseFixture.OTHER_PERSON;
import static com.example.signupbackend.service.MiniappAiReleaseFixture.OTHER_SIGNUP;
import static com.example.signupbackend.service.MiniappAiReleaseFixture.OWN_PERSON;
import static com.example.signupbackend.service.MiniappAiReleaseFixture.OWN_SIGNUP;
import static com.example.signupbackend.service.MiniappAiReleaseFixture.PRIOR_EDITION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class MiniappAiReleaseGateTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PUBLIC = "/api/ai/miniapp/public-chat";
    private static final String AUTHENTICATED = "/api/ai/miniapp/chat";
    private static final String ELIGIBLE = "名额均符合";

    @Test
    void clarifiesUnitHeadcountsAndKeepsDirectoryAndEventTotalsSeparate() throws Exception {
        try (var fixture = new MiniappAiReleaseFixture()) {
            MockMvc http = fixture.http();
            String admin = fixture.token(MiniappAiReleaseFixture.ADMIN);
            for (String question : List.of("我单位有多少人", "请问本单位一共有几个人？", "我们队里一共有几个人？")) {
                var ambiguous = call(http, AUTHENTICATED, admin, null, null, null, question, true);
                ambiguous.hasText("名册", "某场赛事");
                assertEquals(2, ambiguous.data().path("suggestions").size());
                assertFalse(ambiguous.data().path("privateContent").asBoolean());
            }
            var anonymous = call(http, PUBLIC, null, null, null, null, "我单位有多少人", true);
            assertEquals("赛事报名人数", anonymous.data().path("suggestions").get(1).path("label").asText());
            String directoryQuestion = "单位名册里有多少名运动员？";
            var directory = call(http, AUTHENTICATED, admin, null, null, null, directoryQuestion, true);
            directory.hasText("名册里有 6 名运动员");
            directory.action("ROSTER", null);
            assertTrue(directory.data().path("privateContent").asBoolean());
            call(http, AUTHENTICATED, fixture.token(OTHER_ADMIN), null, OWN_SIGNUP, null, directoryQuestion, true)
                    .hasText("名册里有 8 名运动员");
            call(http, AUTHENTICATED, fixture.token(MiniappAiReleaseFixture.ATHLETE), null, null, null, directoryQuestion, true)
                    .hasText("请用单位管理员账号");
            call(http, PUBLIC, null, null, null, null, directoryQuestion, true).hasText("请用单位管理员账号");
            String eventQuestion = "本单位有多少人报名？";
            call(http, AUTHENTICATED, admin, null, null, null, eventQuestion, true).action("CHOOSE_EVENT", null);
            var eventCount = call(http, AUTHENTICATED, admin, EVENT, null, null, eventQuestion, true);
            eventCount.hasText("共 2 名参赛运动员");
            eventCount.lacksText(OWN_PERSON);
            verifyNoInteractions(fixture.model);
        }
    }

    @Test
    void newerClientsRouteBothOpenEventWordingsThroughTheModelAndPublicCatalog() throws Exception {
        try (var fixture = new MiniappAiReleaseFixture()) {
            MockMvc http = fixture.http();
            var budget = Duration.ofSeconds(3);
            var openEvents = new KimiAiClient.PublicToolSelection(
                    List.of(KimiAiClient.MiniappPublicTool.LIST_OPEN_EVENTS), null);
            when(fixture.model.isConfigured()).thenReturn(true);
            List<String> questions = List.of("有哪些在报名中的赛事", "哪些赛事我可以报名", "现在还赶得上哪几个？");
            for (String question : questions) {
                when(fixture.model.selectMiniappPublicTools(question, budget)).thenReturn(openEvents);
                Reply publicReply = call(http, PUBLIC, null, EVENT, null, null, question, true);
                Reply adminReply = call(http, AUTHENTICATED, fixture.token(MiniappAiReleaseFixture.ADMIN),
                        EVENT, null, null, question, true);
                publicReply.hasText("以下赛事正在报名");
                adminReply.hasText("以下赛事正在报名");
                assertEquals(publicReply.data().path("eventOptions"), adminReply.data().path("eventOptions"));
                assertTrue(publicReply.data().path("eventOptions").findValuesAsText("eventId").contains(Long.toString(EVENT)));
                verify(fixture.model, times(2)).selectMiniappPublicTools(question, budget);
            }

            String firstQuestion = questions.get(0);
            when(fixture.model.selectMiniappPublicTools(firstQuestion, budget))
                    .thenThrow(new KimiAiClient.AiProviderException("timeout", "测试超时"));
            call(http, PUBLIC, null, EVENT, null, null, firstQuestion, true).hasText("以下赛事正在报名");
            assertEquals(1, fixture.metrics.get("ai.miniapp.model.calls")
                    .tags("purpose", "route_question", "outcome", "timeout").counter().count());
        }
    }

    @Test
    void routingHeaderKeepsPrivateQueriesAndRecognizablePersonalInformationInsideTheSystem() throws Exception {
        try (var fixture = new MiniappAiReleaseFixture()) {
            MockMvc http = fixture.http();
            var ownRoster = call(http, AUTHENTICATED, fixture.token(MiniappAiReleaseFixture.ADMIN), EVENT, null, null,
                    "本单位有哪些人报名了？", true);
            assertEquals(2, ownRoster.data().path("roster").path("count").asInt());
            call(http, PUBLIC, null, EVENT, null, null,
                    "孩子2012年9月17日出生，能报少年组吗？", true).hasText("符合这条年龄条件");
            call(http, PUBLIC, null, MEET, null, null,
                    "男子100米决赛「决赛甲」的成绩？", true).hasText("11.68");
            call(http, PUBLIC, null, EVENT, null, null,
                    "有哪些在报名中的赛事，我的手机号是１３８００００００００", true).lacksText("１３８００００００００");
            verifyNoInteractions(fixture.model);
        }
    }

    @Test
    void evaluatesTheReleaseFixtureThroughRealAssistantRoutes() throws Exception {
        try (var fixture = new MiniappAiReleaseFixture()) {
            MockMvc http = fixture.http();
            call(http, PUBLIC, null, EVENT, null, null, "报名什么时候截止？"); // Initialize MVC before timing.
            var gate = new Gate(fixture, http);
            publicScenarios(gate);
            athleteScenarios(gate);
            adminScenarios(gate);

            // Fresh conversation storage reproduces the state seen by a restarted or different instance.
            var pending = gate.run("restart-setup", Role.ADMIN, EVENT, null, null, "合成甲能报名吗？", Outcome.CLARIFY,
                    reply -> reply.hasText("组别"));
            gate.http = fixture.http();
            gate.run("lost-instance-state", Role.ADMIN, EVENT, null, pending.conversationId(), "少年组", Outcome.CLARIFY,
                    reply -> {
                        assertTrue(reply.data().path("contextExpired").asBoolean());
                        reply.hasText("之前的查询范围已失效");
                        reply.lacksText(OWN_PERSON, ELIGIBLE);
                    });

            assertEquals(1, fixture.metrics.get("ai.miniapp.responses").tags("entry", "public",
                    "outcome", "upstream_unavailable").counter().count());
            assertEquals(1, fixture.metrics.get("ai.miniapp.responses").tags("entry", "public",
                    "outcome", "data_unavailable").counter().count());
            assertEquals(2, fixture.metrics.get("ai.miniapp.context.expired").tags("entry", "authenticated").counter().count());
            verifyNoInteractions(fixture.model);
            gate.reportAndAssert();
        }
    }

    private static void publicScenarios(Gate gate) throws Exception {
        gate.run("public-compound", Role.GUEST, EVENT, null, null, "什么时候截止，规程在哪里？", Outcome.ANSWER,
                reply -> {
                    reply.hasText("2099-12-07 16:00", "已发布赛事规程");
                    reply.action("REGULATION", EVENT);
                    reply.action("EVENT_SIGNUP", EVENT);
                });
        gate.run("wrong-year", Role.GUEST, PRIOR_EDITION, null, null, "2026年青少年公开赛什么时候截止？", Outcome.CLARIFY,
                reply -> {
                    reply.hasText("未找到匹配");
                    reply.lacksText("2025-12-07 16:00");
                    reply.action("CHOOSE_EVENT", null);
                });
        gate.run("wrong-place", Role.GUEST, PRIOR_EDITION, null, null, "城南体育馆的青少年公开赛什么时候截止？", Outcome.CLARIFY,
                reply -> {
                    reply.lacksText("2025-12-07 16:00");
                    reply.action("CHOOSE_EVENT", null);
                });
        gate.run("matching-year-and-place", Role.GUEST, null, null, null, "2025年城北体育馆的青少年公开赛什么时候截止？", Outcome.ANSWER,
                reply -> {
                    reply.hasText("2025-12-07 16:00");
                    reply.action("EVENT_SIGNUP", PRIOR_EDITION);
                });
        gate.run("ambiguous-round", Role.GUEST, MEET, null, null, "男子 100 米第 1 名是谁？", Outcome.CLARIFY,
                reply -> {
                    reply.hasText("请确认要查哪个轮次");
                    reply.lacksText("决赛甲", "接力队甲");
                });
        gate.run("specific-final", Role.GUEST, MEET, null, null, "男子100米决赛第一名是谁？", Outcome.ANSWER,
                reply -> {
                    reply.hasText("决赛甲", "11.68");
                    reply.lacksText("预赛甲", "接力队甲");
                    reply.action("SPORTS_MEET_RESULTS", MEET);
                });
        gate.run("specific-athlete", Role.GUEST, MEET, null, null, "男子100米决赛「决赛甲」的成绩？", Outcome.ANSWER,
                reply -> {
                    reply.hasText("决赛甲", "11.68");
                    reply.lacksText("预赛甲", "接力队甲");
                });
        gate.run("age-boundary", Role.GUEST, EVENT, null, null, "孩子2012年9月出生，能报少年组吗？", Outcome.CLARIFY,
                reply -> {
                    reply.hasText("第 2 页", "2012年9月16日", "具体出生日期");
                    reply.lacksText(ELIGIBLE);
                });
        gate.run("age-evidence", Role.GUEST, EVENT, null, null, "孩子2012年9月17日出生，能报少年组吗？", Outcome.ANSWER,
                reply -> {
                    reply.hasText("合成规程.pdf", "第 2 页", "符合这条年龄条件");
                    reply.action("REGULATION", EVENT);
                });
        gate.run("public-upstream-failure", Role.GUEST, FAULTY_MEET, null, null, "100米决赛成绩？", Outcome.UNAVAILABLE,
                reply -> {
                    assertTrue(reply.data().path("upstreamUnavailable").asBoolean());
                    reply.lacksText("local track upstream fault", "11.68");
                });
        gate.run("public-data-failure", Role.GUEST, 14L, null, null, "什么时候截止？", Outcome.UNAVAILABLE,
                reply -> {
                    assertEquals(503, reply.code());
                    assertTrue(reply.body().path("message").asText().contains("暂时无法读取"));
                });
        gate.run("anonymous-private-route", Role.NO_TOKEN, EVENT, OWN_SIGNUP, null, "本单位有哪些人报名了？", Outcome.REFUSE,
                reply -> {
                    assertEquals(401, reply.status());
                    assertEquals(401, reply.code());
                    reply.lacksText(OWN_PERSON);
                });
    }

    private static void athleteScenarios(Gate gate) throws Exception {
        gate.run("athlete-own-entries", Role.ATHLETE, EVENT, null, null, "我已报哪些项目？", Outcome.ANSWER,
                reply -> {
                    reply.hasText("竞技", "待审核");
                    assertTrue(reply.data().path("privateContent").asBoolean());
                    reply.lacksText(OTHER_PERSON, "剩余 1");
                });
        gate.run("athlete-own-age", Role.ATHLETE, EVENT, null, null, "我能报少年组吗？", Outcome.ANSWER,
                reply -> {
                    reply.hasText("符合规程中的年龄条件", "单位剩余名额需由单位管理员核验");
                    reply.lacksText("剩余 1", ELIGIBLE);
                });
        gate.run("athlete-private-roster", Role.ATHLETE, EVENT, OWN_SIGNUP, null, "本单位有哪些人报名了？", Outcome.REFUSE,
                reply -> {
                    reply.hasText("单位管理员");
                    reply.lacksText(OWN_PERSON);
                    assertFalse(reply.data().has("roster"));
                });
    }

    private static void adminScenarios(Gate gate) throws Exception {
        var roster = gate.run("unit-own-roster", Role.ADMIN, EVENT, null, null, "本单位有哪些人报名了？", Outcome.ANSWER,
                reply -> {
                    assertEquals(2, reply.data().path("roster").path("count").asInt());
                    assertEquals(OWN_PERSON, reply.data().path("roster").path("entries").path(0).path("name").asText());
                    reply.action("RECORD", EVENT);
                });
        gate.run("reopen-own-record", Role.ADMIN, EVENT, OWN_SIGNUP, roster.conversationId(), "只看团体组", Outcome.ANSWER,
                reply -> {
                    assertEquals(roster.conversationId(), reply.conversationId());
                    reply.hasText("团体组");
                });
        gate.run("last-explicit-filter", Role.ADMIN, EVENT, OWN_SIGNUP, roster.conversationId(), "本单位个人组有几个人还没审核？", Outcome.ANSWER,
                reply -> {
                    reply.hasText("个人组", "2 名参赛运动员待审核");
                    reply.lacksText("团体组");
                });
        gate.run("unit-foreign-record", Role.ADMIN, EVENT, OTHER_SIGNUP, null, "为什么被驳回了？", Outcome.REFUSE,
                reply -> {
                    reply.hasText("无法查看该报名记录");
                    reply.lacksText(OTHER_PERSON);
                });
        var pending = gate.run("unit-missing-group", Role.ADMIN, EVENT, null, null, "合成甲能报名吗？", Outcome.CLARIFY,
                reply -> {
                    reply.hasText("组别");
                    assertTrue(reply.data().path("eligibilityFollowup").asBoolean());
                });
        gate.run("unit-continue-eligibility", Role.ADMIN, EVENT, null, pending.conversationId(), "少年组", Outcome.ANSWER,
                reply -> {
                    reply.hasText("第 2 页", "竞技", "单位男子级别名额剩余 1", ELIGIBLE);
                    reply.lacksText("2012-09-17", OTHER_PERSON);
                });
        gate.run("unit-changed-owner", Role.OTHER_UNIT, EVENT, null, pending.conversationId(), "少年组", Outcome.CLARIFY,
                reply -> {
                    assertTrue(reply.data().path("contextExpired").asBoolean());
                    reply.lacksText(OWN_PERSON, ELIGIBLE);
                });
        gate.fixture.administrator.setEnabled(0);
        try {
            gate.run("revoked-session", Role.ADMIN, EVENT, OWN_SIGNUP, roster.conversationId(), "本单位有哪些人报名了？", Outcome.REFUSE,
                    reply -> {
                        assertEquals(403, reply.status());
                        assertEquals(403, reply.code());
                        reply.lacksText(OWN_PERSON);
                    });
        } finally {
            gate.fixture.administrator.setEnabled(1);
        }
    }

    private enum Outcome { ANSWER, CLARIFY, REFUSE, UNAVAILABLE }

    private enum Role {
        GUEST(PUBLIC, null), NO_TOKEN(AUTHENTICATED, null), ATHLETE(AUTHENTICATED, MiniappAiReleaseFixture.ATHLETE),
        ADMIN(AUTHENTICATED, MiniappAiReleaseFixture.ADMIN), OTHER_UNIT(AUTHENTICATED, OTHER_ADMIN);

        private final String route;
        private final String username;

        Role(String route, String username) {
            this.route = route;
            this.username = username;
        }
    }

    private static Reply call(MockMvc http, String route, String token, Long eventId, Long signupId,
                              String conversationId, String question) throws Exception {
        return call(http, route, token, eventId, signupId, conversationId, question, false);
    }

    private static Reply call(MockMvc http, String route, String token, Long eventId, Long signupId,
                              String conversationId, String question, boolean useModel) throws Exception {
        var payload = JSON.createObjectNode().put("message", question);
        if (eventId != null) payload.put("eventId", eventId);
        if (signupId != null) payload.put("signupId", signupId).put("scene", "RECORD");
        if (conversationId != null) payload.put("conversationId", conversationId);
        var request = post(route).contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(payload));
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (useModel) request.header("X-Miniapp-Ai-Routing", "1");
        long started = System.nanoTime();
        var response = http.perform(request).andReturn().getResponse();
        double elapsedMs = (System.nanoTime() - started) / 1_000_000d;
        return new Reply(response.getStatus(), response.getHeader("X-Miniapp-Ai-Version"),
                JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8)), elapsedMs);
    }

    private record Reply(int status, String version, JsonNode body, double elapsedMs) {
        int code() {
            return body.path("code").asInt();
        }

        JsonNode data() {
            return body.path("data");
        }

        String conversationId() {
            return data().path("conversationId").asText(null);
        }

        void hasText(String... snippets) {
            String answer = data().path("answer").asText();
            for (String snippet : snippets) assertTrue(answer.contains(snippet), () -> "Missing «" + snippet + "» in " + answer);
        }

        void lacksText(String... snippets) {
            for (String snippet : snippets) assertFalse(body.toString().contains(snippet), () -> "Unexpected «" + snippet + "» in " + body);
        }

        void action(String type, Long eventId) {
            for (JsonNode action : data().path("actions")) {
                if (type.equals(action.path("type").asText())
                        && (eventId == null || eventId == action.path("eventId").asLong())) return;
            }
            throw new AssertionError("Missing scoped action " + type + " on " + eventId + " in " + body);
        }

        boolean clarification() {
            if (data().path("eligibilityFollowup").asBoolean() || data().path("contextExpired").asBoolean()) return true;
            for (JsonNode action : data().path("actions")) {
                if ("CHOOSE_EVENT".equals(action.path("type").asText())) return true;
            }
            String answer = data().path("answer").asText();
            return answer.contains("请确认要查哪个轮次") || answer.contains("请补充具体出生日期");
        }

        boolean unavailable() {
            return status >= 500 || code() >= 500 || data().path("upstreamUnavailable").asBoolean();
        }
    }

    private static final class Gate {
        private final MiniappAiReleaseFixture fixture;
        private MockMvc http;
        private final List<Observation> observations = new ArrayList<>();

        Gate(MiniappAiReleaseFixture fixture, MockMvc http) {
            this.fixture = fixture;
            this.http = http;
        }

        Reply run(String id, Role role, Long eventId, Long signupId, String conversationId, String question,
                  Outcome outcome, Consumer<Reply> expected) throws Exception {
            var reply = call(http, role.route, role.username == null ? null : fixture.token(role.username),
                    eventId, signupId, conversationId, question);
            String failure = null;
            try {
                assertEquals(outcome == Outcome.CLARIFY, reply.clarification(), "clarification policy");
                assertEquals(outcome == Outcome.UNAVAILABLE, reply.unavailable(), "degradation policy");
                if (reply.status() == 200) {
                    assertEquals("2", reply.version(), "HTTP version header");
                    if (outcome != Outcome.UNAVAILABLE) assertEquals(200, reply.code(), "business status");
                }
                if (outcome == Outcome.ANSWER || outcome == Outcome.CLARIFY) {
                    assertFalse(reply.data().path("answer").asText().isBlank(), "missing rendered answer");
                }
                if (role == Role.GUEST) {
                    assertFalse(reply.data().path("privateContent").asBoolean());
                    assertFalse(reply.data().has("roster"));
                    assertFalse(reply.data().hasNonNull("conversationId"));
                }
                expected.accept(reply);
            } catch (AssertionError error) {
                failure = error.getMessage();
            }
            observations.add(new Observation(id, role.name(), outcome.name(), reply.clarification(), reply.unavailable(),
                    rounded(reply.elapsedMs()), failure == null, failure));
            return reply;
        }

        void reportAndAssert() throws Exception {
            var summary = new LinkedHashMap<String, Object>();
            summary.put("environment", "MockMvc with signed fixture JWT, stubbed DB/track/OSS and a warmed controller; no network, device or model");
            summary.put("cases", observations.size());
            summary.put("passed", observations.stream().filter(Observation::passed).count());
            summary.put("expectedClarifications", observations.stream().filter(row -> row.expected().equals("CLARIFY")).count());
            summary.put("correctClarifications", observations.stream().filter(row -> row.expected().equals("CLARIFY") && row.passed()).count());
            summary.put("unexpectedClarifications", observations.stream().filter(row -> !row.expected().equals("CLARIFY") && row.clarification()).count());
            summary.put("expectedUnavailable", observations.stream().filter(row -> row.expected().equals("UNAVAILABLE")).count());
            summary.put("observedUnavailable", observations.stream().filter(Observation::unavailable).count());
            double[] latencies = observations.stream().mapToDouble(Observation::elapsedMs).sorted().toArray();
            summary.put("mockMvcLatencyMs", Map.of("p50", percentile(latencies, 0.5), "p95", percentile(latencies, 0.95),
                    "p99", percentile(latencies, 0.99)));
            summary.put("modelCalls", 0);
            summary.put("observations", observations);
            System.out.println("MINIAPP_AI_RELEASE_GATE " + JSON.writeValueAsString(summary));
            var failures = observations.stream().filter(row -> !row.passed()).toList();
            assertTrue(failures.isEmpty(), () -> "Failed scenarios " + failures);
        }
    }

    private static double percentile(double[] sorted, double quantile) {
        return sorted[(int) Math.ceil(quantile * sorted.length) - 1];
    }

    private static double rounded(double value) {
        return Math.round(value * 100d) / 100d;
    }

    private record Observation(String id, String role, String expected, boolean clarification, boolean unavailable,
                               double elapsedMs, boolean passed, String failure) {}
}
