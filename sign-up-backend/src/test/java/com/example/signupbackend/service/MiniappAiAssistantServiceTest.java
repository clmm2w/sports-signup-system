package com.example.signupbackend.service;

import com.example.signupbackend.config.GlobalExceptionHandler;
import com.example.signupbackend.config.JwtAuthenticationFilter;
import com.example.signupbackend.controller.AiAssistantController;
import com.example.signupbackend.entity.AiChatLog;
import com.example.signupbackend.entity.AiChatMessage;
import com.example.signupbackend.entity.AiUsage;
import com.example.signupbackend.entity.MiniappAiAnswer;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.MiniappAiChatRequest;
import com.example.signupbackend.entity.MiniappAiRoster;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.AiChatLogMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.service.KimiAiClient.AiProviderException;
import com.example.signupbackend.service.KimiAiClient.CompletionResult;
import com.example.signupbackend.service.MiniappAiGuidanceService.Guidance;
import com.example.signupbackend.service.MiniappAiRosterService.Filter;
import com.example.signupbackend.service.MiniappAiRosterService.QueryMode;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.JwtUtils;
import com.example.signupbackend.utils.RequestRateLimiter;
import io.jsonwebtoken.Jwts;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MiniappAiAssistantServiceTest {
    private static final String CONVERSATION_ID = "37dd3f80-ddfe-42d8-a83c-6fbaedb798c1";
    private static final String PROJECT_HELP = "在项目步骤选择项目。先检查运动员资格。";
    private final AiChatLogMapper logs = mock(AiChatLogMapper.class);
    private final KimiAiClient provider = mock(KimiAiClient.class);
    private final MiniappAiGuidanceService guidance = mock(MiniappAiGuidanceService.class);
    private final MiniappAiRosterService rosters = mock(MiniappAiRosterService.class);
    private final MiniappAiEventAnswers eventAnswers = mock(MiniappAiEventAnswers.class);
    private final AiSensitiveDataService sensitiveData = new AiSensitiveDataService();
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final AiAssistantService shared = new AiAssistantService(
            mock(AiKnowledgeService.class), mock(AiBusinessContextService.class), sensitiveData, provider,
            logs, new RequestRateLimiter(), 1, 12, true, 90_000, 1
    );
    private final MiniappAiAssistantService service = assistantWithContext(shared);

    private MiniappAiAssistantService assistantWithContext(AiAssistantService sharedService) {
        return new MiniappAiAssistantService(sharedService, guidance, rosters, eventAnswers,
                new MiniappAiConversationStore(), sensitiveData, provider, metrics);
    }

    @AfterEach
    void shutdown() {
        shared.shutdown();
        metrics.close();
    }

    @Test
    void returnsDirectGuidanceAndKeepsOnlyAllowedActions() {
        User user = user("user");
        MiniappAiChatRequest request = request("我的报名审核了吗");
        request.setScene("EVENT");
        request.setEventId(10L);
        Action record = new Action("RECORD", 10L, 20L);
        Action staff = new Action("STAFF_ROSTER", null, null);
        Action unknown = new Action("URL", null, null);
        when(guidance.build(same(request), same(user), anyString()))
                .thenReturn(new Guidance("本单位报名待审核。", List.of(record, unknown, record, staff), "报名帮助", true));
        doAnswer(invocation -> {
            invocation.<AiChatLog>getArgument(0).setId(45L);
            return null;
        }).when(logs).insert(any(AiChatLog.class));

        MiniappAiAnswer answer = service.chat(request, user);

        assertEquals("本单位报名待审核。", answer.answer());
        assertTrue(answer.privateContent());
        assertEquals(List.of(record, staff), answer.actions());
        assertEquals(45L, answer.logId());
        assertFalse(CONVERSATION_ID.equals(answer.conversationId()));
        assertEquals(answer.conversationId(), UUID.fromString(answer.conversationId()).toString());
        assertEquals("/miniapp/EVENT", logged().getCurrentPath());
        verifyNoInteractions(provider);
    }

    @Test
    void ownRosterReachesTheAuthorizedReadToolAndNamesNeverReachTheModelOrChatLog() {
        User user = user("user");
        user.setUnitId(5L);
        MiniappAiChatRequest request = request("本单位有哪些人报名了？");
        request.setEventId(10L);
        var roster = new MiniappAiRoster("待审核", 1, List.of(new MiniappAiRoster.Entry("合成运动员", List.of("团体"))), false);
        var record = new Action("RECORD", 10L, 20L);
        when(rosters.read(10L, null, user))
                .thenReturn(new MiniappAiRosterService.Result("这是本单位已提交的参赛运动员。", List.of(record), roster));

        MiniappAiAnswer answer = service.chat(request, user);

        assertEquals(roster, answer.roster());
        assertTrue(answer.privateContent());
        assertEquals(20L, answer.contextSignupId());
        assertEquals(List.of(record), answer.actions());
        verifyNoInteractions(provider, guidance);
        AiChatLog log = logged();
        assertEquals("小程序 / 报名名单", log.getQuestion());
        assertNull(log.getAnswer());
        assertEquals(1, metrics.get("ai.miniapp.answer")
                .tags("scene", "GENERAL", "source", "tool", "provider", "not_requested").timer().count());
    }

    @Test
    void statusUsesDirectGuidanceWithoutReadingNamesOrCallingTheModel() {
        User user = user("user");
        user.setUnitId(5L);
        MiniappAiChatRequest request = request("本单位报名状态是什么？");
        request.setEventId(10L);
        when(guidance.build(request, user, "本单位报名进度怎样？"))
                .thenReturn(new Guidance("本单位报名待审核。", List.of(), null, true));

        MiniappAiAnswer answer = service.chat(request, user);

        assertEquals("本单位报名待审核。", answer.answer());
        assertNull(answer.roster());
        assertTrue(answer.privateContent());
        verifyNoInteractions(rosters, provider);
    }

    @Test
    void bystanderRosterQuestionClarifiesScopeWithoutQueryingOrCallingTheModel() {
        User user = user("user");
        user.setUnitId(5L);
        MiniappAiChatRequest request = request("有哪些人报名了？");
        request.setEventId(10L);

        MiniappAiAnswer answer = service.chat(request, user);

        assertTrue(answer.answer().contains("赛事公开名单"));
        assertEquals(List.of("查看本单位报名名单", "查赛事公开名单"),
                answer.suggestions().stream().map(MiniappAiAnswer.Suggestion::question).toList());
        assertNull(answer.roster());
        verifyNoInteractions(rosters, guidance, provider);
    }

    @Test
    void aCountQuestionUsesTheScopedRosterToolButDoesNotReturnNames() {
        User user = user("user");
        user.setUnitId(5L);
        MiniappAiChatRequest request = request("本单位报名名单有多少人？");
        request.setEventId(10L);
        when(rosters.read(10L, null, user, Filter.NONE, QueryMode.COUNT, null))
                .thenReturn(new MiniappAiRosterService.Result("这份报名共列出 1 名运动员。", List.of(), null));

        MiniappAiAnswer answer = service.chat(request, user);

        assertTrue(answer.answer().contains("共列出 1 名"));
        assertNull(answer.roster());
        verifyNoInteractions(provider);
    }

    @Test
    void askingWhoHasNotRegisteredDoesNotReturnTheSubmittedRoster() {
        User user = user("user");
        user.setUnitId(5L);
        MiniappAiChatRequest request = request("本单位哪些人没有报名？");
        request.setEventId(10L);

        MiniappAiAnswer answer = service.chat(request, user);

        assertTrue(answer.answer().contains("还没报名"));
        assertNull(answer.roster());
        verifyNoInteractions(rosters, guidance, provider);
    }

    @Test
    void followsRosterThroughGroupFilterAndThenCountsPendingUsingTheSameFilter() {
        MiniappAiAssistantService assistant = assistantWithContext(mock(AiAssistantService.class));
        User user = user("user");
        user.setUnitId(5L);
        var record = new Action("RECORD", 10L, 20L);
        var full = new MiniappAiRoster("待审核", 2, List.of(
                new MiniappAiRoster.Entry("合成甲", List.of("品势")), new MiniappAiRoster.Entry("合成乙", List.of("接力"))), false);
        var group = new MiniappAiRoster("待审核", 1, List.of(new MiniappAiRoster.Entry("合成甲", List.of("品势"))), false);
        var filter = new Filter(null, "个人组", null);
        when(rosters.read(10L, 20L, user))
                .thenReturn(new MiniappAiRosterService.Result("共 2 人。", List.of(record), full, true, Filter.NONE));
        when(rosters.read(10L, 20L, user, filter, QueryMode.ROSTER, null))
                .thenReturn(new MiniappAiRosterService.Result("个人组共 1 人。", List.of(record), group, true, filter));
        when(rosters.read(10L, 20L, user, filter, QueryMode.PENDING_COUNT, null))
                .thenReturn(new MiniappAiRosterService.Result("这份报名待审核，当前筛选有 1 人。", List.of(record), null, true, filter));
        MiniappAiChatRequest initial = request("本单位有哪些人报名了？");
        initial.setScene("RECORD");
        initial.setEventId(10L);
        initial.setSignupId(20L);

        MiniappAiAnswer first = assistant.chat(initial, user);
        MiniappAiChatRequest filtered = request("只看个人组");
        filtered.setConversationId(first.conversationId());
        filtered.setSignupId(20L);
        MiniappAiAnswer second = assistant.chat(filtered, user);
        MiniappAiChatRequest pending = request("有几个人还没审核？");
        pending.setConversationId(second.conversationId());
        pending.setSignupId(20L);
        MiniappAiAnswer third = assistant.chat(pending, user);

        assertEquals(group, second.roster());
        assertEquals(10L, second.contextEventId());
        assertEquals(first.conversationId(), third.conversationId());
        assertTrue(third.answer().contains("待审核") && third.answer().contains("1 人"));
        assertNull(third.roster());
        verify(rosters).read(10L, 20L, user, filter, QueryMode.PENDING_COUNT, null);
    }

    @Test
    void pendingCountUsesTheNewGroupAndRemembersItForTheNextTurn() {
        MiniappAiAssistantService assistant = assistantWithContext(mock(AiAssistantService.class));
        User user = user("user");
        user.setUnitId(5L);
        var record = new Action("RECORD", 10L, 20L);
        var team = new Filter(null, "团体组", "品势");
        var individual = new Filter(null, "个人组", "品势");
        when(rosters.read(10L, null, user)).thenReturn(new MiniappAiRosterService.Result(
                "本单位团体报名名单。", List.of(record), null, true, team));
        when(rosters.read(10L, 20L, user, individual, QueryMode.PENDING_COUNT, null)).thenReturn(
                new MiniappAiRosterService.Result("个人组有 2 人待审核。", List.of(record), null, true, individual));
        when(rosters.read(10L, 20L, user, individual, QueryMode.COUNT, null)).thenReturn(
                new MiniappAiRosterService.Result("个人组共有 2 人。", List.of(record), null, true, individual));
        var first = request("本单位报名名单");
        first.setEventId(10L);
        var pending = request("本单位个人组有几个人还没审核？");
        pending.setConversationId(assistant.chat(first, user).conversationId());

        var answer = assistant.chat(pending, user);
        var total = request("一共呢？");
        total.setConversationId(answer.conversationId());

        assertEquals("个人组有 2 人待审核。", answer.answer());
        assertEquals("个人组共有 2 人。", assistant.chat(total, user).answer());
        assertEquals(20L, answer.contextSignupId());
    }

    @Test
    void expiredRosterFollowupAsksForScopeBeforeReadingAnyRecord() {
        var input = request("本单位有几个人还没审核？");
        input.setConversationId(CONVERSATION_ID);
        input.setEventId(10L);

        var answer = service.chat(input, user("user"));

        assertTrue(answer.contextExpired());
        assertTrue(answer.answer().contains("重新说明"));
        assertNull(answer.roster());
        verifyNoInteractions(rosters, eventAnswers, provider);
    }

    @Test
    void completeRosterQuestionAfterExpiryCanUseItsExplicitEventAndGroup() {
        var input = request("本单位个人组有几个人还没审核？");
        input.setConversationId(CONVERSATION_ID);
        input.setEventId(10L);
        User user = user("user");
        var filter = new Filter(null, "个人组", null);
        var record = new Action("RECORD", 10L, 20L);
        when(rosters.read(10L, null, user, filter, QueryMode.PENDING_COUNT, null)).thenReturn(
                new MiniappAiRosterService.Result("个人组有 2 人待审核。", List.of(record), null, true, filter));

        var answer = service.chat(input, user);

        assertTrue(answer.contextExpired());
        assertTrue(answer.privateContent());
        assertEquals("之前的查询范围已失效。\n个人组有 2 人待审核。", answer.answer());
        verify(rosters).read(10L, null, user, filter, QueryMode.PENDING_COUNT, null);
    }

    @Test
    void anonymousPublicChoiceDoesNotReadRosterOrConsumeAConversationId() {
        var input = request("查赛事公开名单");
        input.setSignupId(99L);
        var answer = service.publicChat(input);
        assertTrue(answer.answer().contains("主办方公示"));
        assertNull(answer.roster());
        assertNull(answer.conversationId());
        verifyNoInteractions(rosters, guidance, provider, logs);
    }

    @Test
    void thirdPartySignupsAndCapabilitiesGetDistinctPublicAnswers() {
        var signup = request("还有别的单位报名吗");
        signup.setEventId(10L);
        var signupReply = service.publicChat(signup);
        var helpReply = service.publicChat(request("其他不能问吗"));

        assertEquals("暂时查不到其他单位的报名情况，请以主办方公示为准。", signupReply.answer());
        assertTrue(helpReply.answer().contains("项目和组别，以及已发布的赛程和成绩"));
        assertTrue(signupReply.actions().isEmpty());
        assertNull(signupReply.roster());
        assertNull(helpReply.conversationId());
        verifyNoInteractions(rosters, eventAnswers, guidance, provider, logs);
    }

    @Test
    void thirdPartySignupsDoNotUseAuthenticatedUnitOrSignupScope() {
        User admin = user("user");
        admin.setUnitId(5L);
        var input = request("另外一家俱乐部提交报名了吗？");
        input.setEventId(10L);
        input.setScene("RECORD");
        input.setSignupId(99L);
        var answer = service.chat(input, admin);

        assertTrue(answer.answer().contains("主办方公示"));
        assertFalse(answer.privateContent());
        assertTrue(answer.actions().isEmpty());
        assertNull(answer.roster());
        assertEquals("小程序 / 报名名单", logged().getQuestion());
        verifyNoInteractions(rosters, eventAnswers, guidance, provider);
    }

    @Test
    void competitionQuestionsWithUnitRegistrationWordsUseThePublicEventAnswers() {
        var resultsRequest = request("其他单位的参赛成绩能查吗？");
        resultsRequest.setEventId(10L);
        var results = new Action("EVENT_MEDALS", 10L, null);
        when(eventAnswers.answerPublic(resultsRequest.getMessage(), 10L)).thenReturn(new MiniappAiEventAnswers.Result(
                "查看公开成绩。", List.of(results), List.of(), false));

        User admin = user("user");
        admin.setUnitId(5L);
        var scheduleRequest = request("报名队伍的赛程在哪看？");
        scheduleRequest.setEventId(10L);
        var schedule = new Action("EVENT_MATCHES", 10L, null);
        when(eventAnswers.answerAuthenticated(scheduleRequest, admin)).thenReturn(new MiniappAiEventAnswers.Result(
                "查看公开赛程。", List.of(schedule), List.of(), false));

        var resultsReply = service.publicChat(resultsRequest);
        var scheduleReply = service.chat(scheduleRequest, admin);

        assertEquals(List.of(results), resultsReply.actions());
        assertEquals(List.of(schedule), scheduleReply.actions());
        assertFalse(scheduleReply.privateContent());
        verifyNoInteractions(rosters, guidance, provider);
    }

    @Test
    void capabilityHelpIncludesTheAuthenticatedRoleQueriesWithoutReadingTheirRecords() {
        User admin = user("user");
        admin.setUnitId(5L);
        User athlete = user("user");
        athlete.setId(2L);
        athlete.setUserType("athlete");

        var adminHelp = service.chat(request("你还能查什么"), admin);
        var athleteHelp = service.chat(request("你还能查什么"), athlete);

        assertTrue(adminHelp.answer().contains("本单位的报名进度、名单和审核意见"));
        assertTrue(athleteHelp.answer().contains("核验自己的报名资格"));
        assertFalse(adminHelp.privateContent());
        assertFalse(athleteHelp.privateContent());
        verifyNoInteractions(rosters, eventAnswers, guidance, provider);
    }

    @Test
    void replacesNonUuidConversationIdsBeforeLogging() {
        User user = user("user");
        MiniappAiChatRequest request = request("如何报名？");
        request.setConversationId("13800138000");
        when(guidance.build(same(request), same(user), anyString()))
                .thenReturn(new Guidance("请打开赛事详情。", List.of(), null, true));

        String id = service.chat(request, user).conversationId();

        assertEquals(id, UUID.fromString(id).toString());
        assertEquals(id, logged().getConversationId());
    }

    @Test
    void structuredHelpUsesOnlyApprovedSentencesAndLogsNoConversationText() {
        User user = user("user");
        MiniappAiChatRequest request = editorRequest("林立、李明参加，学号是A12345，手机号13800138000，请分步骤说怎样选项目？");
        request.setEventId(13800138000L);
        AiChatMessage previous = new AiChatMessage();
        previous.setContent("对话历史");
        request.setHistory(List.of(previous));
        when(guidance.build(same(request), same(user), anyString()))
                .thenReturn(new Guidance(PROJECT_HELP, List.of(), PROJECT_HELP, false));
        when(provider.isConfigured()).thenReturn(true);
        when(provider.complete(anyString(), anyString(), eq(Duration.ofSeconds(6))))
                .thenReturn(new CompletionResult("1", new AiUsage(1, 2, 3)));

        MiniappAiAnswer answer = service.chat(request, user);

        ArgumentCaptor<String> candidates = ArgumentCaptor.forClass(String.class);
        verify(provider).complete(anyString(), candidates.capture(), eq(Duration.ofSeconds(6)));
        assertEquals("1. 在项目步骤选择项目。\n2. 先检查运动员资格。\n", candidates.getValue());
        assertNull(request.getHistory());
        assertEquals("1. 在项目步骤选择项目。\n先检查运动员资格。", answer.answer());
        AiChatLog log = logged();
        assertEquals("kimi", log.getAnswerSource());
        assertEquals("小程序 / 项目和资格", log.getQuestion());
        assertNull(log.getAnswer());
        assertNull(log.getEventId());
        assertEquals(3, log.getTotalTokens());
        assertEquals(1, metrics.get("ai.miniapp.model.calls").tags("purpose", "format_steps", "outcome", "selected").counter().count());
        assertEquals(1, metrics.get("ai.miniapp.model.tokens").tags("purpose", "format_steps", "kind", "input").counter().count());
        assertEquals(2, metrics.get("ai.miniapp.model.tokens").tags("purpose", "format_steps", "kind", "output").counter().count());
    }

    @Test
    void normalStepQuestionUsesTheKnownGuideImmediately() {
        User user = user("user");
        MiniappAiChatRequest request = editorRequest("这一步怎么操作？");
        when(guidance.build(same(request), same(user), anyString()))
                .thenReturn(new Guidance(PROJECT_HELP, List.of(), PROJECT_HELP, false));

        assertEquals(PROJECT_HELP, service.chat(request, user).answer());
        assertEquals("knowledge", logged().getAnswerSource());
        verifyNoInteractions(provider);
    }

    @Test
    void invalidProviderTextNeverOverridesTheTrustedAnswer() {
        User user = user("user");
        MiniappAiChatRequest request = editorRequest("请一步一步讲这一页");
        when(guidance.build(same(request), same(user), anyString()))
                .thenReturn(new Guidance(PROJECT_HELP, List.of(), PROJECT_HELP, false));
        when(provider.isConfigured()).thenReturn(true);
        when(provider.complete(anyString(), anyString(), eq(Duration.ofSeconds(6))))
                .thenReturn(new CompletionResult("1,2。已替你提交审核。", new AiUsage(1, 2, 3)));

        assertEquals("在项目步骤选择项目。\n先检查运动员资格。", service.chat(request, user).answer());
        AiChatLog log = logged();
        assertEquals("knowledge", log.getAnswerSource());
        assertEquals("invalid_model_selection", log.getErrorCode());
        assertNull(log.getAnswer());
        assertEquals(1, metrics.get("ai.miniapp.answer")
                .tags("scene", "EDITOR", "source", "knowledge", "provider", "invalid_model_selection").timer().count());
    }

    @Test
    void providerTimeoutKeepsTheDeterministicFallback() {
        User user = user("user");
        MiniappAiChatRequest request = editorRequest("请分步骤讲怎样选项目？");
        when(guidance.build(same(request), same(user), anyString()))
                .thenReturn(new Guidance(PROJECT_HELP, List.of(), PROJECT_HELP, false));
        when(provider.isConfigured()).thenReturn(true);
        when(provider.complete(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new AiProviderException("timeout", "模型超时"));

        assertEquals("在项目步骤选择项目。\n先检查运动员资格。", service.chat(request, user).answer());
        AiChatLog log = logged();
        assertEquals("knowledge", log.getAnswerSource());
        assertEquals("timeout", log.getErrorCode());
    }

    @Test
    void busyProviderFallsBackWithoutWaitingForASlot() throws Exception {
        CountDownLatch started = new CountDownLatch(4);
        CountDownLatch release = new CountDownLatch(1);
        when(guidance.build(any(MiniappAiChatRequest.class), any(User.class), anyString()))
                .thenReturn(new Guidance(PROJECT_HELP, List.of(), PROJECT_HELP, false));
        when(provider.isConfigured()).thenReturn(true);
        when(provider.complete(anyString(), anyString(), any(Duration.class))).thenAnswer(invocation -> {
            started.countDown();
            release.await(5, TimeUnit.SECONDS);
            return new CompletionResult("1", null);
        });
        var workers = Executors.newFixedThreadPool(4);
        List<Future<MiniappAiAnswer>> pending = new ArrayList<>();
        try {
            for (long id = 1; id <= 4; id++) {
                User user = user("user");
                user.setId(id);
                pending.add(workers.submit(() -> service.chat(editorRequest("请列出步骤"), user)));
            }
            assertTrue(started.await(3, TimeUnit.SECONDS));
            User fifth = user("user");
            fifth.setId(5L);

            assertEquals("在项目步骤选择项目。\n先检查运动员资格。", service.chat(editorRequest("请列出步骤"), fifth).answer());
            assertEquals("provider_busy", logged().getErrorCode());
            verify(provider, times(4)).complete(anyString(), anyString(), any(Duration.class));
        } finally {
            release.countDown();
            workers.shutdown();
        }
        for (Future<MiniappAiAnswer> answer : pending) {
            assertEquals("1. 在项目步骤选择项目。\n先检查运动员资格。", answer.get(3, TimeUnit.SECONDS).answer());
        }
    }

    @Test
    void skipsProviderWhenGuidanceHasNoTrustedContext() {
        User user = user("user");
        MiniappAiChatRequest request = request("天气怎么样？");
        when(guidance.build(same(request), same(user), anyString()))
                .thenReturn(new Guidance("可以帮你查询报名步骤。", List.of(), "", false));

        assertEquals("可以帮你查询报名步骤。", service.chat(request, user).answer());
        assertFalse(logged().getKnowledgeMatched());
        verifyNoInteractions(provider);
    }

    @Test
    void rejectsNonRegistrantAndSharesRateLimitWithExistingAssistant() {
        MiniappAiChatRequest request = request("如何报名？");
        assertThrows(SecurityException.class, () -> service.chat(request, user("organizer")));
        User registrant = user("user");
        shared.enforceRateLimit(registrant);

        assertThrows(AiAssistantService.RateLimitExceeded.class, () -> service.chat(request, registrant));
        verifyNoInteractions(guidance, provider, logs);
    }

    @Test
    void jsonEndpointUsesTheExistingJwtPolicyAndReturnsTheWrappedAnswer() throws Exception {
        User user = user("user");
        JwtUtils jwt = mock(JwtUtils.class);
        UserMapper users = mock(UserMapper.class);
        var claims = Jwts.claims();
        claims.put("username", "registrant");
        when(jwt.parseToken("valid-token")).thenReturn(claims);
        when(users.findByUsernameOrPhone("registrant")).thenReturn(user);
        when(guidance.build(any(MiniappAiChatRequest.class), same(user), eq("如何报名？")))
                .thenReturn(new Guidance("请打开赛事详情。", List.of(new Action("EVENTS", null, null)), null, true));

        JwtAuthenticationFilter auth = new JwtAuthenticationFilter();
        ReflectionTestUtils.setField(auth, "jwtUtils", jwt);
        ReflectionTestUtils.setField(auth, "userMapper", users);
        var mvc = MockMvcBuilders.standaloneSetup(new AiAssistantController(
                        shared, service, mock(AiKnowledgeService.class), new AuthUserResolver(), new RequestRateLimiter()))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(auth)
                .build();
        String path = "/api/ai/miniapp/chat";
        String request = """
                {"message":"如何报名？","scene":"GENERAL","conversationId":"%s"}
                """.formatted(CONVERSATION_ID);

        mvc.perform(post(path).contextPath("/api").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mvc.perform(post(path).contextPath("/api").header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.answer").value("之前的查询范围已失效。\n请打开赛事详情。"))
                .andExpect(jsonPath("$.data.contextExpired").value(true))
                .andExpect(jsonPath("$.data.actions[0].type").value("EVENTS"))
                .andExpect(jsonPath("$.data.conversationId").isNotEmpty());
        mvc.perform(post(path).contextPath("/api").header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(jsonPath("$.code").value(429));
    }

    @Test
    void anonymousEndpointIgnoresPrivateContextAndOnlyReturnsPublicActions() throws Exception {
        when(eventAnswers.answerPublic("报名什么时候截止？", 10L)).thenReturn(new MiniappAiEventAnswers.Result(
                "报名截止时间以赛事为准。", List.of(new Action("EVENT_DETAIL", 10L, null), new Action("RECORD", 10L, 99L)),
                List.of(), false));
        var mvc = MockMvcBuilders.standaloneSetup(new AiAssistantController(
                        shared, service, mock(AiKnowledgeService.class), new AuthUserResolver(), new RequestRateLimiter()))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new JwtAuthenticationFilter())
                .build();

        mvc.perform(post("/api/ai/miniapp/public-chat").contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"报名什么时候截止？","eventId":10,"signupId":99,"scene":"RECORD"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.answer").value("报名截止时间以赛事为准。"))
                .andExpect(jsonPath("$.data.actions.length()").value(1))
                .andExpect(jsonPath("$.data.actions[0].type").value("EVENT_DETAIL"))
                .andExpect(jsonPath("$.data.roster").doesNotExist());
        verifyNoInteractions(rosters, guidance, provider, logs);
    }

    private AiChatLog logged() {
        ArgumentCaptor<AiChatLog> log = ArgumentCaptor.forClass(AiChatLog.class);
        verify(logs).insert(log.capture());
        return log.getValue();
    }

    private static MiniappAiChatRequest request(String message) {
        MiniappAiChatRequest request = new MiniappAiChatRequest();
        request.setMessage(message);
        return request;
    }

    private static MiniappAiChatRequest editorRequest(String message) {
        MiniappAiChatRequest request = request(message);
        request.setScene("EDITOR");
        request.setStep(4);
        return request;
    }

    private static User user(String role) {
        User user = new User();
        user.setId(1L);
        user.setEnabled(1);
        user.setRole(role);
        return user;
    }
}
