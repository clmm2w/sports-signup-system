package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.MiniappAiChatRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.MiniappAiPublicEventService.Query;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MiniappAiEventAnswersTest {
    private final MiniappAiPublicEventService publicEvents = mock(MiniappAiPublicEventService.class);
    private final MiniappAiPrivateEventService privateEvents = mock(MiniappAiPrivateEventService.class);
    private final EventService events = mock(EventService.class);
    private final MiniappAiEligibilityService eligibility = mock(MiniappAiEligibilityService.class);
    private final MiniappAiEventAnswers answers = new MiniappAiEventAnswers(publicEvents, privateEvents, events, eligibility);

    @Test
    void publiclyAskingForARejectionReasonDoesNotAccessUnitData() {
        assertTrue(answers.answerPublic("为什么被驳回了？", 10L).answer().contains("单位管理员"));
        verifyNoInteractions(privateEvents, events);
    }

    @Test
    void aNamedRejectionQuestionCanSwitchToTheCorrectEventBeforeReadingTheReason() {
        String question = "测试公开赛为什么被驳回？";
        User user = unitAdmin();
        when(publicEvents.findNamedEvent(question)).thenReturn(named(
                new MiniappAiPublicEventService.EventOption(20L, "测试公开赛", "体育馆", null)));
        when(privateEvents.rejection(20L, null, user)).thenReturn(new MiniappAiPrivateEventService.Result(
                "缺少证明材料。", List.of(new Action("RECORD", 20L, 240L))));
        MiniappAiChatRequest request = request(question, 10L);
        request.setSignupId(140L);

        assertEquals(20L, answers.answerAuthenticated(request, user).eventOptions().get(0).eventId());
        verifyNoInteractions(privateEvents);
        var reply = answers.answerAuthenticated(request(question, 20L), user);
        assertEquals("缺少证明材料。", reply.answer());
        assertTrue(reply.privateContent());
        verify(privateEvents).rejection(20L, null, user);
    }

    @Test
    void ambiguousEventNamesAskForOneChoiceBeforeReadingPrivateData() {
        String question = "青少年公开赛为什么被驳回？";
        when(publicEvents.findNamedEvent(question)).thenReturn(named(
                new MiniappAiPublicEventService.EventOption(30L, "青少年公开赛", "北区", null),
                new MiniappAiPublicEventService.EventOption(31L, "青少年公开赛", "南区", null)));

        var result = answers.answerAuthenticated(request(question, null), unitAdmin());

        assertEquals(List.of(30L, 31L), result.eventOptions().stream().map(option -> option.eventId()).toList());
        assertTrue(result.resumeAfterEventChoice());
        verifyNoInteractions(privateEvents, events);
    }

    @Test
    void delegatesSportsMeetStatusToTheCurrentUnitTool() {
        String question = "本单位报名进度怎么样？";
        User user = unitAdmin();
        when(publicEvents.findNamedEvent(question)).thenReturn(new MiniappAiPublicEventService.NamedEventMatch(false, List.of()));
        Event event = new Event();
        event.setAuditStatus("approved");
        event.setRegistrationMode("SPORTS_MEET");
        when(events.findById(20L)).thenReturn(event);
        when(privateEvents.sportsMeetStatus(20L, user)).thenReturn(new MiniappAiPrivateEventService.Result(
                "运动会报名待审核。", List.of(new Action("SPORTS_MEET_RECORD", 20L, null))));

        var result = answers.answerAuthenticated(request(question, 20L), user);

        assertEquals("运动会报名待审核。", result.answer());
        assertEquals("SPORTS_MEET_RECORD", result.actions().get(0).type());
    }

    @Test
    void switchingTheNamedPublicEventRequiresASelectionBeforeContextChanges() {
        String question = "「秋季待审核公开赛」什么时候截止？";
        when(publicEvents.answer(Query.WINDOW, 10L, question)).thenReturn(new MiniappAiPublicEventService.Result(
                "报名截止时间已公布。", List.of(new Action("EVENT_SIGNUP", 20L, null)), List.of(), false));
        Event event = new Event();
        event.setId(20L);
        event.setName("秋季待审核公开赛");
        event.setAuditStatus("approved");
        when(events.findById(20L)).thenReturn(event);

        var result = answers.answerPublic(question, 10L);

        assertEquals(List.of(20L), result.eventOptions().stream().map(option -> option.eventId()).toList());
        assertTrue(result.resumeAfterEventChoice());
        assertTrue(result.actions().isEmpty());
    }

    @Test
    void answersBothPartsOfAPublicQuestionIncludingAnUnavailablePart() {
        String question = "什么时候截止，规程在哪里？";
        var cutoff = new Action("EVENT_SIGNUP", 10L, null);
        var rules = new Action("EVENT_DETAIL", 10L, null);
        when(publicEvents.answer(Query.WINDOW, 10L, question)).thenReturn(new MiniappAiPublicEventService.Result(
                "报名截止 2027-01-19 18:00。", List.of(cutoff), List.of(), false));
        when(publicEvents.answer(Query.REGULATION, 10L, question)).thenReturn(new MiniappAiPublicEventService.Result(
                "本场尚未发布规程。", List.of(rules), List.of(), false));

        var reply = answers.answerPublic(question, 10L);

        assertTrue(reply.answer().contains("2027-01-19 18:00"));
        assertTrue(reply.answer().contains("尚未发布规程"));
        assertTrue(reply.actions().containsAll(List.of(cutoff, rules)));
    }

    @Test
    void routesTheBirthMonthQuestionToAgeCheckingWithoutLookingUpSignupDates() {
        String question = "孩子2012年9月出生，能报少年组吗？";
        var reply = new MiniappAiEligibilityService.Result("符合该组别的年龄条件。",
                List.of(new Action("EVENT_SIGNUP", 10L, null)), false, null, false);
        when(eligibility.answer(10L, null, question, null)).thenReturn(reply);
        var user = unitAdmin();
        when(eligibility.answer(10L, user, question, null)).thenReturn(reply);

        assertEquals("符合该组别的年龄条件。", answers.answerPublic(question, 10L).answer());
        assertEquals("符合该组别的年龄条件。", answers.answerAuthenticated(request(question, 10L), user).answer());
        verify(publicEvents, never()).answer(Query.WINDOW, 10L, question);
    }

    @Test
    void treatsAQuotedGroupAsAnEligibilityQuestion() {
        String question = "能报「少年组」吗？";
        when(eligibility.answer(10L, null, question, null)).thenReturn(new MiniappAiEligibilityService.Result(
                "请提供出生日期。", List.of(new Action("EVENT_SIGNUP", 10L, null)), false, null, false));

        assertEquals("请提供出生日期。", answers.answerPublic(question, 10L).answer());
        verify(publicEvents, never()).answer(Query.WINDOW, 10L, question);
    }

    @Test
    void doesNotTreatAListOfProjectsAsASecondRequestToSearchForEvents() {
        String question = "有哪些比赛项目？";
        when(publicEvents.answer(Query.PROJECTS, 10L, question)).thenReturn(new MiniappAiPublicEventService.Result(
                "品势、竞技", List.of(new Action("EVENT_SIGNUP", 10L, null)), List.of(), false));

        assertEquals("品势、竞技", answers.answerPublic(question, 10L).answer());
        verify(publicEvents, never()).answer(Query.SEARCH, 10L, question);
    }

    @Test
    void askingForAlreadyEnteredProjectsDoesNotAppendThePublicProjectCatalog() {
        String question = "我报了哪些项目？";
        User athlete = new User();
        athlete.setUserType("athlete");
        when(eligibility.answer(10L, athlete, question, null)).thenReturn(new MiniappAiEligibilityService.Result(
                "已有报名项目\n品势 · 少年组 · 初级 · 待审核", List.of(new Action("EVENT_SIGNUP", 10L, null)), true, null, false));

        var reply = answers.answerAuthenticated(request(question, 10L), athlete);

        assertEquals("已有报名项目\n品势 · 少年组 · 初级 · 待审核", reply.answer());
        assertTrue(reply.privateContent());
        verify(publicEvents, never()).answer(Query.PROJECTS, 10L, question);
    }

    private static MiniappAiPublicEventService.NamedEventMatch named(MiniappAiPublicEventService.EventOption... options) {
        return new MiniappAiPublicEventService.NamedEventMatch(true, List.of(options));
    }

    private static MiniappAiChatRequest request(String message, Long eventId) {
        MiniappAiChatRequest request = new MiniappAiChatRequest();
        request.setMessage(message);
        request.setEventId(eventId);
        request.setScene(eventId == null ? "GENERAL" : "EVENT");
        return request;
    }

    private static User unitAdmin() {
        User user = new User();
        user.setId(5L);
        user.setEnabled(1);
        user.setRole("user");
        user.setUserType("unit_admin");
        user.setUnitId(7L);
        return user;
    }
}
